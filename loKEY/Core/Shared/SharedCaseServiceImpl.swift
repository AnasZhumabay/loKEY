// Реализация общего кейса: клиент оборачивает секрет кейса ключом, общим с контактом (см. SharedCaseWrap),
// сервер получает только обёрнутый blob. Секрет в открытом виде никуда не уходит.
//
// Что нужно от слоя чата: `ChatKeyAgreement` (общий секрет X25519 с контактом). Если `chat` его не реализует,
// в мок-режиме используется `DemoKeyAgreement`, в «живом» — ошибка `.keyAgreementUnavailable` (тихо ослабить защиту нельзя).
import Foundation

final class SharedCaseServiceImpl: SharedCaseService, @unchecked Sendable {
    private let repo: VaultRepository
    private let chat: ChatRepository
    private let api: SharedCaseAPI
    private let agreement: ChatKeyAgreement?
    private let keys: KeyStore
    private let defaults: UserDefaults
    private let lock = NSLock()
    private var shared = Set<String>()

    init(repo: VaultRepository, chat: ChatRepository, api: SharedCaseAPI, agreement: ChatKeyAgreement? = nil,
         keys: KeyStore = KeychainKeyStore(service: "com.lokey.shared"), defaults: UserDefaults = .standard) {
        self.repo = repo; self.chat = chat; self.api = api; self.agreement = agreement; self.keys = keys; self.defaults = defaults
    }

    // MARK: Вспомогательное
    private static let declinedKey = "lokey.shared.declined"
    private static let joinedKey = "lokey.shared.joined"

    private func mapped<T>(_ op: () async throws -> T) async throws -> T {
        do { return try await op() }
        catch let e as SharedCaseError { throw e }
        catch let e as APIError {
            if e == .server("not_implemented") { throw SharedCaseError.notImplemented }
            throw SharedCaseError.server(VaultError.from(e).message)
        }
        catch let e as ChatError { throw e.errorDescription.map { SharedCaseError.server($0) } ?? .notReady }
        catch let e as VaultError { throw SharedCaseError.server(e.message) }
        catch { throw SharedCaseError.server("Не удалось выполнить действие. Попробуйте ещё раз.") }
    }

    private func myID() async throws -> String {
        do { return try await chat.myInvite().userID } catch { throw SharedCaseError.notReady }
    }

    private func dh(with contactID: String) async throws -> Data {
        if let a = agreement ?? (chat as? ChatKeyAgreement) {
            do { return try await a.sharedSecret(withContact: contactID) } catch { throw SharedCaseError.keyAgreementUnavailable }
        }
        if await chat.demoInvite() != nil { return DemoKeyAgreement.secret(try await myID(), contactID) }
        throw SharedCaseError.keyAgreementUnavailable
    }

    private func strings(_ key: String) -> Set<String> { Set(defaults.stringArray(forKey: key) ?? []) }
    private func setStrings(_ s: Set<String>, _ key: String) { defaults.set(Array(s), forKey: key) }
    private func mark(_ caseId: String, shared flag: Bool) {
        lock.lock(); defer { lock.unlock() }
        if flag { shared.insert(caseId) } else { shared.remove(caseId) }
    }
    private func pendingAccount(_ caseId: String) -> String { "shared.pending.\(caseId)" }

    // Эпоха ключа кейса (P1, защита от отката). Владелец хранит «текущую», участник «максимальную виденную».
    // Эпоха входит в обёртку (SharedCaseWrap v2), на сервере отдельного поля нет.
    private func epochAccount(_ caseId: String) -> String { "shared.epoch.\(caseId)" }
    func pinnedEpoch(caseId: String) -> UInt32 {
        guard let d = keys.read(epochAccount(caseId)), d.count == 4 else { return 0 }
        return d.reduce(UInt32(0)) { ($0 << 8) | UInt32($1) }
    }
    private func setEpoch(_ e: UInt32, caseId: String) {
        var d = Data(); withUnsafeBytes(of: e.bigEndian) { d.append(contentsOf: $0) }
        try? keys.write(d, account: epochAccount(caseId))
    }

