// P6.1 (Docs/CRYPTO.md): формат v2 с AAD (кейс + файл). Круг шифрования, неверный ключ, подмена шифртекста,
// подмена AAD, совместимость со старым форматом, защита от «понижения», тестовый вектор.
import XCTest
import CryptoKit
@testable import loKEY

final class BoundFormatTests: XCTestCase {
    private let key = SymmetricKey(data: CryptoService.randomBytes(32))
    private let plain = Data("hello loKEY".utf8)

    private func bytes(_ hex: String) -> Data {
        var d = Data(); var i = hex.startIndex
        while i < hex.endIndex { let j = hex.index(i, offsetBy: 2); d.append(UInt8(hex[i..<j], radix: 16)!); i = j }
        return d
    }

    // MARK: Круг, версия, неверный ключ

    func testRoundTripAndVersionByte() throws {
        let b = try CryptoService.sealBound(plain, key: key, purpose: .content, caseId: "c", fileId: "f")
        XCTAssertEqual(b.first, CryptoService.boundVersion)
        XCTAssertEqual(b.count, plain.count + CryptoService.sealOverhead + 1)
        XCTAssertEqual(try CryptoService.openBound(b, key: key, purpose: .content, caseId: "c", fileId: "f", allowLegacy: false), plain)
    }

    func testWrongKeyFails() throws {
        let b = try CryptoService.sealBound(plain, key: key, purpose: .content, caseId: "c", fileId: "f")
        let other = SymmetricKey(data: CryptoService.randomBytes(32))
        XCTAssertThrowsError(try CryptoService.openBound(b, key: other, purpose: .content, caseId: "c", fileId: "f", allowLegacy: true))
    }

    // MARK: Подмена AAD: другой файл, другой кейс, другое назначение

    func testSwappedFileIdCaseIdOrPurposeFails() throws {
        let b = try CryptoService.sealBound(plain, key: key, purpose: .content, caseId: "c", fileId: "f")
        for (p, c, f) in [(CryptoService.Purpose.content, "c", "OTHER"), (.content, "OTHER", "f"), (.metadata, "c", "f")] {
            XCTAssertThrowsError(try CryptoService.openBound(b, key: key, purpose: p, caseId: c, fileId: f, allowLegacy: true),
                                 "\(p) \(c) \(f)")
        }
    }

    func testTamperedBytesFail() throws {
        let b = try CryptoService.sealBound(plain, key: key, purpose: .content, caseId: "c", fileId: "f")
        for index in [1, 13, b.count - 1] {                // nonce, шифртекст, тег
            var bad = b; bad[index] ^= 1
            XCTAssertThrowsError(try CryptoService.openBound(bad, key: key, purpose: .content, caseId: "c", fileId: "f", allowLegacy: true))
        }
        XCTAssertThrowsError(try CryptoService.openBound(Data([2, 1, 2, 3]), key: key, purpose: .content, caseId: "c", fileId: "f", allowLegacy: true))
        XCTAssertThrowsError(try CryptoService.openBound(Data(), key: key, purpose: .content, caseId: "c", fileId: "f", allowLegacy: true))
    }

    // MARK: Старый формат

    func testLegacyBlobOpensOnlyWhenAllowed() throws {
        let legacy = try CryptoService.seal(plain, key: key)
        XCTAssertEqual(try CryptoService.openBound(legacy, key: key, purpose: .content, caseId: "c", fileId: "f", allowLegacy: true), plain)
        // Строгий режим (метаданные говорят «содержимое в v2»): старый blob подсунуть нельзя.
        XCTAssertThrowsError(try CryptoService.openBound(legacy, key: key, purpose: .content, caseId: "c", fileId: "f", allowLegacy: false))
    }

    func testLegacyBlobWhoseFirstByteLooksLikeVersionStillOpens() throws {
        // Первый байт старого blob = nonce, он совпадает с 0x02 примерно в 1 случае из 256.
        var found: Data?
        for _ in 0..<20_000 {
            let b = try CryptoService.seal(plain, key: key)
            if b.first == CryptoService.boundVersion { found = b; break }
        }
        let legacy = try XCTUnwrap(found)
        XCTAssertEqual(try CryptoService.openBound(legacy, key: key, purpose: .content, caseId: "c", fileId: "f", allowLegacy: true), plain)
        XCTAssertThrowsError(try CryptoService.openBound(legacy, key: key, purpose: .content, caseId: "c", fileId: "f", allowLegacy: false))
    }

