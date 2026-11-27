package com.smartcar.control

import android.content.Context

data class ObsRuntimeCredentials(
    val accessKeyId: CharArray,
    val secretAccessKey: CharArray,
    val securityToken: CharArray?
) {
    fun clear() {
        accessKeyId.fill('\u0000')
        secretAccessKey.fill('\u0000')
        securityToken?.fill('\u0000')
    }
}

class ObsCredentialStore(context: Context) {
    private val secrets = SecureSecretStore(context.applicationContext)

    fun isConfigured(): Boolean = runCatching {
        load().also(ObsRuntimeCredentials::clear)
        true
    }.getOrDefault(false)

    fun save(accessKeyId: CharArray, secretAccessKey: CharArray, securityToken: CharArray?) {
        require(accessKeyId.isNotEmpty() && secretAccessKey.isNotEmpty()) { "AK/SK不能为空" }
        secrets.put(SmartCarSecret.OBS_TEMP_ACCESS_KEY, accessKeyId)
        secrets.put(SmartCarSecret.OBS_TEMP_SECRET_KEY, secretAccessKey)
        if (securityToken == null || securityToken.isEmpty()) {
            secrets.remove(SmartCarSecret.OBS_TEMP_SECURITY_TOKEN)
        } else {
            secrets.put(SmartCarSecret.OBS_TEMP_SECURITY_TOKEN, securityToken)
        }
    }

    fun load(): ObsRuntimeCredentials {
        val ak = secrets.get(SmartCarSecret.OBS_TEMP_ACCESS_KEY) ?: error("OBS AK未配置")
        val sk = secrets.get(SmartCarSecret.OBS_TEMP_SECRET_KEY) ?: run {
            ak.fill('\u0000')
            error("OBS SK未配置")
        }
        return ObsRuntimeCredentials(ak, sk, secrets.get(SmartCarSecret.OBS_TEMP_SECURITY_TOKEN))
    }

    fun clear() = secrets.clearTemporaryCloudCredentials()
}
