package com.vincitikus.brekitt.data

import com.vincitikus.brekitt.data.model.Source
import com.vincitikus.brekitt.data.model.SourceType
import com.vincitikus.brekitt.data.source.FtpSource
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.Principal
import java.security.Provider
import java.security.Security
import java.util.Collections
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509KeyManager

/** FTP over TLS as strict servers want it. Runs without Robolectric, whose encryption can't act as such a server. */
class SecureFtpTest {
    private var conscrypt: Provider? = null

    /** Robolectric tests that ran earlier leave their encryption first in line for the whole run. */
    @Before fun useJavasOwnEncryption() {
        conscrypt = Security.getProvider("Conscrypt")
        Security.removeProvider("Conscrypt")
    }

    @After fun putEncryptionBack() {
        conscrypt?.let { Security.insertProviderAt(it, 1) }
    }

    /** A secure FTP server with one file. It counts the TLS sessions started from scratch, as strict servers refuse them for transfers. */
    private fun secureFtp(protocol: String, file: ByteArray, block: (address: String, newSessions: () -> Int) -> Unit) {
        val certificate = HandshakeCertificates.Builder().heldCertificate(HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()).build()
        // A server only looks up its certificate for a new session, sometimes more than once.
        val fresh = Collections.synchronizedSet(mutableSetOf<Int>())
        val keys = object : X509KeyManager by certificate.keyManager {
            override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? =
                certificate.keyManager.chooseServerAlias(keyType, issuers, socket)?.also { fresh += socket!!.port }
        }
        val tls = SSLContext.getInstance("TLS").apply { init(arrayOf(keys), null, null) }
        fun secure(plain: Socket) = (tls.socketFactory.createSocket(plain, null, plain.port, true) as SSLSocket).apply {
            useClientMode = false
            enabledProtocols = arrayOf(protocol)
            startHandshake()
        }
        val local = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 5, local).use { listener ->
            val serve = Thread {
                runCatching {
                    var control = listener.accept()
                    fun say(text: String) = control.getOutputStream().write((text + "\r\n").toByteArray())
                    fun hear(): String? {
                        val line = StringBuilder()
                        while (true) when (val c = control.getInputStream().read()) {
                            -1 -> return null
                            '\n'.code -> return line.toString().trim()
                            else -> line.append(c.toChar())
                        }
                    }
                    var data: ServerSocket? = null
                    fun send(bytes: ByteArray) {
                        say("150 here it comes")
                        secure(data!!.accept()).use { it.getOutputStream().write(bytes) }
                        say("226 done")
                    }
                    say("220 ready")
                    while (true) {
                        val line = hear() ?: break
                        when (line.substringBefore(' ').uppercase()) {
                            "AUTH" -> { say("234 go on"); control = secure(control) }
                            "USER" -> say("331 password")
                            "PASS" -> say("230 in")
                            "TYPE", "CWD", "PBSZ", "PROT" -> say("200 ok")
                            "SYST" -> say("215 UNIX Type: L8")
                            "SIZE" -> say("213 ${file.size}")
                            "PASV" -> {
                                data = ServerSocket(0, 5, local)
                                say("227 Entering Passive Mode (127,0,0,1,${data.localPort / 256},${data.localPort % 256})")
                            }
                            "LIST" -> send("-rw-r--r-- 1 0 0 ${file.size} Jan 01 10:47 game.sfc\r\n".toByteArray())
                            "RETR" -> send(file)
                            else -> say("502 no")
                        }
                    }
                }
            }.apply { isDaemon = true; start() }
            block("127.0.0.1:${listener.localPort}") { fresh.size }
            serve.interrupt()
        }
    }

    @Test fun secureFtpTransfersReuseTheSessionOfTheSignIn() {
        val file = ByteArray(300_000) { (it * 31).toByte() }
        for (protocol in listOf("TLSv1.2", "TLSv1.3")) secureFtp(protocol, file) { address, newSessions ->
            FtpSource(Source("f", "F", SourceType.Ftp, secure = true), address, 5000).use { ftp ->
                repeat(2) { assertEquals(listOf("game.sfc" to file.size.toLong()), ftp.list("").map { it.name to it.size }) }
                assertArrayEquals(file, ftp.open("game.sfc").use { it.input.readBytes() })
            }
            assertEquals("$protocol sessions", 1, newSessions())
        }
    }
}
