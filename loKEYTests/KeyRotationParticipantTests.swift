// P1, шаг 4: участник общего кейса принимает новый ключ после смены ключа владельцем.
import XCTest
import CryptoKit
@testable import loKEY

private actor ParticipantSharedAPI: SharedCaseAPI {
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

final class KeyRotationParticipantTests: XCTestCase {
    private var api: APIServices!
    private var ownerKeys: InMemoryKeyStore!
    private var partKeys: InMemoryKeyStore!
    private var owner: VaultRepositoryImpl!
    private var participant: VaultRepositoryImpl!

    override func setUp() async throws {
        MockBackend.Hooks.setLatencyEnabled(false)
        api = MockBackend.makeServices(latency: 0...0)
        ownerKeys = InMemoryKeyStore(); partKeys = InMemoryKeyStore()
        owner = VaultRepositoryImpl(api: api, keys: ownerKeys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await owner.login(identifier: "tester", password: "secret1")
        participant = VaultRepositoryImpl(api: api, keys: partKeys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await participant.login(identifier: "tester", password: "secret1")
    }

    /// Владелец создаёт кейс с файлом, участник принимает его (как после accept приглашения).
    private func sharedCase() async throws -> (id: String, secret: Data) {
        let made = try await owner.createCase(name: "Квартира", icon: .home, level: .standard)
        let id = made.vaultCase.id
        _ = try await owner.addFile(caseID: id, name: "dogovor.pdf", kind: .pdf, data: Data("текст".utf8), note: nil, progress: { _ in })
        let secret = try KeyFormat.parseKeyFile(made.keyFileData).secret
        let header = CaseHeader(name: "Квартира", icon: .home, level: .standard, favorite: true,
                                keyCheck: CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: secret)))
        _ = try await participant.listCases()
        try await participant.adoptSharedCase(id: id, secret: secret, header: header)
        return (id, secret)
    }

    private func rotate(_ id: String) async throws -> KeyRotationHandoff {
        let h = try await owner.rotateCaseKey(caseID: id)
        try await owner.finishKeyRotation(caseID: id)
        return h
    }

    // MARK: Репозиторий

    func testParticipantReadsFilesAgainAfterAcceptingNewKey() async throws {
        let (id, _) = try await sharedCase()
        let h = try await rotate(id)

        // До обновления участник с прежним ключом файлов уже не читает.
        let before = try await participant.listFiles(caseID: id)
        XCTAssertEqual(before.first?.name, "Зашифрованный файл")

        let changed = try await participant.updateSharedCaseKey(id: id, secret: h.newSecret)
        XCTAssertTrue(changed)
        let after = try await participant.listFiles(caseID: id)
        XCTAssertEqual(after.map(\.name), ["dogovor.pdf"])      // кейс был открыт, ключ в памяти заменён
        let data = try await participant.openFile(id: try XCTUnwrap(after.first).id)
        XCTAssertEqual(data, Data("текст".utf8))
        // Локальные имя, иконка и «избранное» участника сохранились.
        let c = try await participant.listCases().first { $0.id == id }
        XCTAssertEqual(c?.name, "Квартира")
        XCTAssertEqual(c?.favorite, true)
    }

    func testSameSecretIsNoChange() async throws {
        let (id, secret) = try await sharedCase()
        let changed = try await participant.updateSharedCaseKey(id: id, secret: secret)
        XCTAssertFalse(changed)
    }

    func testUpdateDoesNotOpenALockedCase() async throws {
        let (id, _) = try await sharedCase()
        let h = try await rotate(id)
        await participant.lockCase(id: id)
        let changed = try await participant.updateSharedCaseKey(id: id, secret: h.newSecret)
        XCTAssertTrue(changed)
        let c = try await participant.listCases().first { $0.id == id }
        XCTAssertEqual(c?.isUnlocked, false)                      // Face ID не обойдён
    }

    func testAfterRestartOnlyNewSecretUnlocks() async throws {
        let (id, old) = try await sharedCase()
        let h = try await rotate(id)
        _ = try await participant.updateSharedCaseKey(id: id, secret: h.newSecret)
        // «Перезапуск»: новый экземпляр, тот же Keychain.
        let again = VaultRepositoryImpl(api: api, keys: partKeys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await again.login(identifier: "tester", password: "secret1")
        _ = try await again.listCases()
        do { try await again.unlockSharedCase(id: id, secret: old); XCTFail("старый ключ не должен подходить") } catch {}
        try await again.unlockSharedCase(id: id, secret: h.newSecret)
        let names = try await again.listFiles(caseID: id).map { $0.name }
        XCTAssertEqual(names, ["dogovor.pdf"])
        XCTAssertEqual(partKeys.read("case.secret.\(id)"), h.newSecret)
    }

    func testWrongLengthSecretRefusedAndNothingChanges() async throws {
        let (id, secret) = try await sharedCase()
        do { _ = try await participant.updateSharedCaseKey(id: id, secret: Data(count: 5)); XCTFail() } catch {}
        XCTAssertEqual(partKeys.read("case.secret.\(id)"), secret)
    }

    func testOwnerCaseIsNotASharedCaseOnThisDevice() async throws {
        let made = try await owner.createCase(name: "Мой", icon: .key, level: .standard)
        do { _ = try await owner.updateSharedCaseKey(id: made.vaultCase.id, secret: KeyFormat.generateSecret()); XCTFail() } catch {}
    }

    // MARK: Сервис

    private func service(me: String, chat: ChatRepository, fake: ParticipantSharedAPI, joined: [String]) -> SharedCaseServiceImpl {
        let d = UserDefaults(suiteName: "part-\(UUID().uuidString)") ?? .standard
        d.set(joined, forKey: "lokey.shared.joined")
        return SharedCaseServiceImpl(repo: participant, chat: chat, api: fake, agreement: DemoKeyAgreement(myID: me),
                                     keys: InMemoryKeyStore(), defaults: d)
    }

    func testServiceUnwrapsOwnerWrapAndUpdates() async throws {
        let (id, _) = try await sharedCase()
        let h = try await rotate(id)
        let chat = ChatRepositoryImpl(api: api.chat, keys: InMemoryKeyStore(), persist: false)
        try await chat.configure(accountID: "part-id", username: "part", historyStore: nil)
        let me = try await chat.myInvite().userID
        let agreement = DemoKeyAgreement(myID: me)
        let fake = ParticipantSharedAPI()
        await fake.setMembers([CaseMemberDTO(userId: "owner-x", displayName: "Владелец", role: .owner, status: .active, joinedAt: nil),
                               CaseMemberDTO(userId: me, displayName: "Я", role: .editor, status: .active, joinedAt: nil)])
        let dh = try await agreement.sharedSecret(withContact: "owner-x")
        await fake.setWrapped(try SharedCaseWrap.wrap(secret: h.newSecret, sharedSecret: dh, caseId: id, inviter: "owner-x", invitee: me))
        let svc = service(me: me, chat: chat, fake: fake, joined: [id])

        let first = try await svc.refreshSharedKey(caseId: id)
        XCTAssertTrue(first)
        let second = try await svc.refreshSharedKey(caseId: id)
        XCTAssertFalse(second)                                      // повтор ничего не меняет
        let names = try await participant.listFiles(caseID: id).map { $0.name }
        XCTAssertEqual(names, ["dogovor.pdf"])
    }

    func testServiceRefusesWrapFromWrongInviterAndKeepsOldKey() async throws {
        let (id, secret) = try await sharedCase()
        let h = try await rotate(id)
        let chat = ChatRepositoryImpl(api: api.chat, keys: InMemoryKeyStore(), persist: false)
        try await chat.configure(accountID: "part-id", username: "part", historyStore: nil)
        let me = try await chat.myInvite().userID
        let agreement = DemoKeyAgreement(myID: me)
        let fake = ParticipantSharedAPI()
        await fake.setMembers([CaseMemberDTO(userId: "owner-x", displayName: "Владелец", role: .owner, status: .active, joinedAt: nil),
                               CaseMemberDTO(userId: me, displayName: "Я", role: .editor, status: .active, joinedAt: nil)])
        // обёртка сделана «от имени» другого человека: AAD не сойдётся
        let dh = try await agreement.sharedSecret(withContact: "mallory")
        await fake.setWrapped(try SharedCaseWrap.wrap(secret: h.newSecret, sharedSecret: dh, caseId: id, inviter: "mallory", invitee: me))
        let svc = service(me: me, chat: chat, fake: fake, joined: [id])
        do { try await svc.refreshSharedKey(caseId: id); XCTFail("чужая обёртка не должна приниматься") }
        catch { XCTAssertEqual(error as? SharedCaseError, .wrongKey) }
        XCTAssertEqual(partKeys.read("case.secret.\(id)"), secret)
    }

    func testServiceIgnoresCaseIAmNotJoinedTo() async throws {
        let (id, _) = try await sharedCase()
        let chat = ChatRepositoryImpl(api: api.chat, keys: InMemoryKeyStore(), persist: false)
        try await chat.configure(accountID: "part-id", username: "part", historyStore: nil)
        let me = try await chat.myInvite().userID
        let svc = service(me: me, chat: chat, fake: ParticipantSharedAPI(), joined: [])
        let r = try await svc.refreshSharedKey(caseId: id)
        XCTAssertFalse(r)
    }
}
