package com.mileflow.pro

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/** Keeps receipt photos in app storage, because links from the photo picker expire. */
class ReceiptStore(private val context: Context) {

    private val dir = File(context.filesDir, "receipts")

    /** Copies the picked photo and returns the file name to store with the expense. */
    suspend fun save(pickedUri: String): String = withContext(Dispatchers.IO) {
        val uri = Uri.parse(pickedUri)
        val extension = MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(context.contentResolver.getType(uri)) ?: "jpg"
        dir.mkdirs()
        val file = File(dir, "${UUID.randomUUID()}.$extension")
        try {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("Photo unavailable")
            input.use { source -> file.outputStream().use { source.copyTo(it) } }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
        file.name
    }

    suspend fun delete(name: String) {
        withContext(Dispatchers.IO) { find(name)?.delete() }
    }

    /** Null for entries from older versions, which stored only the expired picker link. */
    fun find(name: String): File? =
        if (name.contains('/')) null else File(dir, name).takeIf { it.isFile }

    fun viewIntent(file: File): Intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file),
            "image/*"
        )
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
