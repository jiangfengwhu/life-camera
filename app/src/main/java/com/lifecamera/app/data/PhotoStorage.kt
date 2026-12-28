package com.lifecamera.app.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * Copies captured or picked photos into app-private storage so records remain valid offline.
 */
object PhotoStorage {

    fun photosDir(context: Context): File {
        val dir = File(context.filesDir, "photos")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun createCaptureFile(context: Context): File {
        return File(photosDir(context), "shot_${UUID.randomUUID()}.jpg")
    }

    fun copyFromUri(context: Context, uri: Uri): File? {
        return runCatching {
            val target = File(photosDir(context), "pick_${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (target.length() > 0L) target else null
        }.getOrNull()
    }
}
