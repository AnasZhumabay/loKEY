// ═══════════════════════════════════════════════════════════════════════════
//  Имя общего кейса для приглашённого (CRYPTO.md, задача P0)
//
//  Проблема: CaseHeader кейса запечатан `vault.key` ВЛАДЕЛЬЦА, участник его прочитать не может.
//  Решение: владелец кладёт в приглашение (`case_name_ciphertext`) то, что зашифровано КЛЮЧОМ КЕЙСА,
//  а участник после получения секрета кейса расшифровывает это и заводит у себя СВОЙ локальный заголовок.
//
//  blob      = version(1 байт, 0x01) ‖ AES-256-GCM.combined( nonce(12) ‖ шифртекст ‖ тег(16) )
//  ключ      = CryptoService.caseKey(fromSecret:)  (тот же ключ, что у файлов кейса)
//  plaintext = JSON { name, icon, key_check }
//  AAD       = UTF-8("lokey.sharedcase.name.v1|" + caseId)
//
//  Сервер ключа кейса не знает, поэтому подменить имя не может: тег GCM не сойдётся. Перенос blob на другой кейс
//  ломает AAD. Дополнительно `key_check` внутри должен совпасть с ключом, полученным из секрета.
// ═══════════════════════════════════════════════════════════════════════════
import Foundation
import CryptoKit

struct SharedCaseName: Codable, Equatable, Sendable {
    var name: String
    var icon: CaseIcon
    /// SHA-256(«lokey.check» + ключ кейса), hex: то же значение, что в `CaseHeader.keyCheck`.
    var keyCheck: String
}

enum SharedCaseNameBlob {
    static let version: UInt8 = 1
    static let aadPrefix = "lokey.sharedcase.name.v1|"

    static func aad(caseId: String) -> Data { Data((aadPrefix + caseId).utf8) }

    static func seal(_ value: SharedCaseName, secret: Data, caseId: String) throws -> Data {
        guard secret.count == KeyFormat.secretLength else { throw SharedCaseError.inviteMalformed }
        let key = CryptoService.caseKey(fromSecret: secret)
        do {
            let plain = try LKCoding.encoder.encode(value)
            let box = try AES.GCM.seal(plain, using: key, authenticating: aad(caseId: caseId))
            guard let combined = box.combined else { throw SharedCaseError.inviteMalformed }
            return Data([version]) + combined
        } catch let e as SharedCaseError { throw e }
        catch { throw SharedCaseError.inviteMalformed }
    }

    /// Любая подмена (шифртекста, версии, caseId, ключа) → `.wrongKey` или `.inviteMalformed`; частичных результатов нет.
    static func open(_ blob: Data, secret: Data, caseId: String) throws -> SharedCaseName {
        guard secret.count == KeyFormat.secretLength,
              blob.count > 1 + CryptoService.sealOverhead, blob.first == version else { throw SharedCaseError.inviteMalformed }
        let key = CryptoService.caseKey(fromSecret: secret)
        let plain: Data
        do {
            plain = try AES.GCM.open(try AES.GCM.SealedBox(combined: blob.dropFirst()), using: key, authenticating: aad(caseId: caseId))
        } catch { throw SharedCaseError.wrongKey }
        guard let value = try? LKCoding.decoder.decode(SharedCaseName.self, from: plain),
              !value.name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw SharedCaseError.inviteMalformed }
        guard value.keyCheck == CryptoService.keyCheck(for: key) else { throw SharedCaseError.wrongKey }
        return value
    }
}
