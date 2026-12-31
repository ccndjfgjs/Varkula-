package com.varkula.app.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.varkula.app.R
import com.varkula.app.model.normalizeHexColor
import com.varkula.app.model.parseHexColor

/** Выбор цвета для конструктора темы: насыщенность/яркость, тон и поле HEX. */
@Composable
fun ColorPickerDialog(initialHex: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val start = parseHexColor(initialHex) ?: 0xFF000000L
    val hsv = remember { FloatArray(3).also { AndroidColor.colorToHSV(start.toInt(), it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var sat by remember { mutableFloatStateOf(hsv[1]) }
    var value by remember { mutableFloatStateOf(hsv[2]) }
    var hexInput by remember { mutableStateOf(normalizeHexColor(initialHex) ?: "#000000") }
    // Пока человек печатает HEX с клавиатурой, поле насыщенности и полоса тона прячутся:
    // так диалог целиком помещается над клавиатурой, кнопки остаются видны.
    var hexFocused by remember { mutableStateOf(false) }

    val titleFocus = remember { FocusRequester() }

    fun currentHex(h: Float = hue, s: Float = sat, v: Float = value): String =
        "#%06X".format(0xFFFFFF and AndroidColor.HSVToColor(floatArrayOf(h, s, v)))

    fun applyHsv(newHue: Float, newSat: Float, newValue: Float) {
        hue = newHue
        sat = newSat
        value = newValue
        // Пока человек тянет пальцем, поле HEX показывает актуальный цвет.
        hexInput = currentHex(newHue, newSat, newValue)
    }

    Dialog(
        onDismissRequest = onDismiss,
        // Своя раскладка: диалог ужимается над клавиатурой и прокручивается, кнопки не прячутся.
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Фокус и клавиатура — СВОИ у окна диалога, поэтому берём их здесь, внутри Dialog:
        // снаружи LocalFocusManager указывает на окно экрана и с полем в диалоге не работает.
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        // Клавиатура не открывается сама: начальный фокус забирает заголовок, а не поле HEX.
        // Иначе окно при открытии фокусирует первое поле ввода и сразу выкатывает клавиатуру.
        LaunchedEffect(Unit) {
            runCatching { titleFocus.requestFocus() }
            keyboard?.hide()
        }
        // Верх закреплён: когда поле HEX в фокусе и блоки выбора прячутся, поле не уезжает из-под пальца,
        // поэтому первое же касание открывает клавиатуру, а кнопки остаются над ней.
        Box(
            Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp).padding(top = 72.dp, bottom = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
            ) {
                Column(
                    Modifier
                        .verticalScroll(rememberScrollState())
                        // Тап по пустому месту или заголовку снимает фокус с поля HEX:
                        // клавиатура убирается, и снова видны поле насыщенности и полоса тона.
                        .pointerInput(Unit) {
                            detectTapGestures {
                                focusManager.clearFocus()
                                keyboard?.hide()
                            }
                        }
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        stringResource(R.string.theme_pick_color),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.focusRequester(titleFocus).focusable(),
                    )
                    // Текущий цвет и HEX.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(hexToColor(hexInput, 0xFF000000))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp)),
                        )
                        Spacer(Modifier.width(10.dp))
                        OutlinedTextField(
                            value = hexInput,
                            onValueChange = { text ->
                                hexInput = text
                                normalizeHexColor(text)?.let { norm ->
                                    val arr = FloatArray(3)
                                    AndroidColor.colorToHSV((parseHexColor(norm) ?: 0xFF000000L).toInt(), arr)
                                    hue = arr[0]
                                    sat = arr[1]
                                    value = arr[2]
                                }
                            },
                            label = { Text("HEX") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                            }),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.weight(1f).onFocusChanged { hexFocused = it.isFocused },
                        )
                    }

                    if (!hexFocused) {
                        // Поле насыщенности и яркости: белый → чистый тон, сверху вниз → чёрный.
                        val hueColor = Color(0xFF000000L or (0xFFFFFFL and AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)).toLong()))
                        val svShape = RoundedCornerShape(12.dp)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(svShape)
                                .dragPick { fx, fy -> applyHsv(hue, fx, 1f - fy) },
                        ) {
                            Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                                drawRect(brush = Brush.horizontalGradient(listOf(Color.White, hueColor)))
                                drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                                val cx = sat * size.width
                                val cy = (1f - value) * size.height
                                drawCircle(Color.Black.copy(alpha = 0.45f), radius = 10.dp.toPx(), center = Offset(cx, cy), style = Stroke(4.dp.toPx()))
                                drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(cx, cy), style = Stroke(2.dp.toPx()))
                            }
                        }

                        // Полоса тона: красный → жёлтый → зелёный → голубой → синий → пурпурный → красный.
                        val hueStops = listOf(
                            Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF00FFFF),
                            Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .dragPick { fx, _ -> applyHsv(fx * 360f, sat, value) },
                        ) {
                            Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                                drawRect(brush = Brush.horizontalGradient(hueStops))
                                val cx = (hue / 360f) * size.width
                                drawCircle(Color.Black.copy(alpha = 0.4f), radius = 9.dp.toPx(), center = Offset(cx, size.height / 2f), style = Stroke(4.dp.toPx()))
                                drawCircle(Color.White, radius = 8.dp.toPx(), center = Offset(cx, size.height / 2f), style = Stroke(2.dp.toPx()))
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                        TextButton(onClick = {
                            val hex = normalizeHexColor(hexInput) ?: currentHex()
                            onPick(hex)
                        }) { Text(stringResource(R.string.theme_pick_ok)) }
                    }
                }
            }
        }
    }
}

/** Палец ведёт по области: сообщает долю ширины и высоты (0..1) при касании и каждом движении. */
private fun Modifier.dragPick(onPick: (Float, Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown()
        fun report(pos: Offset) {
            val w = size.width.coerceAtLeast(1)
            val h = size.height.coerceAtLeast(1)
            onPick((pos.x / w).coerceIn(0f, 1f), (pos.y / h).coerceIn(0f, 1f))
        }
        report(down.position)
        down.consume()
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) break
            report(change.position)
            change.consume()
        }
    }
}
