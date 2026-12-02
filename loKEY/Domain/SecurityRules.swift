import Foundation

/// Чистые правила безопасности, которые нужны и UI, и ядру (UI не должен знать про Core).
enum SecurityRules {
    /// Длина PIN «под принуждением».
    static let duressPINLength = 6

    static func isDuressPINFormatValid(_ pin: String) -> Bool {
        pin.count == duressPINLength && pin.allSatisfy { $0.isASCII && $0.isNumber }
    }

    /// Оценка надёжности фразы 0…4 (для индикатора). Не гарантия стойкости. Считается по оценке энтропии (`BackupPassphrasePolicy`).
    static func passphraseStrength(_ s: String) -> Int { BackupPassphrasePolicy.strength(s) }
}

/// Пароль резервной копии (F-14). Копия может лежать на сервере или в iCloud, поэтому атакующий с файлом перебирает пароль офлайн.
/// PBKDF2 хорошо ускоряется на GPU, а стойкого memory-hard KDF в системных библиотеках нет, поэтому защита здесь = энтропия пароля.
/// Оценка консервативная и приблизительная: она нужна, чтобы отсечь заведомо слабое, а не чтобы доказать стойкость.
enum BackupPassphrasePolicy {
    static let minLength = 12
    /// Ниже этого создать копию нельзя (~2^56 переборов: годы работы кластера GPU при 1 000 000 раундов).
    static let acceptableBits = 56.0
    /// Рекомендуемый уровень: сгенерированная фраза из 10 слов (по 8 бит на слово).
    static let strongBits = 80.0
    static let generatedWordCount = 10

    /// Случайная фраза из слов списка восстановления (256 слов, 8 бит на слово), без повторов.
    static func generate(words: Int = generatedWordCount) -> String {
        var g = SystemRandomNumberGenerator()
        var picked: [String] = []
        while picked.count < words {
            let w = RecoveryWords.list[Int(UInt8.random(in: 0...255, using: &g))]
            if !picked.contains(w) { picked.append(w) }
        }
        return picked.joined(separator: " ")
    }

    private static let common: Set<String> = [
        "password", "passw0rd", "qwerty", "qwertyuiop", "letmein", "iloveyou", "admin", "welcome", "monkey", "dragon", "football",
        "abc", "abcdef", "lokey", "backup", "secret", "пароль", "йцукен", "привет", "qazwsx", "азербайджан", "казахстан"
    ]

    /// Заведомо слабое: из списка частых паролей, одни и те же символы, ряд подряд идущих символов («abcdefgh1234»).
    static func isCommon(_ s: String) -> Bool {
        let low = s.lowercased()
        let core = String(low.filter { $0.isLetter })
        if common.contains(low) || common.contains(core) { return true }
        let chars = Array(low.unicodeScalars.map { Int($0.value) })
        guard chars.count >= 4 else { return false }
        if Set(chars).count <= 2 { return true }
        var steps = 0
        for i in 1..<chars.count where abs(chars[i] - chars[i - 1]) <= 1 { steps += 1 }
        return Double(steps) >= Double(chars.count - 1) * 0.8
    }

    /// Оценка энтропии в битах. Фраза из слов: слово из нашего списка = 8 бит, любое другое = 11 бит (словарь ~2000 слов),
    /// повтор слова не даёт ничего, цифра ≈ 3,3 бита, прочие символы ≈ 5 бит. Остальные пароли: длина с поправкой на повторы
    /// символов × log2(алфавит) × 0,6 (поправка на то, что пароль придуман человеком, а не выбран случайно).
    static func estimatedBits(_ raw: String) -> Double {
        let s = raw.precomposedStringWithCanonicalMapping
        if isCommon(s) { return 0 }
        let tokens = s.split(whereSeparator: { !$0.isLetter && !$0.isNumber })
        let wordTokens = tokens.filter { $0.allSatisfy(\.isLetter) }
        if wordTokens.count >= 2 {
            let listed = Set(RecoveryWords.list)
            var seen = Set<String>()
            var bits = 0.0
            for t in wordTokens {
                let w = String(t).lowercased().replacingOccurrences(of: "ё", with: "е")
                guard seen.insert(w).inserted else { continue }
                bits += listed.contains(w) ? 8 : 11
            }
            for t in tokens where !t.allSatisfy(\.isLetter) {
                for ch in t { bits += ch.isNumber ? 3.3 : 5 }
            }
            return bits
        }
        let unique = Set(s).count
        let effective = Double(unique) + 0.25 * Double(max(0, s.count - unique))
        var pool = 0.0
        if s.contains(where: { $0.isLowercase }) { pool += 26 }
        if s.contains(where: { $0.isUppercase }) { pool += 26 }
        if s.contains(where: { $0.isNumber }) { pool += 10 }
        if s.contains(where: { !$0.isLetter && !$0.isNumber }) { pool += 33 }
        guard pool > 1 else { return 0 }
        return effective * log2(pool) * 0.6
    }

    /// 0…4 по оценке энтропии: <28, <40, <56, <80, ≥80 бит.
    static func strength(_ s: String) -> Int {
        let b = estimatedBits(s)
        if b >= strongBits { return 4 }
        if b >= acceptableBits { return 3 }
        if b >= 40 { return 2 }
        if b >= 28 { return 1 }
        return 0
    }

    static func isAcceptable(_ s: String) -> Bool { s.count >= minLength && estimatedBits(s) >= acceptableBits }
}
