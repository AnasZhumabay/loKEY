// P1, откат обёртки: эпоха ключа в SharedCaseWrap v2 и закреплённая эпоха у участника.
import XCTest
import CryptoKit
@testable import loKEY

private actor EpochSharedAPI: SharedCaseAPI {
    var members: [CaseMemberDTO] = []
    var wrapped: Data?
    func setMembers(_ m: [CaseMemberDTO]) { members = m }
    func setWrapped(_ d: Data?) { wrapped = d }
    func invite(caseId: String, inviteeUserId: String, wrappedKeyForInvitee: Data, role: SharedRole) async throws {}
    func listMembers(caseId: String) async throws -> [CaseMemberDTO] { members }
    func accept(inviteId: String) async throws -> CaseMemberDTO { throw APIError.notFound }
    func revoke(caseId: String, userId: String) async throws {}
    func fetchWrappedKey(caseId: String) async throws -> Data? { wrapped }
    func listInvites() async throws -> [CaseInviteDTO] { [] }
}

// MARK: Формат обёртки

final class SharedCaseWrapEpochTests: XCTestCase {
    private let dh = Data((0..<32).map { UInt8($0) })
    private let secret = Data((0..<KeyFormat.secretLength).map { UInt8($0 &+ 1) })

    private func wrap(_ epoch: UInt32?) throws -> Data {
        try SharedCaseWrap.wrap(secret: secret, sharedSecret: dh, caseId: "c1", inviter: "alice", invitee: "bob", epoch: epoch)
    }
    private func open(_ b: Data, invitee: String = "bob") throws -> (secret: Data, epoch: UInt32) {
        try SharedCaseWrap.unwrapWithEpoch(b, sharedSecret: dh, caseId: "c1", inviter: "alice", invitee: invitee)
    }

    func testRoundTripReturnsEpoch() throws {
        for e: UInt32 in [0, 1, 255, 256, 70_000, UInt32.max] {
            let blob = try wrap(e)
            XCTAssertEqual(blob.first, SharedCaseWrap.versionEpoch)
            let r = try open(blob)
            XCTAssertEqual(r.secret, secret); XCTAssertEqual(r.epoch, e)
        }
    }

    func testPlainUnwrapAlsoReadsNewFormat() throws {
        let s = try SharedCaseWrap.unwrap(try wrap(7), sharedSecret: dh, caseId: "c1", inviter: "alice", invitee: "bob")
        XCTAssertEqual(s, secret)
    }

    func testLegacyV1ReadsAsEpochZero() throws {
        let blob = try wrap(nil)
        XCTAssertEqual(blob.first, SharedCaseWrap.version)
        let r = try open(blob)
        XCTAssertEqual(r.secret, secret); XCTAssertEqual(r.epoch, 0)
    }

    func testChangedEpochBytesBreakTheTag() throws {
        var blob = try wrap(3)
        blob[4] = 5                                   // сервер «повышает» или «понижает» эпоху в открытой части
        XCTAssertThrowsError(try open(blob)) { XCTAssertEqual($0 as? SharedCaseError, .wrongKey) }
        var down = try wrap(3)
        down[4] = 2
        XCTAssertThrowsError(try open(down))
    }

    func testEpochOfAnotherWrapCannotBeGraftedOn() throws {
        // Обёртка эпохи 1 с заголовком от эпохи 2: AAD не сойдётся.
        let old = try wrap(1), new = try wrap(2)
        let grafted = new.prefix(5) + old.dropFirst(5)
        XCTAssertThrowsError(try open(Data(grafted)))
    }

    func testStillBoundToCaseInviterAndInvitee() throws {
        let blob = try wrap(4)
        XCTAssertThrowsError(try open(blob, invitee: "carol"))
        XCTAssertThrowsError(try SharedCaseWrap.unwrapWithEpoch(blob, sharedSecret: dh, caseId: "c2", inviter: "alice", invitee: "bob"))
        XCTAssertThrowsError(try SharedCaseWrap.unwrapWithEpoch(blob, sharedSecret: dh, caseId: "c1", inviter: "mallory", invitee: "bob"))
    }

    func testTruncatedBlobIsMalformed() throws {
        let blob = try wrap(1)
        XCTAssertThrowsError(try open(Data(blob.prefix(6))))
        XCTAssertThrowsError(try open(Data([SharedCaseWrap.versionEpoch, 0, 0])))
    }
}

// MARK: Откат у участника и рост эпохи у владельца

