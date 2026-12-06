import Foundation
import CryptoKit

func hex(_ d: Data) -> String { d.map { String(format: "%02x", $0) }.joined() }
func keyHex(_ k: SymmetricKey) -> String { k.withUnsafeBytes { hex(Data($0)) } }

let secret = Data((1...20).map { UInt8($0) })
let ck = CryptoService.caseKey(fromSecret: secret)
let words = ["Ёжик", "кот", "дом", "лес", "река", "мост", "сад", "окно", "снег", "ключ", "море", "гора"]
let norm = RecoveryWords.normalize(words)
let salt = Data((0..<16).map { UInt8(0xA0 + $0) })
let kek = CryptoService.pbkdf2(password: Data(norm.joined(separator: " ").utf8), salt: salt, rounds: 1000)
let nonce = try! AES.GCM.Nonce(data: Data((0..<12).map { UInt8(0x10 + $0) }))
var r = UInt32(1000).bigEndian
let wrappedFixed = salt + Data(bytes: &r, count: 4) + (try! AES.GCM.seal(secret, using: kek, nonce: nonce)).combined!
let plain = Data("Привет, loKEY!".utf8)
let fileBlob = (try! AES.GCM.seal(plain, using: ck, nonce: nonce)).combined!
let wrappedRandom = try! CryptoService.wrapSecret(secret, words: words, rounds: 1000)
let randomBlob = try! CryptoService.seal(plain, key: ck)

let header = CaseHeader(name: "Документы", icon: .document, level: .critical, favorite: true, keyCheck: CryptoService.keyCheck(for: ck))
let meta = FileMetadata(name: "Паспорт.pdf", kind: .pdf, plainBytes: 14, note: nil, favorite: false, offline: true, contentSha256: CryptoService.sha256Hex(plain))
let out: [String: Any] = [
  "secret_hex": hex(secret),
  "case_key_hex": keyHex(ck),
  "key_check": CryptoService.keyCheck(for: ck),
  "key_string": KeyFormat.format(secret),
  "key_file_json": String(data: KeyFormat.keyFileData(caseID: "3f2c9a1e-0000-4000-8000-000000000001", secret: secret), encoding: .utf8)!,
  "key_file_name_cyr": KeyFormat.keyFileName(for: "Мои документы 2026!"),
  "words": words, "words_normalized_joined": norm.joined(separator: " "),
  "pbkdf2_salt_hex": hex(salt), "pbkdf2_rounds": 1000, "kek_hex": keyHex(kek),
  "gcm_nonce_hex": "101112131415161718191a1b",
  "wrapped_fixed_hex": hex(wrappedFixed),
  "wrapped_random_hex": hex(wrappedRandom),
  "plain_utf8": "Привет, loKEY!",
  "file_blob_fixed_hex": hex(fileBlob),
  "file_blob_random_hex": hex(randomBlob),
  "ciphertext_sha256_fixed": CryptoService.sha256Hex(fileBlob),
  "case_header_json": String(data: try! LKCoding.encoder.encode(header), encoding: .utf8)!,
  "file_metadata_json": String(data: try! LKCoding.encoder.encode(meta), encoding: .utf8)!,
]
let j = try! JSONSerialization.data(withJSONObject: out, options: [.prettyPrinted, .sortedKeys])
print(String(data: j, encoding: .utf8)!)
