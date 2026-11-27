package com.smartcar.control

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Runtime-only secret identifiers used by the smart-car app.
 *
 * Never add Huawei Cloud IAM AK/SK values as source constants. In direct mode
 * the user enters a narrowly-scoped OBS bucket credential at runtime; only
 * its AndroidKeyStore-encrypted ciphertext is persisted.
 */
enum class SmartCarSecret(val storageName: String) {
    CAR_WIFI_PASSWORD("car_wifi_password"),
    NODE_OTA_WIFI_PASSWORD("node_ota_wifi_password"),
    CONTROL_SHARED_KEY("control_shared_key"),
    OTA_SIGNER_API_TOKEN("ota_signer_api_token"),
    // OBS_* storage names keep their historical "temp" wording so credentials
    // saved by earlier builds stay readable; they now hold permanent AK/SK.
    OBS_TEMP_ACCESS_KEY("obs_temp_access_key"),
    OBS_TEMP_SECRET_KEY("obs_temp_secret_key"),
    OBS_TEMP_SECURITY_TOKEN("obs_temp_security_token"),
    OBS_TEMP_EXPIRES_AT("obs_temp_expires_at")
}

/**
 * Encrypts every value independently with AES-256-GCM. The encryption key is
 * generated inside AndroidKeyStore, is non-exportable, and is usable only by
 * this application UID. Ciphertext is stored in private SharedPreferences.
 */
class SecureSecretStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun put(secret: SmartCarSecret, value: CharArray) {
        if (value.isEmpty()) {
            remove(secret)
            return
        }
        val plaintext = String(value).toByteArray(StandardCharsets.UTF_8)
        try {
            // The key requires randomized encryption, so AndroidKeyStore must pick
            // the IV itself: passing our own IV is rejected with "Caller-provided
            // IV not permitted", which made every save fail on real devices.
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv ?: error("KeyStore did not supply a GCM IV")
            check(iv.size == GCM_IV_BYTES) { "Unexpected GCM IV length ${iv.size}" }
            cipher.updateAAD(aadFor(secret))
            val ciphertext = cipher.doFinal(plaintext)
            val packed = ByteArray(1 + iv.size + ciphertext.size)
            packed[0] = FORMAT_VERSION
            System.arraycopy(iv, 0, packed, 1, iv.size)
            System.arraycopy(ciphertext, 0, packed, 1 + iv.size, ciphertext.size)
            preferences.edit { putString(secret.storageName, Base64.encodeToString(packed, Base64.NO_WRAP)) }
            iv.fill(0)
            ciphertext.fill(0)
            packed.fill(0)
        } finally {
            plaintext.fill(0)
            value.fill('\u0000')
        }
    }

    @Synchronized
    fun get(secret: SmartCarSecret): CharArray? {
        val encoded = preferences.getString(secret.storageName, null) ?: return null
        var packed: ByteArray? = null
        var plaintext: ByteArray? = null
        return try {
            packed = Base64.decode(encoded, Base64.NO_WRAP)
            if (packed.size <= 1 + GCM_IV_BYTES || packed[0] != FORMAT_VERSION) return null
            val iv = packed.copyOfRange(1, 1 + GCM_IV_BYTES)
            val ciphertext = packed.copyOfRange(1 + GCM_IV_BYTES, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aadFor(secret))
            plaintext = cipher.doFinal(ciphertext)
            val result = String(plaintext, StandardCharsets.UTF_8).toCharArray()
            iv.fill(0)
            ciphertext.fill(0)
            result
        } catch (_: AEADBadTagException) {
            // The ciphertext or its key name was modified. Delete it instead of
            // returning untrusted data.
            remove(secret)
            null
        } catch (_: Exception) {
            null
        } finally {
            packed?.fill(0)
            plaintext?.fill(0)
        }
    }

    @Synchronized
    fun remove(secret: SmartCarSecret) {
        preferences.edit { remove(secret.storageName) }
    }

    /** Removes credentials left by the retired GitHub in-app updater. */
    fun purgeRetiredAppUpdateCredential() {
        preferences.edit { remove("github_release_read_token") }
    }

    @Synchronized
    fun clearTemporaryCloudCredentials() {
        preferences.edit {
            remove(SmartCarSecret.OTA_SIGNER_API_TOKEN.storageName)
            remove(SmartCarSecret.OBS_TEMP_ACCESS_KEY.storageName)
            remove(SmartCarSecret.OBS_TEMP_SECRET_KEY.storageName)
            remove(SmartCarSecret.OBS_TEMP_SECURITY_TOKEN.storageName)
            remove(SmartCarSecret.OBS_TEMP_EXPIRES_AT.storageName)
        }
    }

    fun contains(secret: SmartCarSecret): Boolean = preferences.contains(secret.storageName)

    private fun aadFor(secret: SmartCarSecret): ByteArray =
        "$KEY_ALIAS:${secret.storageName}".toByteArray(StandardCharsets.UTF_8)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) builder.setUnlockedDeviceRequired(true)

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(builder.build())
            generateKey()
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "smartcar.control.secrets.aes.v1"
        const val PREFERENCES_NAME = "smartcar_secure_secrets_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
        const val GCM_TAG_BITS = 128
        const val FORMAT_VERSION: Byte = 1
    }
}
