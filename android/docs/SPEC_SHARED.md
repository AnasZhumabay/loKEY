# Shared cases (byte-exact with iOS Core/Shared/SharedCaseWrap.swift, SharedCaseServiceImpl.swift). Vector: ios_p3_vectors.json (shared_*)

- sharedSecret = raw X25519(my chat identity priv, contact identity pub) (32 bytes; same as chat DH).
- wrapKey = HKDF-SHA256(ikm=sharedSecret, salt=SHA-256(UTF-8(caseId)), info=UTF-8("lokey.sharedcase.wrap.v1"), L=32).
- AAD = UTF-8("<caseId>|<inviter>|<invitee>"). Plaintext = 20-byte case secret.
- blob = 0x01 || AES-256-GCM combined (nonce12||ct20||tag16) = 49 bytes. Unwrap: len > 29 and blob[0]==1 else inviteMalformed; GCM fail → wrongKey.
- Roles: owner | editor | viewer (assignable editor/viewer; canEdit owner/editor; canManage owner). Viewer read-only is client-side.
  Status: invited | active | revoked.
- Endpoints: POST /v1/cases/{case_id}/invites {invitee_user_id, wrapped_key_for_invitee b64, role} → 204 (owner only);
  GET /v1/cases/{case_id}/members → [{user_id, display_name, role, status, joined_at}]; DELETE /v1/cases/{case_id}/members/{user_id} (owner any, member self = leave);
  GET /v1/cases/{case_id}/wrapped-key → {wrapped_key}; GET /v1/invites → [{id, case_id, case_name_ciphertext, from_user_id, created_at}];
  POST /v1/invites/{invite_id}/accept → member.
- invite: only chat contacts, not self, not already member, caller must be owner; exportKey → wrap → POST.
  accept: find invite, POST accept, GET wrapped-key, unwrap (inviter = invite.from_user_id, invitee = me); on failure DELETE self (rollback);
  on success mark joined and unlock the case with the secret; if unlock fails keep secret in secure store "shared.pending.<caseId>".
  decline: local only (hide invite id in prefs). rotateKeyAfterRevoke: not implemented (show iOS note).
- Member cannot open sealed_header → name «Общий кейс». Mock: demo invite from Алиса (bot) with demo key agreement, only in mock.
- UI: port Features/SharedCase/{SharedCasesView,ShareCaseSheet,CaseMembersView}.swift verbatim; «Поделиться кейсом» in case menu.
