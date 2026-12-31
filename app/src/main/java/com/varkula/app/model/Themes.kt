package com.varkula.app.model

import androidx.annotation.StringRes
import com.varkula.app.R
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Цветовая тема приложения. «Светлая» — единственная светлая, остальные тёмные. */
@Serializable
enum class ThemeChoice(
    val isDark: Boolean,
    @StringRes val nameRes: Int,
    @StringRes val descriptionRes: Int,
) {
    BLACK_RED(true, R.string.theme_black_red_name, R.string.theme_black_red_desc),
    DARK(true, R.string.theme_dark_name, R.string.theme_dark_desc),
    BLUE(true, R.string.theme_blue_name, R.string.theme_blue_desc),
    GREEN(true, R.string.theme_green_name, R.string.theme_green_desc),
    PURPLE(true, R.string.theme_purple_name, R.string.theme_purple_desc),
    LIGHT(false, R.string.theme_light_name, R.string.theme_light_desc),
}

/**
 * Какую тему показать прямо сейчас.
 *
 * «Следовать системной теме»: системная светлая → «Светлая», системная тёмная → выбранная
 * тёмная тема (если выбрана «Светлая» — «Чёрно-красная»). Без следования — ровно выбранная.
 */
fun resolveTheme(choice: ThemeChoice, followSystem: Boolean, systemDark: Boolean): ThemeChoice = when {
    !followSystem -> choice
    !systemDark -> ThemeChoice.LIGHT
    choice == ThemeChoice.LIGHT -> ThemeChoice.BLACK_RED
    else -> choice
}

/** Как тема ведёт себя при системной светлой/тёмной: сама по яркости фона или выбранная вручную. */
@Serializable
enum class ThemeKind(@StringRes val labelRes: Int) {
    AUTO(R.string.theme_type_auto),
    DARK(R.string.theme_type_dark),
    LIGHT(R.string.theme_type_light),
}

/** Своя тема: пять задаваемых цветов в формате #RRGGBB, остальные оттенки выводятся из них. */
@Serializable
data class CustomTheme(
    val id: String = newId(),
    val name: String,
    /** Короткое описание (заполняет агент; в конструкторе не редактируется, но сохраняется). */
    val description: String = "",
    val kind: ThemeKind = ThemeKind.AUTO,
    val background: String = "#120C0F",
    val card: String = "#1E1519",
    val accent: String = "#FF8A4C",
    val text: String = "#F8EFEA",
    val muted: String = "#B09B93",
    val createdAt: Long = System.currentTimeMillis(),
)

/** Статус предложения темы от агента: ждёт решения, применено или отклонено. */
@Serializable
enum class ThemeProposalStatus { PENDING, APPLIED, DECLINED }

