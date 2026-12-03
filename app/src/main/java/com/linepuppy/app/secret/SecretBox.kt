package com.linepuppy.app.secret

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Marker used whenever a secret value has to be rendered in a log, a
 * `toString()` or an error message. Never print the real value.
 */
const val MASKED_SECRET: String = "***"

/**
 * v1.5.3 hardening: AES-256/GCM encryption for short-lived secrets
 * (currently the OpenAI-compatible API key).
 *
 * Design notes:
 *  - The AES key is generated inside the **Android Keystore** and is not
 *    exportable: it never leaves the keystore daemon / TEE. A dump of the app
 *    sandbox (adb backup, root access, stolen device) therefore only yields
 *    ciphertext.
 *  - Stored payload format: `base64( iv || ciphertext || gcmTag )` with a
 *    12-byte IV and a 128-bit authentication tag.
 *  - **Failure policy**: every error path (missing key, key invalidated after
 *    a lock-screen change, corrupted payload, ciphertext restored from a
 *    backup onto a different device) degrades to an empty string. The app
 *    must never crash because a secret could not be read - the user simply
 *    re-enters the API key.
 *
 * The Keystore API is an Android framework API and cannot be exercised by
 * plain JVM unit tests; it is covered manually / on-device only.
 */
object SecretBox {

    private const val TAG = "SecretBox"

    /** Keystore alias; the key survives app updates but never leaves the device. */
    const val KEY_ALIAS: String = "line_puppy_api_key"

    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val KEY_SIZE_BITS = 256

    /**
     * Encrypts [plainText] and returns `base64(iv || ciphertext)`.
     * Returns an empty string when the input is empty or when the Keystore
     * refuses to produce a key (fail closed - we never fall back to storing
     * the plaintext).
     */
    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, obtainKey())
            val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(cipher.iv + ciphertext, Base64.NO_WRAP)
        } catch (e: Exception) {
            // Includes KeyPermanentlyInvalidatedException / ProviderException.
            Log.w(TAG, "Unable to encrypt secret with the Android Keystore", e)
            ""
        }
    }

    /**
     * Decrypts a payload produced by [encrypt].
     * Returns an empty string for any failure (see the failure policy above)
     * instead of throwing.
     */
    fun decrypt(encodedPayload: String): String {
        if (encodedPayload.isEmpty()) return ""
        return try {
            val payload = Base64.decode(encodedPayload, Base64.DEFAULT)
            if (payload.size <= GCM_IV_BYTES) {
                Log.w(TAG, "Encrypted payload is too short, treating it as lost")
                return ""
            }
            val iv = payload.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = payload.copyOfRange(GCM_IV_BYTES, payload.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, obtainKey(), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (e: Exception) {
            // Corrupted payload, invalidated key, or a ciphertext that was
            // restored from a backup onto a device with a different key.
            Log.w(TAG, "Unable to decrypt secret, falling back to an empty value", e)
            ""
        }
    }

    /** Returns the (lazily created) non-exportable AES key from the Keystore. */
    private fun obtainKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        return generator.generateKey()
    }
}
