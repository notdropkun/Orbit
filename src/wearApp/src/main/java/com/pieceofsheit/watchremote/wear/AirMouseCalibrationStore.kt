package com.pieceofsheit.watchremote.wear

import android.content.Context

/**
 * Persists the active calibration and up to three saved profiles. The active
 * profile is what Air Mouse loads at start; a full setup or quick tune writes
 * the result into the active slot. Legacy keys from before profiles are
 * migrated into the live values on first read.
 *
 * Profile records are versioned. Version 2 stores the corner map; a version 1
 * record (ranges only) still loads, and the pointer falls back to the range
 * mapping until the next full setup.
 */
class AirMouseCalibrationStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(
            CalibrationStoreKeys.prefsFor(CalibrationTarget.TV),
            Context.MODE_PRIVATE,
        )

    init {
        CalibrationMigration.ensureMigrated(context, CalibrationTarget.TV)
    }

    fun load(): PointerCalibration {
        val active = loadProfile(activeSlot())
        if (active != null) return active
        if (!prefs.contains(KEY_YAW_RANGE)) return PointerCalibration()
        val yaw = prefs.getFloat(KEY_YAW_RANGE, DEFAULT_YAW)
        val pitch = prefs.getFloat(KEY_PITCH_RANGE, DEFAULT_PITCH)
        return PointerCalibration.sanitized(
            yawRangeRad = yaw,
            pitchRangeRad = pitch,
            yawSign = prefs.getFloat(KEY_YAW_SIGN, 1f),
            pitchSign = prefs.getFloat(KEY_PITCH_SIGN, 1f),
            yawPositiveRangeRad = prefs.getFloat(KEY_YAW_POSITIVE, yaw),
            yawNegativeRangeRad = prefs.getFloat(KEY_YAW_NEGATIVE, yaw),
            pitchPositiveRangeRad = prefs.getFloat(KEY_PITCH_POSITIVE, pitch),
            pitchNegativeRangeRad = prefs.getFloat(KEY_PITCH_NEGATIVE, pitch),
            yawNoiseRad = prefs.getFloat(KEY_YAW_NOISE, DEFAULT_NOISE),
            pitchNoiseRad = prefs.getFloat(KEY_PITCH_NOISE, DEFAULT_NOISE),
        )
    }

    /** Write the active profile and keep the legacy keys in sync for rollback. */
    fun save(calibration: PointerCalibration) {
        saveProfile(activeSlot(), calibration)
        prefs.edit()
            .putFloat(KEY_YAW_RANGE, calibration.yawRangeRad)
            .putFloat(KEY_PITCH_RANGE, calibration.pitchRangeRad)
            .putFloat(KEY_YAW_SIGN, calibration.yawSign)
            .putFloat(KEY_PITCH_SIGN, calibration.pitchSign)
            .putFloat(KEY_YAW_POSITIVE, calibration.yawPositiveRangeRad)
            .putFloat(KEY_YAW_NEGATIVE, calibration.yawNegativeRangeRad)
            .putFloat(KEY_PITCH_POSITIVE, calibration.pitchPositiveRangeRad)
            .putFloat(KEY_PITCH_NEGATIVE, calibration.pitchNegativeRangeRad)
            .putFloat(KEY_YAW_NOISE, calibration.yawNoiseRad)
            .putFloat(KEY_PITCH_NOISE, calibration.pitchNoiseRad)
            .apply()
    }

    fun activeSlot(): Int = prefs.getInt(KEY_ACTIVE_SLOT, 0).coerceIn(0, SLOT_COUNT - 1)

    fun setActiveSlot(slot: Int) {
        prefs.edit().putInt(KEY_ACTIVE_SLOT, slot.coerceIn(0, SLOT_COUNT - 1)).apply()
    }

    fun hasProfile(slot: Int): Boolean = prefs.contains(profileKey(slot))

    fun loadProfile(slot: Int): PointerCalibration? {
        val raw = prefs.getString(profileKey(slot), null) ?: return null
        val parts = raw.split(',').mapNotNull { it.toFloatOrNull() }
        if (parts.isEmpty()) return null
        val version = parts[0].toInt()
        return when {
            version == VERSION_CORNERS && parts.size == CORNER_FIELDS -> {
                val corners = if (parts[11] >= 0.5f) {
                    CornerMap(
                        tlYaw = parts[12],
                        tlPitch = parts[13],
                        trYaw = parts[14],
                        trPitch = parts[15],
                        brYaw = parts[16],
                        brPitch = parts[17],
                        blYaw = parts[18],
                        blPitch = parts[19],
                    )
                } else {
                    null
                }
                sanitizedProfile(parts, corners)
            }
            version == VERSION_MATRIX && parts.size == MATRIX_FIELDS ->
                // Version 1 briefly stored a 2x2 matrix; keep the ranges and let
                // the pointer use them until the user runs a full setup again.
                sanitizedProfile(parts, null)
            else -> null
        }
    }

    private fun sanitizedProfile(parts: List<Float>, corners: CornerMap?): PointerCalibration =
        PointerCalibration.sanitized(
            yawRangeRad = parts[1],
            pitchRangeRad = parts[2],
            yawSign = parts[3],
            pitchSign = parts[4],
            yawPositiveRangeRad = parts[5],
            yawNegativeRangeRad = parts[6],
            pitchPositiveRangeRad = parts[7],
            pitchNegativeRangeRad = parts[8],
            yawNoiseRad = parts[9],
            pitchNoiseRad = parts[10],
            corners = corners,
        )

    fun saveProfile(slot: Int, calibration: PointerCalibration) {
        val corners = calibration.corners
        val values = buildList {
            add(VERSION_CORNERS.toFloat())
            add(calibration.yawRangeRad)
            add(calibration.pitchRangeRad)
            add(calibration.yawSign)
            add(calibration.pitchSign)
            add(calibration.yawPositiveRangeRad)
            add(calibration.yawNegativeRangeRad)
            add(calibration.pitchPositiveRangeRad)
            add(calibration.pitchNegativeRangeRad)
            add(calibration.yawNoiseRad)
            add(calibration.pitchNoiseRad)
            add(if (corners != null) 1f else 0f)
            add(corners?.tlYaw ?: 0f)
            add(corners?.tlPitch ?: 0f)
            add(corners?.trYaw ?: 0f)
            add(corners?.trPitch ?: 0f)
            add(corners?.brYaw ?: 0f)
            add(corners?.brPitch ?: 0f)
            add(corners?.blYaw ?: 0f)
            add(corners?.blPitch ?: 0f)
        }
        prefs.edit().putString(profileKey(slot), values.joinToString(",")).apply()
    }

    private fun profileKey(slot: Int) =
        CalibrationStoreKeys.profileKey(CalibrationTarget.TV, slot)

    companion object {
        const val SLOT_COUNT = 3
        private const val VERSION_CORNERS = 2
        private const val VERSION_MATRIX = 1
        private const val CORNER_FIELDS = 20
        private const val MATRIX_FIELDS = 14
        private const val KEY_PROFILE_PREFIX = "pointer_profile_"
        private const val KEY_ACTIVE_SLOT = "pointer_active_profile"
        private const val KEY_YAW_RANGE = "pointer_yaw_range"
        private const val KEY_PITCH_RANGE = "pointer_pitch_range"
        private const val KEY_YAW_SIGN = "pointer_yaw_sign"
        private const val KEY_PITCH_SIGN = "pointer_pitch_sign"
        private const val KEY_YAW_POSITIVE = "pointer_yaw_positive"
        private const val KEY_YAW_NEGATIVE = "pointer_yaw_negative"
        private const val KEY_PITCH_POSITIVE = "pointer_pitch_positive"
        private const val KEY_PITCH_NEGATIVE = "pointer_pitch_negative"
        private const val KEY_YAW_NOISE = "pointer_yaw_noise"
        private const val KEY_PITCH_NOISE = "pointer_pitch_noise"
        private val DEFAULT_YAW = Math.toRadians(16.0).toFloat()
        private val DEFAULT_PITCH = Math.toRadians(9.0).toFloat()
        private const val DEFAULT_NOISE = 0.0008f
    }
}
