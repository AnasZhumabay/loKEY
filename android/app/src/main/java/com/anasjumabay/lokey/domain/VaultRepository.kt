package com.anasjumabay.lokey.domain

import com.anasjumabay.lokey.core.api.AccountDTO

/** Единственная зависимость UI от «данных» (phase 1). Ошибки — [VaultError]. */
interface VaultRepository {
    // Сессия
    suspend fun restoreSession(): AccountDTO?
    suspend fun register(email: String, username: String, password: String): AccountDTO
    suspend fun login(identifier: String, password: String): LoginOutcome
    suspend fun verifyMFA(challengeId: String, code: String): AccountDTO
    suspend fun requestPasswordReset(email: String)
    suspend fun confirmPasswordReset(email: String, code: String, newPassword: String)
    suspend fun logout()

    // Аккаунт
    suspend fun updateBackupEmail(email: String?): AccountDTO
    suspend fun setMFA(enabled: Boolean, method: MFAKind): MFASetup?
    suspend fun storageUsage(): StorageUsage
    suspend fun auditLog(limit: Int): List<AuditEvent>

    // Кейсы
    suspend fun listCases(): List<VaultCase>
    suspend fun createCase(name: String, icon: CaseIcon, level: SecurityLevel): NewCaseResult
    suspend fun updateCase(
        id: String, name: String? = null, icon: CaseIcon? = null, level: SecurityLevel? = null, favorite: Boolean? = null,
    ): VaultCase
    suspend fun unlockStatus(caseID: String): UnlockStatus
    /** Бросает WrongKey, InvalidKeyFormat, LockedOut, BiometricsFailed. */
    suspend fun unlockCase(id: String, method: UnlockMethod)
    suspend fun recoverCase(id: String, words: List<String>)
    suspend fun lockCase(id: String)
    suspend fun lockAll()
    suspend fun exportKey(caseID: String): ExportedKey
    suspend fun purgeCase(id: String)

    // Файлы (кейс должен быть открыт, иначе NotUnlocked)
    suspend fun listFiles(caseID: String): List<VaultFile>
    suspend fun favoriteFiles(): List<VaultFile>
    suspend fun addFile(
        caseID: String, name: String, kind: FileKind, data: ByteArray, note: String? = null, ocrText: String? = null,
        progress: (UploadProgress) -> Unit = {},
    ): VaultFile
    suspend fun openFile(id: String): ByteArray
    suspend fun updateFile(
        id: String, name: String? = null, note: String? = null, favorite: Boolean? = null, offline: Boolean? = null,
    ): VaultFile
    suspend fun moveFiles(ids: List<String>, toCaseID: String)
    suspend fun trashFiles(ids: List<String>)
    suspend fun listTrash(): List<VaultFile>
    suspend fun restoreFile(id: String)
    suspend fun purgeFile(id: String)

    // Версии файла
    suspend fun listVersions(fileID: String): List<FileVersion>
    suspend fun replaceFileContent(fileID: String, data: ByteArray, progress: (UploadProgress) -> Unit = {}): VaultFile
    suspend fun openVersion(fileID: String, versionID: String): ByteArray
    suspend fun restoreVersion(fileID: String, versionID: String): VaultFile

    // Сеансы
    suspend fun listSessions(): List<DeviceSession>
    suspend fun revokeSession(id: String)
    suspend fun revokeOtherSessions()

    // Тарифы
    suspend fun plans(): List<StoragePlan>
    suspend fun subscription(): PlanSubscription
    suspend fun purchase(planID: String, transaction: String? = null): PlanSubscription
    suspend fun cancelSubscription(): PlanSubscription

    // Поиск (только открытые кейсы, на устройстве)
    suspend fun searchAll(query: String): List<FileSearchHit>
    suspend fun searchSkippedLockedCount(): Int

    // Безопасность: «под принуждением» и экстренное стирание
    /** true — сейчас показывается приманка (память-only, настоящие данные не затронуты). */
    val isDecoy: Boolean
    /** Включён ли PIN-приманка (в приманке всегда false). */
    val duressEnabled: Boolean
    /** null — выключить. Валидация: 6 цифр, не слишком простой; иначе Validation. В приманке — no-op. */
    suspend fun setDuressPIN(pin: String?)
    /** Верный PIN включает приманку (флаг "active" в защищённом хранилище). Неверный — false. */
    suspend fun unlockAppWithDuress(pin: String): Boolean
    /** В приманке — [WipePolicy.Off]. */
    val wipePolicy: WipePolicy
    /** В приманке — no-op. */
    suspend fun setWipePolicy(policy: WipePolicy)
}
