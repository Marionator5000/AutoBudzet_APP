package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.insert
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
import androidx.compose.ui.semantics.error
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
import pl.autobudzet.core.Numbers

/** Kreska pod polem: cienka, a grubsza w tym, w którym się pisze, i w błędnym. */
internal fun Modifier.underline(focused: Boolean = false, error: Boolean = false) = drawBehind {
    val thick = (if (focused || error) 2.5.dp else 1.5.dp).toPx()
    drawRect(if (error) App.colors.danger else if (focused) App.colors.ink else App.colors.fieldLine, Offset(0f, size.height - thick), Size(size.width, thick))
}

/** Pokazuje odstęp między tysiącami. Nie ma go w samym polu, więc kursor i poprawianie działają jak zwykle. */
private val Thousands = OutputTransformation {
    val whole = asCharSequence().indexOfFirst { !it.isDigit() }.let { if (it < 0) length else it }
    for (at in whole - 3 downTo 1 step 3) insert(at, " ")
}

private fun spaced(text: String): String {
    val whole = text.takeWhile(Char::isDigit)
    return whole.reversed().chunked(3).joinToString(" ").reversed() + text.drop(whole.length)
}

/** Co jest nie tak w polu, tuż pod jego kreską. */
@Composable
private fun FieldProblem(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(AppIcons.Alert, contentDescription = null, Modifier.size(18.dp), App.colors.danger)
        Text(text, color = App.colors.danger, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    }
}

/**
 * Liczba do wpisania na samej kresce, z jednostką. Kreska jest tak długa jak liczba, a liczba, która się nie mieści, jest pisana mniejszą czcionką.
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
    size: Int = 22,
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
    /** Napis pod błędnym polem; pusty, gdy ekran sam mówi, co jest nie tak. */
    problem: String? = "Popraw liczbę",
    last: Boolean = false,
    /** Odstęp w tysiącach; rok i liczba rat nie mają ani jednostki, ani odstępu. */
    grouped: Boolean = keyboard != KeyboardType.Text && unit.isNotEmpty(),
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
    val shown = if (typed.isEmpty()) computed ?: hint.orEmpty() else if (grouped) spaced(typed) else typed
    val number = TextStyle(color = App.colors.ink, fontFamily = Inter, fontWeight = weight, fontSize = size.sp, letterSpacing = (-0.03).em, textAlign = TextAlign.End)
    // Podpowiedź słowami, na przykład „bez przebiegu”, stoi zamiast całej wartości, razem z jednostką
    val suffix = if (unit.isEmpty() || typed.isEmpty() && computed == null && hint?.any(Char::isLetter) == true) "" else " $unit"
    val beside = if (bigUnit) number else number.copy(color = App.colors.secondary, fontWeight = FontWeight.Normal, fontSize = 15.sp, letterSpacing = 0.em)
    val sides = with(density) { (SIDE * 2).roundToPx() }
    fun needed(scale: Float) = sides + listOf(shown to number, suffix to beside).sumOf { (text, style) -> measurer.measure(text, style.copy(fontSize = style.fontSize * scale), maxLines = 1).size.width }
    // Przy dużej czcionce telefon powiększa małe litery bardziej niż wielkie, więc skali nie da się policzyć od razu
    var shrink = 1f
    while (needed(shrink) > room && shrink > 0.2f) shrink *= 0.95f
    val width = with(density) { needed(shrink).coerceAtMost(room).toDp() }.coerceAtLeast(minWidth)

    Column(modifier, Arrangement.spacedBy(6.dp), if (centered) Alignment.CenterHorizontally else Alignment.End) { Box(
        Modifier.fillMaxWidth().onSizeChanged { room = it.width }.pointerInput(focus) {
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
            Modifier.width(width).focusRequester(focus).focusProperties { if (next != null) this.next = next }.semantics { contentDescription = label; if (error) error(problem ?: "Popraw liczbę") },
            textStyle = number.copy(fontSize = number.fontSize * shrink), cursorBrush = SolidColor(App.colors.ink), lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(if (words) KeyboardCapitalization.Sentences else KeyboardCapitalization.Unspecified, keyboardType = keyboard, imeAction = if (last) ImeAction.Done else ImeAction.Next),
            interactionSource = touches, outputTransformation = if (grouped) Thousands else null,
            decorator = { input ->
                Row(Modifier.underline(focused, error).padding(start = SIDE, end = SIDE, bottom = 5.dp)) {
                    Box(Modifier.weight(1f).alignByBaseline(), Alignment.CenterEnd) {
                        if (typed.isEmpty() && shown.isNotEmpty()) {
                            Text(shown, style = number.copy(fontSize = number.fontSize * shrink), color = if (computed != null) App.colors.ink else App.colors.hint, maxLines = 1, softWrap = false)
                        }
                        input()
                    }
                    Text(suffix, Modifier.alignByBaseline(), style = beside.copy(fontSize = beside.fontSize * shrink), maxLines = 1, softWrap = false)
                }
            },
        )
    }
        if (error && problem != null) FieldProblem(problem)
    }
}

