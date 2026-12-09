package app.lucid.debloat.adb

import android.content.Context
import android.os.Build
import android.sun.security.x509.AlgorithmId
import android.sun.security.x509.CertificateAlgorithmId
import android.sun.security.x509.CertificateExtensions
import android.sun.security.x509.CertificateIssuerName
import android.sun.security.x509.CertificateSerialNumber
import android.sun.security.x509.CertificateSubjectName
import android.sun.security.x509.CertificateValidity
import android.sun.security.x509.CertificateVersion
import android.sun.security.x509.CertificateX509Key
import android.sun.security.x509.KeyIdentifier
import android.sun.security.x509.PrivateKeyUsageExtension
import android.sun.security.x509.SubjectKeyIdentifierExtension
import android.sun.security.x509.X500Name
import android.sun.security.x509.X509CertImpl
import android.sun.security.x509.X509CertInfo
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import java.io.ByteArrayInputStream
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.Random

/**
 * Holds the RSA key this app uses to introduce itself to the phone's own adbd.
 * The key lives in app-private storage (backups are off), so only Lucid can use it.
 */
class LucidAdbManager(context: Context) : AbsAdbConnectionManager() {
    private val mPrivateKey: PrivateKey
    private val mCertificate: Certificate

    init {
        setApi(Build.VERSION.SDK_INT)
        val keyFile = File(context.filesDir, "adb_key.pk8")
        val certFile = File(context.filesDir, "adb_cert.der")
        val pair = loadKeys(keyFile, certFile) ?: generateKeys().also {
            keyFile.writeBytes(it.first.encoded)
            certFile.writeBytes(it.second.encoded)
        }
        mPrivateKey = pair.first
        mCertificate = pair.second
    }

    override fun getPrivateKey(): PrivateKey = mPrivateKey

    override fun getCertificate(): Certificate = mCertificate

    override fun getDeviceName(): String = "Lucid"
}

private fun loadKeys(keyFile: File, certFile: File): Pair<PrivateKey, Certificate>? {
    if (!keyFile.exists() || !certFile.exists()) return null
    return try {
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certFile.readBytes()))
        key to cert
    } catch (e: Exception) {
        null
    }
}

private fun generateKeys(): Pair<PrivateKey, Certificate> {
    val generator = KeyPairGenerator.getInstance("RSA")
    generator.initialize(2048, SecureRandom())
    val keyPair = generator.generateKeyPair()
    val publicKey = keyPair.public
    val privateKey = keyPair.private

    val algorithm = "SHA512withRSA"
    val name = X500Name("CN=Lucid Debloater")
    val notBefore = Date()
    val notAfter = Date(System.currentTimeMillis() + 10L * 365L * 24L * 60L * 60L * 1000L)

    val extensions = CertificateExtensions()
    extensions.set(
        "SubjectKeyIdentifier",
        SubjectKeyIdentifierExtension(KeyIdentifier(publicKey).identifier),
    )
    extensions.set("PrivateKeyUsage", PrivateKeyUsageExtension(notBefore, notAfter))

    val info = X509CertInfo()
    info.set("version", CertificateVersion(2))
    info.set("serialNumber", CertificateSerialNumber(Random().nextInt() and Int.MAX_VALUE))
    info.set("algorithmID", CertificateAlgorithmId(AlgorithmId.get(algorithm)))
    info.set("subject", CertificateSubjectName(name))
    info.set("key", CertificateX509Key(publicKey))
    info.set("validity", CertificateValidity(notBefore, notAfter))
    info.set("issuer", CertificateIssuerName(name))
    info.set("extensions", extensions)

    val cert = X509CertImpl(info)
    cert.sign(privateKey, algorithm)
    return privateKey to cert
}