final class KeyEpochServiceTests: XCTestCase {
    private var api: APIServices!
    private var ownerKeys: InMemoryKeyStore!
    private var partKeys: InMemoryKeyStore!
    private var owner: VaultRepositoryImpl!
    private var participant: VaultRepositoryImpl!
    private var fake: EpochSharedAPI!
    private var svc: SharedCaseServiceImpl!
    private var agreement: DemoKeyAgreement!
    private var me = ""
    private var caseID = ""
    private var oldSecret = Data()
    private var newSecret = Data()

    override func setUp() async throws {
        MockBackend.Hooks.setLatencyEnabled(false)
        api = MockBackend.makeServices(latency: 0...0)
        ownerKeys = InMemoryKeyStore(); partKeys = InMemoryKeyStore()
        owner = VaultRepositoryImpl(api: api, keys: ownerKeys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await owner.login(identifier: "tester", password: "secret1")
        participant = VaultRepositoryImpl(api: api, keys: partKeys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await participant.login(identifier: "tester", password: "secret1")

        let made = try await owner.createCase(name: "Квартира", icon: .home, level: .standard)
        caseID = made.vaultCase.id
        _ = try await owner.addFile(caseID: caseID, name: "a.pdf", kind: .pdf, data: Data("текст".utf8), note: nil, progress: { _ in })
        oldSecret = try KeyFormat.parseKeyFile(made.keyFileData).secret
        let header = CaseHeader(name: "Квартира", icon: .home, level: .standard, favorite: false,
                                keyCheck: CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: oldSecret)))
        _ = try await participant.listCases()
        try await participant.adoptSharedCase(id: caseID, secret: oldSecret, header: header)
        newSecret = try await owner.rotateCaseKey(caseID: caseID).newSecret
        try await owner.finishKeyRotation(caseID: caseID)

        let chat = ChatRepositoryImpl(api: api.chat, keys: InMemoryKeyStore(), persist: false)
        try await chat.configure(accountID: "part-id", username: "part", historyStore: nil)
        me = try await chat.myInvite().userID
        agreement = DemoKeyAgreement(myID: me)
        fake = EpochSharedAPI()
        await fake.setMembers([CaseMemberDTO(userId: "owner-x", displayName: "Владелец", role: .owner, status: .active, joinedAt: nil),
                               CaseMemberDTO(userId: me, displayName: "Я", role: .editor, status: .active, joinedAt: nil)])
        let d = UserDefaults(suiteName: "epoch-\(UUID().uuidString)") ?? .standard
        d.set([caseID], forKey: "lokey.shared.joined")
        svc = SharedCaseServiceImpl(repo: participant, chat: chat, api: fake, agreement: agreement,
                                    keys: InMemoryKeyStore(), defaults: d)
    }

    private func ownerWrap(_ secret: Data, epoch: UInt32?) async throws -> Data {
        let dh = try await agreement.sharedSecret(withContact: "owner-x")
        return try SharedCaseWrap.wrap(secret: secret, sharedSecret: dh, caseId: caseID, inviter: "owner-x", invitee: me, epoch: epoch)
    }

    func testRolledBackWrapIsRefusedAndKeyStaysNew() async throws {
        await fake.setWrapped(try await ownerWrap(newSecret, epoch: 2))
        let first = try await svc.refreshSharedKey(caseId: caseID)
        XCTAssertTrue(first)
        XCTAssertEqual(svc.pinnedEpoch(caseId: caseID), 2)

        // Сервер отдаёт прежнюю обёртку (старый ключ, эпоха 1).
        await fake.setWrapped(try await ownerWrap(oldSecret, epoch: 1))
        do { _ = try await svc.refreshSharedKey(caseId: caseID); XCTFail("откат должен быть отвергнут") }
        catch { XCTAssertEqual(error as? SharedCaseError, .keyRollback) }
        XCTAssertEqual(partKeys.read("case.secret.\(caseID)"), newSecret)
        XCTAssertEqual(svc.pinnedEpoch(caseId: caseID), 2)
    }

    func testOldFormatWrapCannotRollBackAfterAnEpochWasSeen() async throws {
        await fake.setWrapped(try await ownerWrap(newSecret, epoch: 1))
        _ = try await svc.refreshSharedKey(caseId: caseID)
        await fake.setWrapped(try await ownerWrap(oldSecret, epoch: nil))      // v1 = эпоха 0
        do { _ = try await svc.refreshSharedKey(caseId: caseID); XCTFail() }
        catch { XCTAssertEqual(error as? SharedCaseError, .keyRollback) }
        XCTAssertEqual(partKeys.read("case.secret.\(caseID)"), newSecret)
    }

