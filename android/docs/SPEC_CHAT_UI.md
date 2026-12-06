# Chat UI (phase 2) — source of truth: ~/Desktop/loKEY-iOS/loKEY/Features/Chat/{ChatListView,ChatView,AddContactView,SafetyNumberView,ChatTheme}.swift

Port exactly (layout, Russian strings verbatim, gestures, states). Key facts verified by a reviewer:
- Chat list: header «Сообщения» + unread badge + add-contact button; search «Поиск»; contacts strip («Новый» dashed +, 58dp avatars,
  gradient ring when unread, seal when verified); chips «Все», «Непрочитанные», «Проверенные»; rows (preview rules: «Нажмите, чтобы написать»,
  «Сообщение удалено», «<emoji> Стикер», «📎 name», «Вы: » prefix; time HH:mm / «вчера» / short date); long-press «Закрепить/Открепить»,
  «Код безопасности», «Удалить чат»; footnote «Все чаты защищены сквозным шифрованием»; empty «Пока нет чатов» + body + «Добавить контакт».
  Poll every 1.5 s; blocked contacts filtered out (store.blockedContactIDs — add blocked set to AppStore prefs per account if missing).
- Chat: theme wallpaper gradient (cross-fade 0.5 s); top bar avatar/name/seal + subtitle «Защищённый чат» or «Сообщения исчезают»; menu
  «Тема чата», «Код безопасности», «Исчезающие сообщения» (presets), «Очистить историю», «Заблокировать»/«Разблокировать», «Удалить контакт».
  Banner «Сообщения защищены сквозным шифрованием. Прочитать их можете только вы и собеседник.» + unverified warning capsule.
  Day separators «Сегодня»/«Вчера»/date; system rows «Исчезающие сообщения: выкл|<preset>»; grouping: new group if other sender / other day / >300 s.
  Bubble radii 22 outer, 6 tail; mine = theme mine gradient + onMine text; theirs = lkCard + 1dp borderSoft.
  Content: deleted (italic «Сообщение удалено», dashed), sticker 128dp no bubble, 1–3 emoji at 58sp no bubble, attachment row, text via CipherReveal
  (fresh <2 s), «Без пересылки». Reply quote; reactions badge with ReactionPop; countdown ring 14dp; meta line («изменено», timer, lock, time mono,
  status clock/checkmark/red exclamation).
  Gestures: double-tap ❤️ toggle; long-press 0.35 s → message menu overlay (6 quick reactions ❤️ 😂 😮 😢 👍 🔥; actions «Ответить», «Копировать»,
  «Изменить» (own text ≤15 min), «Сведения», «Удалить»); swipe-to-reply (min 24 dp, ratio >1.6, dx*0.6 clamp 70, trigger 42).
  Input: context bar (edit «Изменение сообщения» / reply «Ответ себе»|«Ответ <name>»), TTL chip «Таймер: <preset>» with «Как в чате»,
  plus button (attach from case sheet «Из кейса», 5 MB cap, «Самоуничтожение», «Запретить пересылку»), field «Сообщение» 1–5 lines,
  emoji/sticker panel 300dp («Смайлики» / «Стикеры», 8-col emoji, 3-col stickers), send ↑ / ✓ (edit) / ❤️ sticker when empty.
  Dialogs: delete message («Удалить у меня» / «Удалить у всех»), clear history, remove contact, block. Messages leave with lkDust.
  Blocked bar «Вы заблокировали <name>» + «Разблокировать».
- Message info sheet «Сведения» incl. encryption card (AES-256-GCM, «№N в цепочке (одноразовый)», ciphertext size).
- Theme sheet «Тема чата»: 7 themes (teal Бирюза, violet Фиалка, sunset Закат, ocean Океан, mint Мята, rose Роза, night Ночь) — exact colours in ChatTheme.swift.
- Stickers: 12 (heart, lock, key, shield, shh, eyes, fire, rocket, party, laugh, cool, ok) — ChatTheme.swift.
- Add contact: «Мой код» (QR level M + @username + share «Отправить приглашение») / «Сканировать» (camera, frame sweep, 2 s debounce,
  denied/no-camera texts with «телефона» instead of «iPhone»); paste block «ИЛИ ВСТАВЬТЕ ПРИГЛАШЕНИЕ» + «Добавить»; demo card «Демо-собеседница Алиса»
  (mock/debug only); on success replace screen with the chat.
- Safety number: «Чат с <name>», code grid groups staggered fade-in, explanation, «Отметить как проверенный»/«Контакт проверен», «Сверить по QR» sheet
  (my QR / scan / paste; outcomes match/mismatch/wrong contact/invalid with texts from SafetyNumberView.swift).
- Android QR: generate with a tiny QR encoder (no new deps if possible: implement or use zxing-core if the orchestrator allows); scanning: CameraX + ML Kit
  barcode-scanning OR zxing — needs a new dependency → see orchestrator decision in the task.
