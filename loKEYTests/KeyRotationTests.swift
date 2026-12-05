// P1, шаг 2: смена ключа кейса в репозитории (файлы и корзина под новым ключом, старые удаляются, продолжение после сбоя).
import XCTest
import CryptoKit
@testable import loKEY

/// Обёртка над FilesAPI: на заданной по счёту загрузке имитирует обрыв сети.
private final class FailCounter: @unchecked Sendable {
    private let lock = NSLock()
    private var n = 0
    private let failOn: Int
    init(failOn: Int) { self.failOn = failOn }
    func shouldFail() -> Bool { lock.lock(); defer { lock.unlock() }; n += 1; return n == failOn }
}

private struct FlakyFilesAPI: FilesAPI {
    let base: FilesAPI
    let counter: FailCounter
    func list(caseId: String) async throws -> [FileRecordDTO] { try await base.list(caseId: caseId) }
    func listTrash() async throws -> [FileRecordDTO] { try await base.listTrash() }
    func create(_ record: FileRecordDTO) async throws -> FileRecordDTO { try await base.create(record) }
    func update(_ record: FileRecordDTO, expectedRevision: Int) async throws -> FileRecordDTO { try await base.update(record, expectedRevision: expectedRevision) }
    func uploadCiphertext(fileId: String, data: Data, sha256: String, progress: @escaping @Sendable (Double) -> Void) async throws {
        if counter.shouldFail() { throw APIError.server("обрыв сети") }
        try await base.uploadCiphertext(fileId: fileId, data: data, sha256: sha256, progress: progress)
    }
    func downloadCiphertext(fileId: String) async throws -> Data { try await base.downloadCiphertext(fileId: fileId) }
    func softDelete(id: String) async throws { try await base.softDelete(id: id) }
    func restore(id: String) async throws -> FileRecordDTO { try await base.restore(id: id) }
    func purge(id: String) async throws { try await base.purge(id: id) }
    func listVersions(fileId: String) async throws -> [FileVersionDTO] { try await base.listVersions(fileId: fileId) }
    func replaceContent(fileId: String, request: ReplaceFileRequest) async throws -> FileRecordDTO { try await base.replaceContent(fileId: fileId, request: request) }
    func downloadVersionCiphertext(versionId: String) async throws -> Data { try await base.downloadVersionCiphertext(versionId: versionId) }
    func restoreVersion(fileId: String, versionId: String) async throws -> FileRecordDTO { try await base.restoreVersion(fileId: fileId, versionId: versionId) }
}

final class KeyRotationTests: XCTestCase {
    private var api: APIServices!
    private var keys: InMemoryKeyStore!
    private var repo: VaultRepositoryImpl!

