package com.twitchnitro.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.nitroVaultDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "twitch_nitro_secure_vault",
)

@Immutable
data class StoredCredentials(
    val clientId: String,
    val accessToken: String,
    val refreshToken: String?,
    val userId: String,
    val login: String,
    val displayName: String,
)

@Immutable
data class PendingPkceState(
    val clientId: String,
    val codeVerifier: String,
    val state: String,
    val redirectUri: String,
)

internal fun encodePendingPkce(state: PendingPkceState): String {
    val parts = listOf(state.clientId, state.codeVerifier, state.state, state.redirectUri)
    return parts.joinToString(separator = "") { "${it.length}:$it" }
}

internal fun decodePendingPkce(raw: String): PendingPkceState? {
    val values = ArrayList<String>(4)
    var idx = 0
    repeat(4) {
        val colon = raw.indexOf(':', idx)
        if (colon <= idx) return null
        val len = raw.substring(idx, colon).toIntOrNull() ?: return null
        if (len < 0) return null
        val start = colon + 1
        val end = start + len
        if (end > raw.length) return null
        values.add(raw.substring(start, end))
        idx = end
    }
    if (idx != raw.length) return null
    return PendingPkceState(
        clientId = values[0],
        codeVerifier = values[1],
        state = values[2],
        redirectUri = values[3],
    )
}

/**
 * Encrypted token vault using Jetpack DataStore + Android Keystore AES-256-GCM.
 * Excluded from Android cloud backup & D2D transfer via data_extraction_rules.xml.
 * Automatically resets vault and recreates key if Android Keystore invalidates the key.
 */
class SecureTokenStore(context: Context) {
    private val dataStore = context.applicationContext.nitroVaultDataStore

    private val safeDataFlow: Flow<Preferences> = dataStore.data.catch { err ->
        if (err is IOException) {
            emit(emptyPreferences())
        } else {
            throw err
        }
    }

    val credentialsFlow: Flow<StoredCredentials?> = safeDataFlow.map { prefs ->
        decodeOrReset(prefs)
    }

    suspend fun loadCredentials(): StoredCredentials? =
        decodeOrReset(safeDataFlow.first())

    suspend fun saveCredentials(creds: StoredCredentials) {
        try {
            writeEncryptedCredentials(creds)
        } catch (_: GeneralSecurityException) {
            // Key invalidated (e.g. lockscreen/keystore reset): recreate key and retry once.
            resetKeystoreAlias()
            writeEncryptedCredentials(creds)
        }
    }

    private suspend fun writeEncryptedCredentials(creds: StoredCredentials) {
        dataStore.edit { prefs ->
            prefs[KEY_CLIENT_ID] = encrypt(creds.clientId)
            prefs[KEY_CLIENT_ID_HINT] = encrypt(creds.clientId)
            prefs[KEY_ACCESS_TOKEN] = encrypt(creds.accessToken)
            if (creds.refreshToken != null) {
                prefs[KEY_REFRESH_TOKEN] = encrypt(creds.refreshToken)
            } else {
                prefs.remove(KEY_REFRESH_TOKEN)
            }
            prefs[KEY_USER_ID] = encrypt(creds.userId)
            prefs[KEY_LOGIN] = encrypt(creds.login)
            prefs[KEY_DISPLAY_NAME] = encrypt(creds.displayName)
        }
    }

    suspend fun saveClientIdHint(clientId: String) {
        val trimmed = clientId.trim()
        if (trimmed.isEmpty()) return
        try {
            dataStore.edit { prefs -> prefs[KEY_CLIENT_ID_HINT] = encrypt(trimmed) }
        } catch (_: GeneralSecurityException) {
            resetKeystoreAlias()
            dataStore.edit { prefs -> prefs[KEY_CLIENT_ID_HINT] = encrypt(trimmed) }
        }
    }

    suspend fun loadClientIdHint(): String {
        val prefs = safeDataFlow.first()
        val encoded = prefs[KEY_CLIENT_ID_HINT] ?: return ""
        return try {
            decrypt(encoded)
        } catch (_: Throwable) {
            clearAllCorrupted()
            ""
        }
    }

    suspend fun savePendingPkce(state: PendingPkceState) {
        val payload = encodePendingPkce(state)
        try {
            dataStore.edit { prefs -> prefs[KEY_PENDING_PKCE] = encrypt(payload) }
        } catch (_: GeneralSecurityException) {
            resetKeystoreAlias()
            dataStore.edit { prefs -> prefs[KEY_PENDING_PKCE] = encrypt(payload) }
        }
    }

    suspend fun loadPendingPkce(): PendingPkceState? {
        val prefs = safeDataFlow.first()
        val encoded = prefs[KEY_PENDING_PKCE] ?: return null
        return try {
            val decoded = decodePendingPkce(decrypt(encoded))
            if (decoded == null) {
                clearPendingPkce()
            }
            decoded
        } catch (_: Throwable) {
            suspendRunCatching { clearPendingPkce() }
            null
        }
    }

    suspend fun clearPendingPkce() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PENDING_PKCE)
        }
    }

    suspend fun clearSession() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ACCESS_TOKEN)
            prefs.remove(KEY_REFRESH_TOKEN)
            prefs.remove(KEY_USER_ID)
            prefs.remove(KEY_LOGIN)
            prefs.remove(KEY_DISPLAY_NAME)
            prefs.remove(KEY_PENDING_PKCE)
        }
    }

    private suspend fun decodeOrReset(prefs: Preferences): StoredCredentials? {
        val hasAnySessionField = prefs[KEY_ACCESS_TOKEN] != null || prefs[KEY_CLIENT_ID] != null
        if (!hasAnySessionField) return null

        return try {
            val clientId = decrypt(prefs[KEY_CLIENT_ID] ?: return null)
            val accessToken = decrypt(prefs[KEY_ACCESS_TOKEN] ?: return null)
            val refreshToken = prefs[KEY_REFRESH_TOKEN]?.let(::decrypt)
            val userId = decrypt(prefs[KEY_USER_ID] ?: return null)
            val login = decrypt(prefs[KEY_LOGIN] ?: return null)
            val displayName = decrypt(prefs[KEY_DISPLAY_NAME] ?: return null)
            StoredCredentials(
                clientId = clientId,
                accessToken = accessToken,
                refreshToken = refreshToken,
                userId = userId,
                login = login,
                displayName = displayName,
            )
        } catch (_: Throwable) {
            clearAllCorrupted()
            null
        }
    }

    private suspend fun clearAllCorrupted() {
        suspendRunCatching { dataStore.edit { it.clear() } }
        resetKeystoreAlias()
    }

    private fun resetKeystoreAlias() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) {
                ks.deleteEntry(KEY_ALIAS)
            }
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertext.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertext, 0, combined, iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > GCM_IV_LENGTH) { "Invalid encrypted payload" }
        val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
        val ciphertext = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "twitch_nitro_oauth_aes256"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128

        private val KEY_CLIENT_ID = stringPreferencesKey("enc_client_id")
        private val KEY_CLIENT_ID_HINT = stringPreferencesKey("enc_client_id_hint")
        private val KEY_ACCESS_TOKEN = stringPreferencesKey("enc_access_token")
        private val KEY_REFRESH_TOKEN = stringPreferencesKey("enc_refresh_token")
        private val KEY_USER_ID = stringPreferencesKey("enc_user_id")
        private val KEY_LOGIN = stringPreferencesKey("enc_login")
        private val KEY_DISPLAY_NAME = stringPreferencesKey("enc_display_name")
        private val KEY_PENDING_PKCE = stringPreferencesKey("enc_pending_pkce")
    }
}
