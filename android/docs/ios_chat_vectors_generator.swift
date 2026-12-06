import Foundation
import CryptoKit
func hex(_ d: Data) -> String { d.map { String(format: "%02x", $0) }.joined() }
// Фиксированные identity-ключи (32 байта) для Алисы (A) и Боба (B)
let aPriv = try! Curve25519.KeyAgreement.PrivateKey(rawRepresentation: Data((0..<32).map { UInt8(0x11 &+ $0) }))
let bPriv = try! Curve25519.KeyAgreement.PrivateKey(rawRepresentation: Data((0..<32).map { UInt8(0x77 &+ $0) }))
let aPub = aPriv.publicKey.rawRepresentation, bPub = bPriv.publicKey.rawRepresentation
let aID = "acc-alice", bID = "acc-bob"
var sa = try! ChatCrypto.makeSession(mine: aPriv, theirPublic: bPub)
var sb = try! ChatCrypto.makeSession(mine: bPriv, theirPublic: aPub)
let initA = sa, initB = sb
// A → B три сообщения
var payloads: [String] = []
let p1 = ChatPayload(t: "Привет, Боб! 🔐", ttl: 30)
var p2 = ChatPayload(t: ""); p2.s = "heart"
var p3 = ChatPayload(t: "ответ"); p3.rp = "11111111-2222-4333-8444-555555555555"; p3.rt = "Привет"; p3.nf = true
var p4 = ChatPayload(t: ""); p4.k = "react"; p4.r = "11111111-2222-4333-8444-555555555555"; p4.e = "❤️"
var msgs: [[String: Any]] = []
for p in [p1, p2, p3] {
  let plain = try! JSONEncoder().encode(p); payloads.append(String(data: plain, encoding: .utf8)!)
  let ct = try! ChatCrypto.seal(plain, state: &sa, from: aID, to: bID)
  msgs.append(["from": aID, "to": bID, "ciphertext_hex": hex(ct), "plain_json": String(data: plain, encoding: .utf8)!])
}
// B → A один
let plain4 = try! JSONEncoder().encode(p4)
let ct4 = try! ChatCrypto.seal(plain4, state: &sb, from: bID, to: aID)
msgs.append(["from": bID, "to": aID, "ciphertext_hex": hex(ct4), "plain_json": String(data: plain4, encoding: .utf8)!])
// проверка внутри iOS: B открывает 3-е раньше 1-го (пропуск)
var sb2 = initB
_ = try! ChatCrypto.open(Data(hexString: msgs[2]["ciphertext_hex"] as! String), state: &sb2, from: aID, to: bID)
let sn = ChatCrypto.safetyNumber(aPub, bPub)
let out: [String: Any] = [
  "a_priv_hex": hex(aPriv.rawRepresentation), "a_pub_hex": hex(aPub), "a_id": aID,
  "b_priv_hex": hex(bPriv.rawRepresentation), "b_pub_hex": hex(bPub), "b_id": bID,
  "a_send_key_hex": hex(initA.sendKey), "a_recv_key_hex": hex(initA.recvKey),
  "b_send_key_hex": hex(initB.sendKey), "b_recv_key_hex": hex(initB.recvKey),
  "messages": msgs,
  "safety_number": sn, "safety_number_ba": ChatCrypto.safetyNumber(bPub, aPub),
  "invite_a": ChatInviteCodec.encode(id: aID, username: "alice_k", key: aPub),
  "invite_cyr": ChatInviteCodec.encode(id: "id/7 x", username: "Анна", key: bPub),
  "verify_qr_a": ChatVerifyCodec.encode(myID: aID, theirID: bID, safetyNumber: sn),
  "verify_hash": ChatVerifyCodec.hash(safetyNumber: sn),
]
print(String(data: try! JSONSerialization.data(withJSONObject: out, options: [.prettyPrinted, .sortedKeys]), encoding: .utf8)!)
extension Data { init(hexString s: String) { var d = Data(); var i = s.startIndex; while i < s.endIndex { let j = s.index(i, offsetBy: 2); d.append(UInt8(s[i..<j], radix: 16)!); i = j }; self = d } }
