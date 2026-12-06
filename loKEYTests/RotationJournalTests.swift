// P1, шаг 1: журнал смены ключа кейса (фазы, идемпотентный план файлов, хранение в Keychain).
import XCTest
import CryptoKit
@testable import loKEY

final class RotationJournalTests: XCTestCase {
    private let old = Data(repeating: 1, count: KeyFormat.secretLength)
    private let new = Data(repeating: 2, count: KeyFormat.secretLength)

    private func counter() -> () -> String {
        var n = 0
        return { n += 1; return "new-\(n)" }
    }

    func testBeginAssignsNewIdsOncePerFile() throws {
        let j = try RotationJournal.begin(caseId: "c1", oldSecret: old, newSecret: new, fileIds: ["a", "b", "a"], newID: counter())
        XCTAssertEqual(j.plan.count, 2)
        XCTAssertEqual(Set(j.plan.values).count, 2)
        XCTAssertEqual(j.phase, .files)
        XCTAssertEqual(j.pendingFiles, ["a", "b"])
    }

    func testBeginRejectsBadSecrets() {
        XCTAssertThrowsError(try RotationJournal.begin(caseId: "c", oldSecret: Data(count: 5), newSecret: new, fileIds: [])) {
            XCTAssertEqual($0 as? RotationJournal.JournalError, .badSecretLength)
        }
        XCTAssertThrowsError(try RotationJournal.begin(caseId: "c", oldSecret: old, newSecret: old, fileIds: [])) {
            XCTAssertEqual($0 as? RotationJournal.JournalError, .sameSecret)
        }
    }

    func testPhasesOnlyMoveForwardAndNeedAllFilesDone() throws {
        var j = try RotationJournal.begin(caseId: "c", oldSecret: old, newSecret: new, fileIds: ["a", "b"], newID: counter())
        XCTAssertThrowsError(try j.advance(to: .header))                      // файлы ещё не заменены
        try j.markDone(oldId: "a"); try j.markDone(oldId: "b")
        XCTAssertTrue(j.filesFinished)
        try j.advance(to: .header)
        try j.advance(to: .members)
        XCTAssertThrowsError(try j.advance(to: .header)) { XCTAssertEqual($0 as? RotationJournal.JournalError, .backwardPhase) }
        try j.advance(to: .commit)
        XCTAssertEqual(j.phase, .commit)
    }

    func testMarkDoneUnknownFileRefused() throws {
        var j = try RotationJournal.begin(caseId: "c", oldSecret: old, newSecret: new, fileIds: ["a"], newID: counter())
        XCTAssertThrowsError(try j.markDone(oldId: "zzz")) { XCTAssertEqual($0 as? RotationJournal.JournalError, .unknownFile) }
    }

    func testNoFilesCaseCanSkipToHeader() throws {
        var j = try RotationJournal.begin(caseId: "c", oldSecret: old, newSecret: new, fileIds: [])
        XCTAssertTrue(j.filesFinished)
        try j.advance(to: .header)
    }

    func testAddFilesDuringRotationGetPlannedOnceAndOnlyInFilesPhase() throws {
        var j = try RotationJournal.begin(caseId: "c", oldSecret: old, newSecret: new, fileIds: ["a"], newID: counter())
        try j.addFiles(["a", "late", "new-1"], newID: { "late-new" })   // "a" уже в плане, "new-1" это выданный новый id
        XCTAssertEqual(Set(j.plan.keys), ["a", "late"])
        XCTAssertEqual(j.pendingFiles, ["a", "late"])
        try j.markDone(oldId: "a"); try j.markDone(oldId: "late")
        try j.advance(to: .header)
        XCTAssertThrowsError(try j.addFiles(["x"]))
    }

    func testRecoveryWordsSurviveSaveLoad() throws {
        let keys = InMemoryKeyStore()
        let vk = SymmetricKey(size: .bits256)
        var j = try RotationJournal.begin(caseId: "c1", oldSecret: old, newSecret: new, fileIds: [])
        j.recoveryWords = ["дом", "лес"]
        let s = RotationJournalStore(keys: keys, vaultKey: vk)
        try s.save(j)
        XCTAssertEqual(try s.load(caseId: "c1")?.recoveryWords, ["дом", "лес"])
    }

