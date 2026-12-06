// F-14 (пароль копии), F-15 (границы раундов KDF), F-17 (локальные копии вне резервных копий устройства).
import XCTest
@testable import loKEY

final class BackupPassphrasePolicyTests: XCTestCase {
    func testGeneratedPassphraseIsStrongDistinctAndFromTheWordList() {
        for _ in 0..<20 {
            let p = BackupPassphrasePolicy.generate()
            let words = p.split(separator: " ").map(String.init)
            XCTAssertEqual(words.count, BackupPassphrasePolicy.generatedWordCount)
            XCTAssertEqual(Set(words).count, words.count)                    // без повторов
            XCTAssertTrue(words.allSatisfy { RecoveryWords.list.contains($0) })
            XCTAssertTrue(BackupPassphrasePolicy.isAcceptable(p))
            XCTAssertEqual(BackupPassphrasePolicy.strength(p), 4)
            XCTAssertGreaterThanOrEqual(BackupPassphrasePolicy.estimatedBits(p), BackupPassphrasePolicy.strongBits)
        }
    }

    func testTwoGeneratedPassphrasesDiffer() {
        XCTAssertNotEqual(BackupPassphrasePolicy.generate(), BackupPassphrasePolicy.generate())
    }

    func testWeakPassphrasesAreRejected() {
        let weak = ["short", "password1234", "Password123!", "Aaaaaaaa1!aa", "abcdefghijkl", "123456789012", "qwertyuiop12",
                    "aaaaaaaaaaaa", "correct horse battery 42",                // четыре обычных слова: перебирается по словарю
                    "дом лес река мост свет ветер"]                            // 6 слов списка = 48 бит
        for p in weak { XCTAssertFalse(BackupPassphrasePolicy.isAcceptable(p), "должна быть отвергнута: \(p)") }
    }

    func testBoundaryOfSevenListWords() {
        XCTAssertTrue(BackupPassphrasePolicy.isAcceptable("дом лес река мост свет ветер огонь"))       // 7 × 8 = 56 бит
        XCTAssertFalse(BackupPassphrasePolicy.isAcceptable("дом лес река мост свет ветер дом"))        // повтор слова не добавляет бит
    }

    func testLongRandomLookingPasswordIsAccepted() {
        XCTAssertTrue(BackupPassphrasePolicy.isAcceptable("k7#Vq2$mZp9!xW4@nB8c"))
    }

    func testStrengthMeterIsMonotonic() {
        let a = SecurityRules.passphraseStrength("abc")
        let b = SecurityRules.passphraseStrength("Correct-Horse-Battery-42!")
        let c = SecurityRules.passphraseStrength(BackupPassphrasePolicy.generate())
        XCTAssertLessThan(a, b)
        XCTAssertLessThan(b, c)
    }

    func testMinimumLengthIsEnforcedEvenForStrongLookingShortInput() {
        XCTAssertFalse(BackupPassphrasePolicy.isAcceptable("дом лес река"))
        XCTAssertEqual(BackupPassphrasePolicy.minLength, 12)
    }
}

final class BackupKdfBoundsTests: XCTestCase {
    private func header(rounds: Int) -> Data {
        BackupArchive.Header(version: 1, rounds: rounds, salt: Data(repeating: 1, count: BackupArchive.saltLength)).bytes
    }

    func testRoundBoundsConstantsAreConsistent() {
        XCTAssertEqual(BackupArchive.defaultRounds, 1_000_000)
        XCTAssertLessThanOrEqual(BackupArchive.minimumRounds, BackupArchive.defaultRounds)
        XCTAssertLessThanOrEqual(BackupArchive.defaultRounds, BackupArchive.maximumRounds)
    }

    func testCraftedHugeRoundsAreRejectedBeforeAnyKeyDerivation() {
        for r in [BackupArchive.maximumRounds + 1, 5_000_000, 10_000_000] {
            XCTAssertThrowsError(try BackupArchive.parseHeader(header(rounds: r))) { XCTAssertEqual($0 as? BackupError, .notABackup) }
        }
    }

