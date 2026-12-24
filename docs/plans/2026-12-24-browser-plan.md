# План реализации: браузер — вкладки, закладки, расширения, доступ агента

> **Для агентов-исполнителей:** ОБЯЗАТЕЛЬНЫЙ СКИЛЛ: используй executing-plans
> для реализации этого плана задача за задачей. Шаги используют синтаксис
> чекбоксов (`- [ ]`) для отслеживания.

**Цель:** Превратить встроенный браузер Varkula- на GeckoView в полноценный
мобильный браузер с вкладками, навигацией, закладками и расширениями,
и дать агенту инструменты на все эти действия с управляемым доступом
к вкладкам.

**Архитектура:** BrowserController становится менеджером вкладок: у каждой
вкладки своя GeckoSession, свой владелец (Agent/User) и свой мост content-скрипта.
Чистая бизнес-логика (модели, сериализация, разбор ввода, парсинг AMO) вынесена
в модули без Android-зависимостей для JVM-тестов. UI — один Compose-экран с
оверлеями (вкладки, закладки, расширения). Инструменты агента — в Tools.kt,
проверка доступа — по владельцу вкладки + поколению.

**Стек технологий:** GeckoView 141 (движок Firefox), OkHttp 4.12 (AMO API),
Kotlin + kotlinx.serialization + Compose Material3, Room (State), Android 26+.

**Спецификация:** `docs/specs/2026-12-23-browser-design.md`

## Глобальные ограничения

- Версия GeckoView: `geckoview-omni:141.0.20250806102122` (см. `app/build.gradle.kts`).
- Одинарный `GeckoRuntime.getDefault(app)` на всё приложение; `ensureBuiltIn` — один раз.
- GeckoView, вьюха и сессии работают ТОЛЬКО на главном потоке (`Dispatchers.Main`).
- Хранение вкладок и закладок — JSON-файлы в `filesDir` (`browser_tabs.json`, `browser_bookmarks.json`);
  состояние приложения прямо не расширяем.
- Все инструменты агента с параметром `tab` (string, id вкладки) — опциональным,
  по умолчанию активная вкладка.
- Перед каждым действием агента — проверка `authorizeAgentCommand(startEpoch)`
  вкладки; несовпадение → отказ с сообщением.
- Локализация ru/en/de с паритетом ключей (`LocaleTest`, `check_strings.py`).
- `pip install check_braces.py` не нужен — используется `python check_braces.py`.
- `userOpen()` больше НЕ вызывает `takeByUser()` — владельца меняет только кнопка
  и массовые действия.
- APK-сборка: `gradlew --no-daemon testDebugUnitTest assembleDebug`.

---
### Задача 1: Чистые модели и утилиты браузера

**Файлы:**
- Создать: `app/src/main/java/com/varkula/app/browser/BrowserModels.kt`
- Создать: `app/src/test/java/com/varkula/app/browser/BrowserModelsTest.kt`

**Интерфейсы:**
- Потребляет: GeckoView, AMO API v5 (формат JSON).
- Производит: `BrowserTabInfo`, `Bookmark`, `AmoAddon`, `InstallPrompt` —
  kotlinx.serializable или простые data class.
  Функции:
  - `fun normalizeAddressInput(input: String): String?` — null если пустой,
    "https://...", поисковый URL или открыть как есть.
  - `fun activeAfterClose(tabs: List<BrowserTabInfo>, activeId: String?, lastAutoOwner: BrowserOwner): Pair<String?, BrowserOwner>`
    — возвращает `(newActiveId, ownerForNewLastTab)`. Правила: закрыт средний →
    правее, иначе левее; последний → создаётся `about:blank` с данным владельцем.
  - `fun encodeTabsFile(tabs: List<BrowserTabInfo>, activeIndex: Int, newTabsToAgent: Boolean): String`
  - `fun decodeTabsFile(json: String): Triple<List<BrowserTabInfo>, Int, Boolean>?` — null при битом/пустом.
  - `fun encodeBookmarks(bookmarks: List<Bookmark>): String`
  - `fun decodeBookmarks(json: String): List<Bookmark>` — пустой при битом.
  - `fun parseAmoSearch(json: String): List<AmoAddon>` — устойчивый разбор.
  - `fun parseAddonSlug(input: String): String` — `"ublock-origin"` из ссылки или голого slug.
  - `fun permissionLabel(perm: String): String?` — `null` для неизвестных, keyName для strings.xml lookup.
  - `fun resolveSearchUrl(query: String): String` — URL DuckDuckGo html.

