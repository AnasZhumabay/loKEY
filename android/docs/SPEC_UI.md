# loKEY phase-1 UI spec (mirror iOS screens; UI strings Russian verbatim; iOS sources in ~/Desktop/loKEY-iOS/loKEY/Features/*)

## Design tokens (light / dark hex) — iOS DesignSystem/Theme.swift
lkBg F4F5F7/0E1115 · lkCard FFFFFF/161A20 · lkCard2 EEF0F3/1C2128 · lkRaised E6E9ED/20252D · lkTrack DCE0E5/2A3038
lkText 12161B/F2F2EE · lkText2 3B4450/C9CED4 · lkSub 4D5562/A9B0B8 · lkMuted 5F6873/8B939E
lkAccent 0A7770/3EC6BE · lkAccentDim 07625D/2C8F89 · lkDanger C2362C/FF8A7E · lkDangerSolid C9403A · lkWarn A65508/F2A65A
lkWarnText 8A4B0C/F6C795 · lkPurple 6545D2/C7B4FF · lkBlue 2D62D2/86AEFF · lkInk 000000/FFFFFF · lkBorder ink 8% · lkBorderSoft ink 6% · lkGrabber C9CED5/3A414B
Category colors: photos 4DA3FF, videos FF7EB6, notes FFC857. FileKind tint: pdf=warn, others=accent.
Font: Manrope (res/font/manrope.ttf, variable) for everything; mono = system monospace. Titles heavy with negative letter spacing.
Radii: capsule (buttons/chips/pills), 14, 16 (fields), 18, 20 (quick actions), 22, 24 (cards default), 26, 28 (home hero).
Sizes: primary button 56dp capsule (17 heavy), secondary 52dp outline, icon button 44dp circle, chip 36dp, field 54dp, top bar 44dp.
Haptics: soft, rigid, heavy, success, warning, error; lock = double rigid 120 ms apart.
Screen background: GlowBackground = lkBg + radial accent glow top-left (opacity 0.2) + purple glow bottom-right (0.08).

## Components (iOS DesignSystem/Components.swift)
BrandMark (logo: stroke path (14,122)->(142,14)->(142,122) width 26 + ring circle d=60 at (198,92), viewport 244x137; stem=text, ring=accent)
BrandWordmark ("lo" accent + "KEY" text, heavy) · GlowBackground · lkCard(radius 24, fill lkCard, 1dp lkBorderSoft) ·
PrimaryButton · SecondaryButton · IconButton(44) · Chip(title,count,selected: selected = lkText fill, lkBg text) ·
LevelTag(10sp heavy uppercase tracked, level color) · AutoLockPill(ring countdown; warn ≤30 s pulses; danger ≤10 s; null -> "закрыто") ·
LKField(13 bold label, 54dp field, error border + red message with icon) · Toast (capsule top, check / warning icon, spring) ·
TopBar(back + centered title/subtitle + trailing) · Skeleton rows (shimmer) · press style: scale 0.965 + light haptic.

## Screens
### Auth
24dp padding. Header BrandMark(40)+Wordmark(24). Title 34 heavy: login "С возвращением" / "Войдите, чтобы открыть свои кейсы.";
register "Создайте аккаунт" / "Аккаунт хранит список кейсов. Файлы шифруются ключами кейсов."; MFA "Код подтверждения" / "Введите 6 цифр из приложения-аутентификатора."
Segmented "Вход" | "Создать аккаунт" (hidden in MFA). Login fields "Email или имя пользователя", "Пароль" (placeholder "Ваш пароль", eye toggle).
Register: "Email", "Имя пользователя", "Пароль" ("Минимум 8 символов"). Validation: "Введите email или имя", "Введите пароль", "Проверьте адрес почты",
"Минимум 3 символа", "Минимум 8 символов". "Забыли пароль?" -> bottom sheet "Сброс пароля" (Email -> "Отправить код" -> "Введите код": "Код из письма",
"Новый пароль" -> "Сменить пароль" -> "Пароль изменён" "Готово"). MFA field "6-значный код" mono 22, auto-submit at 6 digits, "Назад".
Primary "Войти" / "Создать аккаунт" / "Подтвердить" with spinner; error above button; fallback "Что-то пошло не так". Footer shield + "Сквозное шифрование · AES-256-GCM".

