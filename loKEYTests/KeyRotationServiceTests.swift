// P1, шаг 3: rotateKeyAfterRevoke: рассылка новых обёрток оставшимся участникам и commit только после успешной рассылки.
import XCTest
import CryptoKit
@testable import loKEY

private actor RecordingSharedAPI: SharedCaseAPI {
    struct Sent { var user: String; var wrapped: Data; var role: SharedRole; var name: Data? }
    var members: [CaseMemberDTO] = []
    var sent: [Sent] = []
    var failFor: Set<String> = []
    func setMembers(_ m: [CaseMemberDTO]) { members = m }
    func setFail(_ s: Set<String>) { failFor = s }
    func invite(caseId: String, inviteeUserId: String, wrappedKeyForInvitee: Data, role: SharedRole) async throws {
        try await invite(caseId: caseId, inviteeUserId: inviteeUserId, wrappedKeyForInvitee: wrappedKeyForInvitee, role: role, caseNameCiphertext: nil)
    }
    func invite(caseId: String, inviteeUserId: String, wrappedKeyForInvitee: Data, role: SharedRole, caseNameCiphertext: Data?) async throws {
        if failFor.contains(inviteeUserId) { throw APIError.server("сеть") }
        sent.append(Sent(user: inviteeUserId, wrapped: wrappedKeyForInvitee, role: role, name: caseNameCiphertext))
    }
    func listMembers(caseId: String) async throws -> [CaseMemberDTO] { members }
    func accept(inviteId: String) async throws -> CaseMemberDTO { throw APIError.notFound }
    func revoke(caseId: String, userId: String) async throws {}
    func fetchWrappedKey(caseId: String) async throws -> Data? { nil }
    func listInvites() async throws -> [CaseInviteDTO] { [] }
}

final class KeyRotationServiceTests: XCTestCase {
    private var keys: InMemoryKeyStore!
    private var repo: VaultRepositoryImpl!
    private var shared: RecordingSharedAPI!
    private var svc: SharedCaseServiceImpl!
    private var agreement: DemoKeyAgreement!
    private var me = ""

    override func setUp() async throws {
        MockBackend.Hooks.setLatencyEnabled(false)
        let api = MockBackend.makeServices(latency: 0...0)
        keys = InMemoryKeyStore()
        repo = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await repo.login(identifier: "tester", password: "secret1")
        let chat = ChatRepositoryImpl(api: api.chat, keys: InMemoryKeyStore(), persist: false)
        try await chat.configure(accountID: "me-id", username: "me", historyStore: nil)
        me = try await chat.myInvite().userID
        agreement = DemoKeyAgreement(myID: me)
        shared = RecordingSharedAPI()
        svc = SharedCaseServiceImpl(repo: repo, chat: chat, api: shared, agreement: agreement, keys: InMemoryKeyStore(),
                                    defaults: UserDefaults(suiteName: "rot-\(UUID().uuidString)") ?? .standard)
    }

    private func member(_ id: String, _ role: SharedRole, _ status: SharedMemberStatus) -> CaseMemberDTO {
        CaseMemberDTO(userId: id, displayName: id, role: role, status: status, joinedAt: nil)
    }

    private func seededCase(myRole: SharedRole = .owner) async throws -> NewCaseResult {
        let c = try await repo.createCase(name: "Паспорта", icon: .document, level: .standard)
        _ = try await repo.addFile(caseID: c.vaultCase.id, name: "a.pdf", kind: .pdf, data: Data("alpha".utf8), note: nil, progress: { _ in })
        await shared.setMembers([member(me, myRole, .active), member("bob", .editor, .active),
                                 member("carol", .viewer, .invited), member("dave", .editor, .revoked)])
        return c
    }

