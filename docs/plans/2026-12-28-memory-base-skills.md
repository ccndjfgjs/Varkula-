# План: база памяти со скиллами (Нововведение 3а)

- Дата: 2026-12-28
- Спецификация: `docs/specs/2026-12-28-memory-base-skills-design.md` (одобрена пользователем)
- База: незакоммиченные правки поверх контрольной точки v0.4.0 (`9cb4371`)
- Подход: TDD для чистой логики (JVM-тесты), затем UI и живая проверка на эмуляторе.

## Карта файлов

| Файл | Что делаем |
|---|---|
| `model/Models.kt` | `Chat.activeBaseId`, `Skill.baseId`, `Settings.lastActiveBaseId`; `contextBaseIds` и `Project.skillIds` — устаревшие |
| `data/MemoryRules.kt` (новый) | чистая логика: база по умолчанию, выбор базы, авто-база, запись факта/навыка, поиск по одной базе, удаление базы, навыки проекта |
| `data/Migrations.kt` (новый) | `migrateMemoryBases(s: AppState): AppState` — идемпотентная миграция старых данных |
| `data/Store.kt` | миграция в `load()` с сохранением, если состояние изменилось |
| `agent/SystemPrompt.kt` | память и навыки только активной базы чата; явный «@» — по всем навыкам |
| `agent/Tools.kt` | `ToolContext(activeBaseId, chatId)`, `memory_search`/`memory_add`/`skill_create` через активную базу |
| `agent/AgentRunner.kt` | `runTool(..., chatId, activeBaseId)` |
| `ui/ActionDetails.kt` | `memory_add` показывает только `fact` |
| `ui/AppViewModel.kt` | `pickActiveBase`, база по умолчанию в `newChat`, чистка в `deleteMemoryBase`, «@»-навыки активной базы |
| `ui/Dialogs.kt` | `MemoryBasePickerDialog` вместо `ChatMemoryDialog` |
| `ui/ChatScreen.kt` | плашка базы в шапке, пункт «База памяти» в «+», выбор базы, `CommandHints` по активной базе |
| `ui/DataScreens.kt` | раздел «Навыки» в карточке базы, пометка базы и фильтр на экране «Навыки», выбор базы в `SkillEditor`, экран проекта без блока навыков |
| `res/values{,-en,-de}/strings.xml` | новые строки ×3, правка `/memory` ×3 |
| `app/src/test/...` | `MigrationsTest`, `MemoryRulesTest`, `SystemPromptTest`, обновление `ActionDetailsTest` |

## Задачи

### Задача 1. Модель данных
1. В `Models.kt` добавить поля с умолчаниями: `Chat.activeBaseId: String? = null`, `Skill.baseId: String? = null`, `Settings.lastActiveBaseId: String? = null`.
2. Пометить комментариями `Chat.contextBaseIds` и `Project.skillIds` как устаревшие (оставлены для чтения старых данных).
3. Проверка: существующие тесты компилируются (поля с умолчаниями).

### Задача 2. Чистые правила (`data/MemoryRules.kt`)
Функции:
- `defaultBaseIdForNewChat(s, projectId): String?` — проект: первая существующая из `memoryBaseIds`; без проекта: существующая `settings.lastActiveBaseId`; иначе `null`.
- `selectActiveBase(s, chatId, baseId): AppState` — ставит `chat.activeBaseId`; непустой `baseId` также в `lastActiveBaseId`; `null` не трогает последнюю.
- `deleteMemoryBaseAndRefs(s, id): AppState` — удаляет базу, её навыки, чистит `activeBaseId` чатов, `lastActiveBaseId`, `memoryBaseIds` и `skillIds` проектов.
- `ensureActiveBase(s, chatId, fallbackBaseId): AppState` — если у чата есть живая активная база, не меняет; иначе берёт первую личную базу (`projectId == null`) или создаёт «Мои навыки», назначает её чату и в `lastActiveBaseId`.
- `addFactToActiveBase(s, chatId, fallbackBaseId, fact): Pair<AppState, MemoryBase>` — пишет факт в активную базу (через `ensureActiveBase`), возвращает имя базы.
- `createSkillInActiveBase(s, chatId, fallbackBaseId, draft): Pair<AppState, Skill>` — ставит навыку `baseId` активной базы, добавляет в конец списка; `project.skillIds` не трогает.
- `memorySearchReply(base: MemoryBase?, words, indexedIds): String` — нет базы → точный отказ «База памяти не выбрана: выберите базу в чате («+» → «База памяти»).»; иначе поиск по словам в одной базе (FTS-фильтр при наличии, с откатом на перебор, как раньше).
- `projectSkills(s, p): List<Skill>` — навыки, чей `baseId` входит в `p.memoryBaseIds`.
- `DEFAULT_SKILL_BASE_NAME = "Мои навыки"`.

Проверки (TDD, `MemoryRulesTest`): все пункты раздела 7 спецификации (дефолт нового чата в проекте/без проекта, `pickActiveBase`, удаление базы, `memory_add` в активную/авто-базу, `skill_create`, поиск только по активной/отказ, счётчик навыков проекта).

### Задача 3. Миграция (`data/Migrations.kt`, `Store.kt`)
`migrateMemoryBases(s)`:
1. Навыки с `baseId == null` → первая личная база; нет личной → создать «Мои навыки».
2. Чаты с `activeBaseId == null` и непустым `contextBaseIds` → `activeBaseId` = первая существующая база из списка; `contextBaseIds` очищается.
3. `settings.lastActiveBaseId == null` → первая личная база, если есть.
Идемпотентность: повторный вызов возвращает равное состояние.

