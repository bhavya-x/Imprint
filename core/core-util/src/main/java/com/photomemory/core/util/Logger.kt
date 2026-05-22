package com.photomemory.core.util

import android.util.Log

object Logger {
    private const val MAX_TAG = 23

    fun d(tag: String, msg: String) = Log.d(tag.take(MAX_TAG), msg)
    fun i(tag: String, msg: String) = Log.i(tag.take(MAX_TAG), msg)
    fun w(tag: String, msg: String, t: Throwable? = null) = Log.w(tag.take(MAX_TAG), msg, t)
    fun e(tag: String, msg: String, t: Throwable? = null) = Log.e(tag.take(MAX_TAG), msg, t)
}
