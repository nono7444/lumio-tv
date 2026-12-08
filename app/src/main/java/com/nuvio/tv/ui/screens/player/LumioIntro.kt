package com.nuvio.tv.ui.screens.player

// Lumio TV : animation d'ouverture avant chaque lecture (direct ou streaming), dans l'esprit des intros de
// plateformes : un « L » se dessine en deux rubans, marque un temps, puis on plonge dedans et il éclate en
// fines bandes de lumière. Couleurs de Lumio (bleu → cyan). ~2,4 s, sautée si « Animations » est coupé sur la box.

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

const val LUMIO_INTRO_MS = 2400

private val Deep = Color(0xFF1546D8)
private val Blue = Color(0xFF3D8BFF)
private val Cyan = Color(0xFF5AC8FA)

/** Bandes de lumière de la fin (couleurs et largeurs fixes : la même animation à chaque fois). */
private data class Stripe(val x: Float, val w: Float, val color: Color, val delay: Float, val alpha: Float)

private val STRIPES: List<Stripe> = run {
    val r = Random(7)
    val palette = listOf(Color(0xFF0A2C9E), Deep, Blue, Color(0xFF2F6BFF), Cyan, Color(0xFF8FE3FF), Color(0xFF6A5CFF))
    val n = 28
    (0 until n).map { i ->
        Stripe(
            x = i / n.toFloat(),
            w = (1f / n) * (0.55f + r.nextFloat() * 0.9f),
            color = palette[r.nextInt(palette.size)],
            delay = r.nextFloat() * 0.35f,
            alpha = 0.55f + r.nextFloat() * 0.45f
        )
    }
}

/** true si l'utilisateur a coupé les animations dans les réglages de la box. */
@Composable
fun lumioAnimationsOff(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

/**
 * Joue l'animation une fois puis appelle [onDone]. Écran noir plein, au-dessus du chargement et de la vidéo.
 */
@Composable
fun LumioIntro(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val off = lumioAnimationsOff()
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (off) {
            onDone()
            return@LaunchedEffect
        }
        t.animateTo(LUMIO_INTRO_MS.toFloat(), tween(LUMIO_INTRO_MS, easing = LinearEasing))
        onDone()
    }
    // Fondu de sortie sur les 250 dernières ms
    val fade = ((LUMIO_INTRO_MS - t.value) / 250f).coerceIn(0f, 1f)
    Box(modifier.fillMaxSize().graphicsLayer { alpha = fade }.background(Color.Black)) {
        Canvas(Modifier.fillMaxSize()) { drawIntro(t.value) }
    }
}

private fun ease(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return 1f - (1f - c) * (1f - c) * (1f - c) // ease-out cubique
}

private fun phase(t: Float, from: Float, to: Float) = ((t - from) / (to - from)).coerceIn(0f, 1f)

private fun DrawScope.drawIntro(t: Float) {
    val h = size.height * 0.34f           // hauteur du L
    val w = h * 0.24f                     // épaisseur des rubans
    val foot = h * 0.66f                  // longueur du pied
    val x0 = center.x - foot / 2f         // bord gauche du L
    val top = center.y - h / 2f
    val bottom = center.y + h / 2f

    val stem = ease(phase(t, 120f, 620f))       // la barre verticale descend
    val base = ease(phase(t, 520f, 1000f))      // le pied part vers la droite
    val hold = phase(t, 1000f, 1450f)           // temps de pause (léger zoom)
    val dive = phase(t, 1450f, 2300f)           // on plonge dans le L
    val diveE = dive * dive * dive              // accélère comme une caméra qui fonce

    val zoom = 1f + 0.06f * hold + 22f * diveE
    val pivot = Offset(x0 + w / 2f, center.y)   // on plonge dans la barre verticale

    // Lueur douce derrière le L pendant qu'il se dessine
    val glow = (stem * 0.5f + base * 0.5f) * (1f - dive)
    if (glow > 0f) {
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0x333D8BFF), Color.Transparent), center = center, radius = h * 1.3f),
            radius = h * 1.3f,
            center = center,
            alpha = glow
        )
    }
    withTransform({ scale(zoom, zoom, pivot) }) {
        val letterAlpha = 1f - phase(t, 1600f, 2000f)
        // Pied (dessous), puis barre verticale par-dessus, avec l'ombre du pli comme un ruban plié
        if (base > 0f) {
            drawRect(
                brush = Brush.horizontalGradient(listOf(Deep, Blue), startX = x0, endX = x0 + foot),
                topLeft = Offset(x0, bottom - w),
                size = Size(foot * base, w),
                alpha = letterAlpha
            )
        }
        if (stem > 0f) {
            val stemH = h * stem
            drawRect(
                brush = Brush.verticalGradient(listOf(Cyan, Blue), startY = top, endY = bottom),
                topLeft = Offset(x0, top),
                size = Size(w, stemH),
                alpha = letterAlpha
            )
            // Ombre du pli : la barre semble passer par-dessus le pied
            if (base > 0f) {
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color(0x66000000), Color.Transparent), startX = x0 + w, endX = x0 + w * 2.2f),
                    topLeft = Offset(x0 + w, bottom - w),
                    size = Size(min(w * 1.2f, foot * base - w).coerceAtLeast(0f), w),
                    alpha = letterAlpha
                )
            }
        }
        // Reflet qui balaie le L pendant la pause
        if (hold in 0.01f..0.99f) {
            val sx = x0 - w + (foot + w * 2) * hold
            drawRect(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, Color(0x55FFFFFF), Color.Transparent), startX = sx - w, endX = sx + w),
                topLeft = Offset(x0, top),
                size = Size(foot, h),
                alpha = letterAlpha
            )
        }
        // Plongée : la barre éclate en fines bandes de lumière qui montent et descendent jusqu'aux bords
        if (dive > 0f) {
            for (s in STRIPES) {
                val p = ((dive - s.delay) / (1f - s.delay)).coerceIn(0f, 1f)
                if (p <= 0f) continue
                val reach = h * (0.5f + 6f * p * p)
                val sx = x0 + s.x * w
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color.Transparent, s.color, s.color, Color.Transparent),
                        startY = center.y - reach, endY = center.y + reach
                    ),
                    topLeft = Offset(sx, center.y - reach),
                    size = Size(max(s.w * w, 0.6f), reach * 2f),
                    alpha = s.alpha * min(1f, p * 3f)
                )
            }
        }
    }
}
