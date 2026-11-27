package com.smartcar.control

/** Non-secret Huawei Cloud OBS addressing information. */
object ObsConfig {
    // ===== 已配置：OBS 基础地址（非密钥，可安全编入 APP） =====
    const val REGION = "cn-south-4"
    const val BUCKET_NAME = "carcontroller-telemetry"
    const val ENDPOINT = "obs.cn-south-4.myhuaweicloud.com"
    const val BUCKET_HOST = "carcontroller-telemetry.obs.cn-south-4.myhuaweicloud.com"

    // OBS AK/SK (permanent IAM credentials) are entered in the APP at runtime and
    // encrypted by AndroidKeyStore. They must never be generated into BuildConfig
    // or the APK. Use an IAM user limited to this bucket's firmware prefix.

    // 可选高级兼容入口；直接 OBS 模式保持为空。
    const val MANIFEST_SERVICE_URL = ""

    // ===== 固件对象路径 =====
    const val FIRMWARE_ROOT_OBJECT = "智能车固件"
    const val MAIN_MANIFEST_OBJECT = "智能车固件/main/manifest.json"
    const val NODE_MANIFEST_OBJECT = "智能车固件/node/manifest.json"
    const val SIGNED_URL_EXPIRES_SECONDS = 600

    fun firmwarePrefix(target: String): String = "$FIRMWARE_ROOT_OBJECT/$target/"

    fun unsignedObjectUrl(objectKey: String): String =
        "https://$BUCKET_HOST/${objectKey.trimStart('/')}"
}
