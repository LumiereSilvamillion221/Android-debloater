package app.lucid.debloat.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The glass material: a cool translucent fill, a top-lit sheen, a rim that catches light, and a caustic glow at the lower edge. */
fun Modifier.glass(
    shape: Shape,
    fill: Float = 0.10f,
    tint: Color = Color.White,
    glow: Color = Palette.Lagoon,
    rim: Float = 1f,
): Modifier = this
    .clip(shape)
    .background(Brush.verticalGradient(listOf(tint.copy(alpha = fill * 1.6f), tint.copy(alpha = fill * 0.5f))))
    .drawWithContent {
        drawContent()
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.15f * rim), 0.34f to Color.Transparent))
        drawRect(Brush.verticalGradient(0.72f to Color.Transparent, 1f to glow.copy(alpha = 0.20f * rim)))
        val outline = shape.createOutline(size, layoutDirection, this)
        strokeOutline(
            outline,
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.80f * rim),
                0.30f to Color.White.copy(alpha = 0.14f * rim),
                0.70f to Color.White.copy(alpha = 0.05f * rim),
                1f to glow.copy(alpha = 0.55f * rim),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
            1.6.dp.toPx(),
        )
    }

private fun DrawScope.strokeOutline(outline: Outline, brush: Brush, width: Float) {
    val style = Stroke(width)
    when (outline) {
        is Outline.Rectangle -> drawRect(brush, topLeft = outline.rect.topLeft, size = outline.rect.size, style = style)
        is Outline.Rounded -> {
            val r = outline.roundRect
            drawRoundRect(
                brush,
                topLeft = Offset(r.left, r.top),
                size = Size(r.width, r.height),
                cornerRadius = r.topLeftCornerRadius,
                style = style,
            )
        }
        is Outline.Generic -> drawPath(outline.path, brush, style = style)
    }
}

/** A little spring squish on press, like pressing into liquid. */
fun Modifier.pressable(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.95f else 1f,
        spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "press",
    )
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
}

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    fill: Float = 0.10f,
    tint: Color = Color.White,
    glow: Color = Palette.Lagoon,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.glass(shape, fill, tint, glow), content = content)
}

@Composable
fun LiquidBackground(animated: Boolean, modifier: Modifier = Modifier) {
    val phase = if (animated) {
        rememberInfiniteTransition(label = "bg").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(42_000, easing = LinearEasing), RepeatMode.Restart),
            label = "phase",
        ).value
    } else {
        0.25f
    }
    Canvas(modifier.fillMaxSize().background(Palette.Abyss)) {
        val a = (phase * 2.0 * PI).toFloat()
        val w = size.width
        val h = size.height
        fun blob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(color.copy(alpha = alpha), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                radius = r,
                center = Offset(cx, cy),
            )
        }
        blob(Palette.Ultraviolet, w * (0.18f + 0.12f * sin(a)), h * (0.16f + 0.07f * cos(a)), w * 1.0f, 0.55f)
        blob(Palette.Lagoon, w * (0.90f + 0.08f * cos(a + 1f)), h * (0.46f + 0.09f * sin(a + 2f)), w * 0.85f, 0.34f)
        blob(Palette.Bloom, w * (0.20f + 0.10f * sin(a + 3.4f)), h * (0.88f + 0.05f * cos(a + 1.3f)), w * 0.80f, 0.28f)
        blob(Palette.Ultraviolet, w * (0.75f + 0.08f * sin(a + 4.4f)), h * (0.98f), w * 0.65f, 0.30f)
    }
}

@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    enabled: Boolean = true,
    small: Boolean = false,
) {
    Box(
        modifier
            .alpha(if (enabled) 1f else 0.4f)
            .pressable(enabled, onClick)
            .glass(
                RoundedCornerShape(50),
                fill = if (accent != null) 0.30f else 0.12f,
                tint = accent ?: Color.White,
                glow = accent ?: Palette.Lagoon,
            )
            .padding(horizontal = if (small) 14.dp else 22.dp, vertical = if (small) 8.dp else 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = if (small) Type.Small.copy(color = Palette.Ice) else Type.Label, textAlign = TextAlign.Center)
    }
}

