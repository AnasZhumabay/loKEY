package com.anasjumabay.lokey.app

import com.anasjumabay.lokey.core.api.AccountDTO
import com.anasjumabay.lokey.domain.ChatRepository
import com.anasjumabay.lokey.domain.LoginOutcome
import com.anasjumabay.lokey.domain.StorageUsage
import com.anasjumabay.lokey.domain.UnlockMethod
import com.anasjumabay.lokey.domain.VaultCase
import com.anasjumabay.lokey.domain.VaultError
import com.anasjumabay.lokey.domain.VaultRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

enum class AppAppearance(val raw: String, val title: String) {
    System("system", "Как в системе"),
    Light("light", "Светлое"),
    Dark("dark", "Тёмное");

    companion object { fun fromRaw(s: String?): AppAppearance = entries.firstOrNull { it.raw == s } ?: System }
}

/** Пользовательские настройки на устройстве (не на сервере). Реализация — SharedPreferences/DataStore в другом модуле. */
interface AppPrefs {
    /** По умолчанию 15; варианты 0 (сразу), 1, 5, 15. */
    var autoLockMinutes: Int
    /** По умолчанию true. */
    var biometricsEnabled: Boolean
    var appearance: AppAppearance
    var keysSaved: Boolean
    var onboardingDone: Boolean

    /** Заблокированные контакты чата для аккаунта (только на устройстве). */
    fun blockedContacts(accountId: String): Set<String> = emptySet()
    fun setBlockedContacts(accountId: String, ids: Set<String>) {}

    /** Архивные кейсы для аккаунта (только на устройстве). */
    fun archivedCases(accountId: String): Set<String> = emptySet()
    fun setArchivedCases(accountId: String, ids: Set<String>) {}

    // Фаза 4 (как iOS Prefs). Значения по умолчанию — как на iOS.
    var shakeToLock: Boolean get() = true; set(_) {}
    var hideNamesInWidgets: Boolean get() = false; set(_) {}
    var reduceMotion: Boolean get() = false; set(_) {}
    var haptics: Boolean get() = true; set(_) {}
    var textSize: AppTextSize get() = AppTextSize.System; set(_) {}
    var recapSound: Boolean get() = true; set(_) {}
}

/** Размер текста внутри приложения (поверх системного масштаба шрифта), как iOS AppTextSize. */
enum class AppTextSize(val raw: String, val title: String, val scale: Float?) {
    System("system", "Как в системе", null),
    Standard("standard", "Стандартный", 1.0f),
    Large("large", "Крупный", 1.15f),
    XLarge("xLarge", "Очень крупный", 1.3f);

    companion object { fun fromRaw(s: String?): AppTextSize = entries.firstOrNull { it.raw == s } ?: System }
}

interface Haptics {
    fun soft()
    fun rigid()
    fun success()
    fun warning()
    fun error()
    fun lock()
}

object NoHaptics : Haptics {
    override fun soft() {}
    override fun rigid() {}
    override fun success() {}
    override fun warning() {}
    override fun error() {}
    override fun lock() {}
}

const val CHAT_POLL_MS = 4000L

enum class Phase { Launching, Onboarding, SignedOut, SignedIn }

data class Toast(val id: Long, val text: String, val isError: Boolean)

/**
 * Состояние приложения (аналог iOS AppStore). Вся мутация состояния — с главного потока (scope = viewModelScope / Main).
 * После любых изменений кейсов/файлов через repo UI вызывает [refreshCases].
 */