    /// nil: имя получить не удалось, приглашение уйдёт без него, у участника будет нейтральное имя (безопасно, не блокирует).
    private func caseNameBlob(caseId: String, secret: Data) async -> Data? {
        guard let c = (try? await repo.listCases())?.first(where: { $0.id == caseId }) else { return nil }
        let ck = CryptoService.caseKey(fromSecret: secret)
        let value = SharedCaseName(name: c.name, icon: c.icon, keyCheck: CryptoService.keyCheck(for: ck))
        return try? SharedCaseNameBlob.seal(value, secret: secret, caseId: caseId)
    }

    /// Заголовок участника из приглашения. Есть blob: сверяем его с ключом (подмена даёт `.wrongKey`).
    /// Нет blob (приглашение от старой версии): нейтральное имя; сам секрет уже проверен тегом GCM обёртки.
    private func localHeader(for inv: CaseInviteDTO, secret: Data) throws -> CaseHeader {
        let keyCheck = CryptoService.keyCheck(for: CryptoService.caseKey(fromSecret: secret))
        guard let blob = inv.caseNameCiphertext else {
            return CaseHeader(name: "Общий кейс", icon: .key, level: .standard, favorite: false, keyCheck: keyCheck)
        }
        let n = try SharedCaseNameBlob.open(blob, secret: secret, caseId: inv.caseId)
        return CaseHeader(name: n.name, icon: n.icon, level: .standard, favorite: false, keyCheck: n.keyCheck)
    }

    // MARK: Протокол
    func members(caseId: String) async throws -> [SharedMember] {
        if await repo.isDecoy { return [] }
        let me = try await myID()
        let dtos = try await mapped { try await api.listMembers(caseId: caseId) }
        let list = dtos.map { SharedMember(id: $0.userId, name: $0.userId == me ? "Вы" : $0.displayName, role: $0.role,
                                           status: $0.status, joinedAt: $0.joinedAt, isMe: $0.userId == me) }
        mark(caseId, shared: list.contains { !$0.isMe && $0.role != .owner && $0.status != .revoked }
                              || list.contains { $0.isMe && $0.role != .owner && $0.status == .active })
        return list
    }

    func invite(caseId: String, contactId: String, role: SharedRole) async throws {
        if await repo.isDecoy { throw SharedCaseError.notReady }
        guard SharedRolePolicy.canAssign(role) else { throw SharedCaseError.invalidRole }
        let me = try await myID()
        guard contactId != me else { throw SharedCaseError.notAContact }
        guard await chat.contact(id: contactId) != nil else { throw SharedCaseError.notAContact }
        let current = try await mapped { try await api.listMembers(caseId: caseId) }
        if let mine = current.first(where: { $0.userId == me }), !SharedRolePolicy.canManage(mine.role) { throw SharedCaseError.notOwner }
        if current.contains(where: { $0.userId == contactId && $0.status != .revoked }) { throw SharedCaseError.alreadyMember }
        // Секрет берётся из хранилища (может потребовать Face ID) и живёт в памяти только на время обёртки.
        let secret: Data = try await mapped { try KeyFormat.parse(try await repo.exportKey(caseID: caseId).keyString) }
        let wrapped = try SharedCaseWrap.wrap(secret: secret, sharedSecret: try await dh(with: contactId),
                                              caseId: caseId, inviter: me, invitee: contactId,
                                              epoch: pinnedEpoch(caseId: caseId))
        // Имя и иконка для приглашённого: шифруются КЛЮЧОМ КЕЙСА (сервер их не видит), см. SharedCaseName.swift.
        let nameBlob: Data? = await caseNameBlob(caseId: caseId, secret: secret)
        try await mapped { try await api.invite(caseId: caseId, inviteeUserId: contactId, wrappedKeyForInvitee: wrapped, role: role,
                                                caseNameCiphertext: nameBlob) }
        mark(caseId, shared: true)
    }

    func pendingInvites() async throws -> [SharedInvite] {
        if await repo.isDecoy { return [] }       // приманка не показывает настоящие приглашения
        let dtos = try await mapped { try await api.listInvites() }
        let hidden = strings(Self.declinedKey)
        var out: [SharedInvite] = []
        for d in dtos where !hidden.contains(d.id) {
            let c = await chat.contact(id: d.fromUserId)
            out.append(SharedInvite(id: d.id, caseId: d.caseId, caseName: nil, fromUserId: d.fromUserId,
                                    fromName: c?.name ?? "Неизвестный контакт", fromVerified: c?.verified ?? false, createdAt: d.createdAt))
        }
        return out.sorted { $0.createdAt > $1.createdAt }
    }