    func testMetadataFormatFlag() throws {
        var m = FileMetadata(name: "a", kind: .other, plainBytes: 1, note: nil, favorite: false, offline: false, contentSha256: "x")
        XCTAssertFalse(m.contentIsBound)
        m.format = 1; XCTAssertFalse(m.contentIsBound)
        m.format = 2; XCTAssertTrue(m.contentIsBound)
        // Старые метаданные без поля `format` декодируются как старый формат.
        let old = Data(#"{"name":"a","kind":"other","plain_bytes":1,"favorite":false,"offline":false,"content_sha256":"x"}"#.utf8)
        XCTAssertFalse(try LKCoding.decoder.decode(FileMetadata.self, from: old).contentIsBound)
    }

    // MARK: Тестовый вектор (посчитан независимо на Python/cryptography)

    func testKnownAnswerVectors() throws {
        let k = SymmetricKey(data: Data((0..<32).map { UInt8($0) }))
        let content = bytes("02000102030405060708090a0b2f67ba77aac5ae74c604ce98c43f685e5b482b6adc6ec9ee539718")
        let meta = bytes("02000102030405060708090a0b2f67ba77aac5ae74c604ce775963ec538429b94d1ff18382cb8f90")
        XCTAssertEqual(try CryptoService.openBound(content, key: k, purpose: .content, caseId: "case-1", fileId: "file-1", allowLegacy: false), plain)
        XCTAssertEqual(try CryptoService.openBound(meta, key: k, purpose: .metadata, caseId: "case-1", fileId: "file-1", allowLegacy: false), plain)
        // Одинаковые ключ, nonce и открытый текст: различается только тег, значит AAD (назначение) действительно участвует.
        XCTAssertThrowsError(try CryptoService.openBound(content, key: k, purpose: .metadata, caseId: "case-1", fileId: "file-1", allowLegacy: false))
    }
}

/// То же на уровне хранилища: новые файлы пишутся в v2, старые читаются, подмена метаданных между файлами ловится.
final class BoundFormatRepositoryTests: XCTestCase {
    private func services() -> APIServices {
        MockBackend.Hooks.setLatencyEnabled(false)
        return MockBackend.makeServices(latency: 0...0)
    }
    private func repo(_ api: APIServices, _ keys: KeyStore) async throws -> VaultRepositoryImpl {
        let r = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await r.login(identifier: "tester", password: "secret1")
        return r
    }

    func testNewFilesAreStoredInV2AndRoundTrip() async throws {
        let api = services()
        let r = try await repo(api, InMemoryKeyStore())
        let c = try await r.createCase(name: "A", icon: .key, level: .standard)
        let f = try await r.addFile(caseID: c.vaultCase.id, name: "a.txt", kind: .other, data: Data("one".utf8), note: nil) { _ in }
        let rec = try await api.files.list(caseId: c.vaultCase.id).first { $0.id == f.id }
        XCTAssertEqual(rec?.sealedMetadata.first, CryptoService.boundVersion)
        let blob = try await api.files.downloadCiphertext(fileId: f.id)
        XCTAssertEqual(blob.first, CryptoService.boundVersion)
        let opened = try await r.openFile(id: f.id)
        XCTAssertEqual(opened, Data("one".utf8))
    }

    func testMetadataSwappedBetweenFilesIsDetected() async throws {
        let api = services(); let keys = InMemoryKeyStore()
        let r = try await repo(api, keys)
        let c = try await r.createCase(name: "A", icon: .key, level: .standard)
        let a = try await r.addFile(caseID: c.vaultCase.id, name: "a.txt", kind: .other, data: Data("AAA".utf8), note: nil) { _ in }
        let b = try await r.addFile(caseID: c.vaultCase.id, name: "b.txt", kind: .other, data: Data("BBB".utf8), note: nil) { _ in }
        // «Сервер» кладёт метаданные файла B в запись файла A.
        let list = try await api.files.list(caseId: c.vaultCase.id)
        var recA = try XCTUnwrap(list.first { $0.id == a.id })
        let recB = try XCTUnwrap(list.first { $0.id == b.id })
        recA.sealedMetadata = recB.sealedMetadata
        _ = try await api.files.update(recA, expectedRevision: recA.revision)
        // Новый экземпляр (без кэша записей), открытый тем же секретом.
        let secret = try KeyFormat.parseKeyFile(c.keyFileData).secret
        let fresh = try await repo(api, keys)
        try await fresh.unlockSharedCase(id: c.vaultCase.id, secret: secret)
        do { _ = try await fresh.openFile(id: a.id); XCTFail("подмена метаданных не замечена") }
        catch { XCTAssertEqual(error as? VaultError, .integrityFailed(fileID: a.id)) }
        let okB = try await fresh.openFile(id: b.id)
        XCTAssertEqual(okB, Data("BBB".utf8))
    }

