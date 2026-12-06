package com.anasjumabay.lokey.core.repo

import com.anasjumabay.lokey.core.secure.SecureStore
import com.anasjumabay.lokey.domain.WipePolicy

/**
 * Счётчик неверных попыток по кейсу. Лежит в защищённом хранилище, поэтому переживает перезапуск и выход из аккаунта.
 * Сбрасывается только успешным открытием кейса (или истекшей блокировкой).
 */
class AttemptTracker(private val store: SecureStore) {
    data class State(val failures: Int = 0, val lockedUntilMs: Long? = null)

    private fun name(caseID: String) = "case.attempts.$caseID"

    fun state(caseID: String): State {
        val raw = store.read(name(caseID))?.toString(Charsets.UTF_8) ?: return State()
        val parts = raw.split("|")
        return State(parts.getOrNull(0)?.toIntOrNull() ?: 0, parts.getOrNull(1)?.toLongOrNull())
    }

    private fun save(s: State, caseID: String) {
        store.write(name(caseID), "${s.failures}|${s.lockedUntilMs ?: ""}".toByteArray(Charsets.UTF_8))
    }

    fun recordFailure(caseID: String): State { val s = state(caseID).let { it.copy(failures = it.failures + 1) }; save(s, caseID); return s }
    fun setLockedUntil(caseID: String, ms: Long?) { save(state(caseID).copy(lockedUntilMs = ms), caseID) }
    fun reset(caseID: String) = store.delete(name(caseID))
}

/** Глобальная политика экстренного стирания ("wipe.policy"). */
class WipePolicyStore(private val store: SecureStore) {
    private val account = "wipe.policy"

    fun load(): WipePolicy {
        val parts = store.read(account)?.toString(Charsets.UTF_8)?.split("|") ?: return WipePolicy.Off
        val enabled = parts.getOrNull(0) == "1"
        val max = parts.getOrNull(1)?.toIntOrNull() ?: return WipePolicy.Off
        return WipePolicy(enabled, max).clamped
    }

    fun save(p: WipePolicy) {
        val c = p.clamped
        store.write(account, "${if (c.enabled) 1 else 0}|${c.maxAttempts}".toByteArray(Charsets.UTF_8))
    }
}

/** Чистая логика решения после неверной попытки (проверяется тестами без репозитория). */
sealed interface AttemptDecision {
    data class Wrong(val attemptsLeft: Int) : AttemptDecision
    data object Lock : AttemptDecision
    data object Wipe : AttemptDecision

    companion object {
        /** [failures] — число неверных попыток подряд уже с текущей; после [lockEvery] кейс закрывается на 5 минут. */
        fun after(failures: Int, policy: WipePolicy, lockEvery: Int): AttemptDecision {
            if (policy.shouldWipe(failures)) return Wipe
            if (policy.enabled) {
                // При включённом стирании блокировка не сбрасывает счётчик, иначе до N не дойти.
                if (failures % lockEvery == 0) return Lock
                return Wrong(policy.clamped.maxAttempts - failures)
            }
            if (failures >= lockEvery) return Lock
            return Wrong(lockEvery - failures)
        }
    }
}
