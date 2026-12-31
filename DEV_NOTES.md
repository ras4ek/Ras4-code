# DEV_NOTES.md — рабочие заметки по Ras4.Code

Файл для агента-разработчика: архитектура, команды, договорённости и планы.
Обновлять при значимых изменениях, чтобы не терять знания между сессиями.

## О проекте

- **Ras4.Code** — Android-клиент для opencode от Ras4 (ras4ek). Package `com.ras4ek.ras4code`.
- Репозиторий: `https://github.com/ras4ek/Ras4-code`, ветка `main`.
- Текущая версия: `1.0.7-ras4` (versionCode 18).
- minSdk 28, compile/target SDK 35, Kotlin 2.1.21 + Compose, Gradle 8.11.1, только arm64-v8a.
- Права и авторство: только Ras4 (ras4ek), сторонние компоненты сохраняют свои лицензии.
- Общение с пользователем: по-русски, кратко, код и технические простыни в чат не писать.

## Что уже сделано

- Все Kotlin-файлы приложения переписаны под Ras4.Code; MargyT/TikTok-мод удалён полностью.
- Память ИИ: `chat_memory_save`, `chat_memory_list`, `chat_memory_delete`; файл `files/memory.md`, раздел «Память ИИ» в настройках, память подмешивается в системный промпт.
- Уведомления: `chat_notify` (канал `ras4_notify`).
- Телефонные инструменты (`phone_*`): `ui`, `screenshot`, `tap`, `swipe`, `tap_text`, `wait_for`, `type`, `key`, `open` (по названию/пакету/URL), `apps`, `battery`, `torch`, `volume`, `clipboard`, `media`, `alarm`, `share`, `say` (TTS), `notifications`, `install_apk`.
- Чтение уведомлений: `NotifService` (NotificationListenerService), отдельный доступ в настройках Android / кнопка в настройках Ras4.Code; инструмент `phone_notifications` открывает настройки, если доступ выключен.
- Поиск по прошлым чатам: `chat_search` (обходит до 60 последних чатов, ищет по тексту сообщений, отдаёт сниппеты; ограничение ~12 с).
- Вопросы с кнопками: `chat_ask` — диалог в ChatScreen (`Brain.pendingQuestion` + `askPerson`), варианты + свой текстовый ответ, ожидание до 10 минут.
- Экспорт логов: кнопка «Экспортировать логи» в настройках → `Brain.exportLogs()` → `Downloads/Ras4.Code/Ras4.Code-logs-<дата>.zip` (info.txt, tails of opencode.log, llama.log, claude-usage.log, логи opencode под home; без ключей, prefs и памяти).
- Поделиться сообщениями/приложением; лёгкая проверка компиляции в CI; постоянная папка проекта + локальный git.
- Автообновление: кнопка «Проверить обновления» в настройках (`Brain.checkUpdate`, `downloadUpdate`, `installUpdate`) смотрит GitHub Releases, скачивает APK и открывает установщик; `build.yml` при пуше тега `v*` публикует GitHub Release с APK.
- **Стройка до зелёного** (v1.0.7): `BuildTools.kt` — `chat_build_check` (один запуск проверки с кодом выхода и выводом) и `chat_build_green` (запускает проверку в Alpine/shell, при ошибке передаёт вывод отдельному агенту-исполнителю в новой сессии, повторяет до кода 0 или лимита раундов, в конце отчёт; временная сессия удаляется). Автоопределение команды: npm test/build/lint, gradlew test, pytest, go test, cargo test, make test, mix test, flutter test, composer test, rspec, gradle test. `Linux.runIn` теперь возвращает `ShellResult(code, output)` и умеет таймаут.
- **Живая карта проекта** (v1.0.7): `ProjectMap.kt` — индекс до 2500 файлов (символы и импорты для Kotlin/Java/JS/TS/Python/Go/Rust/C/C++/Swift/PHP/Ruby/Shell, пропуск node_modules/build/.git и т.п.), хранится в `files/project_maps/<hash>/index.json` и `architecture.md`; заметка по архитектуре подмешивается в системный промпт. Инструменты `MapTools.kt`: `chat_map_update`, `chat_map_find`, `chat_map_file`, `chat_map_architecture`. Карта обновляется перед отправкой сообщения и после завершения ответа (debounce), а также после `build_green` и команды агентов. `writePrompt` добавляет раздел «Живая карта проекта».
- **Команда агентов** (v1.0.7): `TeamTools.kt` — `chat_team_run` (цель → планировщик делит на 2–4 задачи или готовые tasks; 2–3 воркера в отдельных opencode-сессиях на одной папке проекта, по умолчанию 2; общая доска `files/team_board.json`, заметки, отчёты, опциональный ревьюер; временные сессии после завершения удаляются, доска остаётся) и `chat_team_board` (статус/заметки). Работа идёт в общих файлах проекта с распределением задач, без git worktree — на телефоне надёжнее и не требует git. `BuiltinMcp` подключает `TeamTools`, `BuildTools`, `MapTools` в группу `chat`.
- OCR пока не сделан (см. бэклог).

## Архитектура (кратко)

