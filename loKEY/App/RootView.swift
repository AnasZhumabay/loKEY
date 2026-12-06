import SwiftUI
import UIKit

struct RootView: View {
    @Environment(AppStore.self) private var store
    @State private var router = Router()
    /// Заставка при холодном запуске: держится до готовности приложения и раскрывается порталом.
    @State private var splash = true

    var body: some View {
        ZStack {
            Group {
            switch store.phase {
            case .launching:
                GlowBackground()
            case .onboarding:
                OnboardingView()
            case .signedOut:
                AuthView()
            case .signedIn:
                MainShell()
            }
            }
            // Смена языка пересобирает экраны; router живёт выше, поэтому вкладка и навигация сохраняются.
            .id(store.language)
            if splash {
                LaunchSplash(ready: store.phase != .launching) { splash = false }
                    .zIndex(10)
            }
        }
        .environment(\.locale, store.language.locale ?? Locale.autoupdatingCurrent)
        .environment(router)
        .overlay(alignment: .top) {
            if let t = store.toast {
                ToastView(text: t.text, isError: t.isError)
                    .padding(.top, 8)
                    .transition(.asymmetric(insertion: .move(edge: .top).combined(with: .scale(scale: 0.7, anchor: .top)).combined(with: .opacity),
                                            removal: .move(edge: .top).combined(with: .opacity)))
            }
        }
        .animation(.spring(response: 0.42, dampingFraction: 0.62), value: store.toast)
        .animation(.easeOut(duration: 0.3), value: store.phase)
        .preferredColorScheme(store.appearance.scheme)
        .modifier(AppTextSizeModifier(size: store.textSize))
        .task { store.applyAppearance(); await store.bootstrap() }
        .onReceive(NotificationCenter.default.publisher(for: .lkDeviceShake)) { _ in
            guard store.phase == .signedIn, store.shakeToLock, !store.unlockedCases.isEmpty else { return }
            Task {
                await store.lockAll()
                router.popToRoot()
                store.showToast("Все кейсы закрыты встряхиванием")
            }
        }
    }
}

/// Главная оболочка: NavigationStack + плавающая нижняя панель на корневых экранах.
struct MainShell: View {
    @Environment(AppStore.self) private var store
    @Environment(Router.self) private var router
    @Namespace private var zoomNS
    @State private var delightLab = false

