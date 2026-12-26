package pl.autobudzet.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.autobudzet.core.BuiltInCategories
import pl.autobudzet.core.Category

/** Kolor kategorii głównej, ten sam na wszystkich ekranach: [back] pod znakiem, [ink] znaku i paska w statystykach. */
data class CategoryLook(val back: Color, val ink: Color) {
    companion object {
        private val other = CategoryLook(Color(0xFFF0ECF4), Color(0xFF625A6E))
        private val byMain = mapOf(
            BuiltInCategories.FUEL to CategoryLook(Color(0xFFFDE3E7), Color(0xFFC81A37)),
            BuiltInCategories.PURCHASE to CategoryLook(Color(0xFFE3E6FB), Color(0xFF3A48A8)),
            BuiltInCategories.INSURANCE to CategoryLook(Color(0xFFDFF2E3), Color(0xFF1F6B36)),
            BuiltInCategories.SERVICE to CategoryLook(Color(0xFFEBE2F7), Color(0xFF5B3A93)),
            BuiltInCategories.TYRES to CategoryLook(Color(0xFFE4E6EA), Color(0xFF3C4654)),
            BuiltInCategories.UPKEEP to CategoryLook(Color(0xFFDCEEFB), Color(0xFF0B5F96)),
            BuiltInCategories.ROADS to CategoryLook(Color(0xFFFDECCD), Color(0xFF8A5200)),
            BuiltInCategories.ACCESSORIES to CategoryLook(Color(0xFFD8F1EF), Color(0xFF0E6560)),
        )

        fun of(mainId: Long?): CategoryLook = byMain[mainId] ?: other
    }
}

/** Nazwa kategorii głównej na pasku w jej kolorze; z [onChange] jest też „Zmień”. Pusty [name] zostawia samo „Zmień”. */
@Composable
fun CategoryBand(name: String, look: CategoryLook, modifier: Modifier = Modifier, onChange: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().clip(AppShape).background(look.back).then(if (onChange != null) Modifier.clickable(onClickLabel = "Zmień kategorię", onClick = onChange) else Modifier)
            .heightIn(min = if (onChange != null) 48.dp else 46.dp).padding(horizontal = CARD_PADDING, vertical = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f), color = look.ink, fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
        if (onChange != null) Text("Zmień", color = App.colors.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Znak w kolorowym kółku. */
@Composable
fun RoundIcon(icon: ImageVector, look: CategoryLook, size: Dp = 46.dp, back: Color = look.back) =
    Box(Modifier.size(size).background(back, CircleShape), Alignment.Center) { Icon(icon, contentDescription = null, Modifier.size(size * 0.54f), look.ink) }

/** [mainId] jest puste, gdy [categoryId] to sama kategoria główna. */
@Composable
fun CategoryIcon(categoryId: Long?, mainId: Long?, size: Dp = 46.dp) = RoundIcon(AppIcons.of(categoryId, mainId), CategoryLook.of(mainId ?: categoryId), size)

@Composable
fun CategoryIcon(category: Category?, size: Dp = 46.dp) = CategoryIcon(category?.id, category?.parentId, size)