- `app/src/main/kotlin/com/ras4ek/ras4code/`
  - `Brain.kt` — центральный ViewModel: чаты, стриминг, настройки, промпт, память, MCP, экспорт логов, поиск по чатам, вопросы `chat_ask`, запуск проверок (`runInProject`/`runCheck`), автоподбор команды проверки, обновление карты проекта.
  - `ProjectMap.kt` — живая карта проекта и архитектурная заметка.
  - `MapTools.kt` — MCP-инструменты `chat_map_*`.
  - `BuildTools.kt` — MCP-инструменты `chat_build_check`, `chat_build_green`.
  - `TeamTools.kt` — MCP-инструменты `chat_team_run`, `chat_team_board` и доска команды.
  - `data/Prefs.kt` — локальные настройки (`files/prefs.json`); `data/Oc.kt` — модели Session/Message/Part/Ask.
  - `engine/` — opencode/Bun (`Engine.kt`), Linux Alpine/proot (`Linux.kt`), локальные модели (`Local.kt`), Claude Code (`ClaudeCode.kt`).
  - `mcp/BuiltinMcp.kt` — loopback MCP-сервер (legacy Streamable HTTP), группы `/phone` и `/chat`; хелперы схем `stringProp`, `stringListProp`, `intProp`, `boolProp` и т.д.
  - `mcp/ChatTools.kt` — `chat_*`: `send_file`, `memory_*`, `notify`, `search`, `ask`.
  - `phone/PhoneService.kt` — AccessibilityService: UI-дерево, жесты, скриншоты, приложения, медиа, будильники, шаринг, TTS, батарея, фонарик, громкость, буфер, установка APK.
  - `phone/NotifService.kt` — NotificationListenerService для `phone_notifications`.
  - `phone/PhoneTools.kt` — описания `phone_*`; `PhoneControl.kt` — разрешение на 30 минут (уведомление + ConsentActivity).
  - `ui/` — Compose-экраны: чат (`ChatScreen.kt`), настройки (`Settings.kt`), провайдеры, файлы, темы/обои.
- `app/src/main/assets/` — инструкции модели: `ras4code.md`, `android.md`/`linux.md`, `phone.md`/`phone_off.md`.
- `.github/workflows/check.yml` — быстрая проверка компиляции Kotlin на push/PR.
- `.github/workflows/build.yml` — полная сборка и подпись APK, только `workflow_dispatch`.

## Среда разработки на телефоне (MargyCode)

- **Постоянная папка проекта (истина в исходниках):** `/storage/emulated/0/Documents/Ras4Code-dev` (в ней же локальный `.git`). Старая копия в кэше удалена.
- **Инструменты разработчика:** `/data/data/cat.narezany.margycode/files/ras4-dev/`
  - `local_git.js` — локальный git через isomorphic-git (лежит в `node_modules/` рядом), `push_v3b.js` — пуш всего дерева в GitHub через API, `wait_dl.js` — ждёт сборку APK, `trigger_build.js` — запускает `build.yml`, `check_wait.js` — ждёт быструю проверку компиляции.
  - В этих скриптах лежит PAT GitHub; в репозиторий и в общие папки их не копировать, PAT не светить; пользователь отзовёт его в конце.
- Bun: `/data/app/~~1Jb4TQbG7nXM5EQ5M1_fCg==/cat.narezany.margycode-yzUwu06mY4nVWygf9bsTCw==/lib/arm64/libopencode.so` (Bun 1.4.4), запуск: `BUN_BE_BUN=1 "$B" script.js`.
- В Android-оболочке нет git, Python, Node, Java/компиляторов; есть toybox (`grep -E` для чередования), `unzip`, `sed`, `find`, `base64`.
- **Осторожно:** литеральные угловые скобки в write/edit могут вырезаться — для тегов в Kotlin-строках использовать `\u003c`/`\u003e`.

### Локальный git

```sh
B=/data/app/~~1Jb4TQbG7nXM5EQ5M1_fCg==/cat.narezany.margycode-yzUwu06mY4nVWygf9bsTCw==/lib/arm64/libopencode.so
T=/data/data/cat.narezany.margycode/files/ras4-dev
export BUN_BE_BUN=1
"$B" "$T/local_git.js" status
"$B" "$T/local_git.js" diff [путь]
"$B" "$T/local_git.js" commit "сообщение"
"$B" "$T/local_git.js" log 15
"$B" "$T/local_git.js" restore [файл] [--clean]
"$B" "$T/local_git.js" branches | branch <имя> | checkout <ветка> | show <rev> <файл>
```

Локальная история начата коммитом `sync: baseline from GitHub main 64aa0cc`; она независима от SHA на GitHub (push идёт через GitHub API), но дерево файлов совпадает. `.git`, `node_modules`, `build`, `.gradle` игнорируются при пуше.

### Цикл работы и команды

