package com.smartcar.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FirmwareImageTest {
    private fun image(vararg parts: String): ByteArray {
        val bytes = mutableListOf<Byte>(0xE9.toByte(), 0x05, 0x02, 0x20)
        parts.forEach { part -> part.toByteArray(Charsets.US_ASCII).forEach(bytes::add); bytes.add(0) }
        return bytes.toByteArray()
    }

    @Test fun readsMarker() {
        assertEquals("main", firmwareTargetMarker(image("junk", "SMARTCAR_FW_TARGET=main;")))
        assertEquals("node", firmwareTargetMarker(image("SMARTCAR_FW_TARGET=node;")))
    }

    @Test fun skipsScannerPrefixLiteralInsideFirmware() {
        // The firmware's own scanner stores the bare prefix followed by NUL.
        assertEquals("node", firmwareTargetMarker(image("SMARTCAR_FW_TARGET=", "SMARTCAR_FW_TARGET=node;")))
    }

    @Test fun missingMarkerIsNull() {
        assertNull(firmwareTargetMarker(image("SMARTCAR_FW_TARGET=", "no marker here")))
    }

    @Test fun mismatchMessages() {
        assertNull(firmwareTargetMismatch(image("SMARTCAR_FW_TARGET=main;"), "main"))
        assertEquals("这是副板固件，不能刷到主板", firmwareTargetMismatch(image("SMARTCAR_FW_TARGET=node;"), "main"))
        assertEquals("固件缺少板卡标记（需 1.7.0 及以上版本），已阻止刷写", firmwareTargetMismatch(image("x"), "node"))
    }
}