### Home (tab «Кейсы»)
1 Header: BrandMark+wordmark; icon buttons search ("Поиск"/"Закрыть поиск"), chat ("Защищённый чат", later phase — show toast), account (-> Settings tab).
2 Greeting "Доброй ночи"(<5h)/"Доброе утро"/"Добрый день"/"Добрый вечер" + "@username" (accent).
3 Search field "Поиск по кейсам и файлам" with "ФАЙЛЫ В ОТКРЫТЫХ КЕЙСАХ" results; empty "Откройте кейс, чтобы искать по его файлам." / "Файлов с таким названием нет."
4 Hero (accent fill, radius 28): "Защита активна · AES-256" + AutoLockPill; count 68 heavy + "из N открыто"; sub "Создайте первый кейс" / "Все кейсы защищены" /
  "Все кейсы открыты" / "Остальные защищены"; button "Закрыть все" (if any open) or "Face ID"; storage bar "X из Y" / "Z свободно" (mono), animates.
5 Quick actions (3 tiles 76dp radius 20): "Камера", "Загрузить", "Новый кейс" (camera/upload pick an open case; none -> toast "Сначала откройте кейс").
6 Security plate "Усильте защиту" / "Осталось шагов: N" (later phase: can be static).
7 Recents ribbon "Недавние файлы" (horizontal cards 150x130: kind icon, name, case name).
8 "Кейсы N" + sort menu ("По имени","По дате","По размеру","По уровню защиты"); chips "Все","Открытые","Закрытые","Избранное" with counts.
9 2-column grid case cards (radius 24, height 156): icon tile (accent if open), open badge lock.open + mm:ss / locked lock; LevelTag; name 17 bold;
  "N файлов · size" or "Закрыт · size"; colored top bar by level. Tap open -> Case, locked -> Unlock. Long-press menu: "Переименовать" (dialog
  "Переименовать кейс" Сохранить/Отмена), "В избранное"/"Убрать из избранного", "Закрыть"/"Открыть", "Удалить" (-> DeleteCase sheet).
Empty filter: dashed box "Нет кейсов в этом фильтре" / "Ничего не найдено". Loading skeleton. Pull to refresh.
Zero cases: "Здесь пока пусто", "Создайте первый кейс, и у него появится личный ключ. Всё остальное мы зашифруем сами.", "Создать первый кейс", "Импортировать файл .key".
Bottom floating tab bar (capsule, 68dp, blur): "Кейсы", "Избранное", round accent "+" (New case), "Журнал", "Настройки".

### NewCase (full screen, 2 steps)
Step1: "Новый кейс" 28; "У каждого кейса свой ключ. Файлы шифруются на телефоне."; "Название" (placeholder "Например, Поездки"); "Значок" grid of 8 icons;
"Уровень защиты" rows STANDARD "Обычные документы. Открывается по Face ID или ключу." / SENSITIVE "Финансы и здоровье. Дополнительная проверка при открытии." /
CRITICAL "Самое важное. Строгие лимиты попыток и короткая автоблокировка."; primary "Создать ключ".
Step2: "Ключ кейса «name» готов"; "Сохранён в защищённом хранилище телефона. Сделайте запасную копию — мы её не храним."; "КЛЮЧ · AES-256" mono key in 2 lines;
"Скопировать" (-> "Скопировано", clear clipboard after 60 s) and "Сохранить .key" (SAF create document); "Фраза восстановления" "12 слов" numbered grid;
warning "Без ключа и фразы файлы этого кейса не восстановить никому — даже поддержке loKEY."; checkbox "Я сохранил ключ и фразу в надёжном месте"; "Готово" enabled after checkbox.
Close X after creation: dialog "Кейс уже создан..." "Закрыть"/"Остаться".