    func testLegacyFileStillOpens() async throws {
        let api = services(); let keys = InMemoryKeyStore()
        let r = try await repo(api, keys)
        let c = try await r.createCase(name: "A", icon: .key, level: .standard)
        let secret = try KeyFormat.parseKeyFile(c.keyFileData).secret
        let ck = CryptoService.caseKey(fromSecret: secret)
        // Файл, записанный старой версией приложения: без версии, без AAD, метаданные без поля format.
        let data = Data("legacy".utf8)
        let meta = FileMetadata(name: "old.txt", kind: .other, plainBytes: Int64(data.count), note: nil, favorite: false, offline: false,
                                contentSha256: CryptoService.sha256Hex(data))
        let blob = try CryptoService.seal(data, key: ck)
        let sha = CryptoService.sha256Hex(blob)
        let id = UUID().uuidString.lowercased()
        let now = Date()
        let rec = FileRecordDTO(id: id, caseId: c.vaultCase.id, sealedMetadata: try CryptoService.seal(try LKCoding.encoder.encode(meta), key: ck),
                                ciphertextSize: Int64(blob.count), ciphertextSha256: sha, revision: 0, createdAt: now, updatedAt: now, deletedAt: nil)
        let created = try await api.files.create(rec)
        try await api.files.uploadCiphertext(fileId: created.id, data: blob, sha256: sha) { _ in }
        let opened = try await r.openFile(id: id)
        XCTAssertEqual(opened, data)
        // Переименование перепечатывает метаданные в v2, но содержимое остаётся старым и продолжает открываться.
        _ = try await r.updateFile(id: id, name: "renamed.txt", note: nil, favorite: nil, offline: nil)
        let after = try await r.openFile(id: id)
        XCTAssertEqual(after, data)
    }

    func testReplacedContentBecomesV2AndOldVersionStillOpens() async throws {
        let api = services()
        let r = try await repo(api, InMemoryKeyStore())
        let c = try await r.createCase(name: "A", icon: .key, level: .standard)
        let f = try await r.addFile(caseID: c.vaultCase.id, name: "a.txt", kind: .other, data: Data("v1".utf8), note: nil) { _ in }
        _ = try await r.replaceFileContent(fileID: f.id, data: Data("v2".utf8)) { _ in }
        let current = try await r.openFile(id: f.id)
        XCTAssertEqual(current, Data("v2".utf8))
        let versions = try await r.listVersions(fileID: f.id).filter { !$0.isCurrent }
        XCTAssertEqual(versions.count, 1)
        let old = try await r.openVersion(fileID: f.id, versionID: versions[0].id)
        XCTAssertEqual(old, Data("v1".utf8))
    }

    func testMoveReEncryptsUnderNewCaseAndId() async throws {
        let api = services()
        let r = try await repo(api, InMemoryKeyStore())
        let c1 = try await r.createCase(name: "A", icon: .key, level: .standard)
        let c2 = try await r.createCase(name: "B", icon: .key, level: .standard)
        let f = try await r.addFile(caseID: c1.vaultCase.id, name: "a.txt", kind: .other, data: Data("move".utf8), note: nil) { _ in }
        try await r.moveFiles(ids: [f.id], toCaseID: c2.vaultCase.id)
        let moved = try await api.files.list(caseId: c2.vaultCase.id)
        XCTAssertEqual(moved.count, 1)
        let content = try await r.openFile(id: moved[0].id)
        XCTAssertEqual(content, Data("move".utf8))
    }
}
