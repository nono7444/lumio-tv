package com.nuvio.tv.ui.screens.player

// Lumio TV : intro « L » avant chaque lecture (directe ou streaming). C'est une vraie vidéo (res/raw/lumio_intro.mp4,
// 720p, 4 s, son « Cinéma », fondu au noir à la fin) calculée hors ligne avec flou de mouvement et halo lumineux : tools/intro/render_intro.py.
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

/** Moment où la vidéo est redevenue noire (les rubans s'éteignent en fondu, 2,55 → 3,3 s) : le film démarre dessous. */
private const val REVEAL_AT_MS = 3_250L
/** Petite attente que la première image du film s'affiche, puis fondu du noir vers le film. */
private const val FIRST_FRAME_MS = 300L
private const val FADE_MS = 1_000L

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
    // La vidéo de l'intro finit elle-même en fondu au noir ; on retire alors sa surface (l'alpha d'une SurfaceView
    // n'est pas respecté sur beaucoup de box) et c'est un voile noir Compose qui s'efface en douceur vers le film
    LaunchedEffect(revealed) {
        if (!revealed) return@LaunchedEffect
        delay(FIRST_FRAME_MS)
        alpha.animateTo(0f, androidx.compose.animation.core.tween(FADE_MS.toInt(), easing = androidx.compose.animation.core.LinearOutSlowInEasing))
        done.value()
    }
    Box(modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }.background(Color.Black)) {
        if (!revealed) AndroidView(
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
