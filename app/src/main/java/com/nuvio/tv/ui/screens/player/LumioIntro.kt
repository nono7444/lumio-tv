package com.nuvio.tv.ui.screens.player

// Lumio TV : intro « L » avant chaque lecture (directe ou streaming). C'est une vraie vidéo (res/raw/lumio_intro.mp4,
// 1080p, 4 s, son « Cinéma ») calculée hors ligne avec flou de mouvement et halo lumineux : tools/intro/render_intro.py.
// Pendant l'intro, la vidéo du film se charge derrière ; sautée si les animations sont coupées sur la box.

import android.net.Uri
import android.provider.Settings
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.R
import kotlinx.coroutines.delay

/** Sécurité : l'intro ne bloque jamais plus de 5 s. */
private const val INTRO_MAX_MS = 5_000L

/** true si l'utilisateur a coupé les animations dans les réglages de la box. */
@Composable
fun lumioAnimationsOff(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
}

/** Moment de la vidéo où les rubans s'éteignent : le film démarre dessous et l'intro se fond dedans. */
private const val REVEAL_AT_MS = 2_550L
private const val FADE_MS = 900L

/**
 * Joue l'intro une fois au-dessus du film. Vers la fin ([REVEAL_AT_MS]), [onReveal] relance le film dessous
 * et l'intro s'efface en fondu ([FADE_MS]) pour une transition douce ; puis [onDone].
 * Vidéo sur une SurfaceView (décodage et affichage matériels, plus fluide qu'une TextureView sur les box TV),
 * placée au-dessus de la vidéo du film (setZOrderMediaOverlay) ; le fondu passe par l'alpha de la vue (Android 7+).
 */
@Composable
fun LumioIntro(onDone: () -> Unit, modifier: Modifier = Modifier, onReveal: () -> Unit = {}) {
    val context = LocalContext.current
    val done = rememberUpdatedState(onDone)
    val reveal = rememberUpdatedState(onReveal)
    if (lumioAnimationsOff()) {
        LaunchedEffect(Unit) { reveal.value(); done.value() }
        return
    }
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse("android.resource://${context.packageName}/${R.raw.lumio_intro}")))
            volume = 0.8f // son de l'intro (deux coups graves puis une nappe), un peu sous le volume du film
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
            playWhenReady = true
        }
    }
    val alpha = remember { androidx.compose.animation.core.Animatable(1f) }
    var surface by remember { mutableStateOf<SurfaceView?>(null) }
    var revealed by remember { mutableStateOf(false) }
    fun startReveal() {
        if (revealed) return
        revealed = true
        reveal.value()
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) { startReveal() }
            }

            override fun onPlayerError(error: PlaybackException) {
                reveal.value()
                done.value()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    // Suit la position de l'intro : au moment où les rubans s'éteignent, le film repart dessous
    LaunchedEffect(Unit) {
        val t0 = System.currentTimeMillis()
        while (!revealed) {
            if (player.currentPosition >= REVEAL_AT_MS || System.currentTimeMillis() - t0 > INTRO_MAX_MS) startReveal()
            delay(40)
        }
    }
    // Fondu de l'intro vers le film, puis fin
    LaunchedEffect(revealed) {
        if (!revealed) return@LaunchedEffect
        alpha.animateTo(0f, androidx.compose.animation.core.tween(FADE_MS.toInt(), easing = androidx.compose.animation.core.FastOutSlowInEasing))
        done.value()
    }
    LaunchedEffect(alpha.value, surface) { surface?.alpha = alpha.value }
    Box(modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }.background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).also {
                    it.setZOrderMediaOverlay(true)
                    player.setVideoSurfaceView(it)
                    surface = it
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
