package com.vincitikus.brekitt.data.source

import org.apache.commons.net.ftp.FTPSClient
import org.apache.commons.net.util.TrustManagerUtils
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult.HandshakeStatus
import javax.net.ssl.SSLEngineResult.Status
import javax.net.ssl.SSLException

/**
 * FTP over TLS that carries the sign-in's TLS session over to every transfer. FileZilla Server and
 * vsftpd refuse a transfer that starts a session of its own, as that could be somebody else's.
 *
 * Sessions are remembered by address and port, and each transfer has another port, so an SSLSocket
 * never finds the session. An [SSLEngine] can be told which address and port to look under. The
 * sign-in runs on one as well, because Android does not share sessions between sockets and engines.
 */
class SecureFtpClient private constructor(private val context: SSLContext) : FTPSClient(false, context) {
    constructor() : this(SSLContext.getInstance("TLS").apply { init(null, arrayOf(TrustManagerUtils.getValidateServerCertificateTrustManager()), null) })

    private var encryptTransfers = false

    /** Encrypts the transfers too. Call it after signing in. */
    fun secureTransfers() {
        execPBSZ(0)
        execPROT("P")
        // The library would now open transfers as SSLSockets; they are opened plain and encrypted below.
        setSocketFactory(null)
        encryptTransfers = true
    }

    override fun sslNegotiation() {
        val secure = encrypt(_socket_)
        _socket_ = secure
        _controlInput_ = secure.getInputStream().bufferedReader(charset(controlEncoding))
        _controlOutput_ = secure.getOutputStream().bufferedWriter(charset(controlEncoding))
    }

    override fun _openDataConnection_(command: String?, arg: String?): Socket? {
        val plain = super._openDataConnection_(command, arg) ?: return null
        return if (encryptTransfers) encrypt(plain) else plain
    }

    private fun encrypt(plain: Socket): TlsSocket {
        try {
            // Always under the sign-in's port, also for a transfer.
            val engine = context.createSSLEngine(remoteAddress.hostAddress, remotePort)
            engine.useClientMode = true
            enabledProtocols?.let { engine.enabledProtocols = it }
            return TlsSocket(plain, engine).apply { handshake() }
        } catch (e: Exception) {
            runCatching { plain.close() }
            throw e as? IOException ?: IOException("Can't encrypt the connection", e)
        }
    }
}

/** The client's end of an encrypted connection over [plain]. */
private class TlsSocket(private val plain: Socket, private val engine: SSLEngine) : Socket() {
    private val fromServer: InputStream = plain.getInputStream()
    private val toServer: OutputStream = plain.getOutputStream()

    /** Encrypted bytes that were received and not decrypted yet, ready to be read. */
    private var received = ByteBuffer.allocate(engine.session.packetBufferSize).apply { flip() }

    /** Decrypted bytes that nobody asked for yet, ready to be read. */
    private var decrypted = ByteBuffer.allocate(engine.session.applicationBufferSize).apply { flip() }
    private var ended = false

    fun handshake() {
        engine.beginHandshake()
        while (true) {
            when (engine.handshakeStatus) {
                HandshakeStatus.NEED_WRAP -> send()
                HandshakeStatus.NEED_TASK -> runTasks()
                HandshakeStatus.FINISHED, HandshakeStatus.NOT_HANDSHAKING -> return
                else -> if (!receive()) throw SSLException("The server closed the connection while it was being encrypted")
            }
        }
    }

    private fun runTasks() {
        while (true) (engine.delegatedTask ?: return).run()
    }

    /** Encrypts and sends one packet with as much of [data] as fits, or what the connection itself has to say. */
    private fun send(data: ByteBuffer = ByteBuffer.allocate(0)) {
        var packet = ByteBuffer.allocate(engine.session.packetBufferSize)
        while (engine.wrap(data, packet).status == Status.BUFFER_OVERFLOW) packet = ByteBuffer.allocate(packet.capacity() * 2)
        toServer.write(packet.array(), 0, packet.position())
        toServer.flush()
    }

    /** Decrypts the next packet into [decrypted], which must be empty. False at the end of the connection. */
    private fun receive(): Boolean {
        while (true) {
            decrypted.clear()
            val status = try {
                engine.unwrap(received, decrypted).status
            } finally {
                decrypted.flip()
            }
            when (status) {
                Status.OK -> return true
                Status.CLOSED -> return false
                Status.BUFFER_OVERFLOW -> decrypted = ByteBuffer.allocate(maxOf(decrypted.capacity() * 2, engine.session.applicationBufferSize)).apply { flip() }
                // Servers that just hang up leave it to the FTP reply to say whether that was all of it.
                else -> if (!fill()) return false
            }
        }
    }

    /** Reads more encrypted bytes behind the ones still in [received]. */
    private fun fill(): Boolean {
        if (received.remaining() == received.capacity()) {
            received = ByteBuffer.allocate(maxOf(received.capacity() * 2, engine.session.packetBufferSize)).put(received)
        } else {
            received.compact()
        }
        val count = try {
            fromServer.read(received.array(), received.position(), received.remaining())
        } catch (e: IOException) {
            received.flip()
            throw e
        }
        if (count > 0) received.position(received.position() + count)
        received.flip()
        return count > 0
    }

    private val input = object : InputStream() {
        private val single = ByteArray(1)

        override fun read(): Int = if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 0xFF

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            while (!decrypted.hasRemaining()) {
                if (ended) return -1
                if (!receive()) ended = true
                // A server may renew its keys or hand out a new session in the middle of a file.
                when (engine.handshakeStatus) {
                    HandshakeStatus.NEED_TASK -> runTasks()
                    HandshakeStatus.NEED_WRAP -> if (!ended) send()
                    else -> Unit
                }
            }
            val count = minOf(length, decrypted.remaining())
            decrypted.get(buffer, offset, count)
            return count
        }

        override fun available(): Int = decrypted.remaining()

        override fun close() = this@TlsSocket.close()
    }

    private val output = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            val data = ByteBuffer.wrap(buffer, offset, length)
            while (data.hasRemaining()) {
                if (engine.isOutboundDone) throw IOException("The connection is closed")
                send(data)
            }
        }

        override fun close() = this@TlsSocket.close()
    }

    override fun getInputStream(): InputStream = input
    override fun getOutputStream(): OutputStream = output
    override fun setSoTimeout(timeout: Int) = plain.setSoTimeout(timeout)
    override fun getSoTimeout(): Int = plain.soTimeout
    override fun isConnected(): Boolean = plain.isConnected
    override fun isClosed(): Boolean = plain.isClosed

    override fun getInetAddress(): InetAddress? = plain.inetAddress
    override fun getLocalAddress(): InetAddress = plain.localAddress
    override fun getPort(): Int = plain.port
    override fun getLocalPort(): Int = plain.localPort

    override fun close() {
        if (plain.isClosed) return
        runCatching {
            engine.closeOutbound()
            send()
        }
        plain.close()
    }
}
