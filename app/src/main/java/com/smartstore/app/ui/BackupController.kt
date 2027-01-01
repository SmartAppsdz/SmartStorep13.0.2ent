package com.smartstore.app.ui

import android.content.Context
import android.net.Uri
import com.smartstore.app.AppStrings
import com.smartstore.app.R
import com.smartstore.app.data.BackupCodec
import com.smartstore.app.data.BackupCrypto
import com.smartstore.app.data.ExcelExporter
import com.smartstore.app.data.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * وحدة مساعدة للتعامل مع عمليات القراءة والكتابة والتشفير للنسخ الاحتياطية وتصدير Excel.
 * تهدف إلى إبقاء `MainViewModel` مركزاً على الحالة العامة وتوجيه العمليات.
 */
internal object BackupController {

    suspend fun writePlainSnapshot(context: Context, uri: Uri, snapshot: Snapshot) {
        val json = BackupCodec.encode(snapshot)
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use {
                it.write(json.toByteArray(Charsets.UTF_8))
            } ?: error(AppStrings.s(R.string.err_file_create))
        }
    }

    suspend fun writeEncryptedSnapshot(context: Context, uri: Uri, snapshot: Snapshot, password: String) {
        require(password.length >= BackupCrypto.MIN_PASSPHRASE_LENGTH) {
            "كلمة السر يجب أن تكون ${BackupCrypto.MIN_PASSPHRASE_LENGTH} أحرف على الأقل"
        }
        val json = BackupCodec.encode(snapshot).toByteArray(Charsets.UTF_8)
        val encrypted = withContext(Dispatchers.Default) {
            BackupCrypto.encryptWithPassphrase(json, password)
        }
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use {
                it.write(encrypted)
            } ?: error(AppStrings.s(R.string.err_file_create))
        }
    }

    suspend fun writeExcel(context: Context, uri: Uri, snapshot: Snapshot) {
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri)?.use {
                ExcelExporter.write(it, snapshot)
            } ?: error(AppStrings.s(R.string.err_excel_create))
        }
    }

    suspend fun readPlainSnapshot(context: Context, uri: Uri, maxBackupBytes: Int): Snapshot =
        withContext(Dispatchers.IO) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error(AppStrings.s(R.string.err_file_read))
            require(bytes.size <= maxBackupBytes) { "حجم ملف النسخة الاحتياطية كبير جداً" }
            val plain = if (BackupCrypto.isEncrypted(bytes)) BackupCrypto.decrypt(bytes) else bytes
            BackupCodec.decode(String(plain, Charsets.UTF_8))
        }

    suspend fun readEncryptedSnapshot(context: Context, uri: Uri, password: String): Snapshot {
        require(password.isNotEmpty()) { "أدخل كلمة سر النسخة" }
        return withContext(Dispatchers.IO) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error(AppStrings.s(R.string.err_file_read))
            require(BackupCrypto.isPassphraseEncrypted(bytes)) { "هذا الملف ليس نسخة محمية بكلمة سر" }
            val plain = BackupCrypto.decryptWithPassphrase(bytes, password)
            BackupCodec.decode(String(plain, Charsets.UTF_8))
        }
    }
}
