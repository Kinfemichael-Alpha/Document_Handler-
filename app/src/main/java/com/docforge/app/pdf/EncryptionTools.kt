package com.docforge.app.pdf

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.security.SecureRandom

/** Permission presets granted to the user password. */
enum class PermissionSet(val label: String, val detail: String) {
    NONE("None", "View only"),
    PRINT_ONLY("Print only", "View and print"),
    PRINT_COPY("Print + Copy", "View, print, copy text and save accessible copies"),
    FULL("Full", "View, print, copy, edit and annotate")
}

/** Encryption levels offered by PdfBox standard security handler. */
enum class EncryptionLevel(val label: String, val keyLength: Int) {
    AES_128("128-bit AES", 128),
    AES_256("256-bit AES", 256)
}

/** Password strength hint shown under the password field. */
enum class PasswordStrength(val label: String) {
    WEAK("Weak"),
    MEDIUM("Medium"),
    STRONG("Strong")
}

/**
 * Password protection and removal using PdfBox's standard security handler.
 *
 * A random owner password is generated for every file, so the permission set cannot be
 * changed by opening the file with the user password. The owner password is never stored.
 */
object EncryptionTools {

    fun isEncrypted(context: Context, uri: Uri): Boolean {
        val input = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull() ?: return false
        return input.use { stream ->
            runCatching { PDDocument.load(stream).use { it.isEncrypted } }.getOrDefault(false)
        }
    }

    /** Strength hint from length plus character classes (lower, upper, digit, symbol). */
    fun passwordStrength(password: String): PasswordStrength {
        val classes = listOf(
            password.any { it.isLowerCase() },
            password.any { it.isUpperCase() },
            password.any { it.isDigit() },
            password.any { !it.isLetterOrDigit() }
        ).count { it }
        val score = password.length + classes * 3
        return when {
            password.length >= 12 && classes >= 3 -> PasswordStrength.STRONG
            score >= 12 && classes >= 2 -> PasswordStrength.STRONG
            score >= 7 -> PasswordStrength.MEDIUM
            else -> PasswordStrength.WEAK
        }
    }

    /** Encrypts [source] with [userPassword] and writes the protected PDF to [output]. */
    fun encrypt(
        context: Context,
        source: Uri,
        output: Uri,
        userPassword: String,
        permissions: PermissionSet,
        level: EncryptionLevel
    ) {
        if (userPassword.isEmpty()) error("Enter a password")
        val ownerPassword = randomPassword()
        val access = when (permissions) {
            PermissionSet.NONE -> AccessPermission().apply {
                setCanPrint(false); setCanPrintFaithful(false)
                setCanModify(false); setCanModifyAnnotations(false); setCanFillInForm(false)
                setCanExtractContent(false); setCanExtractForAccessibility(false); setCanAssembleDocument(false)
            }
            PermissionSet.PRINT_ONLY -> AccessPermission().apply {
                setCanPrint(true); setCanPrintFaithful(true)
                setCanModify(false); setCanModifyAnnotations(false); setCanFillInForm(false)
                setCanExtractContent(false); setCanExtractForAccessibility(false); setCanAssembleDocument(false)
            }
            PermissionSet.PRINT_COPY -> AccessPermission().apply {
                setCanPrint(true); setCanPrintFaithful(true)
                setCanExtractContent(true); setCanExtractForAccessibility(true)
                setCanModify(false); setCanModifyAnnotations(false); setCanFillInForm(false); setCanAssembleDocument(false)
            }
            PermissionSet.FULL -> AccessPermission().apply {
                setCanPrint(true); setCanPrintFaithful(true)
                setCanExtractContent(true); setCanExtractForAccessibility(true)
                setCanModify(true); setCanModifyAnnotations(true); setCanFillInForm(true); setCanAssembleDocument(true)
            }
        }
        PdfIo.open(context, source).use { doc ->
            if (doc.isEncrypted) error("This PDF is already encrypted. Remove the password first.")
            val policy = StandardProtectionPolicy(ownerPassword, userPassword, access)
            policy.encryptionKeyLength = level.keyLength
            // PDFBox uses AES for 128-bit when preferAES is set; 256-bit is always AES-256.
            policy.isPreferAES = true
            doc.protect(policy)
            PdfIo.saveToUri(context, doc, output, "encrypted")
        }
    }

    /** Removes password protection. Throws [InvalidPasswordException] style error for a wrong password. */
    fun decrypt(context: Context, source: Uri, password: String, output: Uri) {
        if (password.isEmpty()) error("Enter the password")
        val doc = try {
            PdfIo.openWithPassword(context, source, password)
        } catch (e: InvalidPasswordException) {
            error("Wrong password")
        }
        doc.use {
            if (!it.isEncrypted) error("This PDF is not encrypted")
            it.isAllSecurityToBeRemoved = true
            PdfIo.saveToUri(context, it, output, "decrypted")
        }
    }

    private fun randomPassword(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#%^&*"
        val random = SecureRandom()
        return (0 until 32).map { chars[random.nextInt(chars.length)] }.joinToString("")
    }
}
