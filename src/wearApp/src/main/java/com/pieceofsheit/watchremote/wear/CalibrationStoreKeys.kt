package com.pieceofsheit.watchremote.wear

enum class CalibrationTarget { PC, TV }

/** Shared preference files and keys for the separate PC wrist and TV absolute calibration stores. */
object CalibrationStoreKeys {
    const val LEGACY_PREFS = "orbit_settings"
    const val PC_PREFS = "orbit_calibration_pc"
    const val TV_PREFS = "orbit_calibration_tv"
    const val MIGRATION_FLAG = "calibration_split_v1"
    const val PC_PROFILE_PREFIX = "wrist_profile_"
    const val PC_ACTIVE_KEY = "wrist_active_profile"
    const val TV_PROFILE_PREFIX = "pointer_profile_"
    const val TV_ACTIVE_KEY = "pointer_active_profile"

    fun prefsFor(target: CalibrationTarget): String = when (target) {
        CalibrationTarget.PC -> PC_PREFS
        CalibrationTarget.TV -> TV_PREFS
    }

    fun profileKey(target: CalibrationTarget, slot: Int): String {
        val clamped = slot.coerceIn(0, SLOT_COUNT - 1)
        return when (target) {
            CalibrationTarget.PC -> "$PC_PROFILE_PREFIX$clamped"
            CalibrationTarget.TV -> "$TV_PROFILE_PREFIX$clamped"
        }
    }

    fun activeSlotKey(target: CalibrationTarget): String = when (target) {
        CalibrationTarget.PC -> PC_ACTIVE_KEY
        CalibrationTarget.TV -> TV_ACTIVE_KEY
    }

    fun isLegacyKeyFor(target: CalibrationTarget, key: String): Boolean = when (target) {
        CalibrationTarget.PC -> key.startsWith("wrist_")
        CalibrationTarget.TV -> key.startsWith("pointer_")
    }

    const val SLOT_COUNT = 3
}
