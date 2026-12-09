package com.pieceofsheit.watchremote.phone

object RecentsClearMatcher {
    fun matches(label: CharSequence?): Boolean {
        val text = label?.toString()?.trim() ?: return false
        return text.equals("clear all", ignoreCase = true) ||
            text.equals("close all", ignoreCase = true)
    }
}
