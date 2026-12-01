import Foundation
import CryptoKit
import CommonCrypto

enum CryptoError: Error, Equatable {
    case sealFailed
    case authenticationFailed
    case malformed
}

/// Вся криптография приложения: AES-256-GCM, HKDF-SHA256, SHA-256, PBKDF2-HMAC-SHA256.
enum CryptoService {
    static let caseKeyInfo = Data("lokey.case.v1".utf8)
    static let checkPrefix = Data("lokey.check".utf8)
    /// 12 байт nonce + 16 байт тега
    static let sealOverhead = 28

    static func randomBytes(_ count: Int) -> Data {
        var g = SystemRandomNumberGenerator()
        return Data((0..<count).map { _ in UInt8.random(in: 0...255, using: &g) })
    }

    // MARK: AES-256-GCM (формат combined: nonce ‖ ciphertext ‖ tag)
    static func seal(_ plain: Data, key: SymmetricKey) throws -> Data {
        do {
            guard let combined = try AES.GCM.seal(plain, using: key).combined else { throw CryptoError.sealFailed }
            return combined
        } catch { throw CryptoError.sealFailed }
    }

    static func open(_ combined: Data, key: SymmetricKey) throws -> Data {
        do {
            return try AES.GCM.open(try AES.GCM.SealedBox(combined: combined), using: key)
        } catch { throw CryptoError.authenticationFailed }
    }

    // MARK: Формат v2: AAD связывает шифртекст с кейсом и файлом (CRYPTO.md, P6.1)
    //
    //  blob = 0x02 ‖ AES-256-GCM.combined(nonce ‖ ct ‖ tag)
    //  AAD  = UTF-8(purpose ‖ "|" ‖ caseId ‖ "|" ‖ fileId),  purpose = "lokey.file.v2" (содержимое) / "lokey.filemeta.v2" (метаданные)
    //
    //  Сервер хранит blob и метаданные и мог бы переставить их между файлами одного кейса: теперь тег GCM не сойдётся.
    //  Старый формат (без версии и AAD) читается, пока есть такие данные. Признак «содержимое уже в v2» лежит в запечатанных
    //  метаданных (`FileMetadata.format == 2`): по нему содержимое открывается СТРОГО, подсунуть старый blob вместо v2 нельзя.
    static let boundVersion: UInt8 = 0x02

    enum Purpose: String {
        case content = "lokey.file.v2"
        case metadata = "lokey.filemeta.v2"
    }

    static func boundAAD(_ purpose: Purpose, caseId: String, fileId: String) -> Data {
        Data("\(purpose.rawValue)|\(caseId)|\(fileId)".utf8)
    }

    static func sealBound(_ plain: Data, key: SymmetricKey, purpose: Purpose, caseId: String, fileId: String) throws -> Data {
        do {
            let box = try AES.GCM.seal(plain, using: key, authenticating: boundAAD(purpose, caseId: caseId, fileId: fileId))
            guard let combined = box.combined else { throw CryptoError.sealFailed }
            return Data([boundVersion]) + combined
        } catch { throw CryptoError.sealFailed }
    }

    /// `allowLegacy`: разрешить и старый формат (без версии и AAD). Для данных, помеченных как v2, передавайте false.
    static func openBound(_ blob: Data, key: SymmetricKey, purpose: Purpose, caseId: String, fileId: String,
                          allowLegacy: Bool) throws -> Data {
        // Первый байт старого формата случаен (это nonce) и может совпасть с 0x02: поэтому при неудаче v2 пробуем старый.
        if blob.first == boundVersion, blob.count > 1 + sealOverhead,
           let box = try? AES.GCM.SealedBox(combined: blob.dropFirst()),
           let plain = try? AES.GCM.open(box, using: key, authenticating: boundAAD(purpose, caseId: caseId, fileId: fileId)) {
            return plain
        }
        guard allowLegacy else { throw CryptoError.authenticationFailed }
        return try open(blob, key: key)
    }