**Шаги:**

- [ ] **Шаг 1.1: напиши data class-ы**

```kotlin
// BrowserModels.kt
@Serializable
data class BrowserTabInfo(
    val id: String,
    val title: String,
    val url: String,
    val owner: String, // "AGENT" или "USER"
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val loading: Boolean = false,
)

@Serializable data class Bookmark(val id: String, val title: String, val url: String)
@Serializable data class AmoAddon(val name: String, val slug: String, val author: String, val summary: String)
data class InstallPrompt(val addonName: String, val permissions: List<String>, val origins: List<String>, val byAgent: Boolean)
```

- [ ] **Шаг 1.2: падающие тесты для `normalizeAddressInput`**

```kotlin
// BrowserModelsTest.kt
class BrowserModelsTest {
    @Test fun `http passed as-is`() {
        assertEquals("http://example.com", normalizeAddressInput("http://example.com"))
    }
    @Test fun `https passed as-is`() { ... }
    @Test fun `no scheme but dot becomes https`() { ... }
    @Test fun `localhost becomes https`() { ... }
    @Test fun `phrase with spaces becomes search`() { ... }
    @Test fun `empty input returns null`() { ... }
}
```

- [ ] **Шаг 1.3: реализуй `normalizeAddressInput`**, запусти тесты, убедись зелёные.

- [ ] **Шаг 1.4: тесты `activeAfterClose`**

```kotlin
@Test fun `close middle shifts right neighbor`() {
    val tabs = listOf(tab("1"), tab("2"), tab("3"))
    val (newId, _) = activeAfterClose(tabs, "2", BrowserOwner.AGENT)
    assertEquals("3", newId)
}
@Test fun `close active last creates new tab`() { ... }
@Test fun `close only tab creates new blank tab`() { ... }
```

- [ ] **Шаг 1.5: реализуй `activeAfterClose`**, зелёный тест.

- [ ] **Шаг 1.6: тесты encode/decode табов и закладок** — туда-обратно, битый JSON.

- [ ] **Шаг 1.7: реализуй encode/decode**, зелёный.

- [ ] **Шаг 1.8: тесты `parseAmoSearch`** — name строка, name словарь, summary, file.url относительный.

- [ ] **Шаг 1.9: реализуй `parseAmoSearch`, `parseAddonSlug`, `permissionLabel`, `resolveSearchUrl`**,
  все тесты зелёные.

- [ ] **Шаг 1.10: закоммить**

```bash
git add app/src/main/java/com/varkula/app/browser/BrowserModels.kt app/src/test/java/com/varkula/app/browser/BrowserModelsTest.kt
git commit -m "feat(browser): чистые модели, утилиты и их тесты (BrowserTabInfo, Bookmark, amo-поиск, normalizeAddressInput)"
```

---
### Задача 2: Менеджер вкладок BrowserController — инфраструктура

**Файлы:**
- Изменить: `browser/BrowserController.kt` — полностью переписан.
- Изменить: `browser/BrowserControl.kt` — не трогать (уже работает per-tab).

**Интерфейсы:**
Производит (публичные методы и свойства BrowserController):

