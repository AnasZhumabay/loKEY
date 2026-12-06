import SwiftUI

// Общие элементы экранов настроек в стиле карточек iOS:
// разделы — скруглённые карточки, у каждой строки цветная плитка с иконкой,
// значение справа и шеврон, разделители с отступом от плитки.

/// Один пункт настроек. Либо переход (`action`), либо переключатель (`toggle`).
struct SettingsItem: Identifiable {
    let id: String
    let icon: String
    let title: String
    var subtitle: String? = nil
    /// Слова для поиска (кроме заголовка и подписи).
    var keywords: [String] = []
    var trailing: String? = nil
    var trailingColor: Color = .lkMuted
    /// Цвет заголовка (например, красный у «Выйти»).
    var tint: Color = .lkText
    var toggle: Binding<Bool>? = nil
    var disabled = false
    /// Шеврон справа (у «Выйти» не нужен).
    var chevron = true
    var action: (() -> Void)? = nil

    /// Плитка и значок берутся по id: одинаковые пункты на разных экранах выглядят одинаково.
    var tile: SettingsTileStyle { SettingsPalette.style(for: id) }
    var symbol: String { SettingsPalette.symbol(for: id) ?? icon }

    func matches(_ q: String) -> Bool {
        let hay = ([tr(title), title, subtitle.map(tr) ?? ""] + keywords).joined(separator: " ")
        return hay.localizedCaseInsensitiveContains(q)
    }
}

/// Насыщенные градиенты плиток (только для фона иконок, текст на них не кладётся).
enum SettingsTileStyle {
    case teal, blue, purple, orange, yellow, red, green, gray
    var colors: [Color] {
        switch self {
        case .teal:   return [Color(hex: 0x3ED1C8), Color(hex: 0x1F9690)]
        case .blue:   return [Color(hex: 0x5B9BFF), Color(hex: 0x2F68E0)]
        case .purple: return [Color(hex: 0xA88BFF), Color(hex: 0x6E4FE0)]
        case .orange: return [Color(hex: 0xFFA552), Color(hex: 0xEB7414)]
        case .yellow: return [Color(hex: 0xFFCF4D), Color(hex: 0xF0A30A)]
        case .red:    return [Color(hex: 0xFF7A6B), Color(hex: 0xDE3C33)]
        case .green:  return [Color(hex: 0x4FD68A), Color(hex: 0x20A35C)]
        case .gray:   return [Color(hex: 0x9AA3B0), Color(hex: 0x646D7A)]
        }
    }
}

enum SettingsPalette {
    static func style(for id: String) -> SettingsTileStyle {
        switch id {
        case "favorites": return .yellow
        case "shake", "keys", "haptics", "reminders": return .orange
        case "archive", "backup", "email", "a11y", "language": return .blue
        case "journal", "shared", "plans", "privacy", "mfa", "motion": return .purple
        case "panic", "blocked", "signout": return .red
        case "sessions", "chat": return .green
        case "appearance": return .gray
        case "recap": return .purple
        case "trash", "widgets", "about", "ios", "licenses": return .gray
        default: return .teal
        }
    }

    /// Единый набор залитых SF Symbols.
    static func symbol(for id: String) -> String? {
        switch id {
        case "account": return "person.crop.circle.fill"
        case "favorites": return "star.fill"
        case "archive": return "archivebox.fill"
        case "journal": return "waveform.path.ecg.rectangle.fill"
        case "reminders": return "bell.badge.fill"
        case "trash": return "trash.fill"
        case "autolock": return "lock.badge.clock.fill"
        case "shake": return "iphone.radiowaves.left.and.right"
        case "panic": return "exclamationmark.shield.fill"
        case "widgets": return "eye.slash.fill"
        case "shared": return "person.2.fill"
        case "chat": return "bubble.left.and.bubble.right.fill"
        case "blocked": return "hand.raised.fill"
        case "backup": return "arrow.clockwise.icloud.fill"
        case "plans": return "externaldrive.fill"
        case "language": return "globe.americas.fill"
        case "appearance": return "circle.lefthalf.filled"
        case "recap": return "sparkles"
        case "a11y": return "accessibility"
        case "help": return "questionmark.bubble.fill"
        case "privacy": return "lock.shield.fill"
        case "about": return "info.circle.fill"
        case "signout": return "rectangle.portrait.and.arrow.right.fill"
        case "faceid": return "faceid"
        case "mfa": return "checkmark.shield.fill"
        case "email": return "envelope.fill"
        case "keys": return "key.fill"
        case "sessions": return "laptopcomputer.and.iphone"
        case "motion": return "sparkles"
        case "haptics": return "hand.tap.fill"
        case "ios": return "gearshape.fill"
        case "licenses": return "doc.text.fill"
        default: return nil
        }
    }
}

struct SettingsSection: Identifiable {
    let id: String
    let title: String?
    let items: [SettingsItem]
}

/// Заголовок над карточкой (без прописных: иначе «loKEY» и «iOS» искажаются).
struct SettingsHeader: View {
    let title: String
    var body: some View {
        Text(LocalizedStringKey(title))
            .font(.lk(14, .bold)).foregroundStyle(Color.lkMuted)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 32).padding(.top, 22).padding(.bottom, 8)
            .accessibilityAddTraits(.isHeader)
    }
}

/// Раньше — полоса между разделами; в карточном стиле разделы разделяет воздух.
struct SettingsBand: View {
    var body: some View { Color.clear.frame(height: 2).accessibilityHidden(true) }
}

/// Карточка-контейнер для строк.
struct SettingsCard<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(spacing: 0) { content }
            .background(Color.lkCard, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Color.lkBorderSoft, lineWidth: 1))
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal, 16)
    }
}

/// Разделитель внутри карточки: начинается от текста, а не от края.
struct SettingsDivider: View {
    var inset: CGFloat = 60
    var body: some View {
        Rectangle().fill(Color.lkInk.opacity(0.08)).frame(height: 0.5).padding(.leading, inset)
            .accessibilityHidden(true)
    }
}

/// Подсветка строки при нажатии, как в системных списках.
struct SettingsRowStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .background(Color.lkInk.opacity(configuration.isPressed ? 0.07 : 0))
            .animation(.easeOut(duration: configuration.isPressed ? 0.05 : 0.25), value: configuration.isPressed)
    }
}

/// Плитка с иконкой: насыщенный градиент, белый залитый значок, мягкий блик сверху.
struct SettingsTile: View {
    let icon: String
    let style: SettingsTileStyle
    var size: CGFloat = 30
    var body: some View {
        let shape = RoundedRectangle(cornerRadius: size * 0.27, style: .continuous)
        Image(systemName: icon)
            .font(.system(size: size * 0.5, weight: .semibold))
            .symbolRenderingMode(.monochrome)
            .foregroundStyle(.white)
            .shadow(color: .black.opacity(0.18), radius: 1, y: 0.5)
            .frame(width: size, height: size)
            .background(LinearGradient(colors: style.colors, startPoint: .top, endPoint: .bottom), in: shape)
            .overlay(
                shape.fill(LinearGradient(colors: [.white.opacity(0.22), .clear], startPoint: .top, endPoint: .center))
                    .allowsHitTesting(false))
            .overlay(shape.strokeBorder(.white.opacity(0.14), lineWidth: 0.5))
            .accessibilityHidden(true)
    }
}

struct SettingsItemRow: View {
    let item: SettingsItem

    var body: some View {
        if let binding = item.toggle {
            HStack(spacing: 12) {
                label
                Spacer(minLength: 8)
                if item.disabled { ProgressView() }
                Toggle(tr(item.title), isOn: binding).labelsHidden().toggleStyle(LKLockToggleStyle()).disabled(item.disabled)
                    .sensoryFeedback(.selection, trigger: binding.wrappedValue) { _, _ in LKA11y.haptics }
            }
            .padding(.horizontal, 16).frame(minHeight: 52)
            .accessibilityElement(children: .combine)
        } else {
            Button { item.action?() } label: {
                HStack(spacing: 10) {
                    label.layoutPriority(1)
                    Spacer(minLength: 8)
                    if let t = item.trailing {
                        Text(LocalizedStringKey(t)).font(.lk(15, .medium)).foregroundStyle(item.trailingColor)
                            .lineLimit(1).truncationMode(.middle)
                    }
                    if item.chevron {
                        Image(systemName: "chevron.right").font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(Color.lkMuted.opacity(0.7))
                            .accessibilityHidden(true)
                    }
                }
                .padding(.horizontal, 16).frame(minHeight: 52)
                .contentShape(Rectangle())
            }
            .buttonStyle(SettingsRowStyle())
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)
        }
    }

    private var label: some View {
        HStack(spacing: 14) {
            SettingsTile(icon: item.symbol, style: item.tile)
            VStack(alignment: .leading, spacing: 2) {
                Text(LocalizedStringKey(item.title)).font(.lk(16, .semibold)).foregroundStyle(item.tint)
                    .lineLimit(2).fixedSize(horizontal: false, vertical: true)
                if let s = item.subtitle {
                    Text(LocalizedStringKey(s)).font(.lk(13, .regular)).foregroundStyle(Color.lkMuted)
                        .lineLimit(2).fixedSize(horizontal: false, vertical: true)
                }
            }
        }
        .padding(.vertical, 10)
    }
}

/// Раздел: заголовок и карточка со строками.
struct SettingsSectionView: View {
    let section: SettingsSection
    var body: some View {
        VStack(spacing: 0) {
            if let t = section.title { SettingsHeader(title: t) }
            SettingsCard {
                ForEach(Array(section.items.enumerated()), id: \.element.id) { i, item in
                    if i > 0 { SettingsDivider() }
                    SettingsItemRow(item: item)
                }
            }
        }
    }
}

/// Каркас вложенного экрана настроек: шапка с «Назад», прокрутка, фон.
struct SettingsPage<Content: View>: View {
    let title: String
    @ViewBuilder var content: Content
    var body: some View {
        VStack(spacing: 0) {
            LKTopBar(title: tr(title)) { Color.clear.frame(width: 44, height: 44) }
                .padding(.horizontal, 16).padding(.top, 8).padding(.bottom, 4)
            ScrollView {
                VStack(spacing: 0) { content }
                    .padding(.bottom, 60)
            }
            .scrollIndicators(.hidden)
        }
        .lkScreen(strength: 0.12)
        .navigationBarBackButtonHidden(true).toolbar(.hidden, for: .navigationBar)
    }
}

/// Пояснение под карточкой.
struct SettingsFootnote: View {
    let text: String
    var body: some View {
        Text(LocalizedStringKey(text))
            .font(.lk(13, .regular)).foregroundStyle(Color.lkMuted)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 32).padding(.top, 8).padding(.bottom, 4)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// Пустое состояние вложенного экрана.
struct SettingsEmptyState: View {
    let icon: String
    let title: String
    let text: String
    var body: some View {
        VStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 30, weight: .semibold)).foregroundStyle(Color.lkBg)
                .frame(width: 76, height: 76)
                .background(LinearGradient(colors: [.lkAccent, .lkAccentDim], startPoint: .topLeading, endPoint: .bottomTrailing),
                            in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                .shadow(color: Color.lkAccent.opacity(0.3), radius: 16, y: 6)
                .modifier(LKSwing())
            Text(LocalizedStringKey(title)).font(.lk(20, .heavy))
            Text(LocalizedStringKey(text)).font(.lk(14, .medium)).foregroundStyle(Color.lkMuted)
                .multilineTextAlignment(.center).fixedSize(horizontal: false, vertical: true)
        }
        .frame(maxWidth: .infinity).padding(.horizontal, 32).padding(.top, 70)
        .accessibilityElement(children: .combine)
    }
}
