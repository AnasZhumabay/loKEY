import SwiftUI

/// Настройки в формате Instagram: поиск сверху, «Центр аккаунта», плоские разделы со строками,
/// внизу — поддержка, информация и выход.
struct SettingsView: View {
    @Environment(AppStore.self) private var store
    @Environment(Router.self) private var router

    @State private var query = ""
    @FocusState private var searchFocused: Bool
    @State private var confirmErase = false
    @State private var sub: SubScreen?
    @State private var pickAutoLock = false
    @State private var pickLanguage = false
    @State private var confirmSignOut = false

    private enum SubScreen: String, Identifiable {
        case reminders, backup, shared, panic
        var id: String { rawValue }
    }
    private let locks: [(Int, String)] = [(0, "Сразу"), (1, "1 мин"), (5, "5 мин"), (15, "15 мин")]

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                header
                searchField.padding(.horizontal, 16).padding(.bottom, 6)
                let q = query.trimmingCharacters(in: .whitespaces)
                if q.isEmpty {
                    accountCenter.lkAppear(0)
                    ForEach(Array(sections.enumerated()), id: \.element.id) { i, s in
                        SettingsSectionView(section: s).lkAppear(min(i + 1, 6))
                        SettingsBand()
                    }
                    signOutSection
                    footer
                } else {
                    searchResults(q)
                }
            }
            .padding(.top, 8).padding(.bottom, 120)
        }
        .scrollIndicators(.hidden)
        .scrollDismissesKeyboard(.interactively)
        .lkScreen(strength: 0.12)
        .sheet(item: $sub) { which in
            Group {
                switch which {
                case .reminders: RemindersView()
                case .backup: BackupSettingsView()
                case .shared: SharedCasesView()
                case .panic: PanicSettingsView()
                }
            }
            .environment(store).environment(router)
            .presentationDetents([.large]).presentationBackground(Color.lkBg)
        }
        .confirmationDialog("Автоблокировка", isPresented: $pickAutoLock, titleVisibility: .visible) {
            ForEach(locks, id: \.0) { v, label in
                Button(store.autoLockMinutes == v ? "✓ \(tr(label))" : tr(label)) {
                    withAnimation(LKMotion.snappy) { store.autoLockMinutes = v }
                    Haptics.soft()
                }
            }
            Button("Отмена", role: .cancel) {}
        } message: { Text("Через сколько закрывать открытый кейс без действий") }
        .confirmationDialog("Язык", isPresented: $pickLanguage, titleVisibility: .visible) {
            ForEach(AppLanguage.allCases) { l in
                Button(store.language == l ? "✓ \(tr(l.title))" : tr(l.title)) { store.language = l }
            }
            Button("Отмена", role: .cancel) {}
        }
        .confirmationDialog("Выйти из аккаунта?", isPresented: $confirmSignOut, titleVisibility: .visible) {
            Button("Выйти", role: .destructive) { Task { await store.signOut() } }
            Button("Выйти и стереть все данные с устройства", role: .destructive) { confirmErase = true }
            Button("Отмена", role: .cancel) {}
        } message: {
            Text("Все кейсы будут закрыты. Ключи останутся на этом устройстве (они сохраняются даже после удаления приложения). Чтобы стереть их, выберите «Выйти и стереть все данные».")
        }
        .confirmationDialog("Стереть все данные с этого устройства?", isPresented: $confirmErase, titleVisibility: .visible) {
            Button("Стереть и выйти", role: .destructive) { Task { await store.eraseEverythingLocal() } }
            Button("Отмена", role: .cancel) {}
        } message: {
            Text("Будут стёрты ключи всех кейсов, PIN под принуждением, ключи чатов, история чатов, кэш и напоминания. На сервере файлы остаются, но открыть кейс можно будет только ключом, файлом ключа или 12 словами. Названия кейсов вернуть не получится. Убедитесь, что ключи сохранены.")
        }
    }

    // MARK: Шапка и поиск

    private var header: some View {
        Text("Настройки и действия").font(.lk(26, .heavy)).tracking(-0.7)
            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            .padding(.horizontal, 20).padding(.bottom, 8)
            .accessibilityAddTraits(.isHeader)
    }

    private var searchField: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").font(.system(size: 15, weight: .semibold)).foregroundStyle(Color.lkMuted)
                .accessibilityHidden(true)
            TextField("Поиск", text: $query)
                .font(.lk(16, .medium)).focused($searchFocused)
                .textInputAutocapitalization(.never).autocorrectionDisabled()
                .submitLabel(.search).tint(Color.lkAccent)
            if !query.isEmpty {
                Button { withAnimation(LKMotion.snappy) { query = "" } } label: {
                    Image(systemName: "xmark.circle.fill").font(.system(size: 16)).foregroundStyle(Color.lkMuted)
                        .frame(width: 44, height: 44)
                }
                .accessibilityLabel("Очистить поиск")
            }
        }
        .padding(.leading, 12).frame(height: 40)
        .background(Color.lkCard2, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .animation(LKMotion.snappy, value: query.isEmpty)
    }

    @ViewBuilder private func searchResults(_ q: String) -> some View {
        let hits = ([accountItem] + sections.flatMap(\.items) + [signOutItem]).filter { $0.matches(q) }
        if hits.isEmpty {
            VStack(spacing: 10) {
                Image(systemName: "magnifyingglass").font(.system(size: 28, weight: .light)).foregroundStyle(Color.lkMuted)
                Text(trf("Ничего не найдено по «%@»", q)).font(.lk(16, .bold)).multilineTextAlignment(.center)
                Text("Попробуйте «пароль», «чат», «копия» или «архив»")
                    .font(.lk(14, .medium)).foregroundStyle(Color.lkMuted).multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity).padding(.horizontal, 32).padding(.top, 48)
        } else {
            SettingsHeader(title: "Результаты")
            SettingsCard {
                ForEach(Array(hits.enumerated()), id: \.element.id) { i, item in
                    if i > 0 { SettingsDivider() }
                    SettingsItemRow(item: item)
                }
            }
        }
    }

    // MARK: Центр аккаунта

    private var accountItem: SettingsItem {
        SettingsItem(id: "account", icon: "person.crop.circle", title: "Центр аккаунта",
                     subtitle: "Пароль, Face ID, двухфакторный вход, устройства",
                     keywords: ["аккаунт", "пароль", "email", "почта", "2fa", "mfa", "face id", "ключи", "12 слов", "устройства", "сеансы", "защита", "account", "password", "security"],
                     action: { router.push(.accountCenter) })
    }

    private var accountCenter: some View {
        let score = store.securityScore
        let color: Color = score >= 0.8 ? .lkAccent : (score >= 0.5 ? .lkWarn : .lkDanger)
        let name = store.account?.username ?? "username"
        return VStack(alignment: .leading, spacing: 0) {
            Button { router.push(.accountCenter) } label: {
                VStack(spacing: 0) {
                    HStack(spacing: 14) {
                        Text(String(name.prefix(1)).uppercased()).font(.lk(24, .heavy)).foregroundStyle(Color.lkBg)
                            .frame(width: 56, height: 56)
                            .background(LinearGradient(colors: [.lkAccent, .lkAccentDim], startPoint: .topLeading, endPoint: .bottomTrailing), in: Circle())
                            .overlay(Circle().stroke(Color.lkInk.opacity(0.12), lineWidth: 1))
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(verbatim: "@\(name)").font(.lk(19, .heavy)).tracking(-0.3).foregroundStyle(Color.lkText).lineLimit(1)
                            Text("Центр аккаунта").font(.lk(13, .medium)).foregroundStyle(Color.lkMuted)
                        }
                        Spacer(minLength: 6)
                        Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold)).foregroundStyle(Color.lkMuted.opacity(0.7))
                            .accessibilityHidden(true)
                    }
                    .padding(16)
                    SettingsDivider(inset: 16)
                    HStack(spacing: 12) {
                        ZStack {
                            Circle().stroke(Color.lkInk.opacity(0.08), lineWidth: 4)
                            Circle().trim(from: 0, to: score).stroke(color, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                                .rotationEffect(.degrees(-90))
                        }
                        .frame(width: 26, height: 26)
                        .animation(LKMotion.spring, value: score)
                        Text(trf("Степень защиты %lld из 100", Int((score * 100).rounded())))
                            .font(.lk(14, .semibold)).foregroundStyle(Color.lkText2)
                        Spacer(minLength: 6)
                        Text(score >= 1 ? "Всё настроено" : "Улучшить").font(.lk(13, .bold)).foregroundStyle(color)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 12)
                }
                .background(
                    LinearGradient(colors: [Color.lkAccent.opacity(0.10), Color.lkCard], startPoint: .topLeading, endPoint: .bottomTrailing),
                    in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).stroke(Color.lkAccent.opacity(0.18), lineWidth: 1))
                .contentShape(Rectangle())
            }
            .buttonStyle(LKPressStyle(scale: 0.98))
            .padding(.horizontal, 16).padding(.top, 10)
            .accessibilityElement(children: .combine)
            .accessibilityHint("Открыть настройки входа и защиты")
        }
    }

    // MARK: Разделы

    private var sections: [SettingsSection] {
        @Bindable var s = store
        let archived = store.archivedCases.count
        let blocked = store.blockedContactIDs.count
        let lockTitle = locks.first { $0.0 == store.autoLockMinutes }?.1 ?? "\(store.autoLockMinutes) мин"
        let storage = store.storage.map { trf("%@ из %@", LKFormat.bytes($0.usedBytes), LKFormat.bytes($0.limitBytes)) }
        return [
            SettingsSection(id: "use", title: "Как вы используете loKEY", items: [
                SettingsItem(id: "recap", icon: "sparkles", title: "Итоги года", subtitle: trf("Твой %lld под замком", RecapSeason.year()),
                             keywords: ["итоги", "год", "статистика", "recap", "year"], action: { router.cover = .recap }),
                SettingsItem(id: "favorites", icon: "star", title: "Избранное", keywords: ["favorites"],
                             action: { router.tab = .favorites }),
                SettingsItem(id: "archive", icon: "archivebox", title: "Архив", keywords: ["archive", "скрытые", "кейсы"],
                             trailing: archived > 0 ? "\(archived)" : nil, action: { router.push(.archive) }),
                SettingsItem(id: "journal", icon: "clock.arrow.circlepath", title: "Журнал событий", keywords: ["activity", "история", "действия"],
                             action: { router.tab = .journal }),
                SettingsItem(id: "reminders", icon: "bell", title: "Сроки документов", keywords: ["уведомления", "напоминания", "notifications"],
                             action: { sub = .reminders }),
                SettingsItem(id: "trash", icon: "trash", title: "Корзина", keywords: ["удалённые", "trash"],
                             action: { router.push(.trash) }),
            ]),
            SettingsSection(id: "protect", title: "Защита", items: [
                SettingsItem(id: "autolock", icon: "timer", title: "Автоблокировка", keywords: ["блокировка", "таймер", "auto-lock"],
                             trailing: lockTitle, action: { pickAutoLock = true }),
                SettingsItem(id: "shake", icon: "iphone.radiowaves.left.and.right", title: "Закрывать встряхиванием",
                             subtitle: "Потрясите телефон — все кейсы закроются", keywords: ["shake"], toggle: $s.shakeToLock),
                SettingsItem(id: "panic", icon: "exclamationmark.shield", title: "Под принуждением",
                             subtitle: "Ложное хранилище и аварийное стирание", keywords: ["паника", "стирание", "duress", "pin"],
                             action: { sub = .panic }),
            ]),
            SettingsSection(id: "visibility", title: "Кто видит ваши данные", items: [
                SettingsItem(id: "widgets", icon: "eye.slash", title: "Скрывать названия в виджетах",
                             subtitle: "Названия кейсов не видны на экране", keywords: ["виджет", "widget", "экран блокировки"],
                             toggle: $s.hideNamesInWidgets),
                SettingsItem(id: "shared", icon: "person.2", title: "Общие кейсы", keywords: ["доступ", "поделиться", "shared"],
                             action: { sub = .shared }),
            ]),
            SettingsSection(id: "people", title: "Как другие могут связаться с вами", items: [
                SettingsItem(id: "chat", icon: "bubble.left.and.bubble.right", title: "Защищённый чат", keywords: ["сообщения", "chat", "messages"],
                             trailing: store.chatUnread > 0 ? "\(store.chatUnread)" : nil, trailingColor: .lkAccent,
                             action: { router.push(.chats) }),
                SettingsItem(id: "blocked", icon: "hand.raised", title: "Заблокированные", keywords: ["блок", "blocked", "контакты"],
                             trailing: blocked > 0 ? "\(blocked)" : nil, action: { router.push(.blocked) }),
            ]),
            SettingsSection(id: "app", title: "Приложение и медиа", items: [
                SettingsItem(id: "backup", icon: "icloud.and.arrow.up", title: "Резервная копия", keywords: ["копия", "backup", "icloud"],
                             action: { sub = .backup }),
                SettingsItem(id: "plans", icon: "externaldrive", title: "Хранилище и тариф", keywords: ["место", "тариф", "storage", "plan"],
                             trailing: storage, action: { router.push(.plans) }),
                SettingsItem(id: "appearance", icon: "circle.lefthalf.filled", title: "Оформление",
                             keywords: ["тема", "светлая", "тёмная", "тёмный", "светлый", "theme", "dark", "light"],
                             trailing: store.appearance.title, action: { router.push(.appearance) }),
                SettingsItem(id: "language", icon: "globe", title: "Язык", keywords: ["language", "тіл"],
                             trailing: store.language.title, action: { pickLanguage = true }),
                SettingsItem(id: "a11y", icon: "accessibility", title: "Специальные возможности",
                             keywords: ["текст", "шрифт", "анимация", "вибрация", "accessibility"],
                             action: { router.push(.accessibility) }),
            ]),
            SettingsSection(id: "info", title: "Информация и поддержка", items: [
                SettingsItem(id: "help", icon: "questionmark.circle", title: "Помощь", keywords: ["вопросы", "faq", "help", "поддержка"],
                             action: { router.push(.help) }),
                SettingsItem(id: "privacy", icon: "lock.shield", title: "Центр конфиденциальности",
                             keywords: ["приватность", "шифрование", "privacy", "данные"],
                             action: { router.push(.privacyCenter) }),
                SettingsItem(id: "about", icon: "info.circle", title: "О приложении", keywords: ["версия", "about", "лицензии"],
                             action: { router.push(.about) }),
            ]),
        ]
    }

    // MARK: Вход

    private var signOutItem: SettingsItem {
        SettingsItem(id: "signout", icon: "rectangle.portrait.and.arrow.right", title: "Выйти из аккаунта",
                     keywords: ["выход", "log out", "sign out"], tint: .lkDanger, chevron: false, action: { confirmSignOut = true })
    }

    private var signOutSection: some View {
        VStack(spacing: 0) {
            SettingsHeader(title: "Вход")
            SettingsCard {
            if let name = store.account?.username {
                HStack(spacing: 16) {
                    Text(String(name.prefix(1)).uppercased()).font(.lk(13, .heavy)).foregroundStyle(Color.lkBg)
                        .frame(width: 30, height: 30)
                        .background(LinearGradient(colors: [.lkAccent, .lkAccentDim], startPoint: .topLeading, endPoint: .bottomTrailing), in: Circle())
                    Text(verbatim: "@\(name)").font(.lk(16, .medium)).lineLimit(1)
                    Spacer()
                    Text("Вы вошли").font(.lk(13, .medium)).foregroundStyle(Color.lkMuted)
                }
                .padding(.horizontal, 16).frame(minHeight: 52)
                .accessibilityElement(children: .combine)
                SettingsDivider()
            }
            SettingsItemRow(item: signOutItem)
            }
        }
    }

    private var footer: some View {
        VStack(spacing: 4) {
            BrandMark().frame(width: 36).opacity(0.5)
            Text(verbatim: "loKEY \(AboutView.version)").font(.lk(12, .medium)).foregroundStyle(Color.lkMuted)
        }
        .frame(maxWidth: .infinity).padding(.top, 24)
        .accessibilityElement(children: .combine)
    }
}
