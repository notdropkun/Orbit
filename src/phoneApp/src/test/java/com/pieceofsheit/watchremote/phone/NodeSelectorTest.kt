package com.pieceofsheit.watchremote.phone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NodeSelectorTest {
    @Test fun roundTripsAllFields() {
        val selector = NodeSelector(
            viewId = "com.app:id/send",
            text = "Send",
            desc = "Send message",
            cls = "android.widget.Button",
            pkg = "com.app",
        )
        assertEquals(selector, NodeSelector.fromJson(selector.toJson()))
    }

    @Test fun blankAndMalformedJsonReturnNull() {
        assertNull(NodeSelector.fromJson(null))
        assertNull(NodeSelector.fromJson(""))
        assertNull(NodeSelector.fromJson("not json"))
    }

    @Test fun blankFieldsBecomeNull() {
        val selector = NodeSelector.fromJson("""{"text":"","viewId":"  "}""")
        assertEquals(NodeSelector(), selector)
    }
}
