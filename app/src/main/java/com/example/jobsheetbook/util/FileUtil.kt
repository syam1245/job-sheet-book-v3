package com.example.jobsheetbook.util

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.File
import java.io.FileOutputStream

object FileUtil {
    fun saveBitmap(context: Context, bitmap: Bitmap, fileName: String): String? {
        val safeName = fileName.trim()
        if (safeName.isEmpty() || safeName.contains('/') || safeName.contains('\\') || safeName.contains("..")) {
            Log.w("FileUtil", "Rejected unsafe fileName in saveBitmap")
            return null
        }
        val baseDir = context.filesDir.canonicalFile
        val file = File(baseDir, safeName).canonicalFile
        if (!file.path.startsWith(baseDir.path + File.separator)) {
            Log.w("FileUtil", "Rejected path traversal in saveBitmap")
            return null
        }
        return try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                out.flush()
            }
            file.absolutePath
        } catch (e: Exception) {
            file.delete()
            Log.e("FileUtil", "Failed to save bitmap", e)
            null
        }
    }
}