private val SIDE = 4.dp

/** Opis po lewej, a liczba na kresce po prawej. */
@Composable
fun NumberRow(name: String, trailing: (@Composable () -> Unit)? = null, field: @Composable (Modifier) -> Unit) {
    BoxWithConstraints {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            // Przy dużej czcionce długa nazwa zostawia polu prawie połowę wiersza
            Text(name, Modifier.widthIn(max = this@BoxWithConstraints.maxWidth * 0.56f), color = App.colors.secondary, fontSize = 17.sp, lineHeight = 21.sp)
            field(Modifier.weight(1f))
            trailing?.invoke()
        }
    }
}

/** Pole formularza w jednym wierszu. [label] to pełna nazwa dla czytnika ekranu, z jednostką po przecinku, na przykład „Cena auta, zł”. */
@Composable
fun FieldRow(
    label: String, value: String, onChange: (String) -> Unit, keyboard: KeyboardType = KeyboardType.Text, placeholder: String = "", computed: String? = null, error: Boolean = isWrong(value, keyboard), last: Boolean = false,
    grouped: Boolean? = null,
) {
    val unit = label.substringAfterLast(", ", "").takeIf { it in units }.orEmpty()
    NumberRow(label.removeSuffix(", $unit")) {
        NumberLine(
            label, value, onChange, unit, it, minWidth = if (keyboard == KeyboardType.Text) 160.dp else 112.dp, keyboard = keyboard, computed = computed, hint = placeholder.ifEmpty { null },
            error = error, last = last, grouped = grouped ?: (keyboard != KeyboardType.Text && unit.isNotEmpty()),
        )
    }
}

/** Wpisano coś, co nie jest liczbą; puste pole to jeszcze nie błąd. */
private fun isWrong(value: String, keyboard: KeyboardType) = value.isNotBlank() && when (keyboard) {
    KeyboardType.Decimal -> Numbers.parse(value, 3) == null
    KeyboardType.Number -> Numbers.parse(value, 0) == null
    else -> false
}

private val units = setOf("zł", "km", "l", "%")

/** Znak, a obok nazwa tego, o czym jest cały ekran. */
@Composable
fun NameRow(icon: @Composable () -> Unit, label: String, value: String, onChange: (String) -> Unit, placeholder: String = "", last: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        icon()
        TextLine(label, value, onChange, Modifier.weight(1f), placeholder, last, title = true)
    }
}

/** Tekst na kresce przez całą szerokość, z opisem nad nim. [title]: większy i bez opisu, bo wyjaśnia go podpowiedź albo ekran. */
@Composable
fun TextLine(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, placeholder: String = "", last: Boolean = false, title: Boolean = false) {
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val style = TextStyle(color = App.colors.ink, fontFamily = Inter, fontSize = if (title) 26.sp else 22.sp, lineHeight = if (title) 30.sp else 26.sp, letterSpacing = (-0.02).em)
    BasicTextField(
        rememberTwoWayText(value, onChange), modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = style, cursorBrush = SolidColor(App.colors.ink), lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = if (last) ImeAction.Done else ImeAction.Next),
        interactionSource = touches,
        decorator = { input ->
            Column(Modifier.underline(focused).padding(start = if (title) SIDE else 0.dp, top = 2.dp, end = SIDE, bottom = 8.dp), Arrangement.spacedBy(6.dp)) {
                if (!title) Text(label, color = App.colors.secondary, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 1)
                Box(Modifier.fillMaxWidth()) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = style, color = App.colors.hint, maxLines = 1)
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
            label, color = if (strong) App.colors.ink else App.colors.secondary, fontSize = if (strong) 17.sp else 15.sp, lineHeight = if (strong) 21.sp else 20.sp,
            fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
internal fun CheckMark(checked: Boolean, size: Dp) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier.size(size).then(if (checked) Modifier.background(App.colors.accent, shape) else Modifier.border(2.dp, App.colors.secondary, shape)), Alignment.Center,
    ) { if (checked) Icon(AppIcons.Check, contentDescription = null, Modifier.size(size * 0.77f), Color.White) }
}
