package com.smartcar.control

import java.nio.CharBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signed control-frame string (control protocol v3). The main-board firmware
 * rebuilds this exact string from the received JSON in protocol.cpp, so the
 * field order and number/boolean formatting must never change on one side only.
 */
fun controlFrameCanonical(
    sessionId: Int,
    sequence: Long,
    vx: Int,
    vy: Int,
    buzzer: Int,
    mode: Int,
    emergencyStop: Boolean,
    estopRelease: Boolean
): String = "$sessionId:$sequence:$vx:$vy:$buzzer:$mode:$emergencyStop:$estopRelease"

/** Signed string for an action frame; mirrors authorizeActionFrame() in SmartCarMain.ino. */
fun actionFrameCanonical(action: String, sessionId: Int, sequence: Long): String =
    "action:$action:$sessionId:$sequence"

/** Signed string for an OTA upload; the main board checks HMAC(key, nonce + "|ota"). */
const val OTA_AUTH_CANONICAL = "ota"

fun signControlFrame(canonicalPayload: String, sharedKey: CharArray, nonce: String): String {
    require(sharedKey.isNotEmpty()) { "控制密钥为空" }
    val encodedKey = Charsets.UTF_8.encode(CharBuffer.wrap(sharedKey))
    val keyBytes = ByteArray(encodedKey.remaining()).also(encodedKey::get)
    return try {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(keyBytes, "HmacSHA256"))
        val digest = mac.doFinal("$nonce|$canonicalPayload".toByteArray(Charsets.UTF_8))
        val digits = "0123456789abcdef"
        buildString(digest.size * 2) {
            digest.forEach { byte ->
                val value = byte.toInt() and 0xff
                append(digits[value ushr 4])
                append(digits[value and 0x0f])
            }
        }.also { digest.fill(0) }
    } finally {
        keyBytes.fill(0)
        if (encodedKey.hasArray()) encodedKey.array().fill(0)
    }
}