    func testBoundaryRoundsAreAccepted() throws {
        XCTAssertEqual(try BackupArchive.parseHeader(header(rounds: BackupArchive.maximumRounds)).rounds, BackupArchive.maximumRounds)
        XCTAssertEqual(try BackupArchive.parseHeader(header(rounds: 1)).rounds, 1)       // старые и тестовые копии читаются
        XCTAssertThrowsError(try BackupArchive.parseHeader(header(rounds: 0)))
    }
}

final class BackupHardeningServiceTests: XCTestCase {
    private var tmp: URL!
    private var repo: VaultRepositoryImpl!
    private let pass = "дом лес река мост свет ветер огонь камень птица ключ"

    override func setUp() async throws {
        MockBackend.Hooks.setLatencyEnabled(false)
        let api = MockBackend.makeServices(latency: 0...0)
        repo = VaultRepositoryImpl(api: api, keys: InMemoryKeyStore(), seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await repo.login(identifier: "tester", password: "secret1")
        tmp = FileManager.default.temporaryDirectory.appendingPathComponent("bkh-\(UUID().uuidString)")
        let c = try await repo.createCase(name: "Паспорт", icon: .document, level: .standard)
        _ = try await repo.addFile(caseID: c.vaultCase.id, name: "a.pdf", kind: .pdf, data: Data("body".utf8), note: nil, progress: { _ in })
    }
    override func tearDown() async throws { try? FileManager.default.removeItem(at: tmp) }

    private func service(rounds: Int) -> BackupServiceImpl {
        BackupServiceImpl(repo: repo, backupAPI: UnavailableBackupAPI(), events: UnavailableSecurityEventAPI(),
                          cloud: LocalFolderBackupStore(directory: tmp.appendingPathComponent("cloud")),
                          local: LocalFolderBackupStore(directory: tmp.appendingPathComponent("local")),
                          kdfRounds: rounds, defaults: UserDefaults(suiteName: "bkh-\(UUID().uuidString)") ?? .standard)
    }

    func testBackupWithFewRoundsRestoresButWarns() async throws {
        let svc = service(rounds: 1000)
        let s = try await svc.createBackup(destination: .localFile, passphrase: pass) { _ in }
        let r = try await svc.restore(s, passphrase: pass) { _ in }
        XCTAssertEqual(r.restoredFiles, 1)
        XCTAssertFalse(r.warnings.isEmpty)
    }

    func testBackupAtMinimumRoundsRestoresWithoutKdfWarning() async throws {
        let svc = service(rounds: BackupArchive.minimumRounds)
        let s = try await svc.createBackup(destination: .localFile, passphrase: pass) { _ in }
        let r = try await svc.restore(s, passphrase: pass) { _ in }
        XCTAssertEqual(r.restoredFiles, 1)
        XCTAssertFalse(r.warnings.contains(tr("Эта копия создана со слабой защитой пароля. Создайте новую копию и удалите старую.")))
    }

    func testWeakPassphraseIsRefusedAtCreation() async {
        let svc = service(rounds: 1000)
        for p in ["Password123!", "correct horse battery 42", "дом лес река мост свет ветер"] {
            do { _ = try await svc.createBackup(destination: .localFile, passphrase: p) { _ in }; XCTFail("слабая фраза принята: \(p)") }
            catch { XCTAssertEqual(error as? BackupError, .weakPassphrase) }
        }
    }

    func testLocalBackupFolderIsExcludedFromDeviceBackups() async throws {
        let dir = tmp.appendingPathComponent("excluded")
        let store = LocalFolderBackupStore(directory: dir)
        try await store.write(name: "x.lkbak", data: Data("x".utf8))
        let v = try dir.resourceValues(forKeys: [.isExcludedFromBackupKey])
        XCTAssertEqual(v.isExcludedFromBackup, true)
    }
}
