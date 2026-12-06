package com.anasjumabay.lokey.app

import android.content.Context
import android.content.Intent
import com.anasjumabay.lokey.BuildConfig
import com.anasjumabay.lokey.core.chat.ChatRepositoryImpl
import com.anasjumabay.lokey.core.chat.FileChatHistoryStore
import com.anasjumabay.lokey.core.mock.MockBackend
import com.anasjumabay.lokey.core.net.ApiClient
import com.anasjumabay.lokey.core.net.BackendServices
import com.anasjumabay.lokey.core.net.LiveBackend
import com.anasjumabay.lokey.core.repo.VaultRepositoryImpl
import com.anasjumabay.lokey.core.secure.ActivityProvider
import com.anasjumabay.lokey.core.secure.AndroidSecureStore
import com.anasjumabay.lokey.core.secure.BiometricGate
import com.anasjumabay.lokey.core.secure.BiometricPromptGate
import com.anasjumabay.lokey.core.secure.BypassBiometricGate
import com.anasjumabay.lokey.core.secure.SecureStore
import com.anasjumabay.lokey.domain.ChatRepository
import com.anasjumabay.lokey.domain.VaultRepository
import com.anasjumabay.lokey.domain.LoginOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Делегирующие хаптики для AppStore: UI подставляет реализацию позже через [ServiceLocator.haptics]. */
class HapticsAdapter : Haptics {
    @Volatile var delegate: Haptics = NoHaptics
    override fun soft() = delegate.soft()
    override fun rigid() = delegate.rigid()
    override fun success() = delegate.success()
    override fun warning() = delegate.warning()
    override fun error() = delegate.error()
    override fun lock() = delegate.lock()
}

/** Собирает граф зависимостей один раз. Вызвать [init] из Application.onCreate (или MainActivity.onCreate) — идемпотентно. */
object ServiceLocator {
    private var initialized = false

    lateinit var activityProvider: ActivityProvider; private set
    lateinit var biometricGate: BiometricGate; private set
    lateinit var secureStore: SecureStore; private set
    lateinit var backend: BackendServices; private set
    lateinit var repository: VaultRepository; private set
    lateinit var chat: ChatRepository; private set
    lateinit var prefs: AppPrefs; private set
    lateinit var appStore: AppStore; private set
    /** Общий HTTP-клиент для модулей этапа 3 (бэкап, общие кейсы, события безопасности); null в мок-режиме. */
    var apiClient: ApiClient? = null; private set
    lateinit var appContext: android.content.Context; private set
    private val hapticsAdapter = HapticsAdapter()
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Автоматический вход демо-пользователем (в режиме моков). Читается из extra "demoLogin" запускающего Intent. */
    @Volatile var demoLogin: Boolean = false

    /** Режим моков без запроса биометрии (как bypassBiometrics на iOS). */
    val bypassBiometrics: Boolean get() = BuildConfig.DEBUG && BuildConfig.USE_MOCKS

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        activityProvider = ActivityProvider()
        biometricGate = if (bypassBiometrics) BypassBiometricGate else BiometricPromptGate(activityProvider)
        secureStore = AndroidSecureStore(app, biometricGate, bypassBiometrics)
        appContext = context.applicationContext
        apiClient = if (BuildConfig.USE_MOCKS) null else ApiClient(BuildConfig.API_BASE_URL, secureStore)
        backend = if (BuildConfig.USE_MOCKS) MockBackend() else LiveBackend(apiClient!!)
        repository = VaultRepositoryImpl(backend, secureStore, seedDemo = BuildConfig.USE_MOCKS)
        prefs = AndroidPrefs(app)
        // История чата: зашифрована ключом устройства, лежит вне бэкапа. В моках — только память (как на iOS).
        val history = if (BuildConfig.USE_MOCKS) null
            else FileChatHistoryStore(java.io.File(app.noBackupFilesDir, "chat")) { secureStore.vaultKey("device") }
        chat = ChatRepositoryImpl(backend, secureStore, persist = !BuildConfig.USE_MOCKS, historyStore = history)
        appStore = AppStore(repository, prefs, scope, hapticsAdapter, chat = chat)
        // Чистим остатки временных PDF после прошлого краха и прогреваем RSA-ключ Keystore вне главного потока.
        runCatching { app.cacheDir.listFiles { f -> f.name.startsWith("pdf") && f.name.endsWith(".tmp") }?.forEach { it.delete() } }
        (secureStore as? AndroidSecureStore)?.let { s -> CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { s.warmUp() } }
        initialized = true
    }

    /** UI подставляет реальные хаптики после появления View (AppStore уже держит адаптер). */
    var haptics: Haptics
        get() = hapticsAdapter.delegate
        set(v) { hapticsAdapter.delegate = v }

    /** Синоним [chat] (используется ui/nav). */
    val chatRepository: ChatRepository get() = chat

    /** Синоним [appStore] (используется ui/nav/Deps.kt). */
    val store: AppStore get() = appStore

    /** MainActivity: вызвать с intent при запуске и в onNewIntent. */
    fun readLaunchIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("demoLogin", false) == true) demoLogin = true
    }

    /** bootstrap() + при demoLogin (только моки) вход пользователем demo. Безопасно вызывать при каждом старте. */
    suspend fun bootstrapApp() {
        appStore.bootstrap()
        if (demoLogin && BuildConfig.DEBUG && BuildConfig.USE_MOCKS && appStore.account.value == null) {
            demoLogin = false
            val out = appStore.login("anna", "secret1")
            if (out !is LoginOutcome.SignedIn) demoLogin = false
        }
    }
}
