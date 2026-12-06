// Журнал смены ключа кейса (P1, Docs/CRYPTO_P1_DESIGN.md, вариант A: старые версии файлов удаляются).
//
// Зачем: ротация перешифровывает много файлов по сети. Если приложение упадёт посередине, данные должны остаться
// читаемыми, а ротацию можно было бы дописать. Поэтому ДО первой записи на сервер в Keychain кладётся журнал:
// старый секрет, новый секрет, фаза и пары «старый id файла → новый id файла».
//
// Файлы при ротации пересоздаются под новым id (как в moveFiles), старый файл после этого удаляется вместе с версиями:
// у сервера нет операции «удалить версии». Новые id задаются заранее, поэтому повтор после сбоя идемпотентен.
//
// В Keychain журнал лежит запечатанным ключом хранилища аккаунта (`vault.key`), как и заголовки кейсов.
import Foundation
import CryptoKit

struct RotationJournal: Codable, Equatable, Sendable {
    /// Порядок фаз строгий: назад вернуться нельзя.
    enum Phase: String, Codable, Equatable, Sendable, Comparable {
        case files, header, members, commit
        private var order: Int { switch self { case .files: return 0; case .header: return 1; case .members: return 2; case .commit: return 3 } }
        static func < (a: Phase, b: Phase) -> Bool { a.order < b.order }
    }

    static let currentVersion = 1

    var version: Int = RotationJournal.currentVersion
    var caseId: String
    var oldSecret: Data
    var newSecret: Data
    var phase: Phase
    /// Старый id файла → новый id. Задаётся один раз при старте, потом не меняется.
    var plan: [String: String]
    /// Старые id, которые уже полностью заменены (новый файл загружен, старый удалён).
    var done: Set<String>
    /// 12 слов нового восстановления: создаются в фазе `header` и должны дожить до показа пользователю даже при сбое.
    var recoveryWords: [String]? = nil

    enum JournalError: Error, Equatable { case badSecretLength, sameSecret, backwardPhase, unknownFile }

    /// Начать ротацию. `newID` подставляется в тестах.
    static func begin(caseId: String, oldSecret: Data, newSecret: Data, fileIds: [String],
                      newID: () -> String = { UUID().uuidString.lowercased() }) throws -> RotationJournal {
        guard oldSecret.count == KeyFormat.secretLength, newSecret.count == KeyFormat.secretLength else { throw JournalError.badSecretLength }
        guard oldSecret != newSecret else { throw JournalError.sameSecret }
        var plan: [String: String] = [:]
        for id in fileIds where plan[id] == nil { plan[id] = newID() }
        return RotationJournal(caseId: caseId, oldSecret: oldSecret, newSecret: newSecret, phase: .files, plan: plan, done: [])
    }

    /// Файлы, которые ещё надо заменить, в стабильном порядке.
    var pendingFiles: [String] { plan.keys.filter { !done.contains($0) }.sorted() }
    var filesFinished: Bool { pendingFiles.isEmpty }

    func newId(for oldId: String) -> String? { plan[oldId] }

    /// Все id, которые журнал уже знает: старые и выданные новые.
    var knownIds: Set<String> { Set(plan.keys).union(plan.values) }

    /// Файл появился в кейсе во время ротации (его добавил редактор). Только пока идёт фаза `files`.
    mutating func addFiles(_ ids: [String], newID: () -> String = { UUID().uuidString.lowercased() }) throws {
        guard phase == .files else { throw JournalError.backwardPhase }
        let known = knownIds
        for id in ids where !known.contains(id) { plan[id] = newID() }
    }

    mutating func markDone(oldId: String) throws {
        guard plan[oldId] != nil else { throw JournalError.unknownFile }
        done.insert(oldId)
    }

    /// Переход вперёд. Из `files` в `header` можно только когда все файлы заменены.
    mutating func advance(to next: Phase) throws {
        guard next >= phase else { throw JournalError.backwardPhase }
        if next > .files, !filesFinished { throw JournalError.backwardPhase }
        phase = next
    }

    /// Какими ключами пробовать открыть данные кейса, пока ротация не завершена: сначала новый, потом старый.
    var readSecrets: [Data] { [newSecret, oldSecret] }
}

/// Хранение журнала. Один журнал на кейс; повреждённый журнал НЕ равен «журнала нет»: иначе потеряем ключи.
final class RotationJournalStore: @unchecked Sendable {
    enum StoreError: Error, Equatable { case unreadable, corrupt, unsupportedVersion }

    private let keys: KeyStore
    private let key: SymmetricKey

    init(keys: KeyStore, vaultKey: SymmetricKey) { self.keys = keys; self.key = vaultKey }

    static func account(_ caseId: String) -> String { "rotation.\(caseId)" }

    func hasJournal(caseId: String) -> Bool { keys.exists(Self.account(caseId)) }

    func save(_ journal: RotationJournal) throws {
        let enc = JSONEncoder(); enc.outputFormatting = [.sortedKeys]
        let sealed = try CryptoService.seal(try enc.encode(journal), key: key)
        try keys.write(sealed, account: Self.account(journal.caseId))
    }

    /// nil: журнала нет. Бросает, если запись есть, но прочитать её нельзя.
    func load(caseId: String) throws -> RotationJournal? {
        switch keys.lookup(Self.account(caseId)) {
        case .missing: return nil
        case .failed: throw StoreError.unreadable
        case .found(let data):
            guard let plain = try? CryptoService.open(data, key: key),
                  let j = try? JSONDecoder().decode(RotationJournal.self, from: plain), j.caseId == caseId else { throw StoreError.corrupt }
            guard j.version == RotationJournal.currentVersion else { throw StoreError.unsupportedVersion }
            return j
        }
    }

    func clear(caseId: String) { keys.delete(Self.account(caseId)) }
}
