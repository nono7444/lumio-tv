package com.nuvio.tv.ui.screens.player

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Lumio : chaînes IPTV relayées par le serveur Lumio. Un flux en direct peut se figer (fournisseur muet,
// reprise du serveur avec des horodatages qui sautent, décodeur bloqué) sans erreur côté lecteur.
// Ce garde-fou rouvre la chaîne quand l'image ou la lecture n'avance plus.

private const val LIVE_POLL_MS = 2_000L
private const val LIVE_STUCK_MS = 12_000L          // lecture arrêtée alors qu'on n'a pas mis pause
private const val LIVE_FROZEN_VIDEO_MS = 8_000L    // le son avance mais plus aucune image n'est affichée
private const val LIVE_GRACE_MS = 30_000L          // démarrage / réouverture : la réserve se charge

internal fun PlayerRuntimeController.isLumioLiveStream(): Boolean =
    currentStreamUrl.contains("/api/iptv/r/") || streamName == "Live TV"

@OptIn(UnstableApi::class)
internal fun PlayerRuntimeController.startLumioLiveWatchdog() {
    if (!isLumioLiveStream()) return
    scope.launch {
        var graceUntil = System.currentTimeMillis() + LIVE_GRACE_MS
        var lastPos = -1L
        var lastPosAt = System.currentTimeMillis()
        var lastFrames = -1
        var lastFramesAt = System.currentTimeMillis()
        var reopenCount = 0
        var healthySince = 0L
        while (isActive) {
            delay(LIVE_POLL_MS)
            val now = System.currentTimeMillis()
            if (!isLumioLiveStream()) { lastPos = -1L; continue }
            val mpv = if (isUsingMpvEngine()) mpvView else null
            val exo = if (mpv == null) _exoPlayer else null
            val wantsToPlay = when {
                userPausedManually -> false
                mpv != null -> mpv.isPlayingNow() || mpv.isPausedForCacheNow()
                exo != null -> exo.playWhenReady && exo.playbackState != Player.STATE_ENDED
                else -> false
            }
            if (!wantsToPlay || now < graceUntil) {
                lastPos = -1L; lastFrames = -1
                lastPosAt = now; lastFramesAt = now
                continue
            }
            val pos = mpv?.currentPositionMs() ?: exo?.currentPosition ?: continue
            if (pos > lastPos + 200) { lastPos = pos; lastPosAt = now }
            // ExoPlayer : images réellement affichées (détecte l'image figée avec le son qui continue)
            val frames = exo?.videoDecoderCounters?.let { it.ensureUpdated(); it.renderedOutputBufferCount } ?: -1
            if (frames < 0 || frames != lastFrames) { lastFrames = frames; lastFramesAt = now }

            val stuck = now - lastPosAt >= LIVE_STUCK_MS
            val frozenVideo = frames >= 0 && exo?.videoFormat != null && now - lastFramesAt >= LIVE_FROZEN_VIDEO_MS
            if (!stuck && !frozenVideo) {
                if (healthySince == 0L) healthySince = now
                if (now - healthySince > 120_000L) reopenCount = 0   // 2 min sans souci : compteur remis à zéro
                continue
            }
            healthySince = 0L
            reopenCount++
            Log.w(PlayerRuntimeController.TAG, "LUMIO_LIVE: flux figé (stuck=$stuck video=$frozenVideo), réouverture $reopenCount")
            releasePlayer(flushPlaybackState = false)
            reinitializeCurrentStream(startPaused = false)
            // Réouvertures répétées : on laisse un peu plus de temps à la chaîne pour revenir
            graceUntil = System.currentTimeMillis() + LIVE_GRACE_MS + (reopenCount - 1).coerceAtMost(3) * 10_000L
            lastPos = -1L; lastFrames = -1
        }
    }
}