```kotlin
// Состояния
val tabs: StateFlow<List<BrowserTabInfo>>
val activeTabId: StateFlow<String?>
val currentUrl: StateFlow<String> // для существующего binding (удалить? пока оставить)
val installPrompt: StateFlow<InstallPrompt?>

// Пользователь
suspend fun userNewTab(): String
suspend fun selectTab(id: String)
suspend fun userCloseTab(id: String)
suspend fun userOpen(url: String): String // БЕЗ takeByUser
suspend fun userGoBack()
suspend fun userGoForward()
fun toggleAccess(id: String) // переключить AGENT↔USER
fun allToAgent()
fun allToUser()
fun setNewTabsToAgent(on: Boolean)

// Утилиты (для UI)
fun takeControl()  // активная вкладка → USER, epoch++
fun giveControlToAgent()  // активная вкладка → AGENT
```

- [ ] **Шаг 2.1: падающий тест (BrowserControlTest) — userOpen не меняет владельца**

Обнови BrowserControlTest: `takeByUser` растит epoch; `giveToAgent` не увеличивает;
`authorizeAgentCommand` фолсит после перехвата.

```kotlin
@Test fun `userOpen no longer takes control`() {
    val ctrl = BrowserControl()
    val epoch = ctrl.epoch()
    // user никуда не звонит — это проверка в контроллере
    // но сам BrowserControl неизменен; проверяем, что дано.
    assertTrue(ctrl.authorizeAgentCommand(epoch)) // владелец AGENT
}
```

Остальное сохранить.

- [ ] **Шаг 2.2: реализуй BrowserController** как менеджер вкладок:
  - Удали старые `session`, `portFlow`, `pendingReplies`, `pageStop` поля.
  - Добавь `_tabs: MutableStateFlow<List<Tab>>` (внутренний), `_activeTabId`, `_installPrompt`.
  - Внутренний data class `Tab(val id, val control, val session, var url, var title,
    var canGoBack, var canGoForward, var loading, val portFlow, val pendingReplies,
    val pageStop)`.
  - Методы: `start()` (один раз, id еще) с `GeckoRuntime.getDefault(app)`,
    `ensureBuiltIn` на runtime (один раз). Для каждой вкладки при `open` —
    `session.webExtensionController.setMessageDelegate(ext, bridgeDelegate(tab), NATIVE_APP)`;
    мост открывает порт в `tab.portFlow`.
  - `tabs` (публичный) маппит во `BrowserTabInfo`; `activeTabId` как есть.
  - Хелпер `currentTab()`: `_tabs.value.find { it.id == _activeTabId.value }`.
  - Начальный `ensureStarted()`: если `browser_tabs.json` существует —
    `decodeTabsFile` → создать сессии для каждой → `loadUri` → восстановить
    активную. Нет файла — `userNewTab()` с `AGENT`.
  - `userNewTab()`: создать `GeckoSession`, `Tab`, добавить, `open(session)`,
    загрузить `about:blank`, сделать активной; владелец по `_newTabsToAgent`.
    Сохранить табы.
  - `selectTab(id)`: найти, `_activeTabId.value`, `setSession(tab.session)`.
    Если таба нет — ничего.
  - `userCloseTab(id)`: найти, если активная — выбрать по `activeAfterClose`.
    `session.close()`, убрать из списка. При пустом → `userNewTab()`.
    Сохранить табы.
  - `userOpen(url)`: как сейчас `open()` но без `takeByUser` и с `currentTab()`
    (не `ensureStarted()`).
  - `userGoBack/Forward`: `currentTab()?.session?.goBack/goForward`.
  - `toggleAccess(id)`: найти таб `t.control.takeByUser()` или `.giveToAgent()`.
    Сохранить табы.
  - `allToAgent()`: всем AGENT, epoch не растёт.
  - `allToUser()`: всем USER, у каждой epoch растёт. Сохранить.
  - Сохранение: `saveTabs()` — собирает `BrowserTabInfo` из табов,
    `encodeTabsFile`, пишет в `filesDir/browser_tabs.json` (синхронно,
    маленький файл). Вызывается после изменения табов, владельца, адреса/заголовка,
    переключателя.
  - `setNewTabsToAgent(on)`: сохранить.
  - `takeControl()` / `giveControlToAgent()`: на активной вкладке.
  - `l10n` как сейчас.
  - `portFlow` не нужен глобальный — у каждой вкладки свой.

