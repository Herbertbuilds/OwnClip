package dev.herbert.ownclip.core

import android.content.Context
import android.os.Environment
import android.os.StatFs

object Storage {
    fun freeBytes(context: Context): Long {
        return try {
            StatFs(Environment.getExternalStorageDirectory().absolutePath).availableBytes
        } catch (_: Throwable) {
            0L
        }
    }
}