### Unlock
Back; LevelTag + name 28; ScanTile 128dp (case icon; scanning animation; success: lock opens); status "Кейс закрыт. Названия и содержимое файлов зашифрованы." /
"Смотрите на экран…" / "Кейс разблокирован. Ключ расшифрован в памяти телефона.". If biometrics enabled: primary "Открыть по Face ID" (Android label: "Открыть по биометрии"),
"Сканируем…"; divider "ИЛИ КЛЮЧОМ". Field "Ключ кейса" password mono "XXXX-XXXX-XXXX-XXXX-…" auto-formatted; under it 8 group pills (fill per 4 chars);
small buttons "Вставить", "Файл .key"; primary "Открыть кейс". Caption "Ключ хранится в защищённом хранилище этого телефона. Сервер не может открыть кейс за вас."
Link "Восстановить по 12 словам" -> sheet "Восстановление по 12 словам", field "Слова (N из 12)", "Восстановить доступ".
Wrong key: red card "Ключ не подошёл", "Проверьте, что это ключ именно от кейса «name»...", "Осталось попыток: N", "Потом кейс закроется на 5 минут", "Попробовать снова"; shake + error haptic + red edge flash.
Locked out: ring countdown mm:ss 40 mono, "ДО СЛЕДУЮЩЕЙ ПОПЫТКИ", "Кейс «name» заблокирован", "5 неверных попыток подряд. ...", "Попытка записана в журнал", "К списку кейсов".
Success: lock opens, haptic, ~1.1 s then navigate to Case (replace).
Biometrics on Android: BiometricPrompt + Android Keystore key (setUserAuthenticationRequired) wrapping the case secret, stored per case after first key unlock.

### Case
Header back; pill "Закрыть · mm:ss" (locks); menu "Меню кейса": "Переименовать", "Скопировать ключ", "Сохранить .key", "В избранное"/"Убрать из избранного",
"Выбрать", "Корзина", "Удалить кейс". Hero card (radius 26): name 28, auto-lock bar, 3 stat tiles "N файлов", size "в шифртексте", "OK" "целостность".
Hint "Зажмите файл, чтобы открыть меню: избранное, выбор, корзина." Sticky search "Поиск в кейсе"; filter "Показывать": "Все","Избранное","Офлайн".
Category chips "Все","Фото","Видео","Файлы","Заметки","Пароли" (counts). "Все" = sections per category; photos grid thumbnails (decrypted in memory), rows otherwise:
kind tile (mono label), name, meta "size · d MMM" or "note · size", favorite star. Tap -> FileViewer; select mode. Menu: "В избранное", "Выбрать", "В корзину".
Empty "В кейсе пока нет файлов" / "Снимите документ или загрузите файл: он сразу зашифруется на телефоне."; per-category "Здесь пока нет …"; "Ничего не найдено".
Floating bottom: "Снять" (camera) and "Загрузить" menu: "Файлы", "Фото", "Заметка", "Пароль / карта" (scanner later phase).
Select bar "Выбрано: N", "Переместить" (sheet "Переместить в кейс", only open cases, "Файлы будут перешифрованы ключом выбранного кейса."), "В корзину" (confirm "Переместить в корзину?", "Файлы можно восстановить в течение 30 дней.").
Sheets: "Новая заметка" ("Название","Текст","Сохранить в кейс"); "Пароль или карта" (Пароль | Карта; "Логин","Пароль" / "Номер карты","Срок и CVC"; "Значения не показываются в списках и хранятся зашифрованными.").
Uploader sheet: "ЗАГРУЗКА · NAME", big %, stages "ШИФРУЕМ…","ОТПРАВЛЯЕМ…","ПРОВЕРЯЕМ…","ГОТОВО"; steps "Шифруем на телефоне","Отправляем на сервер","Проверяем целостность"; "Готово".