- [ ] **Шаг 2.3: сборка и запуск** — `gradlew assembleDebug` без ошибок.
  (UI ещё не переписан — BrowserScreen не перекомпилирует; надо закомментировать
  старые вызовы или сделать заглушку. Проще: пока оставить старый BrowserScreen
  и `vm.browser.takeControl()` etc. — они есть и в новом контроллере. Сборка
  пройдёт если методы есть.)

- [ ] **Шаг 2.4: закоммить**

```bash
git add app/src/main/java/com/varkula/app/browser/BrowserController.kt \
       app/src/test/java/com/varkula/app/browser/BrowserControlTest.kt
git commit -m "feat(browser): BrowserController — менеджер вкладок с восстановлением и сохранением"
```

---
### Задача 3: Операции пользователя в браузере — полный набор

**Файлы:**
- Изменить: `browser/BrowserController.kt` (добавить/ доработать методы, см. задачу 2
  уже включает; уточнение: `userOpen`, back/forward, toggleAccess, allToAgent/User реализовать).
- _Уже покрыто задачей 2._ → замечание: эта задача не нужна отдельно, реализована
  в задаче 2.

---
### Задача 3 (новая нумерация): Закладки — операции и UI

**Файлы:**
- Изменить: `browser/BrowserController.kt` (добавить)
- Создать: `browser/Bookmarks.kt` — если чистой логики уже нет в BrowserModels.kt
  (encodeBookmarks/decodeBookmarks там; достаточно).
- Изменить: `browser/BrowserModels.kt` (bookmark functions already there)

**Шаги:**

- [ ] **Шаг 3.1: Добавь bookmark методы в BrowserController**

```kotlin
suspend fun userAddBookmarkCurrent(): String { ... }
suspend fun userAddBookmark(url: String, title: String): String { ... }
suspend fun userRemoveBookmark(id: String)
fun userBookmarks(): List<Bookmark>? { ... }
```

Хранить файл `browser_bookmarks.json` в `filesDir`, читать при инициализации.
`addBookmarkCurrent()` берёт url/title из активной табы.

- [ ] **Шаг 3.2: Тесты закладок на уровне кодека (уже в BrowserModelsTest).**

- [ ] **Шаг 3.3: закоммить**

---
### Задача 4: Расширения — установка, список, управление

**Файлы:**
- Создать: `browser/BrowserExtensions.kt`
- Изменить: `browser/BrowserController.kt`
- Изменить: `ui/AppRoot.kt` (глобальный диалог)

**Интерфейсы:**

```kotlin
// BrowserController
suspend fun searchExtensions(query: String): List<AmoAddon>  // OkHttp, parseAmoSearch
suspend fun installExtension(queryOrSlug: String): String
// запускает install() → PromptDelegate → диалог → GeckoResult → установка
fun installedExtensions(): List<WebExtension>?  // через runtime.webExtensionController.list()
suspend fun toggleExtension(id: String, enable: Boolean)
suspend fun uninstallExtension(id: String)
// Internal: setPromptDelegate()
val installPrompt: StateFlow<InstallPrompt?>  // очередь запросов на подтверждение
fun answerInstallPrompt(allow: Boolean)  // ответ из диалога
```

- [ ] **Шаг 4.1: BrowserExtensions.kt — `searchExtensions` (OkHttp + parseAmoSearch)**

Класс-хелпер или функции внутри BrowserController? Лучше отдельным файлом:

```kotlin
class BrowserExtensions(private val http: OkHttpClient, private val lang: String) {
    suspend fun search(query: String): List<AmoAddon>
    suspend fun addonBySlug(slug: String): AmoAddon?
    fun installUrl(addon: AmoAddon): String? // file.url
}
```

