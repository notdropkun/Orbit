package com.pieceofsheit.watchremote.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationStoreKeysTest {
    @Test fun pcAndTvPreferencesAreSeparateAndNotLegacy() {
        val pc = CalibrationStoreKeys.prefsFor(CalibrationTarget.PC)
        val tv = CalibrationStoreKeys.prefsFor(CalibrationTarget.TV)
        assertNotEquals(pc, tv)
        assertNotEquals(CalibrationStoreKeys.LEGACY_PREFS, pc)
        assertNotEquals(CalibrationStoreKeys.LEGACY_PREFS, tv)
    }

    @Test fun legacyKeyMatrix() {
        // PC wrist keys.
        assertTrue(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.PC, "wrist_profile_0"))
        assertTrue(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.PC, "wrist_active_profile"))
        assertTrue(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.PC, "wrist_custom"))
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.PC, "pointer_profile_0"))
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.PC, "pointer_yaw_range"))
        // TV pointer keys.
        assertTrue(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.TV, "pointer_profile_0"))
        assertTrue(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.TV, "pointer_active_profile"))
        assertTrue(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.TV, "pointer_yaw_positive"))
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.TV, "wrist_profile_0"))
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.TV, "wrist_active_profile"))
        // Removed dwell keys and unrelated keys are not migrated to either target.
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.PC, "air_mouse_dwell_enabled"))
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.TV, "air_mouse_dwell_enabled"))
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.PC, "dwell_enabled"))
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.TV, "dwell_enabled"))
        assertFalse(CalibrationStoreKeys.isLegacyKeyFor(CalibrationTarget.TV, "other"))
    }

    @Test fun profileKeysClampOutOfRangeSlots() {
        assertEquals("wrist_profile_0", CalibrationStoreKeys.profileKey(CalibrationTarget.PC, -5))
        assertEquals("wrist_profile_2", CalibrationStoreKeys.profileKey(CalibrationTarget.PC, 99))
        assertEquals("wrist_profile_1", CalibrationStoreKeys.profileKey(CalibrationTarget.PC, 1))
        assertEquals("pointer_profile_0", CalibrationStoreKeys.profileKey(CalibrationTarget.TV, -1))
        assertEquals("pointer_profile_2", CalibrationStoreKeys.profileKey(CalibrationTarget.TV, 7))
        assertEquals("wrist_active_profile", CalibrationStoreKeys.activeSlotKey(CalibrationTarget.PC))
        assertEquals("pointer_active_profile", CalibrationStoreKeys.activeSlotKey(CalibrationTarget.TV))
    }
}
