package com.smartcar.control

private val FIRMWARE_TARGET_PREFIX = "SMARTCAR_FW_TARGET=".toByteArray(Charsets.US_ASCII)

/**
 * Returns the board an ESP32 image was built for, from the
 * "SMARTCAR_FW_TARGET=<board>;" marker every firmware since 1.7.0 embeds
 * (kSmartCarFirmwareTarget in SmartCarMain.ino / GpsImuNode.ino), or null if
 * the image has none. The first 0xE9 byte only proves "some ESP32 image"; a
 * node image flashed to the main board boots, marks itself valid and leaves
 * the board recoverable only over USB.
 */
fun firmwareTargetMarker(image: ByteArray): String? {
    val prefix = FIRMWARE_TARGET_PREFIX
    var start = 0
    while (start <= image.size - prefix.size) {
        var matches = true
        for (offset in prefix.indices) {
            if (image[start + offset] != prefix[offset]) {
                matches = false
                break
            }
        }
        if (matches) {
            val name = StringBuilder()
            var index = start + prefix.size
            while (index < image.size && name.length < 15) {
                val byte = image[index].toInt()
                if (byte == ';'.code) {
                    if (name.isNotEmpty()) return name.toString()
                    break
                }
                // Anything else (e.g. the firmware's own scanner prefix literal,
                // followed by NUL) is not a marker; keep searching.
                if (byte !in '0'.code..'9'.code && byte !in 'a'.code..'z'.code && byte !in 'A'.code..'Z'.code) break
                name.append(byte.toChar())
                index++
            }
        }
        start++
    }
    return null
}

fun firmwareBoardLabel(target: String?): String = when (target) {
    "main" -> "主板"
    "node" -> "副板"
    else -> "未知板卡"
}

/** Null when the image may be flashed to [target]; otherwise a user-facing reason. */
fun firmwareTargetMismatch(image: ByteArray, target: String): String? {
    val marker = firmwareTargetMarker(image)
    return when {
        marker == null -> "固件缺少板卡标记（需 1.7.0 及以上版本），已阻止刷写"
        marker != target -> "这是${firmwareBoardLabel(marker)}固件，不能刷到${firmwareBoardLabel(target)}"
        else -> null
    }
}
