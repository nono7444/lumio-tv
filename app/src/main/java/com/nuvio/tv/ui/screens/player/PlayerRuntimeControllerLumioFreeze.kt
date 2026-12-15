package com.nuvio.tv.ui.screens.player

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.nuvio.tv.data.local.InternalPlayerEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Lumio : films et séries (streaming compris) sur ExoPlayer. Il arrive que l'image se fige alors que le son
// continue (décodeur vidéo bloqué, fichier mal entrelacé), sans aucune erreur côté lecteur.
// Ce garde-fou le repère (le temps avance mais plus aucune image n'est affichée) et :
//  1er gel : petit saut sur place (le décodeur vidéo repart, on ne perd pas sa place) ;
//  gels répétés : passage au lecteur MPV, au même endroit.

private const val FREEZE_POLL_MS = 1_000L
private const val FREEZE_MS = 3_000L             // images arrêtées alors que le temps avance
private const val FREEZE_GRACE_MS = 12_000L      // démarrage, changement de fréquence d'image
private const val FREEZE_WINDOW_MS = 10 * 60_000L // gels comptés sur 10 min

/** Ce qui est en lecture, pour les erreurs envoyées au serveur Lumio (pas d'adresse : elle peut contenir des clés). */
internal fun PlayerRuntimeController.lumioErrorContext(): Map<String, Any?> {
    val st = _uiState.value
    // Film / série concerné : identifiant TMDB (session Lumio ou « tmdb:123 ») et image, pour l'affiche dans les rapports
    val sess = com.nuvio.tv.lumio.LumioStreamSession.byUrl[currentStreamUrl]
    val tmdbId = sess?.tmdbId ?: contentId?.let { Regex("""^tmdb:(\d+)""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
    val media = sess?.type ?: when (contentType?.lowercase()) { "movie" -> "movie"; "series", "tv" -> "tv"; else -> null }
    val image = listOf(poster, backdrop, st.backdrop).firstOrNull { it != null && it.startsWith("http") && !it.contains('?') }
    return mapOf(
        "tmdbId" to tmdbId,
        "imdb" to contentId?.takeIf { it.startsWith("tt") }?.substringBefore(':'),
        "media" to media,
        "image" to image,
        "titre" to (st.contentName ?: st.title),
        "episode" to if (st.currentSeason != null && st.currentEpisode != null) "S${st.currentSeason}E${st.currentEpisode}" else null,
        "lecteur" to if (isUsingMpvEngine()) "MPV" else "ExoPlayer",
        "position" to "${(_exoPlayer?.currentPosition ?: 0L) / 1000}s",
        "live" to if (isLumioLiveStream()) "oui" else null,
    )
}

@OptIn(UnstableApi::class)
internal fun PlayerRuntimeController.startLumioFreezeWatchdog() {
    scope.launch {
        var graceUntil = System.currentTimeMillis() + FREEZE_GRACE_MS
        var lastFrames = -1
        var framesAt = System.currentTimeMillis()
        var posAtFrames = -1L
        val freezes = ArrayDeque<Long>()
        var switched = false
        var lastPlayer: Player? = null
        var lastError: String? = null
        while (isActive) {
            delay(FREEZE_POLL_MS)
            val now = System.currentTimeMillis()
            // Erreur de lecture affichée (ExoPlayer ou MPV) → envoyée une fois au serveur Lumio
            val shownError = _uiState.value.error
            if (shownError != null && shownError != lastError) {
                com.nuvio.tv.lumio.LumioErrors.report("player", shownError, _exoPlayer?.playerError, lumioErrorContext())
            }
            lastError = shownError
            val exo = if (isUsingMpvEngine()) null else _exoPlayer
            // Live TV : son propre garde-fou ; MPV, tunnel (compteurs d'images muets) : rien à faire
            if (exo == null || isLumioLiveStream() || _uiState.value.tunnelingEnabled) {
                lastFrames = -1; lastPlayer = null; continue
            }
            // Nouveau lecteur (réouverture, changement de moteur) : on repart avec un délai de grâce
            if (exo !== lastPlayer) { lastPlayer = exo; graceUntil = now + FREEZE_GRACE_MS; lastFrames = -1 }
            val playing = exo.isPlaying && exo.playbackState == Player.STATE_READY && exo.videoFormat != null &&
                !userPausedManually && exo.playbackParameters.speed > 0f
            val frames = exo.videoDecoderCounters?.let { it.ensureUpdated(); it.renderedOutputBufferCount } ?: -1
            val pos = exo.currentPosition
            if (!playing || now < graceUntil || frames < 0 || frames != lastFrames || pos < posAtFrames) {
                lastFrames = frames; framesAt = now; posAtFrames = pos
                continue
            }
            // Images arrêtées : gel seulement si le son, lui, a avancé d'autant
            if (now - framesAt < FREEZE_MS || pos - posAtFrames < FREEZE_MS - 500) continue

            while (freezes.isNotEmpty() && now - freezes.first() > FREEZE_WINDOW_MS) freezes.removeFirst()
            freezes.addLast(now)
            Log.w(PlayerRuntimeController.TAG, "LUMIO_FREEZE: image figée à ${pos / 1000}s (gel n°${freezes.size})")
            com.nuvio.tv.lumio.LumioErrors.report(
                "freeze",
                "Image figée, son qui continue",
                context = lumioErrorContext() + mapOf(
                    "gel" to "n°${freezes.size} en 10 min",
                    "remède" to if (freezes.size >= 3 && !switched) "passage à MPV" else "saut sur place",
                    "vidéo" to exo.videoFormat?.let { f -> "${f.sampleMimeType} ${f.width}x${f.height} ${f.frameRate.toInt()} i/s" },
                ),
            )
            if (freezes.size >= 3 && !switched) {
                // Gels répétés sur ce fichier : MPV le lit souvent mieux
                switched = true
                switchToInternalPlayerEngine(InternalPlayerEngine.MVP_PLAYER, reason = "lumio-freeze")
            } else {
                // Saut sur place : vide le décodeur vidéo, qui repart à l'image suivante
                exo.seekTo(pos)
            }
            graceUntil = System.currentTimeMillis() + 4_000L
            lastFrames = -1
        }
    }
}