1. Правим файлы в `/storage/emulated/0/Documents/Ras4Code-dev`.
2. Проверяем `local_git.js status/diff`, коммитим локально.
3. Пуш: `BUN_BE_BUN=1 "$B" "$T/push_v3b.js"` (обновить `message` в скрипте под коммит; скрипт создаёт один коммит из всего дерева и удаляет файлы, которых нет локально).
4. Ждём быструю проверку компиляции: `BUN_BE_BUN=1 "$B" "$T/check_wait.js"` (обычно 1–2 мин; автоматически запускается на push в main). При ошибке — `check_logs.zip` в `/data/data/cat.narezany.margycode/cache/tmp/opencode/`, смотреть `unzip -p ... | grep -a "e: "`.
5. Когда компиляция зелёная — запускаем полную сборку APK: `BUN_BE_BUN=1 "$B" "$T/trigger_build.js"`, затем `BUN_BE_BUN=1 "$B" "$T/wait_dl.js"` (сборка 5–10 мин, затем `ras4_v3_artifact.zip` ~100+ МБ в cache).
6. Распаковываем artifact и кладём `Ras4.Code.apk` в `/storage/emulated/0/Download/Ras4.Code.apk`, проверяем версию: `unzip -p ... classes.dex | grep -a -oE '1\.0\.[0-9]-ras4'`.

Примечания:
- `wait_dl.js` фильтрует запуски по `.github/workflows/build.yml`; при падении сохраняет `ci_logs.zip`.
- `push_v3b.js` сам обновляет `refs/heads/main` (force: false); если remote ушёл вперёд — сначала забрать изменения.
- Полная сборка APK запускается только вручную (`workflow_dispatch`); быстрая проверка — на каждый push. Документационные правки не должны требовать APK.

## Песочница и доступ к телефону

- **Песочница для кода:** в Ras4.Code уже встроен Alpine Linux (proot): `engine/Linux.kt` скачивает minirootfs, запускает команды через `liblinux.so`/`libproot.so`; настройка «Linux (Alpine)» в Ras4.Code (по умолчанию включена, если установлена). Когда активна, команды агента внутри Ras4.Code идут в Alpine, где можно `apk add git python3 nodejs npm build-base` и запускать тесты/сборки, не рискуя телефоном. Внутри MargyCode этой песочницы нет; для git здесь используется isomorphic-git.
- **Доступ к телефону:** в Ras4.Code есть `phone_*` (AccessibilityService + запрос разрешения на 30 минут с плавающей кнопкой «забрать управление»). В MargyCode управление телефоном по умолчанию выключено; пользователь может включить «Настройки → Управление телефоном», тогда агенту MargyCode станут доступны `phone_*`-инструменты самого MargyCode. Для чтения уведомлений Ras4.Code нужен отдельный системный доступ «Доступ к уведомлениям».

## Договорённости с пользователем

- Если сообщение похоже на план, обсуждение или вопрос («можно…?», «а что если…?», «хочу…»), **сначала уточнить/предложить вариант и не начинать правки и сборку** без явного «делай / сделай / погнали».
- Явные задачи («удали MargyT», «добавь память») можно выполнять сразу.
- В планах и ответах указывать примерное время: правки — минуты, проверка компиляции — 1–2 минуты, полная сборка в CI — обычно 5–10 минут, скачивание APK ~100 МБ — ещё несколько минут (зависит от сети).
- Не публиковать скриншоты и личные файлы пользователя; логи экспортируются только на телефон пользователя.
- Не использовать чужие права/авторство; упоминания сторонних компонентов — только технические или лицензионные.
- В чат не писать код и длинные технические простыни.
- После значимых изменений обновлять `DEV_NOTES.md` и пушить его.

## Бэклог (идеи, ещё не сделанные)

- **OCR экрана** — распознавание текста со скриншота (ML Kit без кириллицы в bundled-модели; нужен другой движок/модель и рост APK; пока пользуемся `phone_ui` для текста интерфейса).
- **Настоящее автосжатие контекста** — сейчас модель просят сохранять важное в память и предлагать новый чат; отдельного вызова компактификации opencode пока нет (надо проверить API opencode на наличие summarize/compact).
- **Выбранные и сделанные в v1.0.7:** «Стройка до зелёного», «Живая карта проекта», согласованная команда параллельных агентов на одном проекте. Отклонённые идеи (совет моделей, турнир, живой сервер, пульт с ПК, новые списки инструментов) не делать без новой просьбы.

## Релизы

- `v1.0.7` — тег на коммите `c5301cf56719b4a6b0640329cc034dcbfede4645`, сборка и GitHub Release прошли успешно: `https://github.com/ras4ek/Ras4-code/releases/tag/v1.0.7` (asset `Ras4.Code.apk`, 109847920 байт). APK лежит в `Download/Ras4.Code.apk`, версия `1.0.7-ras4` (18). Новое: стройка до зелёного, живая карта проекта, команда агентов. Сборка компилируется, но сценарии новых инструментов на реальном устройстве ещё не проверялись — при проблемах смотреть логи через экспорт логов.
- `v1.0.6` — тег поставлен на коммит `9e02154`, сборка по тегу прошла успешно, GitHub Release опубликован: `https://github.com/ras4ek/Ras4-code/releases/tag/v1.0.6` (asset `Ras4.Code.apk`, 109770096 байт). APK также лежит в `Download/Ras4.Code.apk`. Автообновление в приложении проверяет последний релиз GitHub.