    func accept(inviteId: String) async throws {
        if await repo.isDecoy { throw SharedCaseError.notReady }
        let me = try await myID()
        let dtos = try await mapped { try await api.listInvites() }
        guard let inv = dtos.first(where: { $0.id == inviteId }) else { throw SharedCaseError.inviteMalformed }
        // Кейс с таким id уже мой собственный (не присоединённый): приглашение подменное, попыток не тратим.
        if !strings(Self.joinedKey).contains(inv.caseId),
           (try? await repo.listCases())?.contains(where: { $0.id == inv.caseId }) == true { throw SharedCaseError.inviteMalformed }
        _ = try await mapped { try await api.accept(inviteId: inviteId) }
        let secret: Data
        let epoch: UInt32
        let header: CaseHeader
        do {
            guard let blob = try await mapped({ try await api.fetchWrappedKey(caseId: inv.caseId) }) else { throw SharedCaseError.inviteMalformed }
            let opened = try SharedCaseWrap.unwrapWithEpoch(blob, sharedSecret: try await dh(with: inv.fromUserId),
                                                            caseId: inv.caseId, inviter: inv.fromUserId, invitee: me)
            secret = opened.secret; epoch = opened.epoch
            header = try localHeader(for: inv, secret: secret)
        } catch {
            // Ключ не подошёл: откатываем участие, чтобы не висеть «участником» без доступа.
            try? await api.revoke(caseId: inv.caseId, userId: me)
            throw error
        }
        setEpoch(epoch, caseId: inv.caseId)   // явное присоединение задаёт точку отсчёта (повторное приглашение сбрасывает эпоху)
        var joined = strings(Self.joinedKey); joined.insert(inv.caseId); setStrings(joined, Self.joinedKey)
        mark(inv.caseId, shared: true)
        do { try await repo.adoptSharedCase(id: inv.caseId, secret: secret, header: header) }
        catch {
            // Запись кейса ещё не доступна этому устройству (нужен бэкенд): храним секрет в связке ключей для повторной попытки.
            try? keys.write(secret, account: pendingAccount(inv.caseId))
        }
    }

    func decline(inviteId: String) async throws {
        if await repo.isDecoy { return }
        var hidden = strings(Self.declinedKey); hidden.insert(inviteId); setStrings(hidden, Self.declinedKey)
    }

    func revoke(caseId: String, userId: String) async throws {
        if await repo.isDecoy { throw SharedCaseError.notReady }
        let me = try await myID()
        guard userId != me else { throw SharedCaseError.notOwner }
        let current = try await mapped { try await api.listMembers(caseId: caseId) }
        guard let mine = current.first(where: { $0.userId == me }), SharedRolePolicy.canManage(mine.role) else { throw SharedCaseError.notOwner }
        try await mapped { try await api.revoke(caseId: caseId, userId: userId) }
        _ = try? await members(caseId: caseId)
    }

    func leave(caseId: String) async throws {
        if await repo.isDecoy { throw SharedCaseError.notReady }
        let me = try await myID()
        try await mapped { try await api.revoke(caseId: caseId, userId: me) }
        keys.delete(pendingAccount(caseId))
        var joined = strings(Self.joinedKey); joined.remove(caseId); setStrings(joined, Self.joinedKey)
        mark(caseId, shared: false)
        await repo.forgetSharedCase(id: caseId)   // удаляет локальный заголовок и закрывает кейс
    }

    func joinedCaseIds() async -> [String] { if await repo.isDecoy { return [] }; return Array(strings(Self.joinedKey)).sorted() }

    func isShared(caseId: String) -> Bool {
        lock.lock(); defer { lock.unlock() }
        return shared.contains(caseId)
    }

