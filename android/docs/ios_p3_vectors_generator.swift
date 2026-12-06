import Foundation
import CryptoKit
func hex(_ d: Data) -> String { d.map { String(format: "%02x", $0) }.joined() }
// ── Резервная копия: настоящий Writer iOS, фраза с кириллицей и NFD-формой, 1000 раундов
let pass = "Мой пароль копии 2026 ё"
var w = try! BackupArchive.Writer(passphrase: pass, rounds: 1000)
let f1 = Data("Паспорт: 4510 123456".utf8), f2 = Data((0..<300).map { UInt8($0 % 251) })
let enc = JSONEncoder(); enc.dateEncodingStrategy = .iso8601
let manifest = BackupManifest(formatVersion: 1, createdAt: Date(timeIntervalSince1970: 1_765_000_000), appVersion: "1.0", device: "iPhone",
  cases: [.init(id: "c1", name: "Документы", icon: "document", level: "critical", favorite: true)],
  files: [.init(id: "f1", caseId: "c1", name: "Паспорт.txt", kind: "note", note: "заметка", ocr: nil, favorite: false, plainBytes: Int64(f1.count), sha256: BackupArchive.sha256Hex(f1)),
          .init(id: "f2", caseId: "c1", name: "bin.dat", kind: "other", note: nil, ocr: nil, favorite: true, plainBytes: Int64(f2.count), sha256: BackupArchive.sha256Hex(f2))],
  skippedLockedCases: ["Медицина"])
try! w.append(try! enc.encode(manifest)); try! w.append(f1); try! w.append(f2)
let salt = w.data.subdata(in: 11..<27)
let key = try! BackupArchive.deriveKey(passphrase: pass, salt: salt, rounds: 1000)
// ── Общий кейс: фиксированные X25519, настоящий SharedCaseWrap
let o = try! Curve25519.KeyAgreement.PrivateKey(rawRepresentation: Data((0..<32).map { UInt8(0x21 &+ $0) }))
let m = try! Curve25519.KeyAgreement.PrivateKey(rawRepresentation: Data((0..<32).map { UInt8(0x91 &+ $0) }))
let ss = try! o.sharedSecretFromKeyAgreement(with: m.publicKey).withUnsafeBytes { Data($0) }
let secret = Data((1...20).map { UInt8($0) })
let blob = try! SharedCaseWrap.wrap(secret: secret, sharedSecret: ss, caseId: "case-42", inviter: "owner-1", invitee: "member-2")
let wk = SharedCaseWrap.wrapKey(sharedSecret: ss, caseId: "case-42").withUnsafeBytes { hex(Data($0)) }
let out: [String: Any] = [
  "backup_passphrase": pass, "backup_rounds": 1000, "backup_archive_hex": hex(w.data), "backup_key_hex": key.withUnsafeBytes { hex(Data($0)) },
  "backup_file1_utf8": String(data: f1, encoding: .utf8)!, "backup_file2_hex": hex(f2),
  "shared_owner_priv_hex": hex(o.rawRepresentation), "shared_member_priv_hex": hex(m.rawRepresentation),
  "shared_secret_hex": hex(ss), "shared_wrap_key_hex": wk, "shared_case_id": "case-42", "shared_inviter": "owner-1", "shared_invitee": "member-2",
  "shared_case_secret_hex": hex(secret), "shared_blob_hex": hex(blob),
  "passphrase_strength": ["a": SecurityRules.passphraseStrength("a"), "Kot12345678": SecurityRules.passphraseStrength("Kot12345678"),
                          "Очень длинная фраза 2026!": SecurityRules.passphraseStrength("Очень длинная фраза 2026!")],
]
print(String(data: try! JSONSerialization.data(withJSONObject: out, options: [.prettyPrinted, .sortedKeys]), encoding: .utf8)!)