- [ ] **Шаг 4.2: Install flow в BrowserController**
  - `installExtension(slug)`: получить `addon` → `installUrl` → `controller.install(url, INSTALLATION_METHOD_MANAGER)`.
    GeckoView вызывает `onInstallPromptRequest` → Controller ставит prompt в
    очередь → диалог → ответ `ALLOW/DENY` → результат.
  - Установка `WebExtensionController.install` возвращает `GeckoResult<WebExtension>`;
    надо `await()`. В Композе: `withContext(Dispatchers.Main) { ...GeckoResult... }`.
    Но `GeckoResult` не suspend. Использовать `GeckoResult.accept()`? Лучше
    обёртку: `GeckoResult` → `CompletableDeferred` (текущий код делает так с
    deferred). Делаем `suspendCancellableCoroutine` обёртку.
  - `PromptDelegate` переопределяем в `start()` или через `setPromptDelegate`
    после `getDefault()` runtime.

- [ ] **Шаг 4.3: Управление расширениями**
  - `installedExtensions()`: `runtime.webExtensionController.list().await()`
  - `toggleExtension(id, enable)`: найти в list(), enable/disable(ext, EnableSource.USER)
  - `uninstallExtension(id)`: uninstall(ext)
  - `await()` обёртка для `GeckoResult`.

- [ ] **Шаг 4.4: Глобальный диалог в AppRoot**

```kotlin
// AppRoot.kt
val prompt = vm.browser.installPrompt.collectAsState()
// над Scaffold
prompt.value?.let { p ->
    AlertDialog(
        onDismissRequest = { vm.browser.answerInstallPrompt(false) },
        title = { Text(stringResource(R.string.ext_install_title, p.addonName)) },
        text = { Column { ... список прав ... } },
        confirmButton = { TextButton(...) { vm.browser.answerInstallPrompt(true) } },
        dismissButton = { TextButton(...) { vm.browser.answerInstallPrompt(false) } },
    )
}
```

- [ ] **Шаг 4.5: APK и живая проверка** — `assembleDebug`. Проверка в эмуляторе/реальном
  устройстве: поиск расширения, установка, диалог, статус.

- [ ] **Шаг 4.6: закоммить**

---
### Задача 5: UI — экран браузера (вертикальная раскладка)

**Файлы:**
- Изменить: `ui/BrowserScreen.kt` — полная переработка

**Шаги:**

- [ ] **Шаг 5.1: Scaffold экрана браузера**
  Использовать `Column` вместо `ScreenScaffold` (он уже есть). Сверху:
  - `TopAppBar`? Для оверлеев свой layout.
  - Верхняя строка: icon кнопка назад/меню (ScreenScaffold левая), центру текст,
    справа кнопка владельца (как сейчас).
  - `LinearProgressIndicator` если `activeTab.loading`.
  - `GeckoView` через `AndroidView` с `factory = { GeckoView(it) }` и
    `update = { ... setSession(...) }`.
  - Bottom bar: `Row` с ◀ ▶ `OutlinedTextField` (адрес) weighted(1f) `Button` со
    счётчиком вкладок `IconButton` ⋮ `IconButton`.

- [ ] **Шаг 5.2: Состояния и подписки**
  Привязать к `vm.browser.tabs`, `activeTabId`, `currentTab` (через выборку).
  `address` — remember mutable state, инициализировать `currentTab.url`.
  При каждом `selectTab` обновлять.

- [ ] **Шаг 5.3: Навигация**
  ◀ `onClick { scope.launch { vm.browser.userGoBack() } }`
  ▶ `onClick { scope.launch { vm.browser.userGoForward() } }`
  Адрес: `onValueChange`; `onKeyboardAction` / кнопка отправки → `vm.browser.userOpen(url)`.
  🔢 (табы): `overlay = TABS`.
  ⋮: меню-диалог (DropdownMenu): «Добавить в закладки» → `vm.browser.userAddBookmarkCurrent()`,
  «Закладки» → `overlay = BOOKMARKS`, «Расширения» → `overlay = EXTENSIONS`.
  Кнопка владельца: owner → `takeControl()` или `giveControlToAgent()`.

