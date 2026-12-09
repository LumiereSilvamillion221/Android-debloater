package app.lucid.debloat.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.lucid.debloat.R

object Palette {
    val Abyss = Color(0xFF080B1F)
    val Ultraviolet = Color(0xFF7A5CFF)
    val Lagoon = Color(0xFF23D5D0)
    val Bloom = Color(0xFFFF6B93)
    val Mint = Color(0xFF63F2B4)
    val Citrine = Color(0xFFFFD36B)
    val Ice = Color(0xFFEAF1FF)
    val IceDim = Color(0xB8EAF1FF)
    val IceFaint = Color(0x78EAF1FF)
}

@OptIn(ExperimentalTextApi::class)
val Sora = FontFamily(
    Font(R.font.sora, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.sora, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.sora, FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.sora, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700))),
)

object Type {
    val Display = TextStyle(fontFamily = Sora, fontWeight = FontWeight.SemiBold, fontSize = 30.sp, letterSpacing = (-0.8).sp, color = Palette.Ice)
    val Title = TextStyle(fontFamily = Sora, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-0.3).sp, color = Palette.Ice)
    val Body = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = Palette.Ice)
    val BodyDim = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp, color = Palette.IceDim)
    val Label = TextStyle(fontFamily = Sora, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Palette.Ice)
    val Small = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = Palette.IceDim)
    val Tiny = TextStyle(fontFamily = Sora, fontWeight = FontWeight.Medium, fontSize = 11.sp, color = Palette.IceDim)
    val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Palette.IceFaint)
}

@Composable
fun LucidTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Lagoon,
            secondary = Palette.Ultraviolet,
            background = Palette.Abyss,
            surface = Palette.Abyss,
            onPrimary = Palette.Abyss,
            onBackground = Palette.Ice,
            onSurface = Palette.Ice,
        ),
        content = content,
    )
}
