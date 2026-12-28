package com.vincitikus.emulationstore.data.source

import com.vincitikus.emulationstore.data.model.Source
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

/** An FTP or FTPS server. One connection, opened on first use. */
class FtpSource(private val source: Source, endpoint: String, private val timeoutMillis: Int) : FileSource {
    private val host = endpoint.substringBefore(':')
    private val port = endpoint.substringAfter(':', "").toIntOrNull() ?: 21
    private val root = source.path.trim('/')
    private var client: FTPClient? = null

    private fun connected(): FTPClient {
        client?.takeIf { it.isConnected }?.let { return it }
        val ftp = if (source.secure) FTPSClient() else FTPClient()
        ftp.connectTimeout = timeoutMillis
        ftp.defaultTimeout = timeoutMillis
        ftp.controlEncoding = "UTF-8"
        ftp.autodetectUTF8 = true
        ftp.setDataTimeout(java.time.Duration.ofMillis(timeoutMillis.toLong()))
        ftp.connect(host, port)
        if (!FTPReply.isPositiveCompletion(ftp.replyCode)) {
            ftp.disconnect()
            throw IOException("FTP server refused the connection")
        }
        ftp.soTimeout = timeoutMillis
        val user = source.auth.username?.takeIf { it.isNotEmpty() } ?: "anonymous"
        if (!ftp.login(user, source.auth.password.orEmpty())) {
            ftp.disconnect()
            throw IOException("FTP sign-in failed. Check the username and password.")
        }
        if (ftp is FTPSClient) {
            ftp.execPBSZ(0)
            ftp.execPROT("P")
        }
        ftp.enterLocalPassiveMode()
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        client = ftp
        return ftp
    }

    override fun list(path: String): List<RemoteEntry> {
        val ftp = connected()
        // Going into the folder first copes with spaces and leading dashes, which LIST arguments don't.
        if (!ftp.changeWorkingDirectory(absolute(path))) throw FileNotFoundException("/" + FileSource.join(root, path))
        val files = ftp.listFiles() ?: emptyArray()
        if (!FTPReply.isPositiveCompletion(ftp.replyCode)) throw IOException("Can't list /${FileSource.join(root, path)}")
        return files.filter { it != null && it.name != "." && it.name != ".." }
            .map { RemoteEntry(it.name, FileSource.join(path, it.name), it.isDirectory, if (it.isFile) it.size.coerceAtLeast(0) else 0) }
    }

    override fun open(path: String, offset: Long): RemoteStream {
        val ftp = connected()
        val full = absolute(path)
        val directory = full.substringBeforeLast('/').ifEmpty { "/" }
        val name = full.substringAfterLast('/')
        if (!ftp.changeWorkingDirectory(directory)) throw FileNotFoundException(full)
        val size = runCatching { ftp.getSize(name)?.toLongOrNull() }.getOrNull()
            ?: runCatching { ftp.mlistFile(name)?.size }.getOrNull()
            ?: -1L
        ftp.restartOffset = offset
        val stream = ftp.retrieveFileStream(name)
            ?: throw if (ftp.replyCode == 550) FileNotFoundException(full) else IOException("Can't open $full: ${ftp.replyString?.trim()}")
        val transfer = Transfer(ftp, stream, full, size)
        return RemoteStream(transfer, size, resumed = true) {
            // Closing early leaves the transfer half done; the connection is not reused after that.
            if (!transfer.settled && runCatching { ftp.completePendingCommand() }.getOrDefault(false).not()) close()
        }
    }

    /**
     * The bytes of one file. After the last one the server says whether that was all of it, which
     * is the only way to tell a cut-off file from a whole one when it did not say the [size].
     */
    private inner class Transfer(private val ftp: FTPClient, input: InputStream, private val path: String, private val size: Long) : FilterInputStream(input) {
        var settled = false
            private set

        override fun read(): Int = super.read().also { if (it < 0) settle() }

        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it < 0) settle() }

        private fun settle() {
            if (settled) return
            settled = true
            super.close()
            // A connection that is gone by now says nothing either way.
            val whole = runCatching { ftp.completePendingCommand() }.getOrNull()
            if (whole == true) return
            this@FtpSource.close()
            if (whole == false && size < 0) throw IOException("The FTP server stopped before the end of $path")
        }

        override fun close() {
            if (!settled) super.close()
        }
    }

    override fun close() {
        client?.let { ftp ->
            runCatching { if (ftp.isConnected) ftp.logout() }
            runCatching { ftp.disconnect() }
        }
        client = null
    }

    private fun absolute(path: String): String = "/" + FileSource.join(root, path)
}
