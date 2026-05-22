package com.photomemory.feature.indexing

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.photomemory.core.util.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "indexing_prefs")

@Singleton
class IndexingPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher @Suppress("unused") private val ioDispatcher: CoroutineDispatcher,
) {
    private object Keys {
        val REQUIRE_CHARGING = booleanPreferencesKey("require_charging")
        val LAST_INCREMENTAL = longPreferencesKey("last_incremental_scan_ms")
    }

    val requireCharging: Flow<Boolean> = context.dataStore.data.map { it[Keys.REQUIRE_CHARGING] ?: false }
    val lastIncrementalScan: Flow<Long> = context.dataStore.data.map { it[Keys.LAST_INCREMENTAL] ?: 0L }

    suspend fun setRequireCharging(value: Boolean) {
        context.dataStore.edit { it[Keys.REQUIRE_CHARGING] = value }
    }

    suspend fun setLastIncrementalScan(value: Long) {
        context.dataStore.edit { it[Keys.LAST_INCREMENTAL] = value }
    }
}