`Store.load()`: после `hydrate` (и после `importLegacy`) вызвать миграцию; если состояние изменилось и `writable` — сохранить в БД тем же путём (`replaceAll` + пересборка индекса, с запасным вариантом `keepSqliteFacts`).

Проверки (`MigrationsTest`): все 5 сценариев раздела 7 + чат с уже заданной активной базой сохраняет её.

### Задача 4. Системный промпт (`SystemPrompt.kt`)
- Навыки в промпте: `enabled && chat.activeBaseId != null && baseId == chat.activeBaseId`.
- Явные «@»-навыки: поиск по id среди всех навыков (как раньше).
- Память: только `memoryBases.firstOrNull { it.id == chat.activeBaseId }`, заголовок `[Имя]`, последние 200 фактов. Нет базы — раздела нет. Базы проекта больше не подмешиваются.

Проверки (`SystemPromptTest`): чужие факты/навыки не попадают; disabled не попадает; нет базы — нет обоих разделов; проект не подмешивает свои базы; явный «@» из другой базы остаётся.

### Задача 5. Инструменты и агент (`Tools.kt`, `AgentRunner.kt`, `ActionDetails.kt`)
- `ToolContext`: `activeBaseId: String?`, `chatId: String?` (вместо `chatBaseIds`).
- `memory_search`: активная база текущего состояния чата; SQLITE — FTS через `store.searchIndexedFactIds(setOf(base.id), words)`; ответ через `memorySearchReply`.
- `memory_add`: схема только `fact`; пишет через `addFactToActiveBase`; ответ «Факт сохранён в базу «X»».
- `skill_create`: создаёт через `createSkillInActiveBase`; ответ как раньше.
- `AgentRunner.runTool`: параметры `chatId: String`, `activeBaseId: String?`; вызов из цикла с `chat.id` и `chat.activeBaseId`.
- `ActionDetails`: `memory_add` → только `ArgKey.FACT`.

Проверки: `ActionDetailsTest` обновлён; логика инструментов покрыта `MemoryRulesTest`; компиляция.

### Задача 6. ViewModel (`AppViewModel.kt`)
- `newChat(projectId)` — `activeBaseId = defaultBaseIdForNewChat(s, projectId)`.
- `pickActiveBase(baseId)` вместо `toggleContextBase` — `selectActiveBase`.
- `deleteMemoryBase(id)` — `deleteMemoryBaseAndRefs`.
- `sendMessage`: «@»-навыки только из активной базы чата (enabled).
- Проверки: чистые правила в `MemoryRulesTest`; сборка.

### Задача 7. Строки (`strings.xml` ×3)
Новые ключи (RU / EN / DE, одинаковые плейсхолдеры):
`memory_base_title`, `no_base_short`, `no_base`, `picker_counts` (%1$d, %2$d), `base_project_note` (%1$s), `picker_no_bases`, `got_it`, `skill_add`, `filter_all`, `skill_base_label`, `skill_base_none`, `skills_no_active_base`, `project_skills_hint`.
Правка: `slash_memory_title`, `slash_memory_hint` (выбор базы для чата).
Немецкий — в словаре файла: «Gedächtnis-Basis», «Fähigkeiten».
Проверка: `python check_strings2.py` — 0 расхождений.

### Задача 8. Интерфейс чата (`Dialogs.kt`, `ChatScreen.kt`)
- `MemoryBasePickerDialog`: «Без базы» + все базы (радио, «N фактов · M навыков», «проект: имя»), тап закрывает и выбирает; если баз нет — текст и «Понятно».
- `BaseChip` в `TopAppBar` перед `ContextRing`: иконка `Storage` + имя активной базы или «Нет базы», ширина до 120dp, одна строка.
- «+» → пункт «База памяти» (иконка `Storage`) над разделителем; `/memory` и подсказка открывают тот же диалог.
- `CommandHints`: список «@»-навыков только активной базы; без базы — пояснение `skills_no_active_base`.
- Проверка: `check_braces`, сборка, живой экран.

### Задача 9. Экраны памяти/навыков/проекта (`DataScreens.kt`)
- Карточка базы: раздел «Навыки» (имя, описание, переключатель), «Добавить навык» → `SkillEditor` с зафиксированной базой, тап — редактирование.
- Экран «Навыки»: фильтр-чипы «Все» + базы; у карточки пометка `arg_base` с именем базы; «+» — редактор с выбором базы по умолчанию `lastActiveBaseId` (или первая).
- `SkillEditor`: выбор базы (радио; при вызове из базы — заблокирован); «Сохранить» неактивна без имени, инструкций или базы; если баз нет — подсказка.
- Экран проекта: блок выбора навыков убран, подсказка `project_skills_hint`; счётчик на карточке проекта — навыки баз проекта через `projectSkills`.

### Задача 10. Итоговые проверки и живая проверка
1. `check_braces.py` по всем изменённым `.kt`, `check_strings2.py`.
2. `gradle testDebugUnitTest assembleDebug` — зелёные.
3. Установка debug APK поверх данных эмулятора (`emulator-5556`): миграция переносит «Polite hello» в личную базу, новый чат получает базу.
4. Сценарий на эмуляторе: 2 базы с разными фактами и навыками → «+» → «База памяти» → выбор → плашка в шапке → переключение → новый чат стартует с выбранной → в проекте новый чат берёт первую базу проекта; карточка базы показывает навыки; экран «Навыки» — фильтр и пометки; экран проекта — подсказка без блока навыков.
5. Скриншоты в `Desktop\Varkula-отчёт-о-багах\screens` (`3a-*`), доклад, запись в память. Коммит/пуш — только по явной команде.
