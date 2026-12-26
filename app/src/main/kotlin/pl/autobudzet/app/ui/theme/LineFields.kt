package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** Podpowiedź w miejscu liczby; jaśniejsza od opisów, żeby nie wyglądała na wpisaną. */
private val hintColor = Color(0xFF8B8397)

/** Kreska pod polem; w tym, w którym się pisze, i w błędnym jest grubsza i czerwona. */
private fun Modifier.underline(marked: Boolean) = drawBehind {
    val thick = (if (marked) 2.5.dp else 1.5.dp).toPx()
    drawRect(if (marked) App.colors.accentInk else App.colors.bar, Offset(0f, size.height - thick), Size(size.width, thick))
}

/**
 * Liczba do wpisania na samej kresce, z jednostką i bez odstępu w tysiącach. Kreska jest tak długa jak liczba, a liczba, która się nie mieści, jest pisana mniejszą czcionką.
 * [modifier] musi dać całe wolne miejsce, na przykład weight albo fillMaxWidth.
 */
@Composable
fun NumberLine(
    /** Pełna nazwa pola dla czytnika ekranu. */
    label: String,
    value: String,
    onChange: (String) -> Unit,
    unit: String,
    modifier: Modifier,
    size: Int = 26,
    minWidth: Dp = 112.dp,
    weight: FontWeight = FontWeight.Normal,
    /** Jednostka tak duża jak liczba. */
    bigUnit: Boolean = false,
    centered: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Decimal,
    /** Wartość policzona przez aplikację, pokazana w pustym polu; wpisanie czegokolwiek ją zastępuje. */
    computed: String? = null,
    /** Podpowiedź na szaro; nie liczy się, dopóki nikt jej nie wpisze. */
    hint: String? = null,
    error: Boolean = false,
    last: Boolean = false,
    focus: FocusRequester = remember { FocusRequester() },
    /** Pole po „Dalej”, gdy ma być inne niż najbliższe. */
    next: FocusRequester? = null,
) {
    // W nazwie warsztatu odstęp między liczbami ma zostać
    val words = keyboard == KeyboardType.Text
    val field = rememberTwoWayText(if (words) value else tight(value), onChange)
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val density = LocalDensity.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val measurer = rememberTextMeasurer()
    var room by remember { mutableIntStateOf(Int.MAX_VALUE) }

    val typed = field.text.toString()
    val shown = typed.ifEmpty { computed?.let(::tight) ?: hint.orEmpty() }
    val number = TextStyle(color = App.colors.ink, fontFamily = Inter, fontWeight = weight, fontSize = size.sp, letterSpacing = (-0.03).em, textAlign = TextAlign.End)
    val suffix = if (unit.isEmpty()) "" else " $unit"
    val beside = if (bigUnit) number else number.copy(color = App.colors.secondary, fontWeight = FontWeight.Normal, fontSize = 15.sp, letterSpacing = 0.em)
    val sides = with(density) { (SIDE * 2).roundToPx() }
    fun needed(scale: Float) = sides + listOf(shown to number, suffix to beside).sumOf { (text, style) -> measurer.measure(text, style.copy(fontSize = style.fontSize * scale), maxLines = 1).size.width }
    // Przy dużej czcionce telefon powiększa małe litery bardziej niż wielkie, więc skali nie da się policzyć od razu
    var shrink = 1f
    while (needed(shrink) > room && shrink > 0.2f) shrink *= 0.95f
    val width = with(density) { needed(shrink).coerceAtMost(room).toDp() }.coerceAtLeast(minWidth)

    Box(
        modifier.onSizeChanged { room = it.width }.pointerInput(focus) {
            detectTapGestures {
                focus.requestFocus()
                // Gdy pole było już wybrane, a klawiatura schowana, sam wybór by jej nie pokazał
                keyboardController?.show()
            }
        },
        if (centered) Alignment.Center else Alignment.CenterEnd,
    ) {
        BasicTextField(
            field,
            Modifier.width(width).focusRequester(focus).focusProperties { if (next != null) this.next = next }.semantics { contentDescription = label },
            textStyle = number.copy(fontSize = number.fontSize * shrink), cursorBrush = SolidColor(App.colors.accentInk), lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(if (words) KeyboardCapitalization.Sentences else KeyboardCapitalization.Unspecified, keyboardType = keyboard, imeAction = if (last) ImeAction.Done else ImeAction.Next),
            interactionSource = touches,
            decorator = { input ->
                Row(Modifier.underline(error || focused).padding(start = SIDE, end = SIDE, bottom = 5.dp)) {
                    Box(Modifier.weight(1f).alignByBaseline(), Alignment.CenterEnd) {
                        if (typed.isEmpty() && shown.isNotEmpty()) {
                            Text(shown, style = number.copy(fontSize = number.fontSize * shrink), color = if (computed != null) App.colors.ink else hintColor, maxLines = 1, softWrap = false)
                        }
                        input()
                    }
                    Text(suffix, Modifier.alignByBaseline(), style = beside.copy(fontSize = beside.fontSize * shrink), maxLines = 1, softWrap = false)
                }
            },
        )
    }
}

private val SIDE = 4.dp

/** Opis po lewej, a liczba na kresce po prawej. */
@Composable
fun NumberRow(name: String, trailing: (@Composable () -> Unit)? = null, field: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = if (trailing == null) 10.dp else 0.dp).heightIn(min = 60.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Text(name, color = App.colors.secondary, fontSize = 16.sp, lineHeight = 20.sp)
        field(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Tekst na kresce przez całą szerokość, z opisem nad nim. */
@Composable
fun TextLine(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "", last: Boolean = false) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val style = TextStyle(color = App.colors.ink, fontFamily = Inter, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.02).em)
    BasicTextField(
        rememberTwoWayText(value, onChange), modifier.fillMaxWidth().padding(horizontal = 10.dp).semantics { contentDescription = label },
        textStyle = style, cursorBrush = SolidColor(App.colors.accentInk), lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = if (last) ImeAction.Done else ImeAction.Next),
        interactionSource = touches,
        decorator = { input ->
            Column(Modifier.underline(focused).padding(top = 2.dp, bottom = 11.dp), Arrangement.spacedBy(8.dp)) {
                Text(label, color = App.colors.secondary, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 1)
                Box(Modifier.fillMaxWidth()) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = style, color = App.colors.secondary, maxLines = 1)
                    input()
                }
            }
        },
    )
}

/** Kwadrat do zaznaczenia przed napisem. */
@Composable
fun Tick(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, strong: Boolean = false) {
    Row(
        modifier.toggleable(checked, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 44.dp).padding(end = 10.dp),
        Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
    ) {
        CheckMark(checked, 24.dp)
        Text(
            label, color = if (strong) App.colors.ink else App.colors.secondary, fontSize = if (strong) 16.sp else 15.sp, lineHeight = 20.sp,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
internal fun CheckMark(checked: Boolean, size: Dp) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(size).then(if (checked) Modifier.background(App.colors.accent, shape) else Modifier.border(2.dp, App.colors.secondary, shape)), Alignment.Center,
    ) { if (checked) Icon(AppIcons.Check, contentDescription = null, Modifier.size(size * 0.77f), Color.White) }
}