    var body: some View {
        @Bindable var router = router
        NavigationStack(path: $router.path) {
            ZStack(alignment: .bottom) {
                Group {
                    switch router.tab {
                    case .cases: HomeView()
                    case .favorites: FavoritesView()
                    case .journal: JournalView()
                    case .settings: SettingsView()
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .id(router.tab)
                .transition(.opacity.combined(with: .scale(scale: 0.98)))
                FloatingTabBar()
            }
            .navigationDestination(for: Route.self) { route in
                switch route {
                case .unlock(let id): UnlockView(caseID: id)
                case .vaultCase(let id): CaseView(caseID: id).lkZoomTarget(id)
                case .file(let fid, let cid): FileViewerView(fileID: fid, caseID: cid)
                case .trash: TrashView()
                case .sessions: SessionsView()
                case .plans: PlansView()
                case .chats: ChatListView()
                case .chat(let id): ChatView(contactID: id)
                case .addContact: AddContactView()
                case .safety(let id): SafetyNumberView(contactID: id)
                case .inbox: InboxView()
                case .accountCenter: AccountCenterView()
                case .archive: ArchiveView()
                case .blocked: BlockedView()
                case .accessibility: AccessibilitySettingsView()
                case .appearance: AppearanceView()
                case .help: HelpView()
                case .privacyCenter: PrivacyCenterView()
                case .about: AboutView()
                }
            }
        }
        .tint(.lkAccent)
        .environment(\.lkZoomNS, zoomNS)
        .animation(.easeOut(duration: 0.22), value: router.tab)
        .fullScreenCover(item: $router.cover) { cover in
            switch cover {
            case .newCase: NewCaseFlowView()
            case .recap: RecapView()
            }
        }
        .sheet(item: $router.sheet) { sheet in
            switch sheet {
            case .deleteCase(let id):
                DeleteCaseSheet(caseID: id)
                    .presentationDetents([.large])
                    .presentationBackground(Color.lkCard)
            }
        }
        .simultaneousGesture(TapGesture().onEnded { store.noteActivity() })
        #if DEBUG
        .fullScreenCover(isPresented: $delightLab) { DelightLabView() }
        // Только для автотестов: сразу открыть кейс по имени (аргумент запуска -lokeyOpenCase "Имя").
        // -lokeyTab settings|favorites|journal и -lokeyRoute accountCenter|chats|help|privacyCenter|about|accessibility|archive|blocked
        .task {
            let a = ProcessInfo.processInfo.arguments
            func arg(_ k: String) -> String? { a.firstIndex(of: k).flatMap { $0 + 1 < a.count ? a[$0 + 1] : nil } }
            if let t = arg("-lokeyTab"), let tab = AppTab(rawValue: t) { router.tab = tab }
            if let d = arg("-lokeyLockAllAfter"), let sec = Double(d) {
                try? await Task.sleep(for: .seconds(sec))
                await store.lockAll()
            }
            if a.contains("-lokeyDelightLab") { try? await Task.sleep(for: .seconds(1)); delightLab = true }
            if a.contains("-lokeyRecap") {
                for _ in 0..<60 where store.phase != .signedIn { try? await Task.sleep(for: .milliseconds(250)) }
                try? await Task.sleep(for: .seconds(1.2))
                router.cover = .recap
            }
            if let r = arg("-lokeyRoute") {
                let map: [String: Route] = ["accountCenter": .accountCenter, "chats": .chats, "help": .help, "privacyCenter": .privacyCenter,
                                            "about": .about, "accessibility": .accessibility, "appearance": .appearance, "archive": .archive, "blocked": .blocked,
                                            "sessions": .sessions, "plans": .plans, "trash": .trash]
                if let route = map[r] { try? await Task.sleep(for: .seconds(1.5)); router.push(route) }
            }
        }
        .task {
            let a = ProcessInfo.processInfo.arguments
            guard let i = a.firstIndex(of: "-lokeyOpenCase"), i + 1 < a.count else { return }
            for _ in 0..<40 {
                if let c = store.cases.first(where: { $0.name == a[i + 1] && $0.isUnlocked }) { router.push(.vaultCase(caseID: c.id)); return }
                try? await Task.sleep(for: .milliseconds(250))
            }
        }
        #endif
    }
}

/// Плавающая панель из макета: 4 вкладки и круглая «+» по центру.
struct FloatingTabBar: View {
    @Environment(Router.self) private var router
    @Namespace private var pillNS
    @State private var bumps: [AppTab: Int] = [:]

    var body: some View {
        HStack(spacing: 0) {
            tab(.cases, "square.grid.2x2", "Кейсы")
            tab(.favorites, "star", "Избранное")
            Button { router.cover = .newCase } label: {
                Image(systemName: "plus").font(.system(size: 22, weight: .heavy))
                    .foregroundStyle(Color.lkBg)
                    .frame(width: 52, height: 52).background(Color.lkAccent, in: Circle())
            }
            .buttonStyle(LKPressStyle(scale: 0.88)).accessibilityLabel("Новый кейс")
            .frame(maxWidth: .infinity)
            tab(.journal, "waveform.path.ecg", "Журнал")
            tab(.settings, "slider.horizontal.3", "Настройки")
        }
        .padding(.horizontal, 8).frame(height: 68)
        .background(.ultraThinMaterial, in: Capsule())
        .background(Color.lkCard2.opacity(0.6), in: Capsule())
        .overlay(Capsule().stroke(Color.lkBorder, lineWidth: 1))
        .padding(.horizontal, 16).padding(.bottom, 8)
    }

    private func tab(_ t: AppTab, _ icon: String, _ title: String) -> some View {
        let on = router.tab == t
        return Button {
            withAnimation(LKMotion.snappy) { router.tab = t }
            bumps[t, default: 0] += 1
        } label: {
            VStack(spacing: 3) {
                Image(systemName: on && t == .favorites ? "star.fill" : icon).font(.system(size: 21, weight: .medium))
                    .scaleEffect(on ? 1.12 : 1)
                    .modifier(TabIconBump(tab: t, trigger: bumps[t] ?? 0))
                Text(title).font(.lk(10, on ? .bold : .semibold))
            }
            .foregroundStyle(on ? Color.lkAccent : Color.lkMuted)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background {
                if on {
                    Capsule().fill(Color.lkAccent.opacity(0.12)).padding(.vertical, 4)
                        .matchedGeometryEffect(id: "tabPill", in: pillNS)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(LKPressStyle(scale: 0.9))
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// Нужно, чтобы работал свайп «назад» при скрытом системном navigation bar.
extension UINavigationController: UIGestureRecognizerDelegate {
    override open func viewDidLoad() {
        super.viewDidLoad()
        interactivePopGestureRecognizer?.delegate = self
    }
    public func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        viewControllers.count > 1
    }
}

/// Размер текста из «Специальных возможностей»: «Как в iOS» не трогает системный Dynamic Type.
private struct AppTextSizeModifier: ViewModifier {
    let size: AppTextSize
    func body(content: Content) -> some View {
        if let t = size.dynamicType { content.dynamicTypeSize(t) } else { content }
    }
}