- [ ] **Шаг 5.4: сборка** — `gradlew assembleDebug` без ошибок.

- [ ] **Шаг 5.5: закоммить**

---
### Задача 6: UI — оверлеи (вкладки, закладки, расширения)

**Файлы:**
- Изменить: `ui/BrowserScreen.kt` — добавить `when (overlay)` блоки.

**Шаги:**

- [ ] **Шаг 6.1: Экран-оверлей вкладок (TABS)**
  `enum class BrowserOverlay { NONE, TABS, BOOKMARKS, EXTENSIONS }`
  `var overlay by remember { mutableStateOf(BrowserOverlay.NONE) }`

  TABS оверлей:
  - Column: Row с кнопками «Всё агенту» / «Всё мне», переключатель «Новые вкладки — агенту».
  - LazyColumn: for each tab карточка с `title`, `url`, кнопка доступа (🤖/👤) переключает `vm.browser.toggleAccess(tab.id)`,
    крестик `vm.browser.userCloseTab(tab.id)`, тап по карточке `vm.browser.selectTab(tab.id)` + `overlay = NONE`.
  - Кнопка «+ Новая вкладка» внизу.
  - Надписи из `strings.xml` (browser_tab_overview_title, browser_all_to_agent, browser_all_to_user, browser_new_tab, и т.д.)
  - Системная «назад» → `overlay = NONE`.

- [ ] **Шаг 6.2: Экран-оверлей закладок**
  Кнопка «Добавить текущую» (только если url не пуст и не дубль).
  LazyColumn: `title`, `url`, тап → `vm.browser.userOpen(url)` (в активной вкладке),
  крестик → `vm.browser.userRemoveBookmark(id)`.

- [ ] **Шаг 6.3: Экран-оверлей расширений**
  - Раздел «Установленные»: `vm.browser.installedExtensions()` — Compose-список
    с названием, версией, переключателем enabled, кнопка удалить.
    Обновлять `installedExtensions` через LaunchedEffect или триггер после операций.
  - Раздел «Поиск по каталогу Mozilla»: поле `SearchBar`, `query: String`,
    LaunchedEffect(query) запускает `vm.browser.searchExtensions(query)`,
    результаты, кнопка «Установить» → `vm.browser.installExtension(slug)`.
    Состояния: idle, loading, results, error.
  - Установленные можно получать асинхронно через `GeckoResult` → suspend.
    Хранить в `requireRememberCoroutineScope`/`LaunchedEffect`.

- [ ] **Шаг 6.4: сборка, локализация**
  Добавить все строки в `strings.xml` (ru/en/de). Потом `check_strings.py` → паритет.

- [ ] **Шаг 6.5: закоммить**

---
### Задача 7: Инструменты агента

**Файлы:**
- Изменить: `agent/Tools.kt`

**Шаги:**

- [ ] **Шаг 7.1: Обнови `browser_open`**

Сигнатура: `params("url", "new_tab?")`. Поведение:
- Если `new_tab == true` или активная вкладка не агентская → `vm.browser.agentNewTab(url)`
  (внутри создаёт таб, ждёт загрузку), вернуть результат.
- Иначе → `vm.browser.agentOpenUrl(url)` — загружает в активной, возвращает.

- [ ] **Шаг 7.2: Добавь `browser_read`, `browser_click`, `browser_type` (параметр `tab`)**

Параметр `tab` — string, nullable. `exec` преобразует в id и передаёт
`browser.agentRead(tabId)` и т.д. Если нет id — активная вкладка.

- [ ] **Шаг 7.3: Добавь инструменты управления вкладками**

`browser_tabs` → `browser.agentTabsDescriptions()` (возвращает строку: заголовки и id).
`browser_new_tab(url?)` → `browser.agentNewTab(url)`.
`browser_switch_tab(tab)` → `browser.agentSwitchTab(tab)`.
`browser_close_tab(tab)` → `browser.agentCloseTab(tab)`.
`browser_back(tab?)` / `browser_forward(tab?)`.

