package com.nuvio.tv.ui.screens.lumio

// Lumio TV : barre de chargement simple — une fine piste, un segment blanc qui glisse de gauche à droite en boucle.
// Code original Lumio.

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun LumioLoadingBar(
    width: Dp = 320.dp,
    height: Dp = 6.dp,
    color: Color = Color.White,
    glow: Color = color,
    track: Color = Color.White.copy(alpha = 0.10f)
) {
    val t = rememberInfiniteTransition(label = "lumio-bar")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "lumio-bar-pos"
    )
    Canvas(Modifier.width(width).height(height)) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        // Segment de 35 % de la piste, qui entre par la gauche et sort par la droite
        val seg = size.width * 0.35f
        val x = -seg + (size.width + seg) * p
        val left = x.coerceAtLeast(0f)
        val right = (x + seg).coerceAtMost(size.width)
        if (right > left) {
            // Halo doux sous le segment, puis le segment en dégradé (couleur → reflet clair)
            drawRoundRect(color.copy(alpha = 0.25f), topLeft = Offset(left - 4f, -size.height), size = Size(right - left + 8f, size.height * 3), cornerRadius = CornerRadius(size.height * 1.5f, size.height * 1.5f))
            drawRoundRect(
                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(color, glow), startX = left, endX = right),
                topLeft = Offset(left, 0f), size = Size(right - left, size.height), cornerRadius = r
            )
        }
    }
}
