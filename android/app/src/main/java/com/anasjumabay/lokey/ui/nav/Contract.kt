package com.anasjumabay.lokey.ui.nav

import androidx.compose.runtime.staticCompositionLocalOf
import com.anasjumabay.lokey.app.AppStore
import com.anasjumabay.lokey.domain.VaultRepository

// Общий контракт навигации и зависимостей для всех экранов (аналог iOS Router + @Environment(AppStore)).
// Экраны берут store/repo/router из CompositionLocal и не создают их сами.

/** Вкладки нижней панели (как iOS AppTab). */
enum class AppTab { Cases, Favorites, Journal, Settings }

/** Экраны «вглубь» (как iOS Route). */
sealed interface Route {
    data class Unlock(val caseID: String) : Route
    data class VaultCase(val caseID: String) : Route
    data class FileViewer(val fileID: String, val caseID: String) : Route
    data object Trash : Route
    data object Sessions : Route
    data object Plans : Route
    data object Appearance : Route
    // Чат (этап 2)
    data object Chats : Route
    data class Chat(val contactID: String) : Route
    data object AddContact : Route
    data class Safety(val contactID: String) : Route
    // Этап 3
    data object Panic : Route
    data object Reminders : Route
    data object Backup : Route
    data object SharedCases : Route
    data class CaseMembers(val caseID: String) : Route
    data class ShareCase(val caseID: String) : Route
    data object Archive : Route
    data object Blocked : Route
    // Этап 4: настройки «как в Instagram»
    data object AccountCenter : Route
    data object Accessibility : Route
    data object Help : Route
    data object PrivacyCenter : Route
    data object About : Route
}

/** Полноэкранные «обложки» и шторки (как iOS Cover / AppSheet). */
sealed interface Overlay {
    data object NewCase : Overlay
    data class DeleteCase(val caseID: String) : Overlay
    /** «Итоги года» — полноэкранные сторис. */
    data object Recap : Overlay
}

/** Навигация. Реализация — в ui/nav (MainShell). */
interface Router {
    val tab: AppTab
    fun selectTab(tab: AppTab)
    fun push(route: Route)
    fun pop()
    fun popToRoot()
    /** Заменить верхний экран (например, Unlock → VaultCase). */
    fun replaceTop(route: Route)
    fun present(overlay: Overlay)
    fun dismissOverlay()
}

val LocalAppStore = staticCompositionLocalOf<AppStore> { error("AppStore not provided") }
val LocalRepository = staticCompositionLocalOf<VaultRepository> { error("VaultRepository not provided") }
val LocalRouter = staticCompositionLocalOf<Router> { error("Router not provided") }
