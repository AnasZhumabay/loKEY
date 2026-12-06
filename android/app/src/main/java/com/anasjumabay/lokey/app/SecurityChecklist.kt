package com.anasjumabay.lokey.app

/** Пункты «степени защиты»: в Настройках, Центре аккаунта, плашке на главной и итогах года (как iOS SecurityChecklist). */
data class SecurityItem(val id: String, val title: String, val hint: String, val done: Boolean, val fix: Fix) {
    enum class Fix { Biometrics, Mfa, BackupEmail, AutoLock, KeysSaved, HideNames }
}

val AppStore.securityItems: List<SecurityItem>
    get() {
        val acc = account.value
        return listOf(
            SecurityItem("faceid", "Биометрия для кейсов", "Ключи открываются отпечатком или лицом", biometricsEnabled.value, SecurityItem.Fix.Biometrics),
            SecurityItem("mfa", "Двухфакторный вход", "Защита аккаунта вторым кодом", acc?.mfaEnabled ?: false, SecurityItem.Fix.Mfa),
            SecurityItem("backup", "Запасной email", "Чтобы вернуть доступ к аккаунту", !acc?.backupEmail.isNullOrEmpty(), SecurityItem.Fix.BackupEmail),
            SecurityItem("autolock", "Автоблокировка до 5 минут", "Кейсы закрываются сами", autoLockMinutes.value <= 5, SecurityItem.Fix.AutoLock),
            SecurityItem("keys", "Ключи и 12 слов сохранены", "Без них доступ не вернуть", keysSaved.value, SecurityItem.Fix.KeysSaved),
            SecurityItem("hide", "Названия скрыты в виджетах", "Никто не увидит кейсы с экрана", hideNamesInWidgets.value, SecurityItem.Fix.HideNames),
        )
    }

val AppStore.securityScore: Float
    get() { val items = securityItems; return items.count { it.done }.toFloat() / maxOf(items.size, 1) }

/** Быстрое исправление; MFA и запасной email требуют отдельного экрана. */
fun AppStore.applyFix(fix: SecurityItem.Fix) {
    when (fix) {
        SecurityItem.Fix.Biometrics -> setBiometricsEnabled(true)
        SecurityItem.Fix.AutoLock -> setAutoLockMinutes(5)
        SecurityItem.Fix.KeysSaved -> setKeysSaved(true)
        SecurityItem.Fix.HideNames -> setHideNamesInWidgets(true)
        SecurityItem.Fix.Mfa, SecurityItem.Fix.BackupEmail -> Unit
    }
}
