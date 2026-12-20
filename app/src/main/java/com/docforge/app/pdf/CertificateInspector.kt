package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSString
import java.io.ByteArrayInputStream
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One certificate of a signature chain, reduced to the fields the UI shows. */
data class CertificateInfo(
    val subjectCommonName: String,
    val subject: String,
    val issuerCommonName: String,
    val issuer: String,
    val notBefore: Long,
    val notAfter: Long,
    val keyAlgorithm: String,
    val serialNumber: String,
    val signatureAlgorithm: String,
    val status: String
)

/**
 * Reads the certificates stored inside a PDF signature and reports a simple status.
 *
 * The chain is read from each signature dictionary's /Cert array (the DER blobs PdfBox writes
 * when signing) and parsed with the platform X.509 parser. A chain is "Valid" when every
 * certificate is inside its validity window and each one is issued by the next; a self-signed
 * certificate that is its own issuer is reported as "Self-signed" because no trust store is
 * consulted. Nothing is sent anywhere.
 */
object CertificateInspector {

    fun chain(context: Context, uri: Uri): List<CertificateInfo> = runCatching {
        PdfIo.open(context, uri).use { doc ->
            val certificates = ArrayList<X509Certificate>()
            val catalog = doc.documentCatalog.cosObject
            val acroForm = catalog.getItem(COSName.ACRO_FORM) as? COSDictionary
            val fields = acroForm?.getItem(COSName.FIELDS) as? COSArray
            fields?.forEach { base -> collectField(base as? COSDictionary, certificates, 0) }
            collectSignatures(catalog, certificates, 0)
            val unique = certificates.distinctBy { it.serialNumber.toString() + it.subjectX500Principal.name }
            unique.mapIndexed { index, certificate -> toInfo(certificate, unique, index) }
        }
    }.getOrDefault(emptyList())

    /** Walks an AcroForm field tree and reads any signature value below it. */
    private fun collectField(field: COSDictionary?, into: MutableList<X509Certificate>, depth: Int) {
        if (field == null || depth > 8) return
        readSignature(field.getItem(COSName.V) as? COSDictionary, into)
        val kids = field.getItem(COSName.KIDS) as? COSArray ?: return
        kids.forEach { child -> collectField(child as? COSDictionary, into, depth + 1) }
    }

    /** Falls back to any signature dictionary stored directly in the document catalog. */
    private fun collectSignatures(node: COSDictionary, into: MutableList<X509Certificate>, depth: Int) {
        if (depth > 2) return
        node.keySet().forEach { key ->
            val value = node.getItem(key)
            if (value is COSDictionary) {
                if (value.containsKey(COSName.CERT)) readSignature(value, into)
            }
        }
    }

    private fun readSignature(dictionary: COSDictionary?, into: MutableList<X509Certificate>) {
        if (dictionary == null) return
        val certs = dictionary.getItem(COSName.CERT) as? COSArray ?: return
        val factory = runCatching { CertificateFactory.getInstance("X.509") }.getOrNull() ?: return
        certs.forEach { item ->
            val bytes = (item as? COSString)?.bytes ?: return@forEach
            runCatching {
                factory.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate
            }.getOrNull()?.let(into::add)
        }
    }

    private fun toInfo(certificate: X509Certificate, chain: List<X509Certificate>, index: Int): CertificateInfo {
        val now = System.currentTimeMillis()
        val selfSigned = certificate.subjectX500Principal == certificate.issuerX500Principal
        val issuedByNext = chain.getOrNull(index + 1)?.subjectX500Principal == certificate.issuerX500Principal
        val status = when {
            now > certificate.notAfter.time -> "Expired"
            now < certificate.notBefore.time -> "Not yet valid"
            selfSigned -> "Self-signed"
            issuedByNext -> "Valid"
            else -> "Unknown CA"
        }
        return CertificateInfo(
            subjectCommonName = commonName(certificate.subjectX500Principal.name) ?: certificate.subjectX500Principal.name,
            subject = certificate.subjectX500Principal.name,
            issuerCommonName = commonName(certificate.issuerX500Principal.name) ?: certificate.issuerX500Principal.name,
            issuer = certificate.issuerX500Principal.name,
            notBefore = certificate.notBefore.time,
            notAfter = certificate.notAfter.time,
            keyAlgorithm = "${certificate.publicKey.algorithm} ${keyBits(certificate).takeIf { it > 0 } ?: ""}".trim(),
            serialNumber = certificate.serialNumber.toString(16).uppercase(Locale.US),
            signatureAlgorithm = certificate.sigAlgName,
            status = status
        )
    }

    private fun keyBits(certificate: X509Certificate): Int = runCatching {
        when (val key = certificate.publicKey) {
            is java.security.interfaces.RSAPublicKey -> key.modulus.bitLength()
            is java.security.interfaces.ECPublicKey -> key.params.order.bitLength()
            else -> 0
        }
    }.getOrDefault(0)

    fun formatDate(value: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(value))

    private fun commonName(dn: String): String? =
        dn.split(',').map { it.trim() }.firstOrNull { it.startsWith("CN=") }?.removePrefix("CN=")
}