    func testRotationSendsNewWrapToRemainingMembersOnly() async throws {
        let c = try await seededCase()
        let id = c.vaultCase.id
        let oldSecret = try KeyFormat.parse(c.keyString)
        let h = try await svc.rotateKeyAfterRevoke(caseId: id)
        XCTAssertNotEqual(h.newSecret, oldSecret)

        let sent = await shared.sent
        XCTAssertEqual(Set(sent.map(\.user)), ["bob", "carol"])            // не владелец и не отозванный
        XCTAssertEqual(sent.first { $0.user == "bob" }?.role, .editor)       // роли сохраняются
        XCTAssertEqual(sent.first { $0.user == "carol" }?.role, .viewer)
        for s in sent {
            let dh = try await agreement.sharedSecret(withContact: s.user)
            let got = try SharedCaseWrap.unwrap(s.wrapped, sharedSecret: dh, caseId: id, inviter: me, invitee: s.user)
            XCTAssertEqual(got, h.newSecret)                                 // участник получит именно новый секрет
            let name = try SharedCaseNameBlob.open(try XCTUnwrap(s.name), secret: h.newSecret, caseId: id)
            XCTAssertEqual(name.name, "Паспорта")
            XCTAssertEqual(name.keyCheck, CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: h.newSecret)))
        }
        let pending = await repo.hasPendingKeyRotation(caseID: id)
        XCTAssertFalse(pending)                                              // commit выполнен
        let names = try await repo.listFiles(caseID: id).map(\.name)
        XCTAssertEqual(names, ["a.pdf"])
    }

    func testFailedDeliveryBlocksCommitAndRetryReusesSameNewSecret() async throws {
        let c = try await seededCase()
        let id = c.vaultCase.id
        let oldSecret = try KeyFormat.parse(c.keyString)
        await shared.setFail(["carol"])
        do { try await svc.rotateKeyAfterRevoke(caseId: id); XCTFail("ждали ошибку рассылки") }
        catch let e as SharedCaseError { XCTAssertTrue((e.errorDescription ?? "").contains("carol")) }

        let pending = await repo.hasPendingKeyRotation(caseID: id)
        XCTAssertTrue(pending)                                               // ключ в Keychain ещё старый
        XCTAssertEqual(keys.read("case.secret.\(id)"), oldSecret)

        await shared.setFail([])
        let h = try await svc.rotateKeyAfterRevoke(caseId: id)
        let stillPending = await repo.hasPendingKeyRotation(caseID: id)
        XCTAssertFalse(stillPending)
        XCTAssertEqual(keys.read("case.secret.\(id)"), h.newSecret)
        // Bob получил обёртку уже в первой попытке; она должна нести тот же новый секрет, что и вторая (иначе участники разойдутся).
        let sent = await shared.sent.filter { $0.user == "bob" }
        XCTAssertEqual(sent.count, 2)
        for s in sent {
            let dh = try await agreement.sharedSecret(withContact: "bob")
            XCTAssertEqual(try SharedCaseWrap.unwrap(s.wrapped, sharedSecret: dh, caseId: id, inviter: me, invitee: "bob"), h.newSecret)
        }
    }

    func testOnlyOwnerCanRotateAndNothingStarts() async throws {
        let c = try await seededCase(myRole: .editor)
        do { try await svc.rotateKeyAfterRevoke(caseId: c.vaultCase.id); XCTFail("не владелец") }
        catch { XCTAssertEqual(error as? SharedCaseError, .notOwner) }
        let pending = await repo.hasPendingKeyRotation(caseID: c.vaultCase.id)
        XCTAssertFalse(pending)
        let sent = await shared.sent
        XCTAssertTrue(sent.isEmpty)
    }

    func testRotationWithNoOtherMembersStillWorks() async throws {
        let c = try await repo.createCase(name: "Один", icon: .key, level: .standard)
        await shared.setMembers([member(me, .owner, .active)])
        let h = try await svc.rotateKeyAfterRevoke(caseId: c.vaultCase.id)
        let sent = await shared.sent
        XCTAssertTrue(sent.isEmpty)
        XCTAssertEqual(keys.read("case.secret.\(c.vaultCase.id)"), h.newSecret)
    }
}
