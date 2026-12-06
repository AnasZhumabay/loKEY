package com.anasjumabay.lokey.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.anasjumabay.lokey.ui.components.FloatingTabBar
import com.anasjumabay.lokey.ui.components.LkTab
import com.anasjumabay.lokey.ui.components.LkTabBump
import com.anasjumabay.lokey.ui.screens.casedetail.CaseScreen
import com.anasjumabay.lokey.ui.screens.chat.AddContactScreen
import com.anasjumabay.lokey.ui.screens.chat.ChatListScreen
import com.anasjumabay.lokey.ui.screens.chat.ChatScreen
import com.anasjumabay.lokey.ui.screens.chat.LocalChatRepository
import com.anasjumabay.lokey.ui.screens.chat.SafetyNumberScreen
import com.anasjumabay.lokey.ui.screens.deletecase.DeleteCaseSheet
import com.anasjumabay.lokey.ui.screens.favorites.FavoritesScreen
import com.anasjumabay.lokey.ui.screens.fileviewer.FileViewerScreen
import com.anasjumabay.lokey.ui.screens.home.HomeScreen
import com.anasjumabay.lokey.ui.screens.journal.JournalScreen
import com.anasjumabay.lokey.ui.screens.newcase.NewCaseScreen
import com.anasjumabay.lokey.ui.screens.backup.BackupScreen
import com.anasjumabay.lokey.ui.screens.privacy.PanicSettingsScreen
import com.anasjumabay.lokey.ui.screens.reminders.RemindersScreen
import com.anasjumabay.lokey.ui.screens.settings.ArchiveScreen
import com.anasjumabay.lokey.ui.screens.settings.BlockedScreen
import com.anasjumabay.lokey.ui.screens.shared.CaseMembersScreen
import com.anasjumabay.lokey.ui.screens.shared.ShareCaseScreen
import com.anasjumabay.lokey.ui.screens.shared.SharedCasesScreen
import com.anasjumabay.lokey.ui.screens.settings.AppearanceScreen
import com.anasjumabay.lokey.ui.screens.settings.PlansScreen
import com.anasjumabay.lokey.ui.screens.settings.SessionsScreen
import com.anasjumabay.lokey.ui.screens.settings.SettingsScreen
import com.anasjumabay.lokey.ui.screens.trash.TrashScreen
import com.anasjumabay.lokey.ui.screens.unlock.UnlockScreen

/** Реализация [Router]: вкладка + стек маршрутов + оверлей (Compose-состояние). */
@Stable
class ShellRouter : Router {
    override var tab: AppTab by mutableStateOf(AppTab.Cases)
        private set
    val stack = mutableStateListOf<Route>()
    var overlay: Overlay? by mutableStateOf(null)
        private set
    /** Направление последней навигации (для анимации). */
    var forward: Boolean = true
        private set