### FileViewer
Header back, name 17, "KIND · size", case name; menu "Версии файла", "Поделиться" (dialog "Файл покинет защищённое хранилище" ... "Поделиться"/"Отмена").
Preview card (min 320, radius 22) with tag "Открыт только в памяти": image, PDF (PdfRenderer from in-memory bytes via a pipe/MemoryFile, no temp files), text, password/card masked dots with "Показать"/"Скрыть",
video "Предпросмотр видео недоступен", other "Предпросмотр недоступен". Info card: "Подпись" field ("Добавить подпись"), "Размер", "Целостность" "Не изменён", "Доступ офлайн" toggle.
Bottom bar: "Избранное", "Описание", "Переместить", "В корзину" (editor/sign later phase). Corrupted: "ФАЙЛ НЕ ПРОШЁЛ ПРОВЕРКУ", "Файл изменён\nили повреждён", "Попробовать снова", "В корзину".
Versions sheet "Версии файла": note "Прежние версии хранятся зашифрованными тем же ключом кейса. Занимают место в хранилище.", "Загрузить новую версию",
rows "vN" badge, "Текущая"/"Версия N", date · size, eye preview, restore (confirm "Восстановить эту версию?" / "Текущая версия сохранится в истории — её можно будет вернуть."). Toasts "Версия восстановлена", "Новая версия сохранена".

### Trash
"Корзина", "Очистить" (confirm "Очистить корзину?" ... "Удалить всё навсегда"). Empty "Корзина пуста" / "Удалённые файлы хранятся здесь 30 дней.".
Row: kind, name, "case · удалён date · size", "Удалится через N дн." (warn), restore; swipe "Восстановить" / "Удалить навсегда" (confirm "Удалить навсегда?" "«name» нельзя будет восстановить.").
Footer "Файлы удаляются из корзины автоматически через 30 дней."

### Favorites (tab)
Title "Избранное" 30 + count badge. No open cases: "Нет открытых кейсов" + "К кейсам". Empty: "Пока ничего нет" + 3 steps. Case chips; "ЧАСТО НУЖНО" pinned cards;
grouped list per case; star to unfavorite. Per-case empty "В этом кейсе нет избранных файлов."

### Journal (tab)
"Журнал"; chips "Все","Входы","Кейсы","Файлы","Ошибки". Summary "Всё спокойно"/"Были неудачные попытки", "За последние 7 дней", stats "Открытий","Входов","Ошибок".
Day headers; rows icon + title (merged "×N") + case · device + time mono. Titles: "Вход выполнен","Выход из аккаунта","Неудачная попытка входа"/"Неудачные попытки входа",
"Кейс создан","Кейс открыт","Кейс закрыт","Неверный ключ"/"Неверные ключи","Кейс удалён","Файл добавлен"/"Файлы добавлены", …
Empty "Событий нет" / "Здесь появятся входы, открытия кейсов и действия с файлами.". Pull to refresh.

### DeleteCase (bottom sheet)
"Удалить кейс\n«name»?", "Чтобы подтвердить, введите название кейса", field; "Будут стёрты N файлов · size и ключ кейса. Откатить это нельзя: ...";
hold-to-delete capsule (lkDangerSolid), labels "Введите название" / "Удерживайте, чтобы удалить навсегда" / "Держите…" / "Удалено", fills over 1 s; "Отмена".

### Settings tab (phase 1 minimal)
"Настройки и действия" with: account card (@username, email), "Оформление" (Как в iOS→"Как в системе"/Светлое/Тёмное), "Автоблокировка" (Сразу/1/5/15 мин),
"Биометрия для кейсов" toggle, "Корзина", "Устройства и сеансы" (list + revoke), "Хранилище и тариф" (plans), "Выйти из аккаунта". The full Instagram-style settings come in phase 4.

## Security behaviours
FLAG_SECURE on the window (no screenshots / recents preview). Decrypted bytes only in memory. Clipboard copies of keys cleared after 60 s.
