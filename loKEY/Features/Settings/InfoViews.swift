import SwiftUI
import UIKit

// MARK: - Специальные возможности

struct AccessibilitySettingsView: View {
    @Environment(AppStore.self) private var store
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.openURL) private var openURL

    var body: some View {
        @Bindable var s = store
        SettingsPage(title: "Специальные возможности") {
            SettingsHeader(title: "Размер текста")
            textSizePicker.padding(.horizontal, 16).padding(.top, 4)
            preview.padding(.horizontal, 16).padding(.top, 12)
            SettingsFootnote(text: "«Как в iOS» берёт размер из настроек телефона.")
            SettingsBand()

            SettingsSectionView(section: SettingsSection(id: "motion", title: "Движение и отклик", items: [
                SettingsItem(id: "motion", icon: "sparkles", title: "Меньше анимаций",
                             subtitle: systemReduceMotion ? "Уже включено в iOS: «Уменьшение движения»" : "Экраны появляются без сдвигов и пружин",
                             toggle: $s.reduceMotionInApp),
                SettingsItem(id: "haptics", icon: "hand.tap", title: "Вибрация при нажатиях",
                             subtitle: "Лёгкий отклик кнопок и действий", toggle: $s.hapticsEnabled),
            ]))
            SettingsBand()

            SettingsSectionView(section: SettingsSection(id: "system", title: "В настройках iOS", items: [
                SettingsItem(id: "ios", icon: "gearshape", title: "Настройки loKEY в iOS",
                             subtitle: "Уведомления, камера, Face ID",
                             action: { if let u = URL(string: UIApplication.openSettingsURLString) { openURL(u) } }),
            ]))
            SettingsFootnote(text: "loKEY поддерживает VoiceOver, жирный шрифт и увеличенный контраст из системных настроек.")
        }
    }

    private var textSizePicker: some View {
        HStack(spacing: 0) {
            ForEach(AppTextSize.allCases) { size in
                let on = store.textSize == size
                Button {
                    withAnimation(LKMotion.snappy) { store.textSize = size }
                    Haptics.soft()
                } label: {
                    Text(LocalizedStringKey(size.title)).font(.lk(13, .bold)).lineLimit(1).minimumScaleFactor(0.7)
                        .foregroundStyle(on ? Color.lkBg : Color.lkText2)
                        .frame(maxWidth: .infinity, minHeight: 40)
                        .background { if on { Capsule().fill(Color.lkAccent) } }
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .padding(4).background(Color.lkCard, in: Capsule())
        .accessibilityElement(children: .contain).accessibilityLabel("Размер текста")
    }

    private var preview: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Паспорт").font(.lk(17, .bold))
            Text("Скан обеих сторон · зашифрован на телефоне").font(.lk(14, .medium)).foregroundStyle(Color.lkMuted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Color.lkCard, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityLabel("Пример текста")
    }
}

// MARK: - Помощь

struct HelpView: View {
    @Environment(Router.self) private var router
    @State private var query = ""
    @State private var open: String?

    private struct QA: Identifiable { let id: String; let q: String; let a: String }
    private let topics: [(String, [QA])] = [
        ("Кейсы и ключи", [
            QA(id: "open", q: "Как открыть кейс?",
               a: "Нажмите на закрытый кейс и подтвердите Face ID. Если Face ID недоступен, введите ключ кейса или 12 слов восстановления."),
            QA(id: "lost", q: "Я потерял ключ. Что делать?",
               a: "Восстановите доступ по 12 словам, которые вы сохранили при создании кейса. Без ключа и без 12 слов открыть кейс нельзя: даже мы не видим содержимое."),
            QA(id: "archive", q: "Чем архив отличается от корзины?",
               a: "Архив только скрывает кейс с главной, файлы остаются на месте. Файлы из корзины удаляются навсегда через 30 дней или сразу, когда вы её очищаете."),
        ]),
        ("Безопасность", [
            QA(id: "server", q: "Что видит сервер?",
               a: "Только зашифрованные данные, их размер и время изменения. Файлы шифруются на телефоне, у каждого кейса свой ключ."),
            QA(id: "duress", q: "Что такое режим «под принуждением»?",
               a: "Отдельный PIN открывает ложное хранилище. Снаружи ничего не меняется, и настоящие кейсы не видны. Настраивается в разделе «Защита»."),
            QA(id: "shake", q: "Как быстро закрыть все кейсы?",
               a: "Потрясите телефон или нажмите «Закрыть все» в виджете. Включается в «Настройки → Защита»."),
        ]),
        ("Чат", [
            QA(id: "e2e", q: "Кто может прочитать мои сообщения?",
               a: "Только вы и собеседник: сообщения шифруются на телефоне. Сверьте код безопасности в меню чата, чтобы убедиться, что общаетесь с нужным человеком."),
            QA(id: "block", q: "Как заблокировать контакт?",
               a: "Откройте чат, нажмите «⋯» и выберите «Заблокировать». Список заблокированных — в «Настройки → Заблокированные»."),
        ]),
        ("Копии и устройства", [
            QA(id: "backup", q: "Как перенести данные на новый телефон?",
               a: "Создайте зашифрованную резервную копию в «Настройки → Резервная копия», затем восстановите её на новом телефоне с тем же паролем копии."),
            QA(id: "device", q: "Я вижу чужое устройство в сеансах",
               a: "Завершите этот сеанс в «Центр аккаунта → Устройства и сеансы», затем смените пароль и включите двухфакторный вход."),
        ]),
    ]

    var body: some View {
        let q = query.trimmingCharacters(in: .whitespaces)
        let filtered = topics.map { ($0.0, $0.1.filter { q.isEmpty || tr($0.q).localizedCaseInsensitiveContains(q) || tr($0.a).localizedCaseInsensitiveContains(q) }) }
            .filter { !$0.1.isEmpty }
        SettingsPage(title: "Помощь") {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").foregroundStyle(Color.lkMuted).accessibilityHidden(true)
                TextField("Поиск по вопросам", text: $query).font(.lk(16, .medium)).tint(Color.lkAccent)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
            }
            .padding(.horizontal, 12).frame(height: 40)
            .background(Color.lkCard2, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .padding(.horizontal, 16).padding(.top, 4)

            if filtered.isEmpty {
                SettingsEmptyState(icon: "questionmark.circle", title: "Ничего не нашли",
                                   text: "Попробуйте другое слово: «ключ», «чат», «копия».")
            }
            ForEach(Array(filtered.enumerated()), id: \.element.0) { i, topic in
                VStack(spacing: 0) {
                    SettingsHeader(title: topic.0)
                    SettingsCard {
                        ForEach(Array(topic.1.enumerated()), id: \.element.id) { i, qa in
                            if i > 0 { SettingsDivider(inset: 16) }
                            item(qa)
                        }
                    }
                }
                .lkAppear(i)
            }
            SettingsBand()
            SettingsSectionView(section: SettingsSection(id: "more", title: "Ещё", items: [
                SettingsItem(id: "privacy", icon: "lock.shield", title: "Центр конфиденциальности", action: { router.push(.privacyCenter) }),
                SettingsItem(id: "journal", icon: "clock.arrow.circlepath", title: "Журнал событий",
                             subtitle: "Проверьте, кто и когда открывал кейсы", action: { router.popToRoot(); router.tab = .journal }),
            ]))
        }
    }

    private func item(_ qa: QA) -> some View {
        let expanded = open == qa.id
        return VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(LKMotion.snappy) { open = expanded ? nil : qa.id }
            } label: {
                HStack(spacing: 12) {
                    Text(LocalizedStringKey(qa.q)).font(.lk(16, .medium)).foregroundStyle(Color.lkText)
                        .multilineTextAlignment(.leading).fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 8)
                    Image(systemName: "chevron.down").font(.system(size: 13, weight: .semibold)).foregroundStyle(Color.lkMuted)
                        .rotationEffect(.degrees(expanded ? 180 : 0))
                        .accessibilityHidden(true)
                }
                .padding(.horizontal, 16).frame(minHeight: 52).contentShape(Rectangle())
            }
            .buttonStyle(SettingsRowStyle())
            .accessibilityAddTraits(expanded ? .isSelected : [])
            .accessibilityHint(expanded ? "Свернуть ответ" : "Показать ответ")
            if expanded {
                Text(LocalizedStringKey(qa.a)).font(.lk(14, .regular)).foregroundStyle(Color.lkText2)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 16).padding(.bottom, 14)
                    .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
    }
}

