// P0 (Docs/CRYPTO.md): участник общего кейса видит имя и открывает кейс.
// Круг шифрования, неверный ключ, подмена шифртекста, подмена AAD (caseId), подмена версии.
import XCTest
import CryptoKit
@testable import loKEY

final class SharedCaseNameTests: XCTestCase {
    private let secret = KeyFormat.generateSecret()
    private func value(for secret: Data) -> SharedCaseName {
        SharedCaseName(name: "Паспорт семьи", icon: .document,
                       keyCheck: CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: secret)))
    }

    // MARK: Формат blob

    func testRoundTripAndNoPlaintextInBlob() throws {
        let v = value(for: secret)
        let blob = try SharedCaseNameBlob.seal(v, secret: secret, caseId: "case-1")
        XCTAssertEqual(blob.first, SharedCaseNameBlob.version)
        XCTAssertNil(blob.range(of: Data("Паспорт".utf8)))
        XCTAssertEqual(try SharedCaseNameBlob.open(blob, secret: secret, caseId: "case-1"), v)
    }

    func testSealIsRandomized() throws {
        let v = value(for: secret)
        let a = try SharedCaseNameBlob.seal(v, secret: secret, caseId: "c")
        let b = try SharedCaseNameBlob.seal(v, secret: secret, caseId: "c")
        XCTAssertNotEqual(a, b)   // nonce выбирает CryptoKit
    }

    func testWrongSecretFails() throws {
        let blob = try SharedCaseNameBlob.seal(value(for: secret), secret: secret, caseId: "c")
        XCTAssertThrowsError(try SharedCaseNameBlob.open(blob, secret: KeyFormat.generateSecret(), caseId: "c")) {
            XCTAssertEqual($0 as? SharedCaseError, .wrongKey)
        }
    }

    func testBlobMovedToAnotherCaseFails() throws {
        let blob = try SharedCaseNameBlob.seal(value(for: secret), secret: secret, caseId: "case-1")
        XCTAssertThrowsError(try SharedCaseNameBlob.open(blob, secret: secret, caseId: "case-2")) {
            XCTAssertEqual($0 as? SharedCaseError, .wrongKey)   // AAD связывает с id кейса
        }
    }

    func testTamperedCiphertextFails() throws {
        var blob = try SharedCaseNameBlob.seal(value(for: secret), secret: secret, caseId: "c")
        blob[blob.count - 1] ^= 1          // тег
        XCTAssertThrowsError(try SharedCaseNameBlob.open(blob, secret: secret, caseId: "c"))
        var body = try SharedCaseNameBlob.seal(value(for: secret), secret: secret, caseId: "c")
        body[20] ^= 1                      // шифртекст
        XCTAssertThrowsError(try SharedCaseNameBlob.open(body, secret: secret, caseId: "c"))
    }

    func testUnknownVersionAndShortBlobFail() throws {
        var blob = try SharedCaseNameBlob.seal(value(for: secret), secret: secret, caseId: "c")
        blob[0] = 0x02
        XCTAssertThrowsError(try SharedCaseNameBlob.open(blob, secret: secret, caseId: "c")) {
            XCTAssertEqual($0 as? SharedCaseError, .inviteMalformed)
        }
        XCTAssertThrowsError(try SharedCaseNameBlob.open(Data([1, 2, 3]), secret: secret, caseId: "c"))
        XCTAssertThrowsError(try SharedCaseNameBlob.open(Data(), secret: secret, caseId: "c"))
    }

    func testKeyCheckInsideMustMatchTheKey() throws {
        // Владелец (или тот, кто знает секрет) положил чужой keyCheck: приглашённый не должен принять такой заголовок.
        let lying = SharedCaseName(name: "X", icon: .key, keyCheck: String(repeating: "0", count: 64))
        let blob = try SharedCaseNameBlob.seal(lying, secret: secret, caseId: "c")
        XCTAssertThrowsError(try SharedCaseNameBlob.open(blob, secret: secret, caseId: "c")) {
            XCTAssertEqual($0 as? SharedCaseError, .wrongKey)
        }
    }

    func testEmptyNameIsRejected() throws {
        let v = SharedCaseName(name: "   ", icon: .key, keyCheck: value(for: secret).keyCheck)
        let blob = try SharedCaseNameBlob.seal(v, secret: secret, caseId: "c")
        XCTAssertThrowsError(try SharedCaseNameBlob.open(blob, secret: secret, caseId: "c"))
    }

    func testSealRejectsWrongSecretLength() {
        XCTAssertThrowsError(try SharedCaseNameBlob.seal(value(for: secret), secret: Data([1, 2]), caseId: "c"))
    }

    // MARK: Тестовый вектор (посчитан независимо на Python/cryptography, описан в Docs/_shared_case_format.md)

    func testKnownAnswerVector() throws {
        func bytes(_ hex: String) -> Data {
            var d = Data(); var i = hex.startIndex
            while i < hex.endIndex { let j = hex.index(i, offsetBy: 2); d.append(UInt8(hex[i..<j], radix: 16)!); i = j }
            return d
        }
        let secret = bytes("000102030405060708090a0b0c0d0e0f10111213")
        let blob = bytes("01000102030405060708090a0b0ba3b13319af107584fa7ff6eabb1543e428bd9d529bab26aac5ef9f6cdcee521591e7329439c202984e4675e5bb2c3e6ed5d81fb1b1ba92909db0277050a9c0f827a11bef3c7e7a854e2480f8540ce5d55bb99adb9adabf39a7a291bb214bc08b1f60a1c5058cf36cb6bfa83a0f5c309c377ac5f318014dc6baae8b2ba3cf80c1d70fc3d0fd65751e48")
        XCTAssertEqual(CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: secret)),
                       "28a222fa9567f1c2566aae770d7b70c8e26bd63a58f43e04ddc55cfb129a5b37")
        let v = try SharedCaseNameBlob.open(blob, secret: secret, caseId: "case-1")
        XCTAssertEqual(v, SharedCaseName(name: "Паспорт", icon: .document,
                                         keyCheck: "28a222fa9567f1c2566aae770d7b70c8e26bd63a58f43e04ddc55cfb129a5b37"))
        XCTAssertThrowsError(try SharedCaseNameBlob.open(blob, secret: secret, caseId: "case-2"))
    }

    // MARK: Мок-API передаёт blob приглашённому

    func testMockAPICarriesNameCiphertext() async throws {
        let api = MockSharedCaseAPI(me: "owner")
        let blob = try SharedCaseNameBlob.seal(value(for: secret), secret: secret, caseId: "c1")
        try await api.invite(caseId: "c1", inviteeUserId: "bob", wrappedKeyForInvitee: Data([1]), role: .viewer,
                             caseNameCiphertext: blob)
        let invites = try await api.listInvites()
        XCTAssertEqual(invites.first?.caseNameCiphertext, blob)
        // Вариант без имени остаётся рабочим (старый клиент).
        try await api.invite(caseId: "c2", inviteeUserId: "bob", wrappedKeyForInvitee: Data([1]), role: .viewer)
        let all = try await api.listInvites()
        XCTAssertNil(all.first { $0.caseId == "c2" }?.caseNameCiphertext)
    }
}

