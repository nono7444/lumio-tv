package com.nuvio.tv.owntv

// Repris d'OwnTV (https://github.com/ahXN00/OwnTV, GPL-3.0) : le design « Stage » — jetons (tailles en pixels
// de maquette 1920×1080, couleurs du thème sombre, rayons), typo Plus Jakarta Sans, ombres et anneaux façon CSS,
// surface focalisable (traitements FX / FILLED), ligne, étiquette, élément de feuille, barre de progression,
// badge LIVE et puce de flux. Adapté pour Lumio TV : thème sombre seul, accent vert fixe, sans verre ni fond photo.

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.tv.material3.Text
import com.nuvio.tv.R

// ——— Jetons ———

/** Un pixel de la maquette 1920×1080 en dp (TV à 320 dpi, zoom 90 %). */
private const val DP_PER_MPX = 1f / 1.8f
val Number.mpx: Dp get() = (toFloat() * DP_PER_MPX).dp
val Number.mpxSp: TextUnit get() = (toFloat() * DP_PER_MPX).sp

/** Couleurs du thème sombre « Stage ». */
object StageColors {
    val Text = Color(0xFFF1F5F3)
    val Muted = Color(0xFFA7B3AE)
    val Dim = Color(0xFF6D7A75)
    val ItemText = Color(0xFFD5DFDB)
    val TagText = Color(0xFFC8D3CE)
    val Ink = Color.White
    val Page = Color(0xFF05080A)
    val Body = Color(0xFFC9D3CF)
    val FxText = Color.White
    val FxLine = Color(0xFFD9E6E1)
    val ControlFill = Color.White.copy(alpha = 0.06f)
    val Scrim = Color(2, 5, 6).copy(alpha = 0.55f)
    val GlassTint = Color(0xFF121A1E)
    val GlassOff = Color(0xFF121A1C)
}

object StageRadii {
    val Sheet = 32.mpx
    val Row = 20.mpx
    val Pill = 17.mpx
    val SheetItem = 16.mpx
    val Tool = 15.mpx
    val Plate = 12.mpx
    val Tag = 6.mpx
}

/** Accent (vert d'OwnTV), texte sur l'accent, anneau de focus (vert clair). */
data class StageAccent(val accent: Color, val onAccent: Color, val focus: Color)
val stageAccent = StageAccent(accent = Color(0xFF8BD450), onAccent = Color(0xFF0B2A12), focus = Color(0xFFD4F07A))

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variableFont(weight: FontWeight) =
    Font(R.font.plus_jakarta_sans_variable, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

/** Police du design : Plus Jakarta Sans, toutes les graisses (400–800). */
val StageFont = FontFamily(
    variableFont(FontWeight.Normal),
    variableFont(FontWeight.Medium),
    variableFont(FontWeight.SemiBold),
    variableFont(FontWeight.Bold),
    variableFont(FontWeight.ExtraBold),
)

fun stageText(size: Number, weight: Int, letterSpacing: TextUnit = TextUnit.Unspecified) = TextStyle(
    fontFamily = StageFont,
    fontSize = size.mpxSp,
    fontWeight = FontWeight(weight),
    letterSpacing = letterSpacing,
)

/** Ombre portée des grands blocs (vidéo). */
fun stageShadow(alpha: Float): Color = Color.Black.copy(alpha = alpha)

// ——— Effets CSS (ombres, anneaux) ———

private fun roundRect(bounds: Rect, inflate: Float, radius: Float, dy: Float = 0f) = RoundRect(
    left = bounds.left - inflate, top = bounds.top - inflate + dy,
    right = bounds.right + inflate, bottom = bounds.bottom + inflate + dy,
    cornerRadius = CornerRadius((radius + inflate).coerceAtLeast(0f)),
)

private fun roundRectPath(rect: RoundRect) = Path().apply { addRoundRect(rect) }

/** `box-shadow` à l'extérieur de la boîte arrondie (rien sous l'élément lui-même). */
fun DrawScope.drawBoxShadow(color: Color, blur: Float, radius: Float, dy: Float = 0f, spread: Float = 0f, bounds: Rect = Rect(Offset.Zero, size)) {
    if (color.alpha <= 0f) return
    val shadowRadius = ((blur / 2f - 0.5f) / 0.57735f).coerceAtLeast(0.1f)
    val box = roundRect(bounds, spread, radius, dy)
    clipPath(roundRectPath(roundRect(bounds, 0f, radius)), ClipOp.Difference) {
        drawIntoCanvas { canvas ->
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color.copy(alpha = 1f / 255f).toArgb()
                setShadowLayer(shadowRadius, 0f, 0f, color.toArgb())
            }
            canvas.nativeCanvas.drawRoundRect(box.left, box.top, box.right, box.bottom, box.topLeftCornerRadius.x, box.topLeftCornerRadius.y, paint)
        }
    }
}

