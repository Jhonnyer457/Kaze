package com.kaze.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebStorage
import com.kaze.app.engine.Profile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

sealed interface Who {
    data object Guest : Who
    data class Member(val profile: Profile) : Who
}

/** The one Google sign-in for both sides. The session is encrypted with a key that never leaves the phone's Keystore. */
object Account {
    private const val KEY = "bloodytube-session"
    private lateinit var app: Context
    @Volatile var cookie: String = ""; private set
    private val whoNow = MutableStateFlow<Who>(Who.Guest)
    val who: StateFlow<Who> = whoNow
    val signedIn: Boolean get() = cookie.isNotEmpty()

    private val prefs get() = app.getSharedPreferences("account", Context.MODE_PRIVATE)

    fun open(context: Context) {
        app = context.applicationContext
        cookie = runCatching { unlock(prefs.getString("session", null)) }.getOrNull().orEmpty()
        if (signedIn) whoNow.value = Who.Member(Profile(prefs.getString("name", "").orEmpty(), prefs.getString("handle", "").orEmpty(), prefs.getString("photo", "").orEmpty()))
    }

    /** Called by the sign-in page once Google hands over to YouTube. Returns false while the session is not complete yet. */
    fun take(cookies: String?): Boolean {
        if (cookies == null || cookies.split(";").none { it.trim().startsWith("SAPISID=") }) return false
        val locked = lock(cookies)
        cookie = cookies
        prefs.edit().putString("session", locked).apply()
        whoNow.value = Who.Member(Profile())
        return true
    }

    suspend fun refresh() {
        val asked = cookie
        if (asked.isEmpty()) return
        val p = runCatching { YouTube.profile() }.getOrNull() ?: return
        if (cookie != asked) return
        prefs.edit().putString("name", p.name).putString("handle", p.handle).putString("photo", p.photo).apply()
        whoNow.value = Who.Member(p)
    }

    fun signOut() {
        cookie = ""
        prefs.edit().clear().apply()
        CookieManager.getInstance().removeAllCookies(null)
        WebStorage.getInstance().deleteAllData()
        whoNow.value = Who.Guest
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun lock(text: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun unlock(saved: String?): String? {
        val raw = Base64.decode(saved ?: return null, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12)) }
        return String(c.doFinal(raw, 12, raw.size - 12))
    }
}
