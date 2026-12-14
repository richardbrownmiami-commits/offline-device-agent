package com.offlinedeviceagent.capture

import android.content.Context
import java.io.PrintWriter
import java.io.StringWriter

object CrashReporter {
    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { PrintWriter(it).use { writer -> error.printStackTrace(writer) } }.toString()
                context.openFileOutput("last-crash.txt", Context.MODE_PRIVATE).bufferedWriter().use { it.write(trace) }
            } finally {
                previous?.uncaughtException(thread, error)
            }
        }
    }

    fun lastCrash(context: Context): String =
        try {
            context.openFileInput("last-crash.txt").bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            "No crash recorded."
        }
}