    func testReadSecretsNewFirst() throws {
        let j = try RotationJournal.begin(caseId: "c", oldSecret: old, newSecret: new, fileIds: [])
        XCTAssertEqual(j.readSecrets, [new, old])
    }

    // MARK: Хранение

    func testSaveLoadSurvivesNewStoreInstance() throws {
        let keys = InMemoryKeyStore()
        let vk = SymmetricKey(size: .bits256)
        var j = try RotationJournal.begin(caseId: "c1", oldSecret: old, newSecret: new, fileIds: ["a", "b"], newID: counter())
        try j.markDone(oldId: "a")
        try RotationJournalStore(keys: keys, vaultKey: vk).save(j)
        // «перезапуск»: новый экземпляр с тем же Keychain и тем же ключом хранилища
        let again = try RotationJournalStore(keys: keys, vaultKey: vk).load(caseId: "c1")
        XCTAssertEqual(again, j)
        XCTAssertEqual(again?.pendingFiles, ["b"])
    }

    func testMissingJournalIsNilNotError() throws {
        let s = RotationJournalStore(keys: InMemoryKeyStore(), vaultKey: SymmetricKey(size: .bits256))
        XCTAssertNil(try s.load(caseId: "nope"))
        XCTAssertFalse(s.hasJournal(caseId: "nope"))
    }

    func testJournalIsSealedNotPlaintext() throws {
        let keys = InMemoryKeyStore()
        let s = RotationJournalStore(keys: keys, vaultKey: SymmetricKey(size: .bits256))
        try s.save(try RotationJournal.begin(caseId: "c1", oldSecret: old, newSecret: new, fileIds: ["fileA"]))
        let raw = try XCTUnwrap(keys.read(RotationJournalStore.account("c1")))
        XCTAssertNil(raw.range(of: Data("fileA".utf8)))
        XCTAssertNil(raw.range(of: old))
        XCTAssertNil(raw.range(of: new))
    }

    func testWrongVaultKeyOrTamperIsCorruptNotMissing() throws {
        let keys = InMemoryKeyStore()
        try RotationJournalStore(keys: keys, vaultKey: SymmetricKey(size: .bits256))
            .save(try RotationJournal.begin(caseId: "c1", oldSecret: old, newSecret: new, fileIds: []))
        let other = RotationJournalStore(keys: keys, vaultKey: SymmetricKey(size: .bits256))
        XCTAssertThrowsError(try other.load(caseId: "c1")) { XCTAssertEqual($0 as? RotationJournalStore.StoreError, .corrupt) }
    }

    func testJournalForAnotherCaseIsRefused() throws {
        let keys = InMemoryKeyStore()
        let vk = SymmetricKey(size: .bits256)
        let s = RotationJournalStore(keys: keys, vaultKey: vk)
        try s.save(try RotationJournal.begin(caseId: "c1", oldSecret: old, newSecret: new, fileIds: []))
        // запись журнала c1 подложена под имя c2
        try keys.write(try XCTUnwrap(keys.read(RotationJournalStore.account("c1"))), account: RotationJournalStore.account("c2"))
        XCTAssertThrowsError(try s.load(caseId: "c2")) { XCTAssertEqual($0 as? RotationJournalStore.StoreError, .corrupt) }
    }

    func testClearRemovesJournal() throws {
        let s = RotationJournalStore(keys: InMemoryKeyStore(), vaultKey: SymmetricKey(size: .bits256))
        try s.save(try RotationJournal.begin(caseId: "c1", oldSecret: old, newSecret: new, fileIds: []))
        XCTAssertTrue(s.hasJournal(caseId: "c1"))
        s.clear(caseId: "c1")
        XCTAssertNil(try s.load(caseId: "c1"))
    }
}