/** Anneau plein juste à l'extérieur de l'élément. */
fun DrawScope.drawOuterRing(color: Color, width: Float, radius: Float, inset: Float = 0f) {
    val half = width / 2f
    val r = roundRect(Rect(Offset.Zero, size), inset + half, radius)
    drawRoundRect(color = color, topLeft = Offset(r.left, r.top), size = Size(r.width, r.height), cornerRadius = r.topLeftCornerRadius, style = Stroke(width))
}

/** Anneau à l'intérieur du bord de l'élément. */
fun DrawScope.drawInnerRing(color: Color, width: Float, radius: Float) {
    val half = width / 2f
    val r = roundRect(Rect(Offset.Zero, size), -half, radius)
    drawRoundRect(color = color, topLeft = Offset(r.left, r.top), size = Size(r.width, r.height), cornerRadius = r.topLeftCornerRadius, style = Stroke(width))
}

/** Fond de page Stage : dégradé presque noir et halo vert en haut à gauche, halo bleu en bas à droite. */
fun Modifier.stageBackground(accent: Color = stageAccent.accent): Modifier = drawBehind {
    drawRect(Brush.verticalGradient(0f to Color(0xFF0B1216), 0.55f to Color(0xFF06090B), 1f to Color(0xFF070A10)))
    fun light(color: Color, alpha: Float, center: Offset, rx: Float, ry: Float) {
        val sx = rx / maxOf(rx, ry)
        val sy = ry / maxOf(rx, ry)
        drawIntoCanvas { c ->
            c.save()
            c.translate(center.x, center.y)
            c.scale(sx, sy)
            drawCircle(
                Brush.radialGradient(0f to color.copy(alpha = alpha), 0.62f to color.copy(alpha = 0f), center = Offset.Zero, radius = maxOf(rx, ry)),
                radius = maxOf(rx, ry),
                center = Offset.Zero,
            )
            c.restore()
        }
    }
    val w = size.width
    val h = size.height
    light(Color(255, 160, 120), 0.07f, Offset(w * 0.70f, h * 0.18f), 700.mpx.toPx(), 500.mpx.toPx())
    light(Color(96, 120, 255), 0.16f, Offset(w, h), 1100.mpx.toPx(), 760.mpx.toPx())
    light(accent, 0.20f, Offset(w * 0.08f, h * 0.04f), 900.mpx.toPx(), 620.mpx.toPx())
}

/** Panneau « verre » sombre (feuilles, menus) : teinte opaque, liseré et ombre. */
fun Modifier.stageGlass(radius: Dp): Modifier = drawBehind {
    val r = radius.toPx()
    drawBoxShadow(Color.Black.copy(alpha = 0.45f), 60.mpx.toPx(), r, dy = 24.mpx.toPx())
    drawRoundRect(StageColors.GlassTint.copy(alpha = 0.94f), cornerRadius = CornerRadius(r))
    drawInnerRing(Color.White.copy(alpha = 0.07f), 1.mpx.toPx(), r)
}

// ——— Surface focalisable ———

/** FX : lignes et cartes (balayage d'accent, anneau intérieur, halo). FILLED : éléments de menu (fond d'accent). */
enum class StageFocus { FX, FILLED }

