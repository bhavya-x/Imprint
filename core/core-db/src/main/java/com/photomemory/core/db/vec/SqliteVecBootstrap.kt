package com.photomemory.core.db.vec

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import com.photomemory.core.util.Logger

/**
 * Integration point for the sqlite-vec native extension.
 *
 *  Setup instructions (see project README for full details):
 *
 *  1. Download the `loadable-android-*` archives from
 *     https://github.com/asg017/sqlite-vec/releases
 *  2. Rename each `vec0.so` to `libsqlitevec.so`
 *  3. Place into `app/src/main/jniLibs/{arm64-v8a,armeabi-v7a,x86_64,x86}/`
 *
 * Extension registration is handled by [VecEnabledSQLiteOpenHelperFactory] which uses
 * requery's native `loadExtension()` JNI method in `onConfigure`.
 */
object SqliteVecBootstrap {

    @Volatile
    private var nativeLoaded = false

    private const val NATIVE_LIB = "sqlitevec"
    private const val TAG = "SqliteVecBootstrap"

    /** Loads the shared library into process memory. Idempotent and thread-safe. */
    @Synchronized
    fun loadNativeLibrary() {
        if (nativeLoaded) return
        try {
            System.loadLibrary(NATIVE_LIB)
            nativeLoaded = true
            Logger.i(TAG, "Loaded native library: lib$NATIVE_LIB.so")
        } catch (t: UnsatisfiedLinkError) {
            Logger.e(TAG, "Failed to load lib$NATIVE_LIB.so — make sure the .so files are in jniLibs/", t)
            throw IllegalStateException(
                "sqlite-vec native library not found. Download the loadable-android archives from " +
                    "https://github.com/asg017/sqlite-vec/releases, rename vec0.so to libsqlitevec.so, " +
                    "and place into app/src/main/jniLibs/<abi>/.",
                t,
            )
        }
    }

    /** Returns the filesystem path to the native library for `load_extension()`. */
    fun extensionPath(context: Context): String =
        "${context.applicationInfo.nativeLibraryDir}/lib$NATIVE_LIB.so"

    /** Smoke test: verify that vec0 is actually available on this connection. */
    fun verifyExtension(db: SupportSQLiteDatabase) {
        runCatching {
            db.query("SELECT vec_version()").use { cursor ->
                if (cursor.moveToFirst()) {
                    Logger.i(TAG, "sqlite-vec version=${cursor.getString(0)}")
                }
            }
        }.onFailure {
            Logger.e(TAG, "vec_version() smoke test failed — sqlite-vec is NOT active.", it)
        }
    }
}