    // MARK: Ключ кейса
    /// HKDF-SHA256 от 20-байтного секрета кейса → 32-байтный ключ.
    static func caseKey(fromSecret secret: Data) -> SymmetricKey {
        HKDF<SHA256>.deriveKey(inputKeyMaterial: SymmetricKey(data: secret), salt: Data(),
                               info: caseKeyInfo, outputByteCount: 32)
    }

    static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    /// SHA-256(«lokey.check» + ключ кейса), hex — лежит в CaseHeader.keyCheck.
    static func keyCheck(for key: SymmetricKey) -> String {
        sha256Hex(checkPrefix + key.withUnsafeBytes { Data($0) })
    }

    // MARK: PBKDF2 и обёртка секрета фразой восстановления
    static var defaultRounds: Int {
        // Ослабленные раунды только в отладочной сборке: число раундов записывается в блоб, который уходит на сервер (F-05).
        #if DEBUG
        let env = ProcessInfo.processInfo.environment
        if env["XCTestConfigurationFilePath"] != nil || env["XCTestBundlePath"] != nil || env["LOKEY_FAST_KDF"] != nil {
            return 20_000
        }
        #endif
        return 600_000
    }

    /// Нижняя граница раундов при чтении чужого блоба (P6.2): в релизе 100 000, в отладке 1 000 ради быстрых тестов.
    static var minAcceptedRounds: Int {
        #if DEBUG
        return 1_000
        #else
        return 100_000
        #endif
    }

    /// Бросает `.malformed`, если параметры неверны или CommonCrypto вернул ошибку: ключ из нулей не выдаётся никогда (F-04).
    static func pbkdf2(password: Data, salt: Data, rounds: Int) throws -> SymmetricKey {
        guard rounds > 0, rounds <= Int(UInt32.max) else { throw CryptoError.malformed }
        var out = [UInt8](repeating: 0, count: 32)
        var status: Int32 = Int32(kCCParamError)
        password.withUnsafeBytes { pw in
            salt.withUnsafeBytes { s in
                status = CCKeyDerivationPBKDF(
                    CCPBKDFAlgorithm(kCCPBKDF2),
                    pw.bindMemory(to: Int8.self).baseAddress, password.count,
                    s.bindMemory(to: UInt8.self).baseAddress, salt.count,
                    CCPseudoRandomAlgorithm(kCCPRFHmacAlgSHA256), UInt32(rounds),
                    &out, out.count)
            }
        }
        guard status == Int32(kCCSuccess) else { throw CryptoError.malformed }
        return SymmetricKey(data: out)
    }

    private static func phraseData(_ words: [String]) -> Data {
        Data(RecoveryWords.normalize(words).joined(separator: " ").utf8)
    }

    /// Формат: salt(16) ‖ rounds(UInt32 BE) ‖ AES-GCM(secret). Сервер расшифровать не может.
    static func wrapSecret(_ secret: Data, words: [String], rounds: Int? = nil) throws -> Data {
        let r = rounds ?? defaultRounds
        let salt = randomBytes(16)
        let kek = try pbkdf2(password: phraseData(words), salt: salt, rounds: r)
        var rb = UInt32(r).bigEndian
        return salt + Data(bytes: &rb, count: 4) + (try seal(secret, key: kek))
    }

    static func unwrapSecret(_ wrapped: Data, words: [String]) throws -> Data {
        guard wrapped.count > 20 + sealOverhead else { throw CryptoError.malformed }
        let salt = wrapped.prefix(16)
        let r = wrapped.subdata(in: 16..<20).reduce(0) { ($0 << 8) | Int($1) }
        guard (minAcceptedRounds...5_000_000).contains(r) else { throw CryptoError.malformed }
        let kek = try pbkdf2(password: phraseData(words), salt: Data(salt), rounds: r)
        return try open(wrapped.dropFirst(20), key: kek)
    }
}