/** Предложение темы от агента: карточка в чате с пререндером и решением пользователя. */
@Serializable
data class ThemeProposal(
    val id: String = newId(),
    val chatId: String,
    /** id вызова инструмента в сообщении ассистента — по нему карточка находится в ленте. */
    val callId: String,
    val theme: CustomTheme,
    val status: ThemeProposalStatus = ThemeProposalStatus.PENDING,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Пресет цветов в конструкторе: при нажатии подставляются только цвета и тип «Авто». */
data class ThemePreset(val key: String, @StringRes val labelRes: Int, val theme: CustomTheme)

/** Пять готовых наборов цветов из макета. */
fun themePresets(): List<ThemePreset> = listOf(
    ThemePreset(
        "sunset", R.string.theme_preset_sunset,
        CustomTheme(name = "Sunset", background = "#120C0F", card = "#1E1519", accent = "#FF8A4C", text = "#F8EFEA", muted = "#B09B93"),
    ),
    ThemePreset(
        "mint", R.string.theme_preset_mint,
        CustomTheme(name = "Mint", background = "#08110E", card = "#0F1D18", accent = "#4ADE80", text = "#EAF7F0", muted = "#8FB3A4"),
    ),
    ThemePreset(
        "ocean", R.string.theme_preset_ocean,
        CustomTheme(name = "Ocean", background = "#07121C", card = "#0E1E2E", accent = "#38BDF8", text = "#EAF4FF", muted = "#8FA9C4"),
    ),
    ThemePreset(
        "coffee", R.string.theme_preset_coffee,
        CustomTheme(name = "Coffee", background = "#140F0B", card = "#211811", accent = "#C08457", text = "#F7EEE4", muted = "#B3A08C"),
    ),
    ThemePreset(
        "paper", R.string.theme_preset_paper,
        CustomTheme(name = "Paper", background = "#FAF7F2", card = "#FFFFFF", accent = "#E5484D", text = "#1F1B18", muted = "#756E66"),
    ),
)

// ----- Цвета: HEX, смешение, яркость, контраст -----

/** Приводит «#abc», «abc123», « #AABBCC » к «#AABBCC»; null — если это не цвет. */
fun normalizeHexColor(input: String): String? {
    var v = input.trim()
    if (v.startsWith("#")) v = v.substring(1)
    if (v.length == 3 && v.all { it.digitToIntOrNull(16) != null }) {
        return "#" + v.map { "$it$it" }.joinToString("").uppercase()
    }
    if (v.length == 6 && v.all { it.digitToIntOrNull(16) != null }) return "#" + v.uppercase()
    return null
}

/** Цвет как ARGB (0xFFRRGGBB); null — если строка не цвет. */
fun parseHexColor(hex: String): Long? {
    val n = normalizeHexColor(hex) ?: return null
    return 0xFF000000L or n.substring(1).toLong(16)
}

/** Смешивает два цвета: t = 0 → a, t = 1 → b. */
fun mixHex(a: String, b: String, t: Float): String {
    val ca = parseHexColor(a) ?: 0xFF000000L
    val cb = parseHexColor(b) ?: 0xFFFFFFFFL
    fun channel(shift: Int): Int {
        val x = ((ca shr shift) and 0xFF).toDouble()
        val y = ((cb shr shift) and 0xFF).toDouble()
        return (x + (y - x) * t).roundToInt().coerceIn(0, 255)
    }
    return "#%02X%02X%02X".format(channel(16), channel(8), channel(0))
}

/** Относительная яркость по WCAG (0 — чёрный, 1 — белый). */
fun relativeLuminance(hex: String): Double {
    val c = parseHexColor(hex) ?: 0xFF000000L
    fun lin(shift: Int): Double {
        val v = ((c shr shift) and 0xFF) / 255.0
        return if (v <= 0.03928) v / 12.92 else Math.pow((v + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * lin(16) + 0.7152 * lin(8) + 0.0722 * lin(0)
}

/** Контраст двух цветов по WCAG (от 1:1 до 21:1). */
fun contrastRatio(a: String, b: String): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
}

/** Достаточен ли контраст текста на фоне для обычного чтения (WCAG AA). */
fun hasReadableContrast(text: String, background: String): Boolean = contrastRatio(text, background) >= 4.5

/** «Авто»: тёмный ли фон по яркости. */
fun isDarkBackground(hex: String): Boolean = relativeLuminance(hex) < 0.4

/** Тёмная ли тема с учётом её типа: AUTO — по яркости фона, DARK/LIGHT — как выбрано. */
fun customThemeIsDark(theme: CustomTheme): Boolean = when (theme.kind) {
    ThemeKind.AUTO -> isDarkBackground(theme.background)
    ThemeKind.DARK -> true
    ThemeKind.LIGHT -> false
}

/** Все оттенки темы, выведенные из пяти заданных цветов. */
data class ThemePalette(
    val background: String,
    val surface: String,
    val card: String,
    val field: String,
    val line: String,
    val outline: String,
    val accent: String,
    val accentBright: String,
    val soft: String,
    val softStrong: String,
    val text: String,
    val muted: String,
    /** Цвет текста на акценте: белый или чёрный — что контрастнее. */
    val onAccent: String,
    val success: String,
    val isDark: Boolean,
)

/** Выводит палитру из пяти цветов своей темы (формулы — как в макете конструктора). */
fun themePalette(theme: CustomTheme): ThemePalette {
    val dark = customThemeIsDark(theme)
    val bg = normalizeHexColor(theme.background) ?: "#000000"
    val card = normalizeHexColor(theme.card) ?: "#1A1A1A"
    val accent = normalizeHexColor(theme.accent) ?: "#808080"
    val text = normalizeHexColor(theme.text) ?: "#FFFFFF"
    val muted = normalizeHexColor(theme.muted) ?: "#999999"
    val accentBright = if (dark) mixHex(accent, "#FFFFFF", 0.30f) else mixHex(accent, "#000000", 0.22f)
    val onAccent = if (contrastRatio(accent, "#FFFFFF") >= contrastRatio(accent, "#000000")) "#FFFFFF" else "#000000"
    return ThemePalette(
        background = bg,
        surface = mixHex(bg, card, 0.67f),
        card = card,
        field = mixHex(card, text, if (dark) 0.05f else 0.04f),
        line = mixHex(bg, text, if (dark) 0.14f else 0.12f),
        outline = mixHex(bg, text, if (dark) 0.22f else 0.18f),
        accent = accent,
        accentBright = accentBright,
        soft = mixHex(bg, accent, if (dark) 0.14f else 0.12f),
        softStrong = mixHex(card, accent, if (dark) 0.30f else 0.24f),
        text = text,
        muted = muted,
        onAccent = onAccent,
        success = if (dark) "#3FB950" else "#1F883D",
        isDark = dark,
    )
}

// ----- Какая тема активна сейчас -----

/** Активная тема: встроенная или своя. */
sealed interface ActiveTheme {
    data class BuiltIn(val choice: ThemeChoice) : ActiveTheme
    data class Custom(val theme: CustomTheme) : ActiveTheme
}

/** Своя тема, выбранная пользователем (если она ещё существует). */
fun activeCustomTheme(settings: Settings): CustomTheme? =
    settings.activeCustomThemeId?.let { id -> settings.customThemes.firstOrNull { it.id == id } }

/**
 * Какую тему показать сейчас с учётом своей темы и следования системе.
 * Своя тема без следования → она сама; при следовании система светлая → встроенная «Светлая»,
 * система тёмная → своя, если она тёмная, иначе встроенная «Чёрно-красная».
 */
fun resolveActiveTheme(
    choice: ThemeChoice,
    customTheme: CustomTheme?,
    followSystem: Boolean,
    systemDark: Boolean,
): ActiveTheme {
    if (customTheme == null) return ActiveTheme.BuiltIn(resolveTheme(choice, followSystem, systemDark))
    if (!followSystem) return ActiveTheme.Custom(customTheme)
    if (!systemDark) return ActiveTheme.BuiltIn(ThemeChoice.LIGHT)
    return if (customThemeIsDark(customTheme)) ActiveTheme.Custom(customTheme) else ActiveTheme.BuiltIn(ThemeChoice.BLACK_RED)
}

fun resolveActiveTheme(settings: Settings, systemDark: Boolean): ActiveTheme =
    resolveActiveTheme(settings.theme, activeCustomTheme(settings), settings.followSystemTheme, systemDark)

// ----- Проверка названия -----

enum class ThemeNameError { EMPTY, DUPLICATE }

fun validateThemeName(name: String, existing: List<CustomTheme>, excludeId: String? = null): ThemeNameError? {
    val n = name.trim()
    if (n.isEmpty()) return ThemeNameError.EMPTY
    if (existing.any { it.id != excludeId && it.name.trim().equals(n, ignoreCase = true) }) return ThemeNameError.DUPLICATE
    return null
}

// ----- Изменения настроек: чистые функции (их же зовёт AppViewModel) -----

/** Выбор встроенной темы: применяется сразу, следование системе и своя тема выключаются. */
fun selectBuiltInTheme(settings: Settings, choice: ThemeChoice): Settings =
    settings.copy(theme = choice, activeCustomThemeId = null, followSystemTheme = false)

/** Выбор своей темы: применяется сразу, следование системе выключается. */
fun selectCustomTheme(settings: Settings, themeId: String): Settings =
    if (settings.customThemes.any { it.id == themeId }) {
        settings.copy(activeCustomThemeId = themeId, followSystemTheme = false)
    } else {
        settings
    }

/** Сохраняет свою тему (новую или изменённую) и сразу применяет её. */
fun saveCustomTheme(settings: Settings, theme: CustomTheme): Settings {
    val saved = theme.copy(name = theme.name.trim())
    val list = if (settings.customThemes.any { it.id == saved.id }) {
        settings.customThemes.map { if (it.id == saved.id) saved else it }
    } else {
        settings.customThemes + saved
    }
    return settings.copy(customThemes = list, activeCustomThemeId = saved.id, followSystemTheme = false)
}

/** Удаляет свою тему; если она была выбрана — остаётся прежняя встроенная. */
fun deleteCustomTheme(settings: Settings, themeId: String): Settings = settings.copy(
    customThemes = settings.customThemes.filterNot { it.id == themeId },
    activeCustomThemeId = if (settings.activeCustomThemeId == themeId) null else settings.activeCustomThemeId,
)

/** Тумблер «Следовать системной теме»: включение при выбранной «Светлой» берёт «Чёрно-красную». */
fun toggleFollowSystemTheme(settings: Settings, on: Boolean): Settings =
    if (on && settings.activeCustomThemeId == null && settings.theme == ThemeChoice.LIGHT) {
        settings.copy(theme = ThemeChoice.BLACK_RED, followSystemTheme = true)
    } else {
        settings.copy(followSystemTheme = on)
    }

/** Добавляет предложение темы (повторный вызов с тем же вызовом инструмента заменяет старое). */
fun addThemeProposal(settings: Settings, proposal: ThemeProposal): Settings = settings.copy(
    themeProposals = (settings.themeProposals.filterNot { it.chatId == proposal.chatId && it.callId == proposal.callId } + proposal).takeLast(100),
)

/** «Применить» в карточке агента: тема уходит в «Мои темы» и сразу включается. */
fun applyThemeProposal(settings: Settings, proposalId: String): Settings {
    val p = settings.themeProposals.firstOrNull { it.id == proposalId } ?: return settings
    if (p.status != ThemeProposalStatus.PENDING) return settings
    // Если тема с таким id уже есть (например, старую не удалили), сохраняем под новым id.
    val base = p.theme.copy(name = p.theme.name.trim())
    val saved = if (settings.customThemes.any { it.id == base.id }) base.copy(id = newId()) else base
    return settings.copy(
        customThemes = settings.customThemes + saved,
        activeCustomThemeId = saved.id,
        followSystemTheme = false,
        themeProposals = settings.themeProposals.map { if (it.id == proposalId) it.copy(status = ThemeProposalStatus.APPLIED) else it },
    )
}

/** «Отклонить» в карточке агента: ничего не сохраняется, карточка помечается «Отклонено». */
fun declineThemeProposal(settings: Settings, proposalId: String): Settings = settings.copy(
    themeProposals = settings.themeProposals.map {
        if (it.id == proposalId && it.status == ThemeProposalStatus.PENDING) it.copy(status = ThemeProposalStatus.DECLINED) else it
    },
)

/** При удалении чата его предложения тем больше не нужны. */
fun removeThemeProposalsForChat(settings: Settings, chatId: String): Settings =
    settings.copy(themeProposals = settings.themeProposals.filterNot { it.chatId == chatId })
