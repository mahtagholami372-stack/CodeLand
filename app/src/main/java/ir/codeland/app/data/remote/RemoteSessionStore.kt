package ir.codeland.app.data.remote

import android.content.Context
import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores the installation identity and encrypted backend credentials.
 *
 * Device ID and user ID are identifiers, not authentication secrets.
 * The bearer token is encrypted with an Android Keystore AES-GCM key.
 */
class RemoteSessionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        "codeland_remote_session",
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun getOrCreateDeviceId(): String {
        val existing = prefs.getString(KEY_DEVICE_ID, null)
        if (!existing.isNullOrBlank()) return existing

        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, created).apply()
        return created
    }

    fun saveUserId(userId: String) {
        prefs.edit().putString(KEY_USER_ID, userId).apply()
    }

    fun getUserId(): String? =
        prefs.getString(KEY_USER_ID, null)

    /**
     * Encrypt and persist a bearer token.
     */
    @Synchronized
    fun saveToken(token: String, expiresAt: String? = null) {
        require(token.isNotBlank()) { "Token must not be blank." }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())

        val encryptedBytes = cipher.doFinal(token.toByteArray(Charsets.UTF_8))

        prefs.edit()
            .putString(KEY_TOKEN_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_TOKEN_VALUE, Base64.encodeToString(encryptedBytes, Base64.NO_WRAP))
            .putString(KEY_TOKEN_EXPIRES_AT, expiresAt)
            .apply()
    }

    /**
     * Decrypt the stored bearer token.
     *
     * If the encrypted value cannot be recovered (for example, after an
     * Android Keystore key reset), remove the unusable credential.
     */
    @Synchronized
    fun getToken(): String? {
        val encryptedValue = prefs.getString(KEY_TOKEN_VALUE, null) ?: return null
        val encodedIv = prefs.getString(KEY_TOKEN_IV, null) ?: run {
            clearToken()
            return null
        }

        return try {
            val iv = Base64.decode(encodedIv, Base64.NO_WRAP)
            val encryptedBytes = Base64.decode(encryptedValue, Base64.NO_WRAP)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            )

            String(cipher.doFinal(encryptedBytes), Charsets.UTF_8)
                .takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            clearToken()
            null
        }
    }

    fun getTokenExpiresAt(): String? =
        prefs.getString(KEY_TOKEN_EXPIRES_AT, null)

    @Synchronized
    fun clearToken() {
        prefs.edit()
            .remove(KEY_TOKEN_VALUE)
            .remove(KEY_TOKEN_IV)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .apply()
    }

    /**
     * Clear authentication identity while preserving the installation ID.
     */
    @Synchronized
    fun clearSession() {
        prefs.edit()
            .remove(KEY_USER_ID)
            .remove(KEY_TOKEN_VALUE)
            .remove(KEY_TOKEN_IV)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .apply()
    }

    /**
     * Store the guest recovery secret encrypted with the same Android Keystore
     * AES-GCM key used by the existing Bearer token. The deviceId binding is
     * stored separately so a stale secret cannot be used for another install.
     */
    @Synchronized
    fun saveRecoveryToken(deviceId: String, recoveryToken: String) {
        require(deviceId.isNotBlank()) { "Device ID must not be blank." }
        require(recoveryToken.isNotBlank()) { "Recovery token must not be blank." }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encryptedBytes = cipher.doFinal(recoveryToken.trim().toByteArray(Charsets.UTF_8))

        prefs.edit()
            .putString(KEY_RECOVERY_DEVICE_ID, deviceId)
            .putString(KEY_RECOVERY_TOKEN_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(KEY_RECOVERY_TOKEN_VALUE, Base64.encodeToString(encryptedBytes, Base64.NO_WRAP))
            .putBoolean(KEY_RECOVERY_BOUND, true)
            .apply()
    }

    /** Read the recovery token only for the same stable installation deviceId. */
    @Synchronized
    fun getRecoveryToken(deviceId: String): String? {
        if (deviceId.isBlank() || prefs.getString(KEY_RECOVERY_DEVICE_ID, null) != deviceId) {
            return null
        }
        val encryptedValue = prefs.getString(KEY_RECOVERY_TOKEN_VALUE, null) ?: return null
        val encodedIv = prefs.getString(KEY_RECOVERY_TOKEN_IV, null) ?: run {
            clearRecoveryToken(deviceId)
            return null
        }

        return try {
            val iv = Base64.decode(encodedIv, Base64.NO_WRAP)
            val encryptedBytes = Base64.decode(encryptedValue, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
            )
            String(cipher.doFinal(encryptedBytes), Charsets.UTF_8).takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            clearRecoveryToken(deviceId)
            null
        }
    }

    @Synchronized
    fun isGuestRecoveryBound(deviceId: String): Boolean =
        deviceId.isNotBlank() &&
            prefs.getString(KEY_RECOVERY_DEVICE_ID, null) == deviceId &&
            prefs.getBoolean(KEY_RECOVERY_BOUND, false)

    @Synchronized
    fun markGuestRecoveryBound(deviceId: String, bound: Boolean) {
        if (deviceId.isBlank()) return
        prefs.edit()
            .putString(KEY_RECOVERY_DEVICE_ID, deviceId)
            .putBoolean(KEY_RECOVERY_BOUND, bound)
            .apply()
    }

    @Synchronized
    fun clearRecoveryToken(deviceId: String) {
        if (deviceId.isNotBlank() && prefs.getString(KEY_RECOVERY_DEVICE_ID, null) != deviceId) return
        prefs.edit()
            .remove(KEY_RECOVERY_TOKEN_VALUE)
            .remove(KEY_RECOVERY_TOKEN_IV)
            .remove(KEY_RECOVERY_BOUND)
            .remove(KEY_RECOVERY_DEVICE_ID)
            .apply()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)

        val existingKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existingKey != null) return existingKey

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )

        val keySpec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(keySpec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "codeland_session_aes_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128

        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_TOKEN_VALUE = "encrypted_token"
        private const val KEY_TOKEN_IV = "token_iv"
        private const val KEY_TOKEN_EXPIRES_AT = "token_expires_at"
        private const val KEY_RECOVERY_DEVICE_ID = "guest_recovery_device_id"
        private const val KEY_RECOVERY_TOKEN_VALUE = "encrypted_guest_recovery_token"
        private const val KEY_RECOVERY_TOKEN_IV = "guest_recovery_token_iv"
        private const val KEY_RECOVERY_BOUND = "guest_recovery_bound"
    }
}