// MARK: - Центр конфиденциальности

struct PrivacyCenterView: View {
    @Environment(AppStore.self) private var store
    @Environment(Router.self) private var router
    @State private var shield = false

    var body: some View {
        @Bindable var s = store
        SettingsPage(title: "Центр конфиденциальности") {
            hero.lkAppear(0)
            VStack(spacing: 12) {
                fact("lock.fill", .teal, "Шифрование на телефоне",
                     "Файлы шифруются AES-256-GCM ещё до отправки. У каждого кейса свой ключ.")
                fact("eye.slash.fill", .purple, "Сервер не видит содержимое",
                     "На сервере только шифртекст, размер и время изменения. Названия файлов и заметки тоже зашифрованы.")
                fact("bubble.left.and.bubble.right.fill", .green, "Сквозное шифрование чата",
                     "Сообщения шифруются для собеседника. Сверьте код безопасности, чтобы исключить подмену.")
                fact("key.fill", .orange, "Ключи только у вас",
                     "Ключи хранятся в Keychain телефона. Вернуть доступ можно только по ключу кейса или 12 словам.")
            }
            .padding(.horizontal, 16).padding(.top, 8).lkAppear(1)
            SettingsBand()
            SettingsSectionView(section: SettingsSection(id: "controls", title: "Ваши инструменты", items: [
                SettingsItem(id: "sessions", icon: "laptopcomputer.and.iphone", title: "Устройства и сеансы", action: { router.push(.sessions) }),
                SettingsItem(id: "journal", icon: "clock.arrow.circlepath", title: "Журнал событий",
                             action: { router.popToRoot(); router.tab = .journal }),
                SettingsItem(id: "widgets", icon: "eye.slash", title: "Скрывать названия в виджетах", toggle: $s.hideNamesInWidgets),
                SettingsItem(id: "blocked", icon: "hand.raised", title: "Заблокированные", action: { router.push(.blocked) }),
            ])).lkAppear(2)
            SettingsFootnote(text: "Подробнее о защите — в «Помощь → Безопасность».")
        }
        .onAppear { withAnimation(.spring(response: 0.6, dampingFraction: 0.6).delay(0.15)) { shield = true } }
    }