    override fun selectTab(tab: AppTab) { forward = true; stack.clear(); this.tab = tab }
    override fun push(route: Route) { forward = true; stack.add(route) }
    override fun pop() { forward = false; if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    override fun popToRoot() { forward = false; stack.clear() }
    override fun replaceTop(route: Route) {
        forward = true
        if (stack.isEmpty()) stack.add(route) else stack[stack.lastIndex] = route
    }
    override fun present(overlay: Overlay) { this.overlay = overlay }
    override fun dismissOverlay() { overlay = null }
}

private val tabs = listOf(
    LkTab("Кейсы", Icons.Rounded.Folder, bump = LkTabBump.Jump),
    LkTab("Избранное", Icons.Rounded.Star, bump = LkTabBump.Spin216),
    LkTab("Журнал", Icons.Rounded.History, bump = LkTabBump.Squash),
    LkTab("Настройки", Icons.Rounded.Settings, bump = LkTabBump.Spin90),
)
private val tabOrder = listOf(AppTab.Cases, AppTab.Favorites, AppTab.Journal, AppTab.Settings)

@Composable
fun MainShell() {
    val router = remember { ShellRouter() }
    val store = LocalAppStore.current

    CompositionLocalProvider(LocalRouter provides router, LocalChatRepository provides com.anasjumabay.lokey.app.ServiceLocator.chatRepository) {
        // Назад: сначала стек, потом возврат на «Кейсы».
        BackHandler(enabled = router.overlay == null && (router.stack.isNotEmpty() || router.tab != AppTab.Cases)) {
            if (router.stack.isNotEmpty()) router.pop() else router.selectTab(AppTab.Cases)
        }

        Box(Modifier.fillMaxSize()) {
            // Корни вкладок
            Crossfade(router.tab, Modifier.fillMaxSize(), animationSpec = tween(180), label = "tab") { t ->
                when (t) {
                    AppTab.Cases -> HomeScreen()
                    AppTab.Favorites -> FavoritesScreen()
                    AppTab.Journal -> JournalScreen()
                    AppTab.Settings -> SettingsScreen()
                }
            }

            // Маршруты «вглубь»
            val top = router.stack.lastOrNull()
            AnimatedContent(
                targetState = top,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (router.forward) {
                        (slideInHorizontally(tween(300)) { it } + fadeIn(tween(300))) togetherWith
                            (slideOutHorizontally(tween(300)) { -it / 4 } + fadeOut(tween(300)))
                    } else {
                        (slideInHorizontally(tween(300)) { -it / 4 } + fadeIn(tween(300))) togetherWith
                            (slideOutHorizontally(tween(300)) { it } + fadeOut(tween(300)))
                    }.also { it.targetContentZIndex = if (router.forward) 1f else -1f }
                },
                label = "route",
            ) { r ->
                when (r) {
                    null -> Box(Modifier.fillMaxSize())
                    is Route.Unlock -> UnlockScreen(r.caseID)
                    is Route.VaultCase -> CaseScreen(r.caseID)
                    is Route.FileViewer -> FileViewerScreen(r.fileID, r.caseID)
                    Route.Trash -> TrashScreen()
                    Route.Sessions -> SessionsScreen()
                    Route.Plans -> PlansScreen()
                    Route.Appearance -> AppearanceScreen()
                    Route.Chats -> ChatListScreen()
                    is Route.Chat -> ChatScreen(r.contactID)
                    Route.AddContact -> AddContactScreen()
                    is Route.Safety -> SafetyNumberScreen(r.contactID)
                    Route.Panic -> PanicSettingsScreen()
                    Route.Reminders -> RemindersScreen()
                    Route.Backup -> BackupScreen()
                    Route.SharedCases -> SharedCasesScreen()
                    is Route.CaseMembers -> CaseMembersScreen(r.caseID)
                    is Route.ShareCase -> ShareCaseScreen(r.caseID)
                    Route.Archive -> ArchiveScreen()
                    Route.Blocked -> BlockedScreen()
                    Route.AccountCenter -> com.anasjumabay.lokey.ui.screens.settings.AccountCenterScreen()
                    Route.Accessibility -> com.anasjumabay.lokey.ui.screens.settings.AccessibilityScreen()
                    Route.Help -> com.anasjumabay.lokey.ui.screens.settings.HelpScreen()
                    Route.PrivacyCenter -> com.anasjumabay.lokey.ui.screens.settings.PrivacyCenterScreen()
                    Route.About -> com.anasjumabay.lokey.ui.screens.settings.AboutScreen()
                }
            }

            // Плавающая панель вкладок: только на корнях вкладок
            AnimatedVisibility(
                visible = router.stack.isEmpty() && router.overlay == null,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(250)) { it } + fadeIn(tween(250)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200)),
            ) {
                FloatingTabBar(
                    tabs = tabs,
                    selected = tabOrder.indexOf(router.tab),
                    onSelect = { router.selectTab(tabOrder[it]) },
                    onPlus = { router.present(Overlay.NewCase) },
                )
            }

            // Оверлеи
            AnimatedVisibility(
                visible = router.overlay == Overlay.NewCase,
                enter = slideInVertically(tween(320)) { it },
                exit = slideOutVertically(tween(260)) { it },
            ) { NewCaseScreen() }

            (router.overlay as? Overlay.DeleteCase)?.let { DeleteCaseSheet(it.caseID) }

            AnimatedVisibility(
                visible = router.overlay == Overlay.Recap,
                enter = fadeIn(tween(220)) + androidx.compose.animation.scaleIn(tween(320), initialScale = 0.92f),
                exit = fadeOut(tween(200)) + slideOutVertically(tween(260)) { it / 3 },
            ) { com.anasjumabay.lokey.ui.screens.recap.RecapScreen(onClose = { router.dismissOverlay() }) }
        }
    }
}
