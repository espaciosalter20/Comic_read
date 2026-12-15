package com.comicreader.app.data.remote

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

data class MetronCredentials(val username: String, val password: String)

/** Servidor OPDS (Komga, Calibre-Web…) con usuario y contraseña opcionales. */
data class OpdsServer(
    val id: String,
    val name: String,
    val url: String,
    val username: String? = null,
    val password: String? = null
) {
    val hasCredentials: Boolean get() = !username.isNullOrEmpty()
}

/**
 * Guarda el usuario y la contraseña de Metron cifrados con una clave AES-GCM del
 * Android Keystore: la clave no sale del hardware seguro del teléfono y el
 * archivo de preferencias solo contiene texto cifrado. Se excluye de las copias
 * de seguridad (ver backup_rules.xml).
 */
@Singleton
class CredentialStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _metron = MutableStateFlow(load())
    val metron: StateFlow<MetronCredentials?> = _metron.asStateFlow()

    private val _googleBooksKey = MutableStateFlow(runCatching { prefs.getString(KEY_GOOGLE, null)?.let(::decrypt) }.getOrNull())
    /** Clave opcional de Google Books: sin ella se usa la cuota anónima. */
    val googleBooksKey: StateFlow<String?> = _googleBooksKey.asStateFlow()

    private val _opdsServers = MutableStateFlow(loadOpdsServers())
    /** Catálogos OPDS: la lista entera (direcciones incluidas) se guarda cifrada. */
    val opdsServers: StateFlow<List<OpdsServer>> = _opdsServers.asStateFlow()

    fun saveOpdsServer(server: OpdsServer) {
        val list = _opdsServers.value
        val updated = if (list.any { it.id == server.id }) list.map { if (it.id == server.id) server else it } else list + server
        storeOpdsServers(updated)
    }

    fun removeOpdsServer(id: String) = storeOpdsServers(_opdsServers.value.filterNot { it.id == id })

    private fun storeOpdsServers(list: List<OpdsServer>) {
        prefs.edit().apply {
            if (list.isEmpty()) remove(KEY_OPDS) else putString(KEY_OPDS, encrypt(Gson().toJson(list)))
        }.apply()
        _opdsServers.value = list
    }

    private fun loadOpdsServers(): List<OpdsServer> = runCatching {
        val json = prefs.getString(KEY_OPDS, null)?.let(::decrypt) ?: return emptyList()
        Gson().fromJson<List<OpdsServer>>(json, object : TypeToken<List<OpdsServer>>() {}.type).orEmpty()
    }.getOrDefault(emptyList())

    fun saveGoogleBooksKey(key: String?) {
        val clean = key?.trim()?.takeIf { it.isNotEmpty() }
        prefs.edit().apply {
            if (clean == null) remove(KEY_GOOGLE) else putString(KEY_GOOGLE, encrypt(clean))
        }.apply()
        _googleBooksKey.value = clean
    }

    fun saveMetron(credentials: MetronCredentials) {
        prefs.edit()
            .putString(KEY_USER, encrypt(credentials.username))
            .putString(KEY_PASS, encrypt(credentials.password))
            .apply()
        _metron.value = credentials
    }

    fun clearMetron() {
        prefs.edit().remove(KEY_USER).remove(KEY_PASS).apply()
        _metron.value = null
    }

    private fun load(): MetronCredentials? = runCatching {
        val user = prefs.getString(KEY_USER, null)?.let(::decrypt) ?: return null
        val pass = prefs.getString(KEY_PASS, null)?.let(::decrypt) ?: return null
        MetronCredentials(user, pass)
    }.getOrNull()

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val iv = bytes.copyOfRange(0, IV_SIZE)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        }
        return String(cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE), Charsets.UTF_8)
    }

    private companion object {
        const val PREFS = "secure_credentials"
        const val KEY_USER = "metron_user"
        const val KEY_PASS = "metron_pass"
        const val KEY_GOOGLE = "google_books_key"
        const val KEY_OPDS = "opds_servers"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "comicverse_credentials"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}