@Composable
fun GlassChip(label: String, count: Int?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .pressable(onClick = onClick)
            .glass(
                RoundedCornerShape(50),
                fill = if (selected) 0.26f else 0.07f,
                tint = if (selected) Palette.Lagoon else Color.White,
                glow = if (selected) Palette.Lagoon else Palette.Ultraviolet,
                rim = if (selected) 1f else 0.7f,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, style = Type.Label.copy(fontSize = 13.sp))
        if (count != null) Text(count.toString(), style = Type.Small.copy(color = if (selected) Palette.Ice else Palette.IceFaint))
    }
}

@Composable
fun GlassSearchField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    Row(
        modifier.glass(RoundedCornerShape(50), fill = 0.08f).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = Palette.IceDim, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = Type.BodyDim)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = Type.Body,
                cursorBrush = SolidColor(Palette.Lagoon),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun GlassField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    Column(modifier) {
        Text(label, style = Type.Small, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
        Box(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp), fill = 0.07f).padding(horizontal = 16.dp, vertical = 13.dp)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = Type.Body,
                cursorBrush = SolidColor(Palette.Lagoon),
                keyboardOptions = keyboardOptions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun GlassSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val x by animateDpAsState(if (checked) 22.dp else 0.dp, spring(dampingRatio = 0.55f, stiffness = 500f), label = "sw")
    Box(
        Modifier
            .pressable { onChange(!checked) }
            .size(width = 54.dp, height = 32.dp)
            .glass(CircleShape, fill = if (checked) 0.34f else 0.08f, tint = if (checked) Palette.Lagoon else Color.White, glow = Palette.Lagoon)
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .offset(x = x)
                .size(24.dp)
                .glass(CircleShape, fill = 0.55f, glow = Palette.Ultraviolet),
        )
    }
}

@Composable
fun Dot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun GlassProgress(fraction: Float, modifier: Modifier = Modifier) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(250), label = "progress")
    Box(modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f))) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(f)
                .clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(Palette.Lagoon, Palette.Ultraviolet))),
        )
    }
}

data class TabSpec(val label: String, val icon: @Composable (Color) -> Unit)

@Composable
fun GlassTabBar(tabs: List<TabSpec>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(68.dp)
            .glass(RoundedCornerShape(50), fill = 0.12f)
            .padding(6.dp),
    ) {
        val itemWidth = maxWidth / tabs.size
        val x by animateDpAsState(itemWidth * selected, spring(dampingRatio = 0.6f, stiffness = 420f), label = "tabx")
        // The droplet that slides between tabs
        Box(
            Modifier
                .offset(x = x)
                .width(itemWidth)
                .fillMaxHeight()
                .glass(RoundedCornerShape(50), fill = 0.24f, glow = Palette.Ultraviolet),
        )
        Row(Modifier.fillMaxSize()) {
            tabs.forEachIndexed { i, tab ->
                Column(
                    Modifier.weight(1f).fillMaxHeight().pressable { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    val c = if (i == selected) Palette.Ice else Palette.IceDim
                    tab.icon(c)
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, style = Type.Tiny.copy(color = c))
                }
            }
        }
    }
}

// ---------- Glyphs ----------

@Composable
fun AppsGlyph(color: Color, modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
        val s = size.minDimension
        val gap = s * 0.12f
        val cell = (s - gap * 3f) / 2f
        for (i in 0..1) for (j in 0..1) {
            drawRoundRect(
                color,
                topLeft = Offset(gap + i * (cell + gap), gap + j * (cell + gap)),
                size = Size(cell, cell),
                cornerRadius = CornerRadius(cell * 0.32f),
            )
        }
    }
}

@Composable
fun LinkGlyph(color: Color, modifier: Modifier = Modifier.size(22.dp)) {
    Canvas(modifier) {
        val s = size.minDimension
        val cx = size.width / 2f
        val cy = size.height * 0.84f
        val sw = s * 0.11f
        for (r in listOf(0.30f, 0.52f, 0.74f)) {
            val rad = s * r
            drawArc(
                color,
                startAngle = 225f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(cx - rad, cy - rad),
                size = Size(rad * 2f, rad * 2f),
                style = Stroke(sw, cap = StrokeCap.Round),
            )
        }
        drawCircle(color, radius = sw * 0.9f, center = Offset(cx, cy))
    }
}