private fun Modifier.stageFocusDecor(style: StageFocus, radius: Dp, a: StageAccent) = drawBehind {
    val r = radius.toPx()
    val px = 1.mpx.toPx()
    when (style) {
        StageFocus.FX -> {
            drawBoxShadow(a.accent.copy(alpha = 0.28f), 44 * px, r)
            drawRoundRect(Brush.horizontalGradient(listOf(a.accent.copy(alpha = 0.34f), a.accent.copy(alpha = 0.14f))), cornerRadius = CornerRadius(r))
            drawInnerRing(a.focus, 2 * px, r)
        }
        StageFocus.FILLED -> {
            drawBoxShadow(a.accent.copy(alpha = 0.35f), 30 * px, r, dy = 10 * px)
            drawRoundRect(a.accent, cornerRadius = CornerRadius(r))
            drawOuterRing(a.focus, 2 * px, r)
        }
    }
}

/** Base de chaque contrôle : focus à la télécommande, OK (maintenu = [onLongClick]), traitement de focus. */
@Composable
fun StageSurface(
    onClick: () -> Unit,
    radius: Dp,
    modifier: Modifier = Modifier,
    focusStyle: StageFocus = StageFocus.FILLED,
    idle: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused = interaction.collectIsFocusedAsState().value
    Box(
        modifier = modifier
            .then(if (focused) Modifier.stageFocusDecor(focusStyle, radius, stageAccent) else idle)
            .then(
                if (onLongClick != null) Modifier.combinedClickable(interaction, null, onLongClick = onLongClick, onClick = onClick)
                else Modifier.clickable(interaction, null, onClick = onClick)
            ),
        contentAlignment = contentAlignment,
    ) { content(focused) }
}

/** Point lumineux de 7 px devant l'élément choisi d'une feuille. */
@Composable
fun StageSelectedDot() {
    val accent = stageAccent.accent
    Box(Modifier.size(7.mpx).drawBehind { drawBoxShadow(accent, 8.mpx.toPx(), size.minDimension / 2f); drawCircle(accent) })
}

/** Barre d'accent lumineuse de 4 px à gauche d'un élément choisi. */
fun Modifier.stageSelectedBar(accent: Color, verticalInset: Dp) = drawBehind {
    val inset = verticalInset.toPx()
    if (size.height <= inset * 2f) return@drawBehind
    val bar = Rect(0f, inset, 4.mpx.toPx(), size.height - inset)
    val r = 3.mpx.toPx()
    drawBoxShadow(accent, 10.mpx.toPx(), r, bounds = bar)
    drawRoundRect(accent, topLeft = bar.topLeft, size = bar.size, cornerRadius = CornerRadius(r))
}

// ——— Composants ———

/** Ligne de liste : rien au repos, FX au focus. Lignes de chaînes : 84 de haut, marges 20. */
@Composable
fun StageRow(
    onClick: () -> Unit,
    height: Dp,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 20.mpx,
    gap: Dp = 18.mpx,
    onLongClick: (() -> Unit)? = null,
    radius: Dp = StageRadii.Row,
    content: @Composable RowScope.(focused: Boolean) -> Unit,
) {
    StageSurface(onClick = onClick, radius = radius, modifier = modifier.height(height), focusStyle = StageFocus.FX, onLongClick = onLongClick) { focused ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically,
        ) { content(focused) }
    }
}

/** Étiquette de qualité / fournisseur : 13/800, sur blanc 8 %. */
@Composable
fun StageTag(text: String, onAccent: Color? = null, tint: Color? = null) {
    Text(
        text,
        style = stageText(13, 800, 0.05.em),
        color = onAccent ?: tint ?: StageColors.TagText,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .background(
                when {
                    onAccent != null -> Color.Black.copy(alpha = 0.18f)
                    tint != null -> tint.copy(alpha = 0.2f)
                    else -> StageColors.Ink.copy(alpha = 0.08f)
                },
                RoundedCornerShape(StageRadii.Tag),
            )
            .padding(horizontal = 7.mpx, vertical = 3.mpx),
    )
}

