// F-18/F-20: «Выйти и стереть все данные с устройства»: Keychain хранилища, ключи чата, состояние общих кейсов.
import XCTest
import CryptoKit
@testable import loKEY

final class EraseLocalDataTests: XCTestCase {
    private var api: APIServices!
    private var keys: InMemoryKeyStore!
    private var repo: VaultRepositoryImpl!
    private var accountId = ""

    override func setUp() async throws {
        MockBackend.Hooks.setLatencyEnabled(false)
        api = MockBackend.makeServices(latency: 0...0)
        keys = InMemoryKeyStore()
        repo = VaultRepositoryImpl(api: api, keys: keys, seedDemo: false, persistence: false, duressRounds: 1_000)
        _ = try await repo.login(identifier: "tester", password: "secret1")
        accountId = try await api.account.me().id
    }

    func testEraseRemovesVaultKeyCaseSecretsAndDuressPIN() async throws {
        let c = try await repo.createCase(name: "Паспорта", icon: .document, level: .standard)
        let id = c.vaultCase.id
        try await repo.setDuressPIN("483920")
        XCTAssertNotNil(keys.read("vault.key.\(accountId)"))
        XCTAssertNotNil(keys.read("case.secret.\(id)"))
        let duressBefore = await repo.duressEnabled
        XCTAssertTrue(duressBefore)

        await repo.eraseAllLocalData()

        XCTAssertNil(keys.read("vault.key.\(accountId)"))
        XCTAssertNil(keys.read("case.secret.\(id)"))
        let duressAfter = await repo.duressEnabled
        XCTAssertFalse(duressAfter)
        let still = await repo.unlockAppWithDuress(pin: "483920")
        XCTAssertFalse(still)                                   // PIN под принуждением больше не существует
    }

    func testAfterEraseOwnCaseOpensOnlyByRecoveryWordsWithTemporaryName() async throws {
        let c = try await repo.createCase(name: "Паспорта", icon: .document, level: .standard)
        let id = c.vaultCase.id
        await repo.eraseAllLocalData()

        // Заголовок запечатан стёртым ключом устройства: ни ключ, ни Face ID кейс не откроют (названия больше нет).
        do { try await repo.unlockCase(id: id, method: .keyString(c.keyString)); XCTFail("кейс не должен открыться по ключу") } catch {}
        // 12 слов не зависят от ключа устройства: кейс возвращается, имя временное.
        try await repo.recoverCase(id: id, words: c.recoveryWords)
        let list = try await repo.listCases()
        XCTAssertEqual(list.first { $0.id == id }?.name, "Восстановленный кейс")
        XCTAssertEqual(list.first { $0.id == id }?.isUnlocked, true)
    }

    func testEraseInDecoyDoesNothing() async throws {
        let c = try await repo.createCase(name: "Мой", icon: .key, level: .standard)
        try await repo.setDuressPIN("483920")
        let entered = await repo.unlockAppWithDuress(pin: "483920")
        XCTAssertTrue(entered)
        await repo.eraseAllLocalData()                           // в приманке: ничего не стирается (иначе это выдало бы приманку)
        XCTAssertNotNil(keys.read("case.secret.\(c.vaultCase.id)"))
        XCTAssertNotNil(keys.read("vault.key.\(accountId)"))
    }

    func testChatIdentityIsErased() async throws {
        let chatKeys = InMemoryKeyStore()
        let chat = ChatRepositoryImpl(api: api.chat, keys: chatKeys, persist: true)
        try await chat.configure(accountID: "acc-1", username: "me", historyStore: nil)
        XCTAssertNotNil(chatKeys.read("chat.identity.acc-1"))

        await chat.eraseLocalKeys()

        XCTAssertNil(chatKeys.read("chat.identity.acc-1"))
        do { _ = try await chat.myInvite(); XCTFail("личность чата должна исчезнуть") } catch {}
    }

    func testSharedCaseStateIsErased() async throws {
        let sharedKeys = InMemoryKeyStore()
        try sharedKeys.write(Data(repeating: 7, count: 20), account: "shared.pending.c1")
        let defaults = UserDefaults(suiteName: "erase-\(UUID().uuidString)") ?? .standard
        defaults.set(["c1"], forKey: "lokey.shared.joined")
        defaults.set(["inv1"], forKey: "lokey.shared.declined")
        let chat = ChatRepositoryImpl(api: api.chat, keys: InMemoryKeyStore(), persist: false)
        let svc = SharedCaseServiceImpl(repo: repo, chat: chat, api: UnavailableSharedCaseAPI(), keys: sharedKeys, defaults: defaults)
        let joinedBefore = await svc.joinedCaseIds()
        XCTAssertEqual(joinedBefore, ["c1"])

        await svc.eraseLocalState()

        XCTAssertNil(sharedKeys.read("shared.pending.c1"))
        let joinedAfter = await svc.joinedCaseIds()
        XCTAssertTrue(joinedAfter.isEmpty)
        XCTAssertNil(defaults.stringArray(forKey: "lokey.shared.declined"))
    }
}