class AppStore(
    val repo: VaultRepository,
    private val prefs: AppPrefs,
    private val scope: CoroutineScope,
    private val haptics: Haptics = NoHaptics,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Чат (phase 2); null — чат отключён (например, в тестах). */
    val chat: ChatRepository? = null,
) {
    private val _phase = MutableStateFlow(Phase.Launching)
    val phase: StateFlow<Phase> = _phase.asStateFlow()

    private val _account = MutableStateFlow<AccountDTO?>(null)
    val account: StateFlow<AccountDTO?> = _account.asStateFlow()

    private val _cases = MutableStateFlow<List<VaultCase>>(emptyList())
    val cases: StateFlow<List<VaultCase>> = _cases.asStateFlow()

    private val _storage = MutableStateFlow<StorageUsage?>(null)
    val storage: StateFlow<StorageUsage?> = _storage.asStateFlow()

    private val _toast = MutableStateFlow<Toast?>(null)
    val toast: StateFlow<Toast?> = _toast.asStateFlow()

    /** Секунд до автоблокировки; null — нет открытых кейсов (или режим «сразу»). */
    private val _secondsUntilAutoLock = MutableStateFlow<Int?>(null)
    val secondsUntilAutoLock: StateFlow<Int?> = _secondsUntilAutoLock.asStateFlow()

    /** Счётчик для «волны замков» по карточкам. */
    private val _lockWave = MutableStateFlow(0)
    val lockWave: StateFlow<Int> = _lockWave.asStateFlow()

    private val _autoLockMinutes = MutableStateFlow(prefs.autoLockMinutes)
    val autoLockMinutes: StateFlow<Int> = _autoLockMinutes.asStateFlow()

    private val _biometricsEnabled = MutableStateFlow(prefs.biometricsEnabled)
    val biometricsEnabled: StateFlow<Boolean> = _biometricsEnabled.asStateFlow()

    private val _appearance = MutableStateFlow(prefs.appearance)
    val appearance: StateFlow<AppAppearance> = _appearance.asStateFlow()

    private val _keysSaved = MutableStateFlow(prefs.keysSaved)
    val keysSaved: StateFlow<Boolean> = _keysSaved.asStateFlow()

    private val _shakeToLock = MutableStateFlow(prefs.shakeToLock)
    val shakeToLock: StateFlow<Boolean> = _shakeToLock.asStateFlow()
    private val _hideNamesInWidgets = MutableStateFlow(prefs.hideNamesInWidgets)
    val hideNamesInWidgets: StateFlow<Boolean> = _hideNamesInWidgets.asStateFlow()
    private val _reduceMotion = MutableStateFlow(prefs.reduceMotion)
    val reduceMotionInApp: StateFlow<Boolean> = _reduceMotion.asStateFlow()
    private val _haptics = MutableStateFlow(prefs.haptics)
    val hapticsEnabled: StateFlow<Boolean> = _haptics.asStateFlow()
    private val _textSize = MutableStateFlow(prefs.textSize)
    val textSize: StateFlow<AppTextSize> = _textSize.asStateFlow()
    var recapSound: Boolean
        get() = prefs.recapSound
        set(v) { prefs.recapSound = v }

    fun setShakeToLock(on: Boolean) { prefs.shakeToLock = on; _shakeToLock.value = on }
    fun setHideNamesInWidgets(on: Boolean) { prefs.hideNamesInWidgets = on; _hideNamesInWidgets.value = on }
    fun setReduceMotion(on: Boolean) { prefs.reduceMotion = on; _reduceMotion.value = on }
    fun setHapticsEnabled(on: Boolean) { prefs.haptics = on; _haptics.value = on }
    fun setTextSize(t: AppTextSize) { prefs.textSize = t; _textSize.value = t }

    private val _chatUnread = MutableStateFlow(0)
    /** Число непрочитанных входящих (без заблокированных контактов). */
    val chatUnread: StateFlow<Int> = _chatUnread.asStateFlow()

    private val _blockedContactIDs = MutableStateFlow<Set<String>>(emptySet())
    val blockedContactIDs: StateFlow<Set<String>> = _blockedContactIDs.asStateFlow()

    private val _isDecoy = MutableStateFlow(false)
    /** true — показывается приманка («под принуждением»). Снаружи ничего не меняется (без баннера). */
    val isDecoy: StateFlow<Boolean> = _isDecoy.asStateFlow()

    /** Вызывается с true при входе в приманку (в т.ч. после перезапуска) и с false после настоящего входа; напоминания приостанавливаются/возобновляются. */
    var onDecoyChanged: ((Boolean) -> Unit)? = null

    private val _archivedCaseIDs = MutableStateFlow<Set<String>>(emptySet())
    /** Архивные кейсы текущего аккаунта (не хранятся в приманке). */
    val archivedCaseIDs: StateFlow<Set<String>> = _archivedCaseIDs.asStateFlow()

    val activeCases: List<VaultCase> get() = _cases.value.filter { it.id !in _archivedCaseIDs.value }
    val archivedCases: List<VaultCase> get() = _cases.value.filter { it.id in _archivedCaseIDs.value }

    fun setArchived(caseID: String, archived: Boolean) {
        val acc = _account.value ?: return
        val set = if (archived) _archivedCaseIDs.value + caseID else _archivedCaseIDs.value - caseID
        _archivedCaseIDs.value = set
        if (!_isDecoy.value) prefs.setArchivedCases(acc.id, set)
    }

    val unlockedCases: List<VaultCase> get() = _cases.value.filter { it.isUnlocked }
    fun vaultCase(id: String): VaultCase? = _cases.value.firstOrNull { it.id == id }

    private var lastActivity = clock()
    private var backgroundedAt: Long? = null
    private var timerJob: Job? = null
    private var toastJob: Job? = null
    private var toastSeq = 0L
    private var locking = false
    private var chatJob: Job? = null
    private val chatMutex = kotlinx.coroutines.sync.Mutex()

    // region Жизненный цикл
    suspend fun bootstrap() {
        if (_phase.value != Phase.Launching) return
        _account.value = try { repo.restoreSession() } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
        val acc = _account.value
        if (acc != null) {
            _phase.value = Phase.SignedIn
            val decoy = runCatching { repo.isDecoy }.getOrDefault(false)
            if (decoy) {
                // Перезапуск в приманке: настоящие чаты, кэш и напоминания не трогаем.
                _isDecoy.value = true
                onDecoyChanged?.invoke(true)
            } else {
                _archivedCaseIDs.value = prefs.archivedCases(acc.id)
                startChat(acc)
            }
            refreshCases()
        } else {
            _phase.value = if (prefs.onboardingDone) Phase.SignedOut else Phase.Onboarding
        }
        startTimer()
    }

    fun finishOnboarding() {
        prefs.onboardingDone = true
        _phase.value = if (_account.value == null) Phase.SignedOut else Phase.SignedIn
    }

    // region Аккаунт
    suspend fun login(identifier: String, password: String): LoginOutcome {
        val outcome = repo.login(identifier, password)
        if (outcome is LoginOutcome.SignedIn) didSignIn(outcome.account)
        return outcome
    }

    suspend fun verifyMFA(challengeId: String, code: String) = didSignIn(repo.verifyMFA(challengeId, code))

    suspend fun register(email: String, username: String, password: String) = didSignIn(repo.register(email, username, password))

    private suspend fun didSignIn(acc: AccountDTO) {
        if (_isDecoy.value) { _isDecoy.value = false; _archivedCaseIDs.value = emptySet() }
        onDecoyChanged?.invoke(false)
        _account.value = acc
        _archivedCaseIDs.value = prefs.archivedCases(acc.id)
        prefs.onboardingDone = true
        _phase.value = Phase.SignedIn
        startChat(acc)
        refreshCases()
        noteActivity()
        startTimer()
    }

    /**
     * Режим «под принуждением»: верный PIN включает приманку; настоящие данные не расшифровываются.
     * false — PIN не «принудительный» (экран ведёт себя как при обычной ошибке ключа).
     */
    suspend fun enterDuress(pin: String): Boolean {
        if (!repo.unlockAppWithDuress(pin)) return false
        _isDecoy.value = true
        onDecoyChanged?.invoke(true)                  // напоминания настоящего хранилища не видны и не сканируются
        stopChat()                                    // настоящие переписки в приманке не показываем
        try { chat?.reset() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        _archivedCaseIDs.value = emptySet()
        refreshCases()
        noteActivity()
        return true
    }

    suspend fun signOut() {
        // В приманке выход не стирает настоящие данные (их там и нет в памяти); репозиторий ставит флаг "exited".
        runCatching { repo.lockAll() }
        runCatching { repo.logout() }
        stopChat()
        try { chat?.reset() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        _isDecoy.value = false
        _archivedCaseIDs.value = emptySet()
        _account.value = null
        _cases.value = emptyList()
        _storage.value = null
        _secondsUntilAutoLock.value = null
        _phase.value = Phase.SignedOut
    }

    fun updateAccount(acc: AccountDTO) { _account.value = acc }
    // endregion

    // region Чат
    /** Настраивает чат для аккаунта и запускает опрос раз в ~4 с. */
    private fun startChat(acc: AccountDTO) {
        val c = chat ?: return
        _blockedContactIDs.value = prefs.blockedContacts(acc.id)
        chatJob?.cancel()
        chatJob = scope.launch {
            try { c.configure(acc.id, acc.username) } catch (e: CancellationException) { throw e } catch (_: Exception) { }
            while (isActive) {
                try { refreshChat() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                delay(CHAT_POLL_MS)
            }
        }
    }

    private fun stopChat() {
        chatJob?.cancel(); chatJob = null
        _chatUnread.value = 0
        _blockedContactIDs.value = emptySet()
    }

    /** expireDue + sync + пересчёт непрочитанных; при новых непрочитанных — мягкий хаптик. */
    suspend fun refreshChat() {
        val c = chat ?: return
        if (_account.value == null) return
        chatMutex.withLock {
            c.expireDue(java.time.Instant.ofEpochMilli(clock()))
            val added = c.sync()
            val blocked = _blockedContactIDs.value
            val total = c.threads().filter { it.contact.id !in blocked }.sumOf { it.unread }
            val prev = _chatUnread.value
            _chatUnread.value = total
            if (added > 0 && total > prev) haptics.soft()
        }
    }

    fun setBlocked(contactID: String, blocked: Boolean) {
        val acc = _account.value ?: return
        val set = if (blocked) _blockedContactIDs.value + contactID else _blockedContactIDs.value - contactID
        _blockedContactIDs.value = set
        prefs.setBlockedContacts(acc.id, set)
        scope.launch { try { refreshChat() } catch (e: CancellationException) { throw e } catch (_: Exception) { } }
    }
    // endregion

    // region Настройки
    fun setAutoLockMinutes(minutes: Int) {
        prefs.autoLockMinutes = minutes
        _autoLockMinutes.value = minutes
        noteActivity()
    }

    fun setBiometricsEnabled(on: Boolean) { prefs.biometricsEnabled = on; _biometricsEnabled.value = on }
    fun setAppearance(a: AppAppearance) { prefs.appearance = a; _appearance.value = a }
    fun setKeysSaved(on: Boolean) { prefs.keysSaved = on; _keysSaved.value = on }
    // endregion

    // region Данные
    /** Загружает кейсы и хранилище (ошибки игнорируются), затем пересчитывает таймер. */
    suspend fun refreshCases() {
        try { _cases.value = repo.listCases() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        try { _storage.value = repo.storageUsage() } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        tick()
    }

    suspend fun unlock(caseID: String, method: UnlockMethod) {
        repo.unlockCase(caseID, method)
        haptics.soft()
        noteActivity()
        refreshCases()
    }

    suspend fun lock(caseID: String) {
        repo.lockCase(caseID)
        haptics.lock()
        refreshCases()
    }

    suspend fun lockAll() {
        val open = maxOf(1, minOf(unlockedCases.size, 6))
        repo.lockAll()
        _lockWave.value += 1
        // цепочка щелчков — по одному на закрытый кейс, в такт волне на карточках
        for (i in 0 until open) {
            scope.launch { delay(i * 80L); haptics.rigid() }
        }
        refreshCases()
    }
    // endregion

    // region Автоблокировка
    /** Вызывать при любом действии пользователя внутри открытого кейса. */
    fun noteActivity() { lastActivity = clock(); tick() }

    fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(1000)
                tick()
            }
        }
    }

    fun stopTimer() { timerJob?.cancel(); timerJob = null }

    /** Раз в секунду: нет открытых кейсов или minutes==0 -> null; иначе minutes*60 - прошедшее. На 0 -> lockAll. */
    fun tick() {
        val minutes = _autoLockMinutes.value
        if (unlockedCases.isEmpty() || minutes <= 0) {
            _secondsUntilAutoLock.value = null
            return
        }
        val elapsed = ((clock() - lastActivity) / 1000).toInt()
        val left = maxOf(0, minutes * 60 - elapsed)
        // последние 5 секунд — лёгкий «тик» вибрацией
        if (left in 1..5 && left != _secondsUntilAutoLock.value) haptics.soft()
        _secondsUntilAutoLock.value = left
        if (left == 0 && !locking) {
            locking = true
            scope.launch {
                try { lockAll() } catch (e: CancellationException) { throw e } catch (_: Exception) {} finally { locking = false }
            }
        }
    }

    fun onBackground() {
        backgroundedAt = clock()
        if (_autoLockMinutes.value == 0) scope.launch { runCatching { lockAll() } }
    }

    fun onForeground() {
        val b = backgroundedAt
        val minutes = _autoLockMinutes.value
        if (b != null && minutes > 0 && clock() - b >= minutes * 60_000L) scope.launch { runCatching { lockAll() } }
        backgroundedAt = null
    }
    // endregion

    // region Тосты
    fun showToast(text: String, isError: Boolean = false) {
        _toast.value = Toast(++toastSeq, text, isError)
        if (isError) haptics.error() else haptics.success()
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(2400)
            _toast.value = null
        }
    }

    fun showError(error: Throwable) {
        showToast((error as? VaultError)?.message ?: "Что-то пошло не так", isError = true)
    }

    fun dismissToast() { _toast.value = null }
    // endregion
}
