package com.anasjumabay.lokey.core.secure

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.anasjumabay.lokey.core.crypto.CryptoService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

/**
 * EncryptedSharedPreferences для токенов, счётчиков и ключа хранилища.
 * Секреты кейсов для биометрии завёрнуты ключом Android Keystore, который требует аутентификации пользователя
 * (BIOMETRIC_STRONG): запись открытым ключом идёт без запроса, чтение — только через BiometricPrompt.
 *
 * @param bypassBiometrics debug+моки: секреты лежат в EncryptedSharedPreferences без Keystore-обёртки и без запроса.
 */
class AndroidSecureStore(
    context: Context,
    private val gate: BiometricGate,
    private val bypassBiometrics: Boolean = false,
    fileName: String = "lokey_secure",
) : SecureStore {
    private val prefs: SharedPreferences = openPrefs(context.applicationContext, fileName)

    /** true — зашифрованное хранилище не открылось, данные живут только в памяти (до перезапуска). */
    val isDegraded: Boolean get() = prefs is MemoryPrefs

    /** Создаёт RSA-ключ Keystore заранее, вне главного потока. */
    suspend fun warmUp() {
        if (bypassBiometrics) return
        withContext(Dispatchers.IO) { runCatching { publicKey() } }
    }

    private fun b64(d: ByteArray) = Base64.encodeToString(d, Base64.NO_WRAP)
    private fun unb64(s: String) = Base64.decode(s, Base64.NO_WRAP)

    override fun read(name: String): ByteArray? = prefs.getString("kv.$name", null)?.let { unb64(it) }
    override fun write(name: String, data: ByteArray) { prefs.edit().putString("kv.$name", b64(data)).apply() }
    override fun writeDurable(name: String, data: ByteArray): Boolean =
        try { prefs.edit().putString("kv.$name", b64(data)).commit() } catch (_: Exception) { false }
    override fun delete(name: String) { prefs.edit().remove("kv.$name").apply() }

    @Synchronized
    override fun vaultKey(accountID: String): ByteArray {
        val name = "vault.key.$accountID"
        read(name)?.let { if (it.size == 32) return it }
        val k = CryptoService.randomBytes(32)
        write(name, k)
        return k
    }

    private fun secretName(id: String) = "case.secret.$id"
    override fun hasCaseSecret(caseID: String) = read(secretName(caseID)) != null
    override fun removeCaseSecret(caseID: String) = delete(secretName(caseID))

    override suspend fun putCaseSecret(caseID: String, secret: ByteArray): Boolean {
        if (bypassBiometrics) { write(secretName(caseID), secret); return true }
        return withContext(Dispatchers.IO) {
            try {
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, publicKey(), OAEP)
                write(secretName(caseID), cipher.doFinal(secret))
                true
            } catch (e: Exception) {
                false
            }
        }
    }

    override suspend fun getCaseSecret(caseID: String, reason: String, quick: Boolean): ByteArray? {
        val stored = read(secretName(caseID)) ?: return null
        if (bypassBiometrics) {
            if (!quick) delay(900)
            return stored
        }
        return try {
            val cipher = withContext(Dispatchers.IO) {
                val priv = keyStore().getKey(ALIAS, null) as? PrivateKey ?: return@withContext null
                Cipher.getInstance(TRANSFORMATION).also { it.init(Cipher.DECRYPT_MODE, priv, OAEP) }
            } ?: return null
            val authorized = gate.authorize(reason, cipher) ?: return null
            withContext(Dispatchers.IO) { authorized.doFinal(stored) }
        } catch (e: KeyPermanentlyInvalidatedException) {
            // Добавили новый отпечаток/лицо: ключ недействителен. Секрет заново сохранится после открытия кейса ключом.
            // Остальные секреты обёрнуты тем же ключом и тоже нечитаемы: удаляем все.
            withContext(Dispatchers.IO) { runCatching { keyStore().deleteEntry(ALIAS) } }
            removeAllCaseSecrets()
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun removeAllCaseSecrets() {
        val e = prefs.edit()
        prefs.all.keys.filter { it.startsWith("kv.case.secret.") }.forEach { e.remove(it) }
        e.apply()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Synchronized
    private fun publicKey(): java.security.PublicKey {
        val ks = keyStore()
        if (!ks.containsAlias(ALIAS)) generateKeyPair()
        val pub = ks.getCertificate(ALIAS).publicKey
        // Ключ Keystore нельзя использовать напрямую для шифрования без аутентификации — пересобираем «обычный» открытый ключ.
        return KeyFactory.getInstance(pub.algorithm).generatePublic(X509EncodedKeySpec(pub.encoded))
    }

    private fun generateKeyPair() {
        val b = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(2048)
            .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
            .setUserAuthenticationRequired(true)
        if (Build.VERSION.SDK_INT >= 30) {
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            b.setUserAuthenticationValidityDurationSeconds(-1)
        }
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore").apply { initialize(b.build()) }.generateKeyPair()
    }

    private companion object {
        const val ALIAS = "lokey.case.wrap.v1"
        const val TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
        // Keystore всегда использует SHA-1 для MGF1, поэтому параметры задаём явно.
        val OAEP = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)

        fun openPrefs(ctx: Context, name: String): SharedPreferences {
            fun create(): SharedPreferences {
                val master = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                return EncryptedSharedPreferences.create(
                    ctx, name, master,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            }
            return try { create() } catch (e: Exception) {
                if (!isKeyCorruption(e)) return MemoryPrefs()
                // Подтверждённая порча ключа/файла (например, после восстановления из бэкапа): начинаем с чистого листа.
                try {
                    ctx.deleteSharedPreferences(name)
                    create()
                } catch (e2: Exception) {
                    MemoryPrefs() // не роняем запуск: работаем в памяти, см. isDegraded
                }
            }
        }

        fun isKeyCorruption(e: Throwable): Boolean {
            var t: Throwable? = e
            var depth = 0
            while (t != null && depth++ < 8) {
                if (t is javax.crypto.AEADBadTagException || t is java.security.KeyStoreException || t is java.security.GeneralSecurityException) return true
                t = t.cause
            }
            return false
        }
    }
}

/** Запасное хранилище в памяти, если EncryptedSharedPreferences не открылся. */
private class MemoryPrefs : SharedPreferences {
    private val m = java.util.concurrent.ConcurrentHashMap<String, Any>()
    override fun getAll(): MutableMap<String, *> = HashMap(m)
    override fun getString(key: String?, defValue: String?): String? = m[key] as? String ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = m[key] as? MutableSet<String> ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = m[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = m[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = m[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = m[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = m.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val puts = HashMap<String, Any>()
        private val removes = HashSet<String>()
        private var clear = false
        override fun putString(k: String?, v: String?) = apply { if (k != null) { if (v == null) removes.add(k) else puts[k] = v } }
        override fun putStringSet(k: String?, v: MutableSet<String>?) = apply { if (k != null) { if (v == null) removes.add(k) else puts[k] = v } }
        override fun putInt(k: String?, v: Int) = apply { if (k != null) puts[k] = v }
        override fun putLong(k: String?, v: Long) = apply { if (k != null) puts[k] = v }
        override fun putFloat(k: String?, v: Float) = apply { if (k != null) puts[k] = v }
        override fun putBoolean(k: String?, v: Boolean) = apply { if (k != null) puts[k] = v }
        override fun remove(k: String?) = apply { if (k != null) removes.add(k) }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() {
            if (clear) m.clear()
            removes.forEach { m.remove(it) }
            m.putAll(puts)
        }
    }
}
