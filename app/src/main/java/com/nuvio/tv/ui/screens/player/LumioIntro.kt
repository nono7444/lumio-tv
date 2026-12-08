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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

const val LUMIO_INTRO_MS = 2900

private val Deep = Color(0xFF1546D8)
private val Blue = Color(0xFF3D8BFF)
private val Cyan = Color(0xFF5AC8FA)

/** Bandes de lumière de la plongée : tout le spectre (comme l'intro de Netflix), vitesses et largeurs variées, fixes d'une fois sur l'autre. */
private data class Stripe(val x: Float, val w: Float, val color: Color, val delay: Float, val alpha: Float, val speed: Float, val bright: Boolean)

private val STRIPES: List<Stripe> = run {
    val r = Random(2019)
    val spectrum = listOf(
        Color(0xFFE50914), Color(0xFFFF3D6E), Color(0xFFB620E0), Color(0xFF6A3BFF), Color(0xFF2F6BFF),
        Color(0xFF3D8BFF), Color(0xFF00C2FF), Color(0xFF00E0B0), Color(0xFF7CFF5A), Color(0xFFFFD21F),
        Color(0xFFFF8A1F), Color(0xFFFF4FD8)
    )
    val n = 64
    (0 until n).map { i ->
        val bright = r.nextFloat() < 0.12f
        Stripe(
            x = i / n.toFloat() + (r.nextFloat() - 0.5f) / n,
            w = (1f / n) * (0.35f + r.nextFloat() * 1.3f),
            color = if (bright) Color.White else spectrum[r.nextInt(spectrum.size)],
            delay = r.nextFloat() * 0.3f,
            alpha = 0.5f + r.nextFloat() * 0.5f,
            speed = (r.nextFloat() - 0.35f) * 2.4f,
            bright = bright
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

    val stem = ease(phase(t, 80f, 460f))       // la barre verticale descend
    val base = ease(phase(t, 360f, 760f))      // le pied part vers la droite
    val hold = phase(t, 760f, 1150f)           // temps de pause (léger zoom)
    val dive = phase(t, 1100f, 2650f)           // on plonge dans le L
    val diveE = dive * dive * dive              // accélère comme une caméra qui fonce

    val zoom = 1f + 0.06f * hold + 70f * diveE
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
    // La caméra se recentre sur la barre en plongeant (les bandes finissent par remplir tout l'écran)
    withTransform({
        translate(left = (center.x - pivot.x) * diveE)
        scale(zoom, zoom, pivot)
    }) {
        val letterAlpha = 1f - phase(t, 1350f, 1700f)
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
        // Reflet qui balaie le L pendant la pause (seulement sur la lettre)
        if (hold in 0.01f..0.99f) {
            val sx = x0 - w + (foot + w * 2) * hold
            val sweep = Brush.horizontalGradient(listOf(Color.Transparent, Color(0x55FFFFFF), Color.Transparent), startX = sx - w, endX = sx + w)
            drawRect(brush = sweep, topLeft = Offset(x0, top), size = Size(w, h), alpha = letterAlpha)
            drawRect(brush = sweep, topLeft = Offset(x0 + w, bottom - w), size = Size(foot - w, w), alpha = letterAlpha)
        }
        // Plongée : la barre du L est faite de dizaines de bandes de lumière de toutes les couleurs, qui s'étirent
        // jusqu'aux bords, glissent chacune à sa vitesse, puis s'éteignent depuis les côtés vers le centre
        if (dive > 0f) {
            val out = phase(t, 2150f, 2800f)
            for (s in STRIPES) {
                val p = ((dive - s.delay) / (1f - s.delay)).coerceIn(0f, 1f)
                if (p <= 0f) continue
                val reach = h * (0.5f + 9f * p * p)
                val slide = s.speed * h * 1.6f * p
                val sx = x0 + s.x * w
                val edge = kotlin.math.abs(s.x - 0.5f) * 2f            // 0 au centre, 1 aux bords
                val fadeOut = (1f - ((out * 1.6f) - (1f - edge)).coerceIn(0f, 1f))
                val a = s.alpha * min(1f, p * 2.5f) * fadeOut
                if (a <= 0.01f) continue
                val top0 = center.y - reach + slide
                val sw = max(s.w * w, 0.5f)
                // Bande « en relief » : plus claire au centre, plus sombre sur les bords, comme un ruban de lumière
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(s.color.copy(alpha = 0.35f), s.color, Color.White.copy(alpha = 0.35f).compositeOver(s.color), s.color, s.color.copy(alpha = 0.35f)),
                        startX = sx, endX = sx + sw
                    ),
                    topLeft = Offset(sx, top0),
                    size = Size(sw, reach * 2f),
                    alpha = a,
                    blendMode = if (s.bright) BlendMode.Plus else BlendMode.SrcOver
                )
                // Halo des bandes les plus lumineuses
                if (s.bright) {
                    drawRect(
                        brush = Brush.horizontalGradient(listOf(Color.Transparent, s.color.copy(alpha = 0.35f), Color.Transparent), startX = sx - sw * 2f, endX = sx + sw * 3f),
                        topLeft = Offset(sx - sw * 2f, top0),
                        size = Size(sw * 5f, reach * 2f),
                        alpha = a,
                        blendMode = BlendMode.Plus
                    )
                }
            }
            // Halo lumineux au cœur de la plongée
            drawRect(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color(0x40FFFFFF), Color.Transparent),
                    startX = x0, endX = x0 + w
                ),
                topLeft = Offset(x0, center.y - h * 10f),
                size = Size(w, h * 20f),
                alpha = (dive * 2f).coerceAtMost(1f) * (1f - out),
                blendMode = BlendMode.Plus
            )
        }
    }
    // Assombrissement en haut et en bas pendant la plongée (profondeur)
    if (dive > 0f) {
        drawRect(
            brush = Brush.verticalGradient(0f to Color.Black, 0.22f to Color.Transparent, 0.78f to Color.Transparent, 1f to Color.Black),
            alpha = min(1f, dive * 2f)
        )
    }
}
