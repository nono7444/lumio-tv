package com.nuvio.tv.ui.screens.player

// Lumio TV : intro « L » avant chaque lecture (directe ou streaming). C'est une vraie vidéo (res/raw/lumio_intro.mp4,
// 1080p, 4 s, son « Cinéma ») calculée hors ligne avec flou de mouvement et halo lumineux : tools/intro/render_intro.py.
// Pendant l'intro, la vidéo du film se charge derrière ; sautée si les animations sont coupées sur la box.

import android.net.Uri
import android.provider.Settings
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

/** Joue l'intro une fois (écran noir plein, au-dessus du chargement et du film) puis appelle [onDone]. */
@Composable
fun LumioIntro(onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val done = rememberUpdatedState(onDone)
    if (lumioAnimationsOff()) {
        LaunchedEffect(Unit) { done.value() }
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
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) done.value()
            }

            override fun onPlayerError(error: PlaybackException) {
                done.value()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(Unit) {
        delay(INTRO_MAX_MS)
        done.value()
    }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } },
            modifier = Modifier.fillMaxSize()
        )
    }
}