    func testSameOrHigherEpochIsAccepted() async throws {
        await fake.setWrapped(try await ownerWrap(newSecret, epoch: 1))
        let a = try await svc.refreshSharedKey(caseId: caseID)
        XCTAssertTrue(a)
        let b = try await svc.refreshSharedKey(caseId: caseID)             // та же эпоха, тот же ключ: без изменений
        XCTAssertFalse(b)
        await fake.setWrapped(try await ownerWrap(newSecret, epoch: 5))
        _ = try await svc.refreshSharedKey(caseId: caseID)
        XCTAssertEqual(svc.pinnedEpoch(caseId: caseID), 5)
    }

    func testLegacyWrapIsAcceptedWhileNothingIsPinned() async throws {
        await fake.setWrapped(try await ownerWrap(newSecret, epoch: nil))
        let r = try await svc.refreshSharedKey(caseId: caseID)
        XCTAssertTrue(r)
        XCTAssertEqual(svc.pinnedEpoch(caseId: caseID), 0)
    }

    func testForgedEpochInHeaderIsWrongKeyNotAnUpgrade() async throws {
        var blob = try await ownerWrap(oldSecret, epoch: 1)
        blob[4] = 9                                                        // сервер выдаёт старую обёртку за «эпоху 9»
        await fake.setWrapped(blob)
        do { _ = try await svc.refreshSharedKey(caseId: caseID); XCTFail() }
        catch { XCTAssertEqual(error as? SharedCaseError, .wrongKey) }
        XCTAssertEqual(svc.pinnedEpoch(caseId: caseID), 0)                 // закреплённая эпоха не выросла
    }
}

final class KeyEpochOwnerTests: XCTestCase {
    private actor Sink: SharedCaseAPI {
        var sent: [(user: String, wrapped: Data)] = []
        var members: [CaseMemberDTO] = []
        func setMembers(_ m: [CaseMemberDTO]) { members = m }
        func invite(caseId: String, inviteeUserId: String, wrappedKeyForInvitee: Data, role: SharedRole) async throws {
            sent.append((inviteeUserId, wrappedKeyForInvitee))
        }
        func listMembers(caseId: String) async throws -> [CaseMemberDTO] { members }
        func accept(inviteId: String) async throws -> CaseMemberDTO { throw APIError.notFound }
        func revoke(caseId: String, userId: String) async throws {}
        func fetchWrappedKey(caseId: String) async throws -> Data? { nil }
        func listInvites() async throws -> [CaseInviteDTO] { [] }
    }

    func testEachRotationRaisesTheEpochInTheWrapsItSends() async throws {
        MockBackend.Hooks.setLatencyEnabled(false)
        let api = MockBackend.makeServices(latency: 0...0)
        let repo = VaultRepositoryImpl(api: api, keys: InMemoryKeyStore(), seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await repo.login(identifier: "tester", password: "secret1")
        let chat = ChatRepositoryImpl(api: api.chat, keys: InMemoryKeyStore(), persist: false)
        try await chat.configure(accountID: "me-id", username: "me", historyStore: nil)
        let me = try await chat.myInvite().userID
        let agreement = DemoKeyAgreement(myID: me)
        let sink = Sink()
        let svc = SharedCaseServiceImpl(repo: repo, chat: chat, api: sink, agreement: agreement, keys: InMemoryKeyStore(),
                                        defaults: UserDefaults(suiteName: "epo-\(UUID().uuidString)") ?? .standard)
        let c = try await repo.createCase(name: "Паспорта", icon: .document, level: .standard)
        let id = c.vaultCase.id
        await sink.setMembers([CaseMemberDTO(userId: me, displayName: "Я", role: .owner, status: .active, joinedAt: nil),
                               CaseMemberDTO(userId: "bob", displayName: "bob", role: .editor, status: .active, joinedAt: nil)])
        XCTAssertEqual(svc.pinnedEpoch(caseId: id), 0)

        for expected: UInt32 in [1, 2, 3] {
            _ = try await svc.rotateKeyAfterRevoke(caseId: id)
            XCTAssertEqual(svc.pinnedEpoch(caseId: id), expected)
            let all = await sink.sent
            let last = try XCTUnwrap(all.last)
            let dh = try await agreement.sharedSecret(withContact: "bob")
            let opened = try SharedCaseWrap.unwrapWithEpoch(last.wrapped, sharedSecret: dh, caseId: id, inviter: me, invitee: "bob")
            XCTAssertEqual(opened.epoch, expected)
        }
    }
}