/** Élément de feuille (catégories) : 56 de haut, 20/600 ; choisi = texte d'accent + point ; focus = FILLED. */
@Composable
fun StageSheetItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon? = null,
    count: String? = null,
    selected: Boolean = false,
) {
    val a = stageAccent
    StageSurface(onClick = onClick, radius = StageRadii.SheetItem, modifier = modifier.fillMaxWidth().height(56.mpx)) { focused ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.mpx),
            horizontalArrangement = Arrangement.spacedBy(14.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val on = if (focused) a.onAccent else null
            if (selected && !focused) Box(Modifier.width(3.mpx).wrapContentWidth(Alignment.Start, unbounded = true)) { StageSelectedDot() }
            if (icon != null) OwnTVIcon(icon, on ?: if (selected) a.accent else StageColors.Muted, Modifier.size(22.mpx))
            Text(text, style = stageText(20, 600), color = on ?: if (selected) a.accent else StageColors.ItemText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (count != null) Text(count, style = stageText(16, 600), color = on ?: StageColors.Dim, maxLines = 1)
        }
    }
}

/** Outil de l'en-tête (icône + texte) : 48 de haut, FILLED au focus. */
@Composable
fun StageTool(text: String, icon: OwnTVIcon, onClick: () -> Unit, modifier: Modifier = Modifier, active: Boolean = false) {
    val a = stageAccent
    StageSurface(onClick = onClick, radius = StageRadii.Tool, modifier = modifier.height(48.mpx)) { focused ->
        Row(Modifier.padding(horizontal = 16.mpx), horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
            val c = if (focused) a.onAccent else if (active) a.accent else StageColors.Text
            OwnTVIcon(icon, c, Modifier.size(20.mpx))
            Text(text, style = stageText(18, 700), color = c, maxLines = 1)
        }
    }
}

/** Badge LIVE rouge sur la vidéo. */
@Composable
fun StageLiveBadge(text: String) {
    val red = Color(0xFFFF4D4D)
    Row(
        Modifier.background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(10.mpx)).padding(horizontal = 12.mpx, vertical = 6.mpx),
        horizontalArrangement = Arrangement.spacedBy(8.mpx),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(9.mpx).drawBehind { drawBoxShadow(red, 10.mpx.toPx(), size.minDimension / 2f); drawCircle(red) })
        Text(text, style = stageText(15, 800, 0.08.em), color = Color.White, maxLines = 1)
    }
}

/** Une information du flux sur la vidéo (« 1080p », « 25 FPS »). */
@Composable
fun StageSpecChip(text: String) {
    Text(
        text,
        style = stageText(13, 800, 0.05.em),
        color = Color(0xFFE7EFEC),
        maxLines = 1,
        modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.mpx)).padding(horizontal = 9.mpx, vertical = 5.mpx),
    )
}

/** Barre de progression : 6 de haut (accent → focus) ou, [flat], celle des lignes (4, accent seul). */
@Composable
fun StageProgress(fraction: Float, modifier: Modifier = Modifier, flat: Boolean = false) {
    val a = stageAccent
    Box(
        modifier
            .height(if (flat) 4.mpx else 6.mpx)
            .drawBehind {
                val r = CornerRadius(size.height / 2f)
                drawRoundRect(Color.White.copy(alpha = if (flat) 0.10f else 0.12f), cornerRadius = r)
                val w = size.width * fraction.coerceIn(0f, 1f)
                if (w > 0f) {
                    val fill = if (flat) Brush.linearGradient(listOf(a.accent, a.accent)) else Brush.horizontalGradient(listOf(a.accent, a.focus), endX = w)
                    drawRoundRect(fill, size = Size(w, size.height), cornerRadius = r)
                }
            },
    )
}

/** Légère mise à l'échelle animée (utile aux pastilles). */
@Composable
fun Modifier.stageLift(focused: Boolean, lift: Float = 1.04f): Modifier {
    val scale by animateFloatAsState(if (focused) lift else 1f, tween(170), label = "stageLift")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}
