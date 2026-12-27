package com.example.ntuschedule.portal

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.example.ntuschedule.dataStore
import com.example.ntuschedule.clearExamCache
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

enum class LoginStatus { LOADING, EMPTY, ENABLED, PAUSED, UNAVAILABLE }

/** Adapted from EcoCheck. Only the university password form receives the decrypted message. */
class LoginVault internal constructor(
    private val store: DataStore<Preferences>,
    private val alias: String,
    internal val onAuthentication: () -> Unit = {}
) {
    constructor(context: Context, onAuthentication: () -> Unit) :
        this(context.applicationContext.dataStore, "ntu_schedule_login_v1", onAuthentication)

    private val data = stringPreferencesKey("school_login_encrypted_v1")
    private val enabled = booleanPreferencesKey("school_login_enabled")
    private val oldUser = stringPreferencesKey("user_id")
    private val oldPassword = stringPreferencesKey("user_password")
    private val state = MutableStateFlow(LoginStatus.LOADING)
    val status = state.asStateFlow()
    private val lock = Mutex()

    private suspend fun change(block: (MutablePreferences) -> Unit): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val prefs = store.edit(block)
                state.value = when {
                    !prefs.contains(data) -> LoginStatus.EMPTY
                    prefs[enabled] == true -> LoginStatus.ENABLED
                    else -> LoginStatus.PAUSED
                }
                true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                state.value = LoginStatus.UNAVAILABLE
                false
            }
        }
    }

    suspend fun initialize() {
        var failed = false
        change { prefs ->
            val user = prefs.remove(oldUser).orEmpty()
            val password = prefs.remove(oldPassword).orEmpty()
            if (!prefs.contains(data) && user.isNotBlank() && password.isNotEmpty()) {
                // v1 saved credentials without a switch. Require opt-in before filling.
                try {
                    prefs[data] = seal(user, password)
                    prefs[enabled] = false
                } catch (_: Exception) {
                    failed = true
                }
            }
        }
        if (failed) state.value = LoginStatus.UNAVAILABLE
    }

    suspend fun save(user: String, password: String) = change {
        require(user.isNotBlank() && password.isNotEmpty())
        it[data] = seal(user.trim(), password)
        it.clearExamCache()
        it[enabled] = true
    }

    suspend fun setEnabled(value: Boolean) = change { it[enabled] = value && it.contains(data) }

    suspend fun clearSession() = change {
        it.clearExamCache()
        it[enabled] = false
    }

    suspend fun forget() = change {
        it.clearExamCache()
        it.remove(data)
        it.remove(enabled)
        it.remove(oldUser)
        it.remove(oldPassword)
        runCatching { keyStore().deleteEntry(alias) }
    }

    internal suspend fun payloadForLogin(): String? = withContext(Dispatchers.IO) {
        lock.withLock {
            val prefs = store.data.first()
            if (status.value != LoginStatus.ENABLED || prefs[enabled] != true) return@withLock null
            try {
                val encrypted = Base64.decode(checkNotNull(prefs[data]), Base64.NO_WRAP)
                require(encrypted.size >= IV_LENGTH + 16)
                val key = keyStore().getKey(alias, null) as SecretKey
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, encrypted, 0, IV_LENGTH))
                val bytes = cipher.doFinal(encrypted, IV_LENGTH, encrypted.size - IV_LENGTH)
                try { bytes.decodeToString() } finally { bytes.fill(0) }
            } catch (_: Exception) {
                state.value = LoginStatus.UNAVAILABLE
                null
            }
        }
    }

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun seal(user: String, password: String): String {
        val key = keyStore().getKey(alias, null) as? SecretKey ?: run {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build()
            )
            generator.generateKey()
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_LENGTH)
        val bytes = JSONArray().put(user).put(password).toString().encodeToByteArray()
        return try {
            Base64.encodeToString(cipher.iv + cipher.doFinal(bytes), Base64.NO_WRAP)
        } finally { bytes.fill(0) }
    }

    private companion object {
        const val IV_LENGTH = 12
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
