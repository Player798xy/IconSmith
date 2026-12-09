package com.iconsmith.studio.apk

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.android.apksig.ApkSigner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * Manages a persistent local RSA-2048 signing key and signs generated Icon Pack APKs
 * with APK Signature Scheme v1, v2, and v3 using `com.android.apksig`.
 */
object ApkSignerHelper {

    private const val KEY_ALIAS = "iconsmith_autopack"
    private val KEYSTORE_PASSWORD = "iconsmith-local".toCharArray()
    private val identityLock = Any()

    data class SigningIdentity(
        val privateKey: PrivateKey,
        val certificate: X509Certificate,
    )

    fun getOrCreateIdentity(keystoreFile: File): SigningIdentity = synchronized(identityLock) {
        val ks = KeyStore.getInstance("PKCS12")
        if (keystoreFile.exists()) {
            try {
                keystoreFile.inputStream().use { ks.load(it, KEYSTORE_PASSWORD) }
                val key = ks.getKey(KEY_ALIAS, KEYSTORE_PASSWORD) as? PrivateKey
                val cert = ks.getCertificate(KEY_ALIAS) as? X509Certificate
                if (key != null && cert != null) {
                    return@synchronized SigningIdentity(key, cert)
                }
            } catch (_: Exception) {
                // Corrupted or unreadable keystore: preserve backup instead of silently erasing.
                val corruptBackup = File(keystoreFile.parentFile, "${keystoreFile.name}.corrupt")
                runCatching {
                    Files.move(
                        keystoreFile.toPath(),
                        corruptBackup.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }.onFailure {
                    keystoreFile.delete()
                }
            }
        }

        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val keyPair = kpg.generateKeyPair()
        val cert = buildSelfSignedX509Certificate(keyPair)

        ks.load(null, null)
        ks.setKeyEntry(KEY_ALIAS, keyPair.private, KEYSTORE_PASSWORD, arrayOf(cert))
        keystoreFile.parentFile?.mkdirs()
        val tmpKeystore = File(keystoreFile.parentFile, "${keystoreFile.name}.tmp")
        try {
            tmpKeystore.outputStream().use { fos ->
                ks.store(fos, KEYSTORE_PASSWORD)
                fos.flush()
                runCatching { fos.fd.sync() }
            }
            replaceFile(tmpKeystore, keystoreFile)
        } finally {
            tmpKeystore.delete()
        }

        SigningIdentity(keyPair.private, cert)
    }

    fun isInstalledPackSignatureCompatible(
        context: Context,
        packageName: String,
        keystoreFile: File,
    ): Boolean {
        val installedHashes = getInstalledSigningSha256s(context, packageName) ?: return true
        if (installedHashes.isEmpty()) return true
        val localCertHash = certificateSha256(getOrCreateIdentity(keystoreFile).certificate)
        return localCertHash in installedHashes
    }

    internal fun certificateSha256(cert: X509Certificate): String =
        sha256Hex(cert.encoded)

    @Suppress("DEPRECATION")
    private fun getInstalledSigningSha256s(context: Context, packageName: String): Set<String>? =
        try {
            val pm = context.packageManager
            val rawCertBytes: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val flags = PackageManager.GET_SIGNING_CERTIFICATES.toLong()
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags))
                } else {
                    pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                }
                val signingInfo = info.signingInfo ?: return emptySet()
                val signers = if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
                signers?.map { it.toByteArray() }.orEmpty()
            } else {
                val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                info.signatures?.map { it.toByteArray() }.orEmpty()
            }
            rawCertBytes.mapTo(HashSet()) { sha256Hex(it) }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        } catch (_: Throwable) {
            emptySet()
        }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { b ->
            val v = b.toInt() and 0xFF
            "${((v ushr 4) and 0xF).toString(16)}${(v and 0xF).toString(16)}"
        }
    }

    fun signApk(
        unsignedApk: File,
        signedApk: File,
        identity: SigningIdentity,
        minSdkVersion: Int = 24,
    ) {
        val signerConfig = ApkSigner.SignerConfig.Builder(
            KEY_ALIAS,
            identity.privateKey,
            listOf(identity.certificate),
        ).build()

        signedApk.parentFile?.mkdirs()
        val tmpSigned = File(signedApk.parentFile, "${signedApk.name}.tmp")
        try {
            val signer = ApkSigner.Builder(listOf(signerConfig))
                .setInputApk(unsignedApk)
                .setOutputApk(tmpSigned)
                .setMinSdkVersion(minSdkVersion)
                .setV1SigningEnabled(minSdkVersion < 24)
                .setV2SigningEnabled(true)
                .setV3SigningEnabled(true)
                .build()

            signer.sign()
            replaceFile(tmpSigned, signedApk)
        } finally {
            tmpSigned.delete()
        }
    }

    private fun replaceFile(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: Throwable) {
            if (destination.exists()) {
                destination.delete()
            }
            if (!source.renameTo(destination)) {
                source.copyTo(destination, overwrite = true)
                source.delete()
            }
        }
    }

    /**
     * Builds a pure-Java DER-encoded X.509 certificate without `sun.security.*` APIs
     * so it works identically on Android ART and JVM unit tests.
     */
    internal fun buildSelfSignedX509Certificate(keyPair: KeyPair): X509Certificate {
        // OID 1.2.840.113549.1.1.11 (sha256WithRSAEncryption) + NULL
        val sha256WithRsaAlgId = derSequence(
            derOid(byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B)),
            byteArrayOf(0x05, 0x00), // ASN.1 NULL
        )

        // CN=IconSmith Auto Pack, O=IconSmith, C=US
        val rdnCountry = derSet(
            derSequence(
                derOid(byteArrayOf(0x55, 0x04, 0x06)), // C (2.5.4.6)
                derTag(0x13, "US".toByteArray(StandardCharsets.US_ASCII)), // PrintableString
            ),
        )
        val rdnOrg = derSet(
            derSequence(
                derOid(byteArrayOf(0x55, 0x04, 0x0A)), // O (2.5.4.10)
                derTag(0x0C, "IconSmith".toByteArray(StandardCharsets.UTF_8)), // UTF8String
            ),
        )
        val rdnCommonName = derSet(
            derSequence(
                derOid(byteArrayOf(0x55, 0x04, 0x03)), // CN (2.5.4.3)
                derTag(0x0C, "IconSmith Auto Pack".toByteArray(StandardCharsets.UTF_8)), // UTF8String
            ),
        )
        val name = derSequence(rdnCountry, rdnOrg, rdnCommonName)

        val serialBytes = ByteArray(8)
        SecureRandom().nextBytes(serialBytes)
        serialBytes[0] = (serialBytes[0].toInt() and 0x7F).toByte()
        if (serialBytes[0].toInt() == 0) serialBytes[0] = 0x01
        val serialInt = BigInteger(1, serialBytes)

        // Validity: 2024-01-01 to 2099-12-31
        val notBefore = derTag(0x17, "240101000000Z".toByteArray(StandardCharsets.US_ASCII)) // UTCTime
        val notAfter = derTag(0x18, "20991231235959Z".toByteArray(StandardCharsets.US_ASCII)) // GeneralizedTime
        val validity = derSequence(notBefore, notAfter)

        // v3 explicit tag [0] = A0 03 02 01 02
        val versionV3 = byteArrayOf(0xA0.toByte(), 0x03, 0x02, 0x01, 0x02)

        val tbsCertificate = derSequence(
            versionV3,
            derTag(0x02, serialInt.toByteArray()), // INTEGER
            sha256WithRsaAlgId,
            name, // issuer
            validity,
            name, // subject
            keyPair.public.encoded, // SubjectPublicKeyInfo (already DER SEQUENCE)
        )

        val sig = Signature.getInstance("SHA256withRSA")
        sig.initSign(keyPair.private)
        sig.update(tbsCertificate)
        val signatureBytes = sig.sign()

        val bitString = ByteArray(1 + signatureBytes.size)
        bitString[0] = 0 // unused bits = 0
        System.arraycopy(signatureBytes, 0, bitString, 1, signatureBytes.size)

        val fullCertDer = derSequence(
            tbsCertificate,
            sha256WithRsaAlgId,
            derTag(0x03, bitString), // BIT STRING
        )

        val cf = CertificateFactory.getInstance("X.509")
        return cf.generateCertificate(ByteArrayInputStream(fullCertDer)) as X509Certificate
    }

    private fun derSequence(vararg parts: ByteArray): ByteArray = derTag(0x30, concat(*parts))
    private fun derSet(vararg parts: ByteArray): ByteArray = derTag(0x31, concat(*parts))
    private fun derOid(oidBytes: ByteArray): ByteArray = derTag(0x06, oidBytes)

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        when {
            len < 0x80 -> out.write(len)
            len <= 0xFF -> {
                out.write(0x81)
                out.write(len)
            }
            len <= 0xFFFF -> {
                out.write(0x82)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0x83)
                out.write((len ushr 16) and 0xFF)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        for (p in parts) out.write(p)
        return out.toByteArray()
    }
}
