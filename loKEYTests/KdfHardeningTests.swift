// F-04 (результат PBKDF2 проверяется), F-05/P6.2 (границы раундов), F-22 (ключ сохраняется до записи на сервере).
import XCTest
import CryptoKit
@testable import loKEY

final class KdfHardeningTests: XCTestCase {
    func testPBKDF2KnownVector() throws {
        // RFC 7914, раздел 11: PBKDF2-HMAC-SHA256("password", "salt", c=1, dkLen=32)
        let k = try CryptoService.pbkdf2(password: Data("password".utf8), salt: Data("salt".utf8), rounds: 1)
        let hex = k.withUnsafeBytes { Data($0) }.map { String(format: "%02x", $0) }.joined()
        XCTAssertEqual(hex, "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b")
    }

    func testZeroOrNegativeRoundsRefused() {
        for r in [0, -1] {
            XCTAssertThrowsError(try CryptoService.pbkdf2(password: Data("x".utf8), salt: Data(count: 16), rounds: r))
        }
        XCTAssertThrowsError(try CryptoService.wrapSecret(Data(count: 20), words: ["дом"], rounds: 0))
        XCTAssertThrowsError(try DuressPIN.make(pin: "483920", rounds: 0))
    }

    func testUnwrapRefusesRoundsBelowMinimumAndAboveMaximum() throws {
        let words = RecoveryWords.generate()
        let wrapped = try CryptoService.wrapSecret(Data(count: 20), words: words, rounds: CryptoService.minAcceptedRounds)
        XCTAssertEqual(try CryptoService.unwrapSecret(wrapped, words: words), Data(count: 20))
        for bad in [CryptoService.minAcceptedRounds - 1, 5_000_001] {
            var b = wrapped
            var be = UInt32(bad).bigEndian
            b.replaceSubrange(16..<20, with: Data(bytes: &be, count: 4))
            XCTAssertThrowsError(try CryptoService.unwrapSecret(b, words: words)) { XCTAssertEqual($0 as? CryptoError, .malformed) }
        }
    }

    func testDefaultRoundsAreStrongInRelease() {
        #if !DEBUG
        XCTAssertEqual(CryptoService.defaultRounds, 600_000)
        XCTAssertEqual(CryptoService.minAcceptedRounds, 100_000)
        #else
        XCTAssertGreaterThanOrEqual(CryptoService.defaultRounds, CryptoService.minAcceptedRounds)
        #endif
    }

    func testDuressPINStillVerifies() throws {
        let rec = try DuressPIN.make(pin: "483920", rounds: 1_000)
        XCTAssertTrue(DuressPIN.verify(pin: "483920", record: rec))
        XCTAssertFalse(DuressPIN.verify(pin: "483921", record: rec))
    }
}