/// Сценарий P0 целиком на уровне хранилища: «второе устройство» (другой Keychain, другой vault.key) не может прочитать
/// заголовок владельца, но после `adoptSharedCase` видит имя, открывает кейс, и это переживает перезапуск.
final class SharedCaseParticipantTests: XCTestCase {
    private func services() -> APIServices {
        MockBackend.Hooks.setLatencyEnabled(false)
        return MockBackend.makeServices(latency: 0...0)
    }
    private func repo(_ api: APIServices, _ keys: KeyStore) async throws -> VaultRepositoryImpl {
        let r = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await r.login(identifier: "tester", password: "secret1")
        return r
    }

    func testParticipantDeviceSeesNameAndUnlocksAfterAdopting() async throws {
        let api = services()
        let owner = try await repo(api, InMemoryKeyStore())
        let made = try await owner.createCase(name: "Квартира", icon: .home, level: .standard)
        let caseId = made.vaultCase.id
        let secret = try KeyFormat.parseKeyFile(made.keyFileData).secret
        let header = CaseHeader(name: "Квартира", icon: .home, level: .standard, favorite: false,
                                keyCheck: CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: secret)))

        // Другое устройство (тот же сервер и аккаунт для простоты мока, но НЕ тот же Keychain и vault.key).
        let deviceKeys = InMemoryKeyStore()
        let participant = try await repo(api, deviceKeys)
        let before = try await participant.listCases().first { $0.id == caseId }
        XCTAssertEqual(before?.name, "Кейс с другого устройства")   // заголовок владельца не читается: это и была проблема P0
        do { try await participant.unlockSharedCase(id: caseId, secret: secret); XCTFail() } catch {}

        try await participant.adoptSharedCase(id: caseId, secret: secret, header: header)
        let after = try await participant.listCases().first { $0.id == caseId }
        XCTAssertEqual(after?.name, "Квартира")
        XCTAssertEqual(after?.icon, .home)
        XCTAssertEqual(after?.isUnlocked, true)

        // «Перезапуск» приложения на устройстве участника: тот же Keychain, новый экземпляр.
        let restarted = try await repo(api, deviceKeys)
        let again = try await restarted.listCases().first { $0.id == caseId }
        XCTAssertEqual(again?.name, "Квартира")
        XCTAssertEqual(again?.isUnlocked, false)
        try await restarted.unlockSharedCase(id: caseId, secret: secret)
        let opened = try await restarted.listCases().first { $0.id == caseId }
        XCTAssertEqual(opened?.isUnlocked, true)
    }

    func testAdoptRefusesHeaderThatDoesNotMatchTheKey() async throws {
        let api = services()
        let owner = try await repo(api, InMemoryKeyStore())
        let made = try await owner.createCase(name: "A", icon: .key, level: .standard)
        let secret = try KeyFormat.parseKeyFile(made.keyFileData).secret
        let participant = try await repo(api, InMemoryKeyStore())
        let forged = CaseHeader(name: "Подделка", icon: .key, level: .standard, favorite: false, keyCheck: String(repeating: "a", count: 64))
        do { try await participant.adoptSharedCase(id: made.vaultCase.id, secret: secret, header: forged); XCTFail() }
        catch { XCTAssertEqual(error as? VaultError, .wrongKey(attemptsLeft: VaultRepositoryImpl.maxAttempts)) }
        let c = try await participant.listCases().first { $0.id == made.vaultCase.id }
        XCTAssertEqual(c?.name, "Кейс с другого устройства")   // ничего не сохранилось
    }

    func testParticipantCannotRenameButCanFavoriteLocally() async throws {
        let api = services()
        let owner = try await repo(api, InMemoryKeyStore())
        let made = try await owner.createCase(name: "A", icon: .key, level: .standard)
        let secret = try KeyFormat.parseKeyFile(made.keyFileData).secret
        let header = CaseHeader(name: "A", icon: .key, level: .standard, favorite: false,
                                keyCheck: CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: secret)))
        let participant = try await repo(api, InMemoryKeyStore())
        try await participant.adoptSharedCase(id: made.vaultCase.id, secret: secret, header: header)
        do { _ = try await participant.updateCase(id: made.vaultCase.id, name: "Мой", icon: nil, level: nil, favorite: nil); XCTFail() } catch {}
        let fav = try await participant.updateCase(id: made.vaultCase.id, name: nil, icon: nil, level: nil, favorite: true)
        XCTAssertTrue(fav.favorite)
        XCTAssertEqual(fav.name, "A")
    }

    func testForgetRemovesLocalHeader() async throws {
        let api = services()
        let owner = try await repo(api, InMemoryKeyStore())
        let made = try await owner.createCase(name: "A", icon: .key, level: .standard)
        let secret = try KeyFormat.parseKeyFile(made.keyFileData).secret
        let header = CaseHeader(name: "A", icon: .key, level: .standard, favorite: false,
                                keyCheck: CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: secret)))
        let participant = try await repo(api, InMemoryKeyStore())
        try await participant.adoptSharedCase(id: made.vaultCase.id, secret: secret, header: header)
        await participant.forgetSharedCase(id: made.vaultCase.id)
        let c = try await participant.listCases().first { $0.id == made.vaultCase.id }
        XCTAssertEqual(c?.name, "Кейс с другого устройства")
        XCTAssertEqual(c?.isUnlocked, false)
    }
}
