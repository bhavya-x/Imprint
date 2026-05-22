package com.photomemory.feature.indexing

import android.content.Context
import android.os.PowerManager
import com.photomemory.core.util.Logger
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Throttles indexing work based on the device thermal state.
 *
 *  - PowerManager.THERMAL_STATUS_NONE / LIGHT: full batch
 *  - MODERATE: half batch
 *  - SEVERE: minimal batch
 *  - CRITICAL+ : pause entirely
 *
 * Requires API 29+ which the project enforces in `minSdk`.
 */
@Singleton
class ThermalGuard @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val powerManager: PowerManager =
        context.getSystemService(Context.POWER_SERVICE) as PowerManager

    fun thermalStatus(): Int = powerManager.currentThermalStatus

    fun shouldPause(): Boolean = thermalStatus() >= PowerManager.THERMAL_STATUS_SEVERE

    fun recommendedBatchSize(default: Int = 8): Int = when (thermalStatus()) {
        PowerManager.THERMAL_STATUS_NONE,
        PowerManager.THERMAL_STATUS_LIGHT -> default
        PowerManager.THERMAL_STATUS_MODERATE -> (default / 2).coerceAtLeast(2)
        PowerManager.THERMAL_STATUS_SEVERE -> 2
        else -> 0
    }

    fun describe(): String = when (thermalStatus()) {
        PowerManager.THERMAL_STATUS_NONE -> "Normal"
        PowerManager.THERMAL_STATUS_LIGHT -> "Slightly warm"
        PowerManager.THERMAL_STATUS_MODERATE -> "Warm — indexing slowed"
        PowerManager.THERMAL_STATUS_SEVERE -> "Hot — indexing paused"
        PowerManager.THERMAL_STATUS_CRITICAL -> "Critical heat — paused"
        PowerManager.THERMAL_STATUS_EMERGENCY -> "Emergency thermal — paused"
        PowerManager.THERMAL_STATUS_SHUTDOWN -> "System shutdown imminent"
        else -> "Unknown"
    }.also { Logger.d(TAG, it) }

    private companion object {
        const val TAG = "ThermalGuard"
    }
}
