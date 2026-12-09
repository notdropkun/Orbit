package com.pieceofsheit.watchremote.phone

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentsClearMatcherTest {
    @Test fun matchesClearAllAndCloseAll() {
        assertTrue(RecentsClearMatcher.matches("Clear all"))
        assertTrue(RecentsClearMatcher.matches("  CLOSE ALL  "))
        assertTrue(RecentsClearMatcher.matches("close all"))
    }

    @Test fun rejectsOtherLabels() {
        assertFalse(RecentsClearMatcher.matches(null))
        assertFalse(RecentsClearMatcher.matches(""))
        assertFalse(RecentsClearMatcher.matches("Clear all notifications"))
        assertFalse(RecentsClearMatcher.matches("Clear"))
    }
}
