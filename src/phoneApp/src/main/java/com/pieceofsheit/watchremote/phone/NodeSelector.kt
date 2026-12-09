package com.pieceofsheit.watchremote.phone

import org.json.JSONObject

data class NodeSelector(
    val viewId: String? = null,
    val text: String? = null,
    val desc: String? = null,
    val cls: String? = null,
    val pkg: String? = null,
) {
    fun toJson(): String = JSONObject().apply {
        viewId?.let { put("viewId", it) }
        text?.let { put("text", it) }
        desc?.let { put("desc", it) }
        cls?.let { put("cls", it) }
        pkg?.let { put("pkg", it) }
    }.toString()

    companion object {
        fun fromJson(raw: String?): NodeSelector? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                val obj = JSONObject(raw)
                NodeSelector(
                    viewId = obj.stringOrNull("viewId"),
                    text = obj.stringOrNull("text"),
                    desc = obj.stringOrNull("desc"),
                    cls = obj.stringOrNull("cls"),
                    pkg = obj.stringOrNull("pkg"),
                )
            }.getOrNull()
        }

        private fun JSONObject.stringOrNull(key: String): String? {
            if (!has(key) || isNull(key)) return null
            return optString(key).trim().takeIf { it.isNotEmpty() }
        }
    }
}
