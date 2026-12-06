package com.anasjumabay.lokey.core.secure

import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import com.anasjumabay.lokey.core.crypto.CryptoService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import kotlin.coroutines.resume

/**
 * Защищённое хранилище устройства (аналог iOS KeyStore/Keychain):
 * токены сессии, счётчики попыток, ключ хранилища аккаунта и секреты кейсов для биометрии.
 */
interface SecureStore {
    fun read(name: String): ByteArray?
    fun write(name: String, data: ByteArray)
    fun delete(name: String)
    /** Синхронная запись с подтверждением (commit). false — не записалось. По умолчанию как [write]. */
    fun writeDurable(name: String, data: ByteArray): Boolean { write(name, data); return true }

    /** "vault.key.<accountID>": 32 случайных байта, создаются при первом обращении. Никогда не уходит на сервер. */
    fun vaultKey(accountID: String): ByteArray

    fun hasCaseSecret(caseID: String): Boolean
    /** false — не удалось сохранить (нет защищённого экрана блокировки и т.п.); тогда биометрия для кейса недоступна. */
    suspend fun putCaseSecret(caseID: String, secret: ByteArray): Boolean
    /** Секрет кейса после биометрии (показывает BiometricPrompt). null — отказ/нет секрета. */
    suspend fun getCaseSecret(caseID: String, reason: String, quick: Boolean = false): ByteArray?
    fun removeCaseSecret(caseID: String)
}

/** Подтверждение владельца (BiometricPrompt). Возвращает авторизованный Cipher либо null при отказе/отмене. */
interface BiometricGate {
    suspend fun authorize(reason: String, cipher: Cipher? = null): Cipher?
}

/** Без запроса: для режима моков в debug (как bypassBiometrics на iOS) и тестов. */
object BypassBiometricGate : BiometricGate {
    override suspend fun authorize(reason: String, cipher: Cipher?): Cipher? = cipher
}

/** Activity, в которой можно показать BiometricPrompt. MainActivity вызывает attach(this) / detach(this). */
class ActivityProvider {
    private var ref: WeakReference<ComponentActivity>? = null
    val current: ComponentActivity? get() = ref?.get()
    fun attach(activity: ComponentActivity) { ref = WeakReference(activity) }
    fun detach(activity: ComponentActivity) { if (ref?.get() === activity) ref = null }
}

/** BiometricPrompt (BIOMETRIC_STRONG) поверх текущей FragmentActivity. */
class BiometricPromptGate(private val activities: ActivityProvider) : BiometricGate {
    override suspend fun authorize(reason: String, cipher: Cipher?): Cipher? = withContext(Dispatchers.Main) {
        val activity = activities.current as? FragmentActivity ?: return@withContext null
        if (BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) !=
            BiometricManager.BIOMETRIC_SUCCESS
        ) return@withContext null
        suspendCancellableCoroutine { cont ->
            val prompt = BiometricPrompt(
                activity, ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (cont.isActive) cont.resume(result.cryptoObject?.cipher ?: cipher)
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (cont.isActive) cont.resume(null)
                    }
                },
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("loKEY")
                .setSubtitle(reason)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("Отмена")
                .build()
            if (cipher != null) prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher)) else prompt.authenticate(info)
            cont.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }
}

/** Хранилище в памяти: для JVM-тестов и как запасной вариант. */
class InMemorySecureStore : SecureStore {
    private val map = ConcurrentHashMap<String, ByteArray>()
    private val secrets = ConcurrentHashMap<String, ByteArray>()
    /** Тест: имитация отказа биометрии. */
    @Volatile var biometricsAvailable = true

    override fun read(name: String): ByteArray? = map[name]?.copyOf()
    override fun write(name: String, data: ByteArray) { map[name] = data.copyOf() }
    override fun delete(name: String) { map.remove(name) }
    override fun vaultKey(accountID: String): ByteArray =
        map.getOrPut("vault.key.$accountID") { CryptoService.randomBytes(32) }.copyOf()
    override fun hasCaseSecret(caseID: String) = secrets.containsKey(caseID)
    override suspend fun putCaseSecret(caseID: String, secret: ByteArray): Boolean { secrets[caseID] = secret.copyOf(); return true }
    override suspend fun getCaseSecret(caseID: String, reason: String, quick: Boolean): ByteArray? =
        if (biometricsAvailable) secrets[caseID]?.copyOf() else null
    override fun removeCaseSecret(caseID: String) { secrets.remove(caseID) }
}
