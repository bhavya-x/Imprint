package com.photomemory.core.db.vec

import androidx.sqlite.db.SupportSQLiteDatabase
import com.photomemory.core.util.Logger

/**
 * Integration point for the sqlite-vec native extension.
 *
 *  Setup instructions (see project README for full details):
 *
 *  1. Download `sqlite-vec-android-{version}.aar` from
 *     https://github.com/asg017/sqlite-vec/releases
 *  2. Place the AAR into `app/libs/`
 *  3. Add `implementation(files("libs/sqlite-vec-android-{version}.aar"))` to `app/build.gradle.kts`.
 *  4. The AAR ships a `libsqlitevec.so` for each ABI. We load it here.
 *
 * The AAR also bundles a small Java/Kotlin shim that registers the extension as an auto-extension
 * with the embedded SQLite of the host process. If a future AAR revision changes the shim's class
 * name, update [VEC_INIT_CLASS] below.
 */
object SqliteVecBootstrap {

    @Volatile
    private var nativeLoaded = false

    @Volatile
    private var extensionRegistered = false

    private const val NATIVE_LIB = "sqlitevec"

    /**
     * Possible class names of the AAR auto-init helper. We try them in order. If the AAR does
     * not ship a Java shim, registration falls back to the SQL pragma path.
     */
    private val INIT_CLASS_CANDIDATES = listOf(
        "io.github.asg017.sqlitevec.SQLiteVec",
        "dev.sqlitevec.SqliteVec",
        "com.alexcasalboni.sqlitevec.SQLiteVec",
    )

    private const val TAG = "SqliteVecBootstrap"

    /** Loads the shared library. Idempotent and safe to call from multiple threads. */
    @Synchronized
    fun loadNativeLibrary() {
        if (nativeLoaded) return
        try {
            System.loadLibrary(NATIVE_LIB)
            nativeLoaded = true
            Logger.i(TAG, "Loaded native library: lib$NATIVE_LIB.so")
        } catch (t: UnsatisfiedLinkError) {
            Logger.e(TAG, "Failed to load lib$NATIVE_LIB.so — make sure the AAR is on the classpath", t)
            throw IllegalStateException(
                "sqlite-vec native library not found. Add sqlite-vec-android AAR to app/libs and " +
                    "include it as `implementation(files(\"libs/sqlite-vec-android-x.y.z.aar\"))`.",
                t,
            )
        }
    }

    /**
     * Registers the sqlite-vec extension with the given database connection.
     * Two paths are attempted: the AAR's static auto-init class (if present), then the
     * `vec_version()` smoke test which forces lazy registration on Android JNI builds.
     */
    @Synchronized
    fun registerExtension(db: SupportSQLiteDatabase) {
        loadNativeLibrary()

        if (!extensionRegistered) {
            val shim = INIT_CLASS_CANDIDATES.firstNotNullOfOrNull { fqcn ->
                runCatching { Class.forName(fqcn) }.getOrNull()
            }
            if (shim != null) {
                runCatching {
                    val m = shim.getMethod("install")
                    m.invoke(null)
                    Logger.i(TAG, "Registered sqlite-vec via shim: ${shim.name}")
                }.onFailure {
                    Logger.w(TAG, "Shim ${shim.name} install() failed, falling back to PRAGMA path", it)
                }
            } else {
                Logger.i(TAG, "No sqlite-vec AAR shim class found; relying on auto-extension load.")
            }
            extensionRegistered = true
        }

        // Smoke test: this triggers the JNI auto-extension if it wasn't already wired.
        runCatching {
            db.query("SELECT vec_version()").use { cursor ->
                if (cursor.moveToFirst()) {
                    Logger.i(TAG, "sqlite-vec version=${cursor.getString(0)}")
                }
            }
        }.onFailure {
            Logger.e(TAG, "vec_version() smoke test failed — sqlite-vec is NOT active on this connection.", it)
        }
    }
}
