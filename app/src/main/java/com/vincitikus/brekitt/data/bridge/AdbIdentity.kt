package com.vincitikus.brekitt.data.bridge

import android.util.Base64
import com.vincitikus.brekitt.data.settings.SecretCodec
import org.bouncycastle.asn1.ASN1EncodableVector
import org.bouncycastle.asn1.ASN1Integer
import org.bouncycastle.asn1.DERBitString
import org.bouncycastle.asn1.DERNull
import org.bouncycastle.asn1.DERSequence
import org.bouncycastle.asn1.pkcs.PKCSObjectIdentifiers
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.asn1.x509.AlgorithmIdentifier
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.asn1.x509.Time
import org.bouncycastle.asn1.x509.V3TBSCertificateGenerator
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date

/** The key this app is known by to Android's debugging service, and the certificate it signed for itself with it. */
class AdbIdentity(val key: PrivateKey, val certificate: X509Certificate) {

    private fun write(file: File, secrets: SecretCodec) =
        file.writeText(listOf(key.encoded, certificate.encoded).joinToString("\n") { secrets.encrypt(Base64.encodeToString(it, Base64.NO_WRAP)) })

    companion object {
        /** The key kept in [file]; a new one when there is none or it can no longer be read. */
        fun of(file: File, secrets: SecretCodec): AdbIdentity = read(file, secrets) ?: create().also { it.write(file, secrets) }

        private fun read(file: File, secrets: SecretCodec): AdbIdentity? = runCatching {
            val (key, certificate) = file.readLines().map { Base64.decode(secrets.decrypt(it)!!, Base64.NO_WRAP) }
            AdbIdentity(KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(key)), certificateOf(certificate))
        }.getOrNull()

        private fun certificateOf(bytes: ByteArray) = CertificateFactory.getInstance("X.509").generateCertificate(bytes.inputStream()) as X509Certificate

        private fun create(now: Long = System.currentTimeMillis()): AdbIdentity {
            val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
            val name = X500Name("CN=Brekitt")
            val algorithm = AlgorithmIdentifier(PKCSObjectIdentifiers.sha256WithRSAEncryption, DERNull.INSTANCE)
            val body = V3TBSCertificateGenerator().apply {
                setSerialNumber(ASN1Integer(BigInteger.valueOf(now)))
                setIssuer(name)
                setSubject(name)
                setSignature(algorithm)
                setSubjectPublicKeyInfo(SubjectPublicKeyInfo.getInstance(pair.public.encoded))
                // A day back, for a device whose clock is set right later.
                setStartDate(Time(Date(now - DayMs)))
                setEndDate(Time(Date(now + 30 * 365 * DayMs)))
            }.generateTBSCertificate()
            val signed = Signature.getInstance("SHA256withRSA").run { initSign(pair.private); update(body.getEncoded("DER")); sign() }
            val whole = DERSequence(ASN1EncodableVector().apply { add(body); add(algorithm); add(DERBitString(signed)) })
            return AdbIdentity(pair.private, certificateOf(whole.getEncoded("DER")))
        }

        private const val DayMs = 24 * 60 * 60 * 1000L
    }
}