    override func setUp() async throws {
        keys = InMemoryKeyStore()
        api = MockBackend.makeServices(latency: 0...0)
        MockBackend.Hooks.setLatencyEnabled(false)
        repo = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false)
        _ = try await repo.login(identifier: "tester", password: "secret1")
    }

    private func serverFiles(_ id: String) async throws -> [FileRecordDTO] {
        let live = try await api.files.list(caseId: id)
        let trash = try await api.files.listTrash().filter { $0.caseId == id }
        return live + trash
    }

    private func add(_ caseID: String, _ text: String, name: String) async throws -> VaultFile {
        try await repo.addFile(caseID: caseID, name: name, kind: .pdf, data: Data(text.utf8), note: nil, progress: { _ in })
    }

    /// Кейс с тремя файлами, у одного есть старая версия, один в корзине.
    private func seededCase() async throws -> (NewCaseResult, [VaultFile]) {
        let c = try await repo.createCase(name: "Паспорта", icon: .document, level: .standard)
        let id = c.vaultCase.id
        let a = try await add(id, "alpha", name: "a.pdf")
        let b = try await add(id, "bravo", name: "b.pdf")
        let t = try await add(id, "trash-me", name: "t.pdf")
        _ = try await repo.replaceFileContent(fileID: a.id, data: Data("alpha-v2".utf8), progress: { _ in })
        try await repo.trashFiles(ids: [t.id])
        return (c, [a, b, t])
    }

    // MARK: Круг

    func testRotationReencryptsEverythingAndOldSecretOpensNothing() async throws {
        let (c, files) = try await seededCase()
        let id = c.vaultCase.id
        let oldSecret = try KeyFormat.parse(c.keyString)
        let oldKey = CryptoService.caseKey(fromSecret: oldSecret)

        let handoff = try await repo.rotateCaseKey(caseID: id)
        XCTAssertNotEqual(handoff.newSecret, oldSecret)
        XCTAssertEqual(handoff.recoveryWords.count, 12)
        XCTAssertNotEqual(handoff.recoveryWords, c.recoveryWords)
        let pending = await repo.hasPendingKeyRotation(caseID: id)
        XCTAssertTrue(pending)
        try await repo.finishKeyRotation(caseID: id)
        let stillPending = await repo.hasPendingKeyRotation(caseID: id)
        XCTAssertFalse(stillPending)

        // На сервере: id старых файлов исчезли, версий нет, ни метаданные, ни содержимое не открываются старым ключом.
        let server = try await serverFiles(id)
        XCTAssertEqual(server.count, 3)
        XCTAssertTrue(Set(server.map(\.id)).isDisjoint(with: Set(files.map(\.id))))
        for r in server {
            XCTAssertThrowsError(try CryptoService.openBound(r.sealedMetadata, key: oldKey, purpose: .metadata, caseId: id, fileId: r.id, allowLegacy: true))
            let blob = try await api.files.downloadCiphertext(fileId: r.id)
            XCTAssertThrowsError(try CryptoService.openBound(blob, key: oldKey, purpose: .content, caseId: id, fileId: r.id, allowLegacy: true))
            let versions = try await api.files.listVersions(fileId: r.id)
            XCTAssertTrue(versions.isEmpty)
        }
        for f in files {   // старые id вместе с версиями удалены
            do { _ = try await api.files.listVersions(fileId: f.id); XCTFail("старый файл остался на сервере") } catch {}
        }

        // Новым ключом всё читается: имена, содержимое (с историей: берётся последняя версия), корзина.
        let live = try await repo.listFiles(caseID: id)
        XCTAssertEqual(Set(live.map(\.name)), ["a.pdf", "b.pdf"])
        let a = try XCTUnwrap(live.first { $0.name == "a.pdf" })
        let content = try await repo.openFile(id: a.id)
        XCTAssertEqual(content, Data("alpha-v2".utf8))
        let trash = try await repo.listTrash().filter { $0.caseID == id }
        XCTAssertEqual(trash.map(\.name), ["t.pdf"])
    }

    func testNewKeyAndNewWordsOpenCaseOldOnesDoNot() async throws {
        let (c, _) = try await seededCase()
        let id = c.vaultCase.id
        let handoff = try await repo.rotateCaseKey(caseID: id)
        try await repo.finishKeyRotation(caseID: id)
        await repo.lockCase(id: id)

        do { try await repo.unlockCase(id: id, method: .keyString(c.keyString)); XCTFail("старый ключ не должен подходить") }
        catch let e as VaultError { if case .wrongKey = e {} else { XCTFail("ждали wrongKey, получили \(e)") } }
        try await repo.unlockCase(id: id, method: .keyString(handoff.keyString))
        await repo.lockCase(id: id)

        do { try await repo.recoverCase(id: id, words: c.recoveryWords); XCTFail("старые слова не должны подходить") } catch {}
        try await repo.recoverCase(id: id, words: handoff.recoveryWords)
        let listed = try await repo.listFiles(caseID: id)
        XCTAssertEqual(listed.count, 2)
    }

    func testRotationOfEmptyCase() async throws {
        let c = try await repo.createCase(name: "Пусто", icon: .key, level: .standard)
        let id = c.vaultCase.id
        let h = try await repo.rotateCaseKey(caseID: id)
        try await repo.finishKeyRotation(caseID: id)
        await repo.lockCase(id: id)
        try await repo.unlockCase(id: id, method: .keyString(h.keyString))
    }

    // MARK: Сбои

    func testInterruptedRotationResumesFromJournalInNewInstance() async throws {
        let (c, _) = try await seededCase()
        let id = c.vaultCase.id
        var flaky = api!
        flaky.files = FlakyFilesAPI(base: api.files, counter: FailCounter(failOn: 2))   // оборвётся на второй загрузке
        let r1 = VaultRepositoryImpl(api: flaky, keys: keys, seedDemo: false)
        _ = try await r1.listCases()
        _ = try await r1.unlockCase(id: id, method: .keyString(c.keyString))
        do { _ = try await r1.rotateCaseKey(caseID: id); XCTFail("ждали обрыв") } catch {}
        let pending = await r1.hasPendingKeyRotation(caseID: id)
        XCTAssertTrue(pending)

        // «Перезапуск»: новый экземпляр, тот же Keychain, кейс закрыт. Ключи берутся из журнала.
        let r2 = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false)
        let handoff = try await r2.rotateCaseKey(caseID: id)
        try await r2.finishKeyRotation(caseID: id)

        let server = try await serverFiles(id)
        XCTAssertEqual(server.count, 3, "после обрыва не должно быть ни дублей, ни потерь")
        let r3 = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false)
        _ = try await r3.listCases()
        try await r3.unlockCase(id: id, method: .keyString(handoff.keyString))
        let names = try await r3.listFiles(caseID: id).map(\.name)
        XCTAssertEqual(Set(names), ["a.pdf", "b.pdf"])
    }

    func testFileAddedByEditorDuringRotationIsAlsoReencrypted() async throws {
        let (c, _) = try await seededCase()
        let id = c.vaultCase.id
        let oldKey = CryptoService.caseKey(fromSecret: try KeyFormat.parse(c.keyString))
        // Имитация: файл под старым ключом появился уже после старта (журнал создан), до фазы header.
        var flaky = api!
        flaky.files = FlakyFilesAPI(base: api.files, counter: FailCounter(failOn: 1))
        let r1 = VaultRepositoryImpl(api: flaky, keys: keys, seedDemo: false)
        _ = try await r1.listCases()
        try await r1.unlockCase(id: id, method: .keyString(c.keyString))
        do { _ = try await r1.rotateCaseKey(caseID: id); XCTFail("ждали обрыв") } catch {}
        let late = try await add(id, "late", name: "late.pdf")
        _ = late

        let handoff = try await repo.rotateCaseKey(caseID: id)
        try await repo.finishKeyRotation(caseID: id)
        let server = try await api.files.list(caseId: id)
        for r in server {
            XCTAssertThrowsError(try CryptoService.openBound(r.sealedMetadata, key: oldKey, purpose: .metadata, caseId: id, fileId: r.id, allowLegacy: true))
        }
        let names = try await repo.listFiles(caseID: id).map { $0.name }
        XCTAssertTrue(names.contains("late.pdf"))
        _ = handoff
    }

    func testQuotaRefusedBeforeAnyServerChange() async throws {
        let (c, _) = try await seededCase()
        let id = c.vaultCase.id
        let usage = try await api.account.storageUsage()
        await MockBackend.Hooks.setLimit(bytes: usage.usedBytes + 1)
        do { _ = try await repo.rotateCaseKey(caseID: id); XCTFail("ждали отказ по квоте") }
        catch let e as VaultError { if case .quotaExceeded = e {} else { XCTFail("ждали quotaExceeded, получили \(e)") } }
        let pending = await repo.hasPendingKeyRotation(caseID: id)
        XCTAssertFalse(pending)
        let after = try await repo.listFiles(caseID: id)
        XCTAssertEqual(after.count, 2)   // ничего не изменилось
    }

    /// Обрыв в фазе files: журнал остался, кейс на «другом запуске» закрыт.
    private func crashedRotation(_ c: NewCaseResult) async throws {
        var flaky = api!
        flaky.files = FlakyFilesAPI(base: api.files, counter: FailCounter(failOn: 1))
        let r1 = VaultRepositoryImpl(api: flaky, keys: keys, seedDemo: false)
        _ = try await r1.listCases()
        try await r1.unlockCase(id: c.vaultCase.id, method: .keyString(c.keyString))
        do { _ = try await r1.rotateCaseKey(caseID: c.vaultCase.id); XCTFail("ждали обрыв") } catch {}
    }

    func testUnlockRefusedWhileRotationPendingAndAttemptsNotCounted() async throws {
        let (c, _) = try await seededCase()
        let id = c.vaultCase.id
        try await crashedRotation(c)
        let r2 = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false)
        _ = try await r2.listCases()
        let before = await r2.unlockStatus(caseID: id).attemptsLeft
        for _ in 0..<7 {   // больше порога блокировки: счётчик не должен двигаться
            do { try await r2.unlockCase(id: id, method: .keyString(c.keyString)); XCTFail("пока смена ключа не завершена, кейс не открывается") }
            catch let e as VaultError { if case .server = e {} else { XCTFail("ждали понятное сообщение, получили \(e)") } }
        }
        let after = await r2.unlockStatus(caseID: id).attemptsLeft
        XCTAssertEqual(after, before)
    }

    func testResumeAfterCrashKeepsClosedCaseClosedUntilNormalUnlock() async throws {
        let (c, _) = try await seededCase()
        let id = c.vaultCase.id
        try await crashedRotation(c)
        let r2 = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false)
        let h = try await r2.rotateCaseKey(caseID: id)
        try await r2.finishKeyRotation(caseID: id)
        let opened = try await r2.listCases().first { $0.id == id }?.isUnlocked
        XCTAssertEqual(opened, false)                       // Face ID не обойдён
        try await r2.unlockCase(id: id, method: .keyString(h.keyString))
        let names = try await r2.listFiles(caseID: id).map { $0.name }
        XCTAssertEqual(Set(names), ["a.pdf", "b.pdf"])
    }

    func testLockedCaseWithoutJournalIsRefused() async throws {
        let (c, _) = try await seededCase()
        await repo.lockCase(id: c.vaultCase.id)
        do { _ = try await repo.rotateCaseKey(caseID: c.vaultCase.id); XCTFail("закрытый кейс менять нельзя") }
        catch let e as VaultError { XCTAssertEqual(e, .notUnlocked) }
    }

    func testFinishBeforeHeaderPhaseIsRefused() async throws {
        let (c, _) = try await seededCase()
        let id = c.vaultCase.id
        var flaky = api!
        flaky.files = FlakyFilesAPI(base: api.files, counter: FailCounter(failOn: 1))
        let r1 = VaultRepositoryImpl(api: flaky, keys: keys, seedDemo: false)
        _ = try await r1.listCases()
        try await r1.unlockCase(id: id, method: .keyString(c.keyString))
        do { _ = try await r1.rotateCaseKey(caseID: id) } catch {}
        do { try await r1.finishKeyRotation(caseID: id); XCTFail("до рассылки участникам завершать нельзя") } catch {}
        let pending = await r1.hasPendingKeyRotation(caseID: id)
        XCTAssertTrue(pending)
    }
}
