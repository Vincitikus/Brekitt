package com.vincitikus.brekitt.data.bridge

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.annotation.RequiresApi
import com.vincitikus.brekitt.data.controllers.EmulatorFiles
import com.vincitikus.brekitt.data.controllers.Hands
import com.vincitikus.brekitt.data.controllers.Shown
import com.vincitikus.brekitt.data.settings.SecretCodec
import com.vincitikus.brekitt.data.util.AppLog
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.AdbStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Runs commands with the rights a computer has over a cable, through Android's own Wireless
 * Debugging on this same device. The person pairs once, in the guided setup; after that the app
 * switches Wireless Debugging on only for as long as a command takes.
 */
class Bridge(private val context: Context, private val secrets: SecretCodec) {
    /** Wireless Debugging came with Android 11. From Android 17 on its restrictions are too strict to rely on. */
    val supported: Boolean get() = Build.VERSION.SDK_INT in Build.VERSION_CODES.R..LastVersion

    /** Whether the guided setup was finished, so that commands can run without the person. */
    val ready: Boolean
        get() = supported && context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Whether Wireless Debugging is on right now, as far as the device tells. */
    val switchedOn: Boolean get() = runCatching { Settings.Global.getInt(context.contentResolver, WirelessDebugging, 0) == 1 }.getOrDefault(false)