    /// Клиент участника (P1). Владелец при смене ключа заново обернул секрет для каждого участника (`POST /invites` обновляет обёртку
    /// на месте). Забираем свою обёртку, разворачиваем общим секретом с владельцем и, если секрет новый, сохраняем его.
    /// Обёртку мог сделать только владелец (так на сервере), поэтому `inviter` в AAD — владелец. Подделать её сервер не может;
    /// подсунуть старую обёртку (откат) может, но это даст лишь недоступность файлов, не утечку (см. Docs/CRYPTO_P1_DESIGN.md).
    @discardableResult
    func refreshSharedKey(caseId: String) async throws -> Bool {
        if await repo.isDecoy { return false }
        guard strings(Self.joinedKey).contains(caseId) else { return false }
        let me = try await myID()
        let list = try await mapped { try await api.listMembers(caseId: caseId) }
        guard let mine = list.first(where: { $0.userId == me }), mine.status == .active,
              let owner = list.first(where: { $0.role == .owner }), owner.userId != me else { return false }
        guard let blob = try await mapped({ try await api.fetchWrappedKey(caseId: caseId) }) else { return false }
        let secret: Data
        let epoch: UInt32
        let shared = try await dh(with: owner.userId)
        do {
            let opened = try SharedCaseWrap.unwrapWithEpoch(blob, sharedSecret: shared, caseId: caseId,
                                                            inviter: owner.userId, invitee: me)
            secret = opened.secret; epoch = opened.epoch
        } catch { throw SharedCaseError.wrongKey }
        // Откат: обёртка старее виденной. Ключ не меняем и эпоху не понижаем.
        guard epoch >= pinnedEpoch(caseId: caseId) else { throw SharedCaseError.keyRollback }
        let changed = try await mapped { try await repo.updateSharedCaseKey(id: caseId, secret: secret) }
        setEpoch(epoch, caseId: caseId)
        return changed
    }

    func eraseLocalState() async {
        keys.deleteAll()
        defaults.removeObject(forKey: Self.joinedKey)
        defaults.removeObject(forKey: Self.declinedKey)
        lock.lock(); shared.removeAll(); lock.unlock()
    }

    func refreshJoinedKeys() async {
        for id in await joinedCaseIds() { _ = try? await refreshSharedKey(caseId: id) }
    }

    /// P1 (Docs/CRYPTO_P1_DESIGN.md). Порядок: репозиторий перешифровывает файлы и заголовок (фазы files, header), потом каждому
    /// оставшемуся участнику (активному и приглашённому) уходит новая обёртка и новое имя, и только после этого ключ в Keychain
    /// заменяется (commit). Если хоть одному участнику передать ключ не удалось, commit не выполняется: повторный вызов продолжит
    /// с того же места (повторное приглашение заменяет обёртку, а не создаёт вторую).
    @discardableResult
    func rotateKeyAfterRevoke(caseId: String) async throws -> KeyRotationHandoff {
        if await repo.isDecoy { throw SharedCaseError.notReady }
        let me = try await myID()
        let current = try await mapped { try await api.listMembers(caseId: caseId) }
        guard let mine = current.first(where: { $0.userId == me }), SharedRolePolicy.canManage(mine.role) else { throw SharedCaseError.notOwner }
        let handoff = try await mapped { try await repo.rotateCaseKey(caseID: caseId) }
        let newEpoch = pinnedEpoch(caseId: caseId) &+ 1   // пишется только после commit: повтор после сбоя даст ту же эпоху

        var failed: [String] = []
        for m in current where m.userId != me && m.status != .revoked && SharedRolePolicy.canAssign(m.role) {
            do {
                let wrapped = try SharedCaseWrap.wrap(secret: handoff.newSecret, sharedSecret: try await dh(with: m.userId),
                                                      caseId: caseId, inviter: me, invitee: m.userId, epoch: newEpoch)
                let nameBlob = await caseNameBlob(caseId: caseId, secret: handoff.newSecret)
                try await mapped { try await api.invite(caseId: caseId, inviteeUserId: m.userId, wrappedKeyForInvitee: wrapped,
                                                        role: m.role, caseNameCiphertext: nameBlob) }
            } catch { failed.append(m.displayName) }
        }
        guard failed.isEmpty else {
            throw SharedCaseError.server("Не удалось передать новый ключ: \(failed.joined(separator: ", ")). "
                                         + "Повторите смену ключа позже или отзовите доступ этим участникам.")
        }
        try await mapped { try await repo.finishKeyRotation(caseID: caseId) }
        setEpoch(newEpoch, caseId: caseId)
        _ = try? await members(caseId: caseId)
        return handoff
    }
}
