package com.nuvio.tv.ui.screens.lumio

// Lumio TV (compte admin) : « Streaming » → fenêtre 1080p / 4K → le meilleur lien est lancé tout seul
// (IPTV d'abord, puis TorBox / AllDebrid / WAStream ; le suivant si un lien ne répond pas), reprise là où on s'était arrêté. Pareil pour un épisode de série. La fenêtre est affichée au-dessus de tout (NavHost).

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.lumio.LumioClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Demande d'ouverture de la fenêtre (posée par la fiche, lue par le NavHost). */
object LumioStreamPicker {
    data class Req(
        val type: String, // "movie" ou "tv"
        val tmdbId: Int?,
        val imdbId: String?,
        val title: String,
        val season: Int? = null,
        val episode: Int? = null,
        /** Année : aide le serveur à retrouver le titre sur TMDB quand la fiche n'a ni TMDB ni IMDb (animés) */
        val year: Int? = null,
        /** Épisode / film déjà sur le serveur (Jellyfin) : tuile « Lire » en premier, qualité d'origine */
        val onServer: (() -> Unit)? = null
    )
    var request by mutableStateOf<Req?>(null)
}

data class LumioStreamSource(
    val id: String,
    val service: String,
    val name: String,
    val quality: String?,
    val language: String?,
    val sizeBytes: Long,
    val origin: String?,
    /** « 4K », « 1080p »… */
    val res: String? = null,
    /** MULTI, VFF, VF, VFQ, VOSTFR, VO */
    val lang: String? = null,
    /** D'où vient le lien : TorBox ou AllDebrid */
    val via: String? = null,
    /** Trouvé dans l'abonnement IPTV : lancé directement, sans choisir */
    val autoplay: Boolean = false
)

@Composable
fun LumioStreamPickerHost(onPlay: (url: String, title: String) -> Unit) {
    val req = LumioStreamPicker.request ?: return
    val context = LocalContext.current
    val client = remember { LumioClient.get(context) }
    // Dernière qualité choisie : déjà sélectionnée à l'ouverture (un seul « OK »)
    val prefs = remember { context.getSharedPreferences("lumio_stream_picker", android.content.Context.MODE_PRIVATE) }
    val lastQuality = remember { prefs.getInt("quality", 1080) }
    var quality by remember(req) { mutableStateOf<Int?>(null) }
    val pickQuality: (Int) -> Unit = { q -> prefs.edit().putInt("quality", q).apply(); quality = q }
    var error by remember(req) { mutableStateOf<String?>(null) }
    var step by remember(req) { mutableStateOf<String?>(null) }
    val close = { LumioStreamPicker.request = null }
    val label = if (req.type == "tv" && req.season != null) "${req.title} · S${req.season}E${req.episode}" else req.title

    // Pas de liste de liens : on prend le meilleur (IPTV d'abord, puis le premier), et le suivant s'il ne répond pas
    LaunchedEffect(quality) {
        val q = quality ?: return@LaunchedEffect
        error = null
        step = "Recherche du meilleur lien en ${if (q == 2160) "4K" else "1080p"}…"
        val (list, why) = runCatching { client.watchList(req, q) }.getOrElse {
            step = null; error = it.message ?: "Recherche impossible"; return@LaunchedEffect
        }
        if (list.isEmpty()) { step = null; error = why ?: "Aucune source en ${if (q == 2160) "4K" else "1080p"} pour l'instant"; return@LaunchedEffect }
        val ordered = list.filter { it.autoplay } + list.filterNot { it.autoplay }
        // Où on s'était arrêté (téléphone, autre TV, Jellyfin)
        val resumeMs = req.tmdbId?.let { id -> runCatching { client.watchPosition(req.type, id, req.season, req.episode) }.getOrDefault(0L) } ?: 0L
        var lastError: String? = null
        for (s in ordered.take(6)) {
            step = "Ouverture : ${if (s.autoplay) "IPTV" else (s.via ?: s.service)}…"
            val url = runCatching {
                client.watchPick(s.id).let { u -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nuvio.tv.lumio.LumioLan.rewrite(u) } }
            }.getOrElse { lastError = it.message; null } ?: continue
            // Position envoyée au serveur pendant la lecture → reprise sur le téléphone
            val id = req.tmdbId
            if (id != null) {
                val sess = com.nuvio.tv.lumio.LumioStreamSession.Session(url, req.type, id, req.season, req.episode, req.title)
                com.nuvio.tv.lumio.LumioStreamSession.byUrl[url] = sess
                com.nuvio.tv.lumio.LumioStreamSession.current = sess
            }
            if (resumeMs > 0L) com.nuvio.tv.lumio.LumioResume.byUrl[url] = resumeMs
            close(); onPlay(url, label)
            return@LaunchedEffect
        }
        step = null
        error = lastError ?: "Aucun lien ne répond pour l'instant"
    }

    LumioSheet(
        onDismiss = close,
        title = label,
        subtitle = when {
            quality == null -> "Choisis la qualité"
            error != null -> "Streaming ${if (quality == 2160) "4K" else "1080p"}"
            else -> step ?: "Préparation…"
        }
    ) {
        val first = remember { FocusRequester() }
        when {
            quality == null -> {
                // La qualité (et « Lire » quand le titre est déjà sur le serveur) ; la dernière choisie a le focus
                LaunchedEffect(Unit) { delay(120); runCatching { first.requestFocus() } }
                val server = req.onServer
                if (server != null) {
                    LumioOption(
                        title = "Lire",
                        detail = "Sur le serveur · qualité d'origine",
                        icon = androidx.compose.material.icons.Icons.Rounded.PlayArrow,
                        modifier = Modifier.focusRequester(first)
                    ) { close(); server() }
                    LumioSheetDivider()
                }
                LumioOption(
                    title = "Streaming 1080p",
                    detail = "Démarre vite",
                    icon = androidx.compose.material.icons.Icons.Rounded.Cloud,
                    modifier = if (server == null && lastQuality != 2160) Modifier.focusRequester(first) else Modifier
                ) { pickQuality(1080) }
                LumioOption(
                    title = "Streaming 4K",
                    detail = "Meilleure image, plus lourd",
                    icon = androidx.compose.material.icons.Icons.Rounded.HighQuality,
                    modifier = if (server == null && lastQuality == 2160) Modifier.focusRequester(first) else Modifier
                ) { pickQuality(2160) }
            }
            error != null -> {
                LaunchedEffect(error) { delay(120); runCatching { first.requestFocus() } }
                Text(error ?: "", color = Color.White, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 18.dp))
                LumioSheetActions {
                    LumioSheetButton("Autre qualité", Modifier.focusRequester(first), primary = true) { quality = null; error = null }
                    LumioSheetButton("Fermer") { close() }
                }
            }
            else -> {
                Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.Center) {
                    LumioGoogleSpinner(size = 34.dp, stroke = 3.dp)
                }
            }
        }
    }
}