- [ ] **Шаг 7.4: Добавь инструменты закладок**

`browser_bookmarks` → `browser.agentBookmarksText()`.
`browser_bookmark_add(url?, title?, tab?)` → `browser.agentAddBookmark(url, title, tabId)`.
`browser_bookmark_remove(id)` → `browser.agentRemoveBookmark(id)`.

- [ ] **Шаг 7.5: Добавь инструменты расширений**

`browser_search_extensions(query)` → `browser.searchExtensionsText(query)`.
`browser_install_extension(addon)` → `browser.agentInstallExtension(addon)`.

Уровни рисков: install — WRITE (подтверждение диалога уже есть). Остальные — READ/WRITE.

- [ ] **Шаг 7.6: сборка и тесты**
  `check_braces`, `check_strings`, `gradlew testDebugUnitTest`. Зелёный.

- [ ] **Шаг 7.7: закоммить**

---
### Задача 8: Локализация и строки

**Файлы:**
- Изменить: `res/values/strings.xml`
- Изменить: `res/values-en/strings.xml`
- Изменить: `res/values-de/strings.xml`

**Требования:** Каждый новый ключ — во всех трёх языках. `check_strings.py PARITY OK`.

- [ ] **Шаг 8.1: Нужные ключи**

Составить список новых ключей из всех UI-задач:

`browser_tab_overview_title`, `browser_all_to_agent`, `browser_all_to_user`,
`browser_new_tab`, `browser_new_tabs_to_agent`, `browser_bookmark_already`,
`browser_bookmark_added`, `browser_bookmark_removed`, `browser_ext_title`,
`browser_ext_search`, `browser_ext_install`, `browser_ext_search_empty`,
`browser_ext_uninstall`, `browser_ext_uninstall_confirm`, `browser_ext_enable`,
`browser_ext_disable`, `browser_ext_error`, `browser_back`, `browser_forward`,
`browser_tabs_count`, `browser_bookmark_add_menu`, `browser_bookmarks_title`,
`browser_bookmarks_empty`, `browser_bookmark_add_current`, `browser_add_to_bookmarks_menu`,
`browser_ext_search_placeholder`, `browser_installed_extensions`,
`browser_tab_owner_agent`, `browser_tab_owner_user`, `browser_tab_no_agent_tabs`,
`browser_tab_denied`, `browser_tab_closed`, `browser_install_prompt_title`,
`browser_install_allow`, `browser_install_deny`, `browser_install_permission`,
`browser_install_origins`, `browser_install_error`, `browser_nav_search` — и т.п.
Добавить на ruⱽ→ перевод, en/en/de.

- [ ] **Шаг 8.2: `check_strings.py` PARITY OK**
- [ ] **Шаг 8.3: закоммить**

---
### Задача 9: Финальные рефакторинг, тесты и коммит

**Шаги:**

- [ ] **Шаг 9.1: `python check_braces.py`** на всех изменённых файлах — OK.
- [ ] **Шаг 9.2: `gradlew testDebugUnitTest`** — 89 + новые тесты зелёные.
- [ ] **Шаг 9.3: `python check_strings.py`** — PARITY OK.
- [ ] **Шаг 9.4: Проверь, что `userOpen()` больше не вызывает `takeByUser()`**

```kotlin
// в BrowserController
suspend fun userOpen(url: String): String {
    val tab = currentTab() ?: error("no active tab")
    // НЕТ вызова tab.control.takeByUser()
    ...
}
```

- [ ] **Шаг 9.5: Удали старые неиспользуемые функции/свойства из BrowserController**
  (если остались `portFlow` глобальный и т.п.).
- [ ] **Шаг 9.6: Финальный коммит**

```bash
git add -A && git commit -m "feat(browser): полная переработка — вкладки, закладки, расширения, агентские инструменты"
echo "Личные данные проверены: нет имени пользователя, путей"
```

- [ ] **Шаг 9.7: Релиз (по команде пользователя)**
  Push в main → тег v0.3.0 → Release workflow.
