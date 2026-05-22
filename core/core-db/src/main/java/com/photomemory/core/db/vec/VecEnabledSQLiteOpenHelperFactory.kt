package com.photomemory.core.db.vec

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import com.photomemory.core.util.Logger
import io.requery.android.database.sqlite.RequerySQLiteOpenHelperFactory
import java.lang.reflect.Method

/**
 * A [SupportSQLiteOpenHelper.Factory] that wraps [RequerySQLiteOpenHelperFactory] and
 * loads the sqlite-vec extension during [onConfigure] — before Room creates any tables.
 *
 * Because requery's `SQLiteDatabase.enableLoadExtension()` / `loadExtension()` may not
 * be exposed in every published version, we call them via reflection.  The flow:
 *
 *  1. Unwrap the [SupportSQLiteDatabase] to the inner requery `SQLiteDatabase`.
 *  2. Reflectively call `enableLoadExtension(true)`.
 *  3. Execute `SELECT load_extension(...)` via normal SQL — now authorized.
 *  4. Reflectively call `enableLoadExtension(false)` for security.
 */
class VecEnabledSQLiteOpenHelperFactory(
    private val extensionPath: String,
) : SupportSQLiteOpenHelper.Factory {

    private companion object {
        const val TAG = "VecOpenHelperFactory"
        const val ENTRY_POINT = "sqlite3_vec_init"
    }

    override fun create(
        configuration: SupportSQLiteOpenHelper.Configuration,
    ): SupportSQLiteOpenHelper {
        val originalCallback = configuration.callback
        val wrappedCallback = object : SupportSQLiteOpenHelper.Callback(originalCallback.version) {

            override fun onConfigure(db: SupportSQLiteDatabase) {
                loadVecExtension(db)
                originalCallback.onConfigure(db)
            }

            override fun onCreate(db: SupportSQLiteDatabase) =
                originalCallback.onCreate(db)

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                originalCallback.onUpgrade(db, oldVersion, newVersion)

            override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
                originalCallback.onDowngrade(db, oldVersion, newVersion)

            override fun onOpen(db: SupportSQLiteDatabase) =
                originalCallback.onOpen(db)
        }

        val wrappedConfig = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
            .name(configuration.name)
            .callback(wrappedCallback)
            .build()

        return RequerySQLiteOpenHelperFactory().create(wrappedConfig)
    }

    /**
     * Enables extension loading on the underlying requery database via reflection,
     * loads sqlite-vec via SQL, then re-disables extension loading for security.
     */
    private fun loadVecExtension(db: SupportSQLiteDatabase) {
        val requeryDb = extractRequeryDb(db)
        if (requeryDb == null) {
            Logger.e(TAG, "Could not unwrap requery SQLiteDatabase — trying SQL-only fallback")
            trySqlLoadExtension(db)
            return
        }

        try {
            // Reflectively call enableLoadExtension(true)
            val enableMethod = findMethod(requeryDb, "enableLoadExtension", Boolean::class.javaPrimitiveType!!)
            if (enableMethod != null) {
                enableMethod.invoke(requeryDb, true)
                Logger.d(TAG, "Enabled load_extension via reflection")

                // Now the SQL call is authorized
                db.execSQL("SELECT load_extension('$extensionPath', '$ENTRY_POINT')")
                Logger.i(TAG, "sqlite-vec loaded successfully from $extensionPath")

                // Re-disable for security
                enableMethod.invoke(requeryDb, false)
                return
            }

            // Try reflectively calling loadExtension(path, entryPoint)
            val loadMethod = findMethod(requeryDb, "loadExtension", String::class.java, String::class.java)
            if (loadMethod != null) {
                loadMethod.invoke(requeryDb, extensionPath, ENTRY_POINT)
                Logger.i(TAG, "sqlite-vec loaded via loadExtension() reflection")
                return
            }

            val loadMethod1 = findMethod(requeryDb, "loadExtension", String::class.java)
            if (loadMethod1 != null) {
                loadMethod1.invoke(requeryDb, extensionPath)
                Logger.i(TAG, "sqlite-vec loaded via loadExtension(path) reflection")
                return
            }

            // None of the reflective methods worked; fall back to raw SQL
            Logger.w(TAG, "No extension methods found on requery db, trying raw SQL")
            trySqlLoadExtension(db)
        } catch (e: Exception) {
            Logger.e(TAG, "Failed to load sqlite-vec extension", e)
        }
    }

    /** Fallback: try the SQL load_extension() directly (may fail if authorizer blocks it). */
    private fun trySqlLoadExtension(db: SupportSQLiteDatabase) {
        try {
            db.execSQL("SELECT load_extension('$extensionPath', '$ENTRY_POINT')")
            Logger.i(TAG, "sqlite-vec loaded via raw SQL fallback")
        } catch (e: Exception) {
            Logger.e(TAG, "SQL load_extension() also failed — sqlite-vec unavailable", e)
        }
    }

    /** Finds a method by name and parameter types, searching the class hierarchy. */
    private fun findMethod(obj: Any, name: String, vararg paramTypes: Class<*>): Method? {
        var clazz: Class<*>? = obj.javaClass
        while (clazz != null && clazz != Any::class.java) {
            try {
                val m = clazz.getDeclaredMethod(name, *paramTypes)
                m.isAccessible = true
                return m
            } catch (_: NoSuchMethodException) {
                // continue up the hierarchy
            }
            clazz = clazz.superclass
        }
        return null
    }

    /**
     * Walks the field hierarchy of the [SupportSQLiteDatabase] wrapper to find the
     * underlying requery `SQLiteDatabase`.
     */
    private fun extractRequeryDb(wrapper: Any): Any? {
        // Direct type check
        if (wrapper.javaClass.name.contains("requery") &&
            wrapper.javaClass.name.contains("SQLiteDatabase")
        ) {
            return wrapper
        }

        // Walk through declared fields looking for a delegate
        var current: Any = wrapper
        repeat(5) {
            var clazz: Class<*>? = current.javaClass
            while (clazz != null && clazz != Any::class.java) {
                for (field in clazz.declaredFields) {
                    val typeName = field.type.name
                    if (typeName.contains("requery") && typeName.contains("SQLiteDatabase")) {
                        field.isAccessible = true
                        val value = field.get(current)
                        if (value != null) return value
                    }
                }
                clazz = clazz.superclass
            }

            // Try to follow any SupportSQLiteDatabase-typed wrapper field
            val nextWrapper = current.javaClass.declaredFields.firstNotNullOfOrNull { f ->
                try {
                    if (SupportSQLiteDatabase::class.java.isAssignableFrom(f.type)) {
                        f.isAccessible = true
                        f.get(current)
                    } else null
                } catch (_: Exception) {
                    null
                }
            } ?: return null
            current = nextWrapper
        }
        return null
    }
}