    private var hero: some View {
        VStack(spacing: 12) {
            Image(systemName: "lock.shield.fill").font(.system(size: 44, weight: .semibold))
                .foregroundStyle(LinearGradient(colors: [.lkAccent, .lkPurple], startPoint: .topLeading, endPoint: .bottomTrailing))
                .scaleEffect(shield ? 1 : 0.7).opacity(shield ? 1 : 0)
                .frame(width: 96, height: 96)
                .background(Circle().fill(Color.lkAccent.opacity(0.1)))
                .accessibilityHidden(true)
            Text("Ваши данные — только ваши").font(.lk(22, .heavy)).tracking(-0.4).multilineTextAlignment(.center)
            Text("Как loKEY защищает файлы, ключи и переписку").font(.lk(14, .medium)).foregroundStyle(Color.lkMuted)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity).padding(.horizontal, 24).padding(.vertical, 12)
        .accessibilityElement(children: .combine)
    }

    private func fact(_ icon: String, _ style: SettingsTileStyle, _ title: String, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 14) {
            SettingsTile(icon: icon, style: style, size: 38)
            VStack(alignment: .leading, spacing: 4) {
                Text(LocalizedStringKey(title)).font(.lk(15, .bold))
                Text(LocalizedStringKey(text)).font(.lk(13, .medium)).foregroundStyle(Color.lkMuted)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
        .padding(14)
        .background(Color.lkCard, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .accessibilityElement(children: .combine)
    }
}

// MARK: - О приложении

struct AboutView: View {
    @State private var logoIn = false
    @State private var showLicenses = false

    static var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "0.1.0"
    }
    static var build: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? "1"
    }

    var body: some View {
        SettingsPage(title: "О приложении") {
            VStack(spacing: 10) {
                BrandMark().frame(width: 72)
                    .scaleEffect(logoIn ? 1 : 0.85).opacity(logoIn ? 1 : 0)
                Text(verbatim: "loKEY").font(.lk(26, .heavy)).tracking(-0.6)
                Text("Зашифрованное хранилище документов и защищённый чат")
                    .font(.lk(14, .medium)).foregroundStyle(Color.lkMuted).multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity).padding(.horizontal, 32).padding(.vertical, 16)
            .accessibilityElement(children: .combine)

            SettingsBand()
            SettingsHeader(title: "Приложение")
            SettingsCard {
                info("Версия", Self.version)
                SettingsDivider(inset: 16)
                info("Сборка", Self.build)
                SettingsDivider(inset: 16)
                info("Шифрование файлов", "AES-256-GCM")
                SettingsDivider(inset: 16)
                info("Шифрование чата", "X25519 + AES-GCM")
            }
            SettingsBand()
            SettingsSectionView(section: SettingsSection(id: "legal", title: "Правовая информация", items: [
                SettingsItem(id: "licenses", icon: "doc.text", title: "Лицензии открытого ПО", action: { showLicenses = true }),
            ]))
            Text(verbatim: "© \(Calendar.current.component(.year, from: Date())) loKEY")
                .font(.lk(12, .medium)).foregroundStyle(Color.lkMuted)
                .frame(maxWidth: .infinity).padding(.top, 24)
        }
        .onAppear { withAnimation(.spring(response: 0.55, dampingFraction: 0.7)) { logoIn = true } }
        .sheet(isPresented: $showLicenses) {
            VStack(alignment: .leading, spacing: 14) {
                Capsule().fill(Color.lkTrack).frame(width: 40, height: 5).frame(maxWidth: .infinity)
                Text("Лицензии открытого ПО").font(.lk(22, .heavy))
                VStack(alignment: .leading, spacing: 4) {
                    Text(verbatim: "Manrope").font(.lk(16, .bold))
                    Text(verbatim: "SIL Open Font License 1.1").font(.lk(14, .medium)).foregroundStyle(Color.lkMuted)
                }
                Spacer()
            }
            .padding(20).foregroundStyle(Color.lkText)
            .presentationDetents([.medium]).presentationBackground(Color.lkCard)
        }
    }

    private func info(_ title: String, _ value: String) -> some View {
        HStack {
            Text(LocalizedStringKey(title)).font(.lk(16, .medium))
            Spacer()
            Text(verbatim: value).font(.lk(15, .medium)).foregroundStyle(Color.lkMuted).textSelection(.enabled)
        }
        .padding(.horizontal, 16).frame(minHeight: 48)
        .accessibilityElement(children: .combine)
    }
}
