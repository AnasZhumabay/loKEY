// Тестовые векторы форматов из Docs/THREAT_MODEL.md (раздел 6). Значения посчитаны независимо на Python/cryptography,
// поэтому тесты ловят случайное изменение формата и служат образцом для другой реализации.
import XCTest
@testable import loKEY

final class CryptoVectorsTests: XCTestCase {
    private func bytes(_ hex: String) -> Data {
        var d = Data(); var i = hex.startIndex
        while i < hex.endIndex { let j = hex.index(i, offsetBy: 2); d.append(UInt8(hex[i..<j], radix: 16)!); i = j }
        return d
    }
    private let secret = Data((0..<20).map { UInt8($0) })

    /// salt(16) ‖ rounds(UInt32 BE = 20000) ‖ nonce(12) ‖ ct ‖ tag; ключ = PBKDF2-HMAC-SHA256(фраза через пробел, salt, rounds)
    func testRecoveryPhraseWrapVector() throws {
        let wrapped = bytes("6465666768696a6b6c6d6e6f7071727300004e20000102030405060708090a0b78ce5f27aa4e8e224c2ab32bb12191baf3d0a7946c2c211906254b51b72bd674f1dc3e0f")
        let words = ["дом", "лес", "река", "мост", "свет", "ветер", "огонь", "камень", "птица", "ключ", "дверь", "окно"]
        XCTAssertEqual(try CryptoService.unwrapSecret(wrapped, words: words), secret)
        // Регистр, «ё» и лишние пробелы нормализуются, неверное слово не подходит.
        XCTAssertEqual(try CryptoService.unwrapSecret(wrapped, words: words.map { $0.uppercased() }), secret)
        var wrong = words; wrong[0] = "лес"
        XCTAssertThrowsError(try CryptoService.unwrapSecret(wrapped, words: wrong))
    }

    /// 0x01 ‖ nonce(12) ‖ ct ‖ tag; HKDF(ikm = общий секрет X25519, salt = SHA256(caseId), info "lokey.sharedcase.wrap.v1"), AAD "caseId|inviter|invitee"
    func testSharedCaseWrapVector() throws {
        let blob = bytes("01000102030405060708090a0b339a1cffb1045e8a3c85907ff7fd9f43c07adfdaad24be7c70ae1f3de8c2fa9ac4f457f0")
        let dh = Data((0..<32).map { UInt8($0) })
        XCTAssertEqual(try SharedCaseWrap.unwrap(blob, sharedSecret: dh, caseId: "case-1", inviter: "alice", invitee: "bob"), secret)
        XCTAssertThrowsError(try SharedCaseWrap.unwrap(blob, sharedSecret: dh, caseId: "case-1", inviter: "alice", invitee: "carol"))
    }
}
