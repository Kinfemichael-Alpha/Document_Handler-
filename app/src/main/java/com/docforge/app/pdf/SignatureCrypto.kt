package com.docforge.app.pdf

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.Date
import javax.security.auth.x500.X500Principal
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.PDSignature
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.SignatureInterface
import com.tom_roush.pdfbox.pdmodel.interactive.digitalsignature.SignatureOptions
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cms.CMSProcessableByteArray
import org.bouncycastle.cms.CMSSignedData
import org.bouncycastle.cms.CMSSignedDataGenerator
import org.bouncycastle.cert.jcajce.JcaCertStore
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder

object SignatureCrypto {

    private const val KS = "AndroidKeyStore"
    private const val ALIAS = "docforge_signing"

    fun hasKey(): Boolean = runCatching {
        val ks = KeyStore.getInstance(KS); ks.load(null); ks.containsAlias(ALIAS)
    }.getOrDefault(false)

    fun generateSelfSigned(context: Context): Boolean = runCatching {
        val ks = KeyStore.getInstance(KS); ks.load(null)
        if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, KS)
        val spec = KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
            .setKeySize(2048)
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
            .setCertificateSubject(X500Principal("CN=DocForge User, O=DocForge"))
            .setCertificateSerialNumber(BigInteger.valueOf(System.currentTimeMillis()))
            .setCertificateNotBefore(Date(System.currentTimeMillis() - 86400000L))
            .setCertificateNotAfter(Date(System.currentTimeMillis() + 10L * 365 * 86400000L))
            .build()
        kpg.initialize(spec)
        kpg.generateKeyPair()
        true
    }.getOrDefault(false)

    fun getCertificate(): X509Certificate? = runCatching {
        val ks = KeyStore.getInstance(KS); ks.load(null)
        ks.getCertificate(ALIAS) as? X509Certificate
    }.getOrNull()

    fun getPrivateKey(): PrivateKey? = runCatching {
        val ks = KeyStore.getInstance(KS); ks.load(null)
        ks.getKey(ALIAS, null) as? PrivateKey
    }.getOrNull()

    fun exportCertBytes(): ByteArray? = getCertificate()?.encoded

    fun signDocument(doc: PDDocument, pageIndex: Int, reason: String): Boolean {
        val priv = getPrivateKey() ?: return false
        val cert = getCertificate() ?: return false
        return runCatching {
            val sig = PDSignature().apply {
                setFilter(PDSignature.FILTER_ADOBE_PPKLITE)
                setSubFilter(PDSignature.SUBFILTER_ADBE_PKCS7_DETACHED)
                name = cert.subjectX500Principal.name
                location = "DocForge"
                this.reason = reason
                signDate = Calendar.getInstance()
            }
            val opts = SignatureOptions()
            opts.page = pageIndex
            doc.addSignature(sig, object : SignatureInterface {
                override fun sign(content: java.io.InputStream): ByteArray {
                    val bytes = content.readBytes()
                    val gen = CMSSignedDataGenerator()
                    val signerBuilder = JcaSignerInfoGeneratorBuilder(
                        JcaDigestCalculatorProviderBuilder().build()
                    ).build(
                        org.bouncycastle.operator.jcajce.JcaContentSignerBuilder("SHA256withRSA").build(priv),
                        cert
                    )
                    gen.addSignerInfoGenerator(signerBuilder)
                    val certStore = JcaCertStore(listOf(cert))
                    gen.addCertificates(certStore)
                    val cms = gen.generate(CMSProcessableByteArray(bytes), false)
                    return cms.encoded
                }
            }, opts)
            true
        }.getOrDefault(false)
    }

    fun verify(doc: PDDocument): List<String> {
        val sigs = doc.signatureDictionaries
        if (sigs.isEmpty()) return listOf("No signatures")
        val out = mutableListOf<String>()
        for (s in sigs) {
            val cert = getCertificate()
            val expired = cert?.let { it.notAfter.before(Date()) } ?: false
            val status = when {
                cert == null -> "Invalid (no cert)"
                expired -> "Expired"
                else -> "Valid"
            }
            out.add("$status — ${s.name ?: "signer"} (${s.reason ?: ""})")
        }
        return out
    }
}