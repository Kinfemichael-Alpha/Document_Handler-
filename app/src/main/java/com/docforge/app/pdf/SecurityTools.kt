package com.docforge.app.pdf

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object SecurityTools {

    /** Overwrite file content with random bytes before deleting (app-private files only). */
    fun secureDelete(file: File): Boolean = runCatching {
        if (file.exists() && file.isFile) {
            val rnd = SecureRandom()
            val buf = ByteArray(64 * 1024)
            file.outputStream().use { out ->
                var remaining = file.length()
                while (remaining > 0) {
                    rnd.nextBytes(buf)
                    val n = minOf(buf.size.toLong(), remaining).toInt()
                    out.write(buf, 0, n)
                    remaining -= n
                }
                out.flush(); out.fd.sync()
            }
        }
        file.delete()
    }.getOrDefault(false)

    /** Heuristic tampering check: looks for signature dict and basic structure. */
    fun looksTampered(docBytes: ByteArray): Boolean {
        val text = String(docBytes, Charsets.ISO_8859_1)
        // If a signature is present but the file has trailing garbage after %%EOF, flag it.
        val hasSig = text.contains("/Type /Sig") || text.contains("/Type/Sig")
        val eofCount = Regex("%%EOF").findAll(text).count()
        return hasSig && eofCount > 1
    }

    /** Encrypt metadata JSON with a password (AES-256-CBC + PBKDF2). Returns base64. */
    fun encryptMetadata(password: String, plain: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return android.util.Base64.encodeToString(salt + iv + ct, android.util.Base64.NO_WRAP)
    }

    fun decryptMetadata(password: String, blob: String): String? = runCatching {
        val all = android.util.Base64.decode(blob, android.util.Base64.NO_WRAP)
        val salt = all.copyOfRange(0, 16)
        val iv = all.copyOfRange(16, 32)
        val ct = all.copyOfRange(32, all.size)
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, key, IvParameterSpec(iv))
        String(cipher.doFinal(ct), Charsets.UTF_8)
    }.getOrNull()

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, 10000, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    fun hashFile(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(8192); var n: Int
            while (ins.read(buf).also { n = it } > 0) md.update(buf, 0, n)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}