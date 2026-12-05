import SwiftUI
import UIKit

// MARK: - Цвета (токены из макетов: светлая и тёмная тема)

extension UIColor {
    convenience init(hex: UInt32, alpha: CGFloat = 1) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255,
                  blue: CGFloat(hex & 0xFF) / 255, alpha: alpha)
    }
}

extension Color {
    init(hex: UInt32, opacity: Double = 1) {
        self.init(.sRGB,
                  red: Double((hex >> 16) & 0xFF) / 255,
                  green: Double((hex >> 8) & 0xFF) / 255,
                  blue: Double(hex & 0xFF) / 255,
                  opacity: opacity)
    }
    /// Цвет, который меняется вместе с темой (светлая / тёмная).
    init(light: UInt32, dark: UInt32, opacity: Double = 1) {
        self.init(UIColor { t in
            UIColor(hex: t.userInterfaceStyle == .light ? light : dark, alpha: CGFloat(opacity))
        })
    }
    static let lkBg = Color(light: 0xF4F5F7, dark: 0x0E1115)
    static let lkCard = Color(light: 0xFFFFFF, dark: 0x161A20)
    static let lkCard2 = Color(light: 0xEEF0F3, dark: 0x1C2128)
    static let lkRaised = Color(light: 0xE6E9ED, dark: 0x20252D)
    static let lkTrack = Color(light: 0xDCE0E5, dark: 0x2A3038)
    static let lkAccent = Color(light: 0x0A7770, dark: 0x3EC6BE)      // светлая: 4.9:1 на фоне
    static let lkAccentDim = Color(light: 0x07625D, dark: 0x2C8F89)
    static let lkText = Color(light: 0x12161B, dark: 0xF2F2EE)
    static let lkText2 = Color(light: 0x3B4450, dark: 0xC9CED4)
    static let lkMuted = Color(light: 0x5F6873, dark: 0x8B939E)       // контраст ≥ 4.5:1 на фоне и карточке
    /// Вторичный текст в пояснениях (раньше 0xA9B0B8).
    static let lkSub = Color(light: 0x4D5562, dark: 0xA9B0B8)
    /// «Чернила» для полупрозрачных линий и подложек: белые в тёмной теме, чёрные в светлой.
    static let lkInk = Color(light: 0x000000, dark: 0xFFFFFF)
    static let lkBorder = Color.lkInk.opacity(0.08)
    static let lkBorderSoft = Color.lkInk.opacity(0.06)
    static let lkGrabber = Color(light: 0xC9CED5, dark: 0x3A414B)
    static let lkDanger = Color(light: 0xC2362C, dark: 0xFF8A7E)
    static let lkDangerSolid = Color(hex: 0xC9403A)
    static let lkWarn = Color(light: 0xA65508, dark: 0xF2A65A)
    static let lkWarnText = Color(light: 0x8A4B0C, dark: 0xF6C795)
    static let lkPurple = Color(light: 0x6545D2, dark: 0xC7B4FF)
    static let lkBlue = Color(light: 0x2D62D2, dark: 0x86AEFF)
}

// MARK: - Типографика (SF Pro; Manrope из макета можно подключить файлом шрифта)

extension Font {
    static func lk(_ size: CGFloat, _ weight: Font.Weight = .regular) -> Font {
        if LKFont.available { return .custom("Manrope", size: size).weight(weight) }
        return .system(size: size, weight: weight, design: .default)
    }
    static func lkMono(_ size: CGFloat, _ weight: Font.Weight = .semibold) -> Font {
        .system(size: size, weight: weight, design: .monospaced)
    }
}

// MARK: - Семантика доменных типов

extension SecurityLevel {
    var title: String {
        switch self { case .standard: return "STANDARD"; case .sensitive: return "SENSITIVE"; case .critical: return "CRITICAL" }
    }
    var tint: Color {
        switch self { case .standard: return .lkMuted; case .sensitive: return .lkPurple; case .critical: return .lkWarn }
    }
}

extension CaseIcon {
    var systemName: String {
        switch self {
        case .document: return "person.text.rectangle"
        case .wallet: return "creditcard"
        case .health: return "heart.text.square"
        case .home: return "house"
        case .travel: return "airplane"
        case .work: return "briefcase"
        case .photo: return "photo"
        case .key: return "key"
        }
    }
    var title: String {
        switch self {
        case .document: return "Документы"; case .wallet: return "Финансы"; case .health: return "Здоровье"
        case .home: return "Дом"; case .travel: return "Поездки"; case .work: return "Работа"
        case .photo: return "Фото"; case .key: return "Ключи"
        }
    }
}

extension FileKind {
    var label: String {
        switch self {
        case .pdf: return "PDF"; case .jpg: return "JPG"; case .heic: return "HEIC"; case .png: return "PNG"
        case .video: return "MOV"; case .note: return "NOTE"; case .password: return "PASS"; case .card: return "CARD"
        case .other: return "FILE"
        }
    }
    var systemName: String {
        switch self {
        case .pdf, .other: return "doc.text"
        case .jpg, .heic, .png: return "photo"
        case .video: return "video"
        case .note: return "note.text"
        case .password: return "key"
        case .card: return "creditcard"
        }
    }
    var tint: Color { self == .pdf ? .lkWarn : .lkAccent }
}

enum LKFormat {
    static func bytes(_ n: Int64) -> String {
        let f = ByteCountFormatter()
        f.allowedUnits = [.useKB, .useMB, .useGB]
        f.countStyle = .file
        return f.string(fromByteCount: n)
    }
    static func clock(_ seconds: Int) -> String {
        String(format: "%d:%02d", seconds / 60, seconds % 60)
    }
}

// MARK: - Haptics (схема из заметки на холсте)

@MainActor
enum Haptics {
    static func soft() { guard LKA11y.haptics else { return }; UIImpactFeedbackGenerator(style: .soft).impactOccurred() }
    static func rigid() { guard LKA11y.haptics else { return }; UIImpactFeedbackGenerator(style: .rigid).impactOccurred() }
    static func heavy() { guard LKA11y.haptics else { return }; UIImpactFeedbackGenerator(style: .heavy).impactOccurred() }
    static func success() { guard LKA11y.haptics else { return }; UINotificationFeedbackGenerator().notificationOccurred(.success) }
    static func warning() { guard LKA11y.haptics else { return }; UINotificationFeedbackGenerator().notificationOccurred(.warning) }
    static func error() { guard LKA11y.haptics else { return }; UINotificationFeedbackGenerator().notificationOccurred(.error) }
    /// Блокировка кейса — двойной щелчок
    static func lock() {
        rigid()
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.12) { rigid() }
    }
}

// MARK: - Шрифт Manrope (variable, OFL) — регистрируется при запуске

enum LKFont {
    nonisolated(unsafe) private(set) static var available = false
    static func register() {
        guard let url = Bundle.main.url(forResource: "Manrope", withExtension: "ttf") else { return }
        CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        available = UIFont(name: "Manrope", size: 12) != nil
    }
}