    /** Whether the person has to go through a part of the setup again: Developer Options are off, or Android forgot the app. */
    val lost: Boolean
        get() = forgotten || (ready && runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 1) == 0 }.getOrDefault(false))
    @Volatile private var forgotten = false

    /** Whether a command can run now: Wireless Debugging only works on Wi-Fi. */
    val reachable: Boolean get() = ready && context.onWifi()

    private val oneAtATime = Mutex()

    @delegate:RequiresApi(Build.VERSION_CODES.R)
    private val link by lazy {
        val identity = AdbIdentity.of(File(context.noBackupFilesDir, "bridge-key"), secrets)
        object : AbsAdbConnectionManager() {
            init { api = Build.VERSION.SDK_INT; setTimeout(3, TimeUnit.SECONDS) }
            override fun getPrivateKey() = identity.key
            override fun getCertificate() = identity.certificate
            // What Android lists under its paired devices.
            override fun getDeviceName() = "Brekitt"
        }
    }

    /** Pairs with the [code] Android shows, at the [port] it waits on. False when the code is wrong. */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun pair(port: Int, code: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { runInterruptible { link.pair(port, code) } }
            .onFailure { AppLog.warn(Tag, "Pairing did not work", it) }.getOrDefault(false)
    }

    /** Runs the [commands] one after the other while Wireless Debugging is on already, and gives back what each printed. */
    suspend fun run(commands: List<String>): List<String> = oneAtATime.withLock {
        withContext(Dispatchers.IO) { connect(); try { commands.map { command(it) } } finally { runCatching { link.disconnect() } } }
    }

    /** Installs [apk] without Android asking. Gives back what Android says: "Success" or why not. */
    suspend fun install(apk: File): String = use {
        // Exec passes the bytes on as they are.
        runInterruptible {
            stream("exec:" + Shell.command("cmd package install -r -i ${context.packageName} -S ${apk.length()} 2>&1")) { stream ->
                stream.openOutputStream().let { out -> apk.inputStream().use { it.copyTo(out, 64 * 1024) }; out.flush() }
                Shell.answer(stream.openInputStream()).decodeToString().trim()
            }
        }
    }

    /** Lets [work] read and change the files [packageName] keeps in its own folder on shared storage. */
    suspend fun files(packageName: String, work: suspend (EmulatorFiles) -> Unit) = use {
        val root = "/storage/emulated/0/Android/data/$packageName/files"
        var stopped = false
        fun quoted(path: String) = "'" + "$root/$path".replace("'", "'\\''") + "'"
        fun sure(line: String) { shell("$line && echo done").decodeToString().trim().let { if (it != "done") throw IOException(it) } }
        // One that still has a game open in the background saves what it read before over the change. That game ends with the
        // next one in any case. "am kill" spares an emulator with a notification.
        fun stop() { if (!stopped) command("am force-stop $packageName"); stopped = true }
        work(object : EmulatorFiles {
            override suspend fun read(path: String): String? = runInterruptible {
                // Two letters in front tell an empty file from none.
                shell("[ -f ${quoted(path)} ] && echo -n ok && cat ${quoted(path)}").decodeToString().takeIf { it.startsWith("ok") }?.drop(2)
            }
            override suspend fun write(path: String, text: String) = runInterruptible {
                stop()
                sure("mkdir -p ${quoted(path.substringBeforeLast('/', ""))}")
                // Complete and checked before it takes the place of the old one.
                // Not beside it: an emulator can keep others from making files in a folder of its own.
                val draft = "'/data/local/tmp/brekitt-draft'"
                val code = Base64.encodeToString(text.toByteArray(), Base64.NO_WRAP)
                // A single argument may not be longer than 128 KB. Four letters make three bytes, so each part stands for itself.
                code.chunked(60_000).ifEmpty { listOf("") }.forEachIndexed { at, part -> sure("echo $part | base64 -d ${if (at == 0) ">" else ">>"} $draft") }
                val sum = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
                // Filled in and not replaced: a new file could belong to the shell, and the emulator may not change it then.
                sure("sha256sum $draft | grep -q ^$sum && cat $draft > ${quoted(path)} && sha256sum ${quoted(path)} | grep -q ^$sum && rm -f $draft")
            }
            override suspend fun delete(path: String) = runInterruptible { stop(); sure("rm -f ${quoted(path)}") }
        })
    }

    /** Opens [packageName] and lets [work] use its pages as a person would. Afterwards this app is in front again. */
    suspend fun tour(packageName: String, work: suspend (Hands) -> Unit) = use {
        fun open(name: String) {
            val start = context.packageManager.getLaunchIntentForPackage(name)?.component ?: throw IOException("$name can't be opened")
            shell("am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n ${start.flattenToString()}")
        }
        try {
            runInterruptible { open(packageName) }
            work(object : Hands {
                override suspend fun look() = Shown.read(runInterruptible { shell("rm -f $Picture; uiautomator dump --windows $Picture > /dev/null 2>&1; grep -q '<node' $Picture || uiautomator dump $Picture > /dev/null 2>&1; cat $Picture; rm -f $Picture") }.decodeToString(), packageName)
                override suspend fun tap(x: Int, y: Int) { runInterruptible { shell("input tap $x $y") } }
                override suspend fun swipe(x: Int, fromY: Int, toY: Int) { runInterruptible { shell("input swipe $x $fromY $x $toY 300") } }
            })
        } finally { withContext(NonCancellable) { runCatching { open(context.packageName) } } }
    }

    /**
     * Starts the program behind the app's own controllers, which lets in only who knows [word], and gives back the port it
     * listens on. Android ends it once all debugging is off, so that stays on until [release].
     */
    suspend fun startPads(word: String): Int {
        val settings = context.contentResolver
        if (runCatching { Settings.Global.getInt(settings, UsbDebugging, 0) }.getOrDefault(0) == 0) {
            // Written down first: whatever happens to the app, it is switched off again.
            kept.edit().putBoolean(HoldingKey, true).commit()
            Settings.Global.putInt(settings, UsbDebugging, 1)
        }
        return use {
            runInterruptible {
                val said = shell(
                    "rm -f $PadsProgram; unzip -p '${context.applicationInfo.sourceDir}' assets/pads/${Build.SUPPORTED_ABIS.first()} > $PadsProgram && " +
                        "chmod 700 $PadsProgram && BREKITT_WORD=$word $PadsProgram 2>&1",
                ).decodeToString().trim()
                said.lines().last().removePrefix("port ").toIntOrNull() ?: throw IOException(said)
            }
        }
    }

    /** Whether the app switched debugging on and has yet to switch it off. */
    val holding: Boolean get() = kept.getBoolean(HoldingKey, false)

    /** Switches debugging off again, where the app was who switched it on. */
    fun release() {
        if (!holding) return
        runCatching { Settings.Global.putInt(context.contentResolver, UsbDebugging, 0) }.onFailure { AppLog.warn(Tag, "Debugging could not be switched off", it) }
        kept.edit().remove(HoldingKey).apply()
    }
    private val kept = context.getSharedPreferences("bridge", Context.MODE_PRIVATE)

    /** Switches Wireless Debugging on for [work] and off again, unless the person had it on. */
    private suspend fun <T> use(work: suspend () -> T): T = oneAtATime.withLock {
        withContext(Dispatchers.IO) {
            val settings = context.contentResolver
            val wasOn = switchedOn
            if (!wasOn) Settings.Global.putInt(settings, WirelessDebugging, 1)
            try {
                connect()
                work()
            } finally {
                runCatching { link.disconnect() }
                if (!wasOn) runCatching { Settings.Global.putInt(settings, WirelessDebugging, 0) }
            }
        }
    }

    private suspend fun connect() {
        // Android says where it listens, or doesn't: then it is looked for, and then asked once more.
        if (announced(2_000) || found() || announced(6_000)) forgotten = false
        else throw IOException("Wireless Debugging did not answer")
    }

    private suspend fun announced(withinMs: Long) = attempt { link.connectTls(context, withinMs) }

    private suspend fun found(): Boolean = OpenPorts.find().also { AppLog.info(Tag, "Listening here: $it") }.any { port -> attempt { link.connect(OpenPorts.Here.hostAddress!!, port) } }

    private suspend fun attempt(connect: () -> Boolean): Boolean = try {
        runInterruptible {
            // The library says "interrupted" when its time is up, which would look as if the person left.
            try { connect() } catch (e: InterruptedException) { if (e.message == null) throw e else throw IOException(e.message, e) }
        }
    } catch (e: AdbPairingRequiredException) {
        forgotten = true
        throw IOException("The pairing is gone", e)
    } catch (e: IOException) {
        AppLog.info(Tag, "Not connected: ${e.message}")
        runCatching { link.disconnect() }
        false
    }

    private fun command(line: String): String = shell(line).decodeToString().trim()
        .also { AppLog.info(Tag, "$line -> ${it.ifEmpty { "done" }}") }

    /** Runs [line] and gives back all of what it printed. */
    private fun shell(line: String): ByteArray = stream("shell:" + Shell.command(line)) { Shell.answer(it.openInputStream()) }

    private fun <T> stream(service: String, work: (AdbStream) -> T): T = link.openStream(service).use(work)

    companion object {
        fun Context.onWifi(): Boolean {
            val networks = getSystemService(ConnectivityManager::class.java)
            // A network through a VPN lists Wi-Fi as what carries it.
            return networks.getNetworkCapabilities(networks.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        }

        const val WirelessDebugging = "adb_wifi_enabled"
        private const val UsbDebugging = "adb_enabled"
        private const val HoldingKey = "holding"
        private const val Picture = "/data/local/tmp/brekitt-page.xml"
        private const val PadsProgram = "/data/local/tmp/brekitt-pads"
        /** Android 16. */
        private const val LastVersion = 36
        private const val Tag = "Bridge"
    }
}
