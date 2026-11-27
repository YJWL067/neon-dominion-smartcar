package com.smartcar.control

import org.junit.Assert.assertEquals
import org.junit.Test

class ControlFrameAuthenticatorTest {
    @Test fun hmacIsStableAndNonceBound() {
        val first = signControlFrame("1:2:-60:0:0:0:false", "secret".toCharArray(), "abc")
        val second = signControlFrame("1:2:-60:0:0:0:false", "secret".toCharArray(), "abc")
        assertEquals(first, second)
        assertEquals(64, first.length)
        assert(first != signControlFrame("1:2:-60:0:0:0:false", "secret".toCharArray(), "xyz"))
    }

    @Test fun canonicalMatchesFirmwareFormat() {
        // Must equal the snprintf("%lu:%lld:%ld:%ld:%ld:%ld:%s:%s") string built
        // by SmartCarMain/protocol.cpp parseCommand().
        assertEquals(
            "123456:7:-60:15:0:0:false:true",
            controlFrameCanonical(123456, 7L, -60, 15, 0, 0, emergencyStop = false, estopRelease = true)
        )
    }

    @Test fun actionCanonicalMatchesFirmwareFormat() {
        // authorizeActionFrame() in SmartCarMain.ino: snprintf("action:%s:%lu:%lld").
        assertEquals("action:node_ota_ap:123456:8", actionFrameCanonical("node_ota_ap", 123456, 8L))
    }

    @Test fun hmacMatchesReferenceVector() {
        // Reference computed independently with OpenSSL:
        // printf '%s' '<nonce>|<canonical>' | openssl dgst -sha256 -hmac 0123456789abcdef
        val canonical = controlFrameCanonical(123456, 7L, -60, 15, 0, 0, emergencyStop = false, estopRelease = true)
        assertEquals(
            "248a9cd3f81b3a1ba886b215f216539f95f599c09af97b5c40c021fc33a0f619",
            signControlFrame(canonical, "0123456789abcdef".toCharArray(), "00112233445566778899aabbccddeeff")
        )
    }
}
