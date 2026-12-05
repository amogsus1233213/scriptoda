package com.chesstrainer.app.util

import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DebugLog {

    private const val MAX_ENTRIES = 500
    private val buffer = ArrayDeque<String>(MAX_ENTRIES + 10)
    private val dateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    @Synchronized
    fun d(tag: String, msg: String) {
        Log.d(tag, msg)
        append("D", tag, msg)
    }

    @Synchronized
    fun i(tag: String, msg: String) {
        Log.i(tag, msg)
        append("I", tag, msg)
    }

    @Synchronized
    fun w(tag: String, msg: String) {
        Log.w(tag, msg)
        append("W", tag, msg)
    }

    @Synchronized
    fun w(tag: String, msg: String, t: Throwable) {
        Log.w(tag, msg, t)
        append("W", tag, "$msg: ${t.javaClass.simpleName}: ${t.message}")
    }

    @Synchronized
    fun e(tag: String, msg: String) {
        Log.e(tag, msg)
        append("E", tag, msg)
    }

    @Synchronized
    fun e(tag: String, msg: String, t: Throwable) {
        Log.e(tag, msg, t)
        append("E", tag, "$msg: ${t.javaClass.simpleName}: ${t.message}")
    }

    private fun append(level: String, tag: String, msg: String) {
        val time = dateFormat.format(Date())
        buffer.addLast("$time $level/$tag: $msg")
        while (buffer.size > MAX_ENTRIES) buffer.removeFirst()
    }

    @Synchronized
    fun dump(): String = buffer.joinToString("\n")

    @Synchronized
    fun clear() = buffer.clear()
}
