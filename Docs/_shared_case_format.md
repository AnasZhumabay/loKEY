# Общий кейс: формат обёрнутого ключа (контракт 1.3.0)

У кейса свой случайный секрет (20 байт). Каждый участник хранит СВОЮ обёрнутую копию; сервер видит только blob.

    blob      = 0x01 || AES-256-GCM.combined(nonce12 || ciphertext || tag16)
    plaintext = секрет кейса (20 байт)
    wrapKey   = HKDF-SHA256(ikm = X25519(моя личность, личность контакта), salt = SHA256(caseId),
                            info = "lokey.sharedcase.wrap.v1", 32 байта)
    AAD       = UTF-8("caseId|inviterId|inviteeId")

- Общий секрет X25519 знают только двое; сервер его не получает, значит секрет кейса не раскрывает.
- Подмена caseId, отправителя или получателя ломает тег GCM (`wrongKey`).
- Приглашать и отзывать может только владелец; выдаются роли editor и viewer. Роль «Просмотр» соблюдается приложением, не криптографией.
- Отзыв доступа не стирает то, что человек уже видел. Нужна смена ключа (`rotateKeyAfterRevoke`, TODO: требует бэкенда).
- Отказ от приглашения в контракте 1.3.0 не предусмотрен: приглашение скрывается локально.
- Шов к чату: `ChatKeyAgreement.sharedSecret(withContact:)` должен реализовать ChatRepositoryImpl. В мок-режиме работает `DemoKeyAgreement` (НЕ защита, только демо).
- Код: `Core/Shared/SharedCaseWrap.swift`.

## Имя кейса для приглашённого (`case_name_ciphertext`, добавление 1.4.0; CRYPTO.md, задача P0)

Заголовок кейса (`sealed_header`) запечатан ключом хранилища ВЛАДЕЛЬЦА, участник его прочитать не может. Поэтому владелец при
приглашении кладёт в необязательное поле `case_name_ciphertext` (`POST /v1/cases/{id}/invites`) имя и иконку, зашифрованные
КЛЮЧОМ КЕЙСА. Сервер ключа не знает и подменить имя не может.

    blob      = 0x01 || AES-256-GCM.combined(nonce12 || ciphertext || tag16)
    key       = HKDF-SHA256(ikm = секрет кейса, salt = пусто, info = "lokey.case.v1", 32 байта)   (ключ кейса, как у файлов)
    plaintext = JSON {"icon": ..., "key_check": ..., "name": ...}, ключи по алфавиту, snake_case
    key_check = hex(SHA-256("lokey.check" || key))
    AAD       = UTF-8("lokey.sharedcase.name.v1|" + caseId)

Приглашённый после `accept` разворачивает секрет (SharedCaseWrap), расшифровывает blob, проверяет, что `key_check` совпадает с
ключом, и сохраняет СВОЙ локальный заголовок (Keychain, `shared.header.<caseId>`). Старое приглашение без blob даёт нейтральное
имя «Общий кейс». Участник не может переименовать кейс (сервер ответит 403), избранное хранится локально.

Тестовый вектор (посчитан независимо на Python, проверяется в `SharedCaseNameTests.testKnownAnswerVector`):

    secret    = 000102030405060708090a0b0c0d0e0f10111213
    caseId    = "case-1"
    nonce     = 000102030405060708090a0b
    case key  = 2ef2a8d3d92ab9f027c1030b38f3b57b1587d33df7e6e04839523e5999af90b1
    key_check = 28a222fa9567f1c2566aae770d7b70c8e26bd63a58f43e04ddc55cfb129a5b37
    plaintext = {"icon":"document","key_check":"28a222fa9567f1c2566aae770d7b70c8e26bd63a58f43e04ddc55cfb129a5b37","name":"Паспорт"}
    blob      = 01000102030405060708090a0b0ba3b13319af107584fa7ff6eabb1543e428bd9d529bab26aac5ef9f6cdcee521591e7329439c202984e4675e5bb2c3e6ed5d81fb1b1ba92909db0277050a9c0f827a11bef3c7e7a854e2480f8540ce5d55bb99adb9adabf39a7a291bb214bc08b1f60a1c5058cf36cb6bfa83a0f5c309c377ac5f318014dc6baae8b2ba3cf80c1d70fc3d0fd65751e48

Код: `Core/Shared/SharedCaseName.swift`.
