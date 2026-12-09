package com.nuvio.tv.ui.screens.lumio

// Lumio TV (compte admin) : « Streaming » → fenêtre 1080p / 4K → liste des sources (TorBox, AllDebrid, sites WAStream)
// → un clic lance la lecture. Pareil pour un épisode de série. La fenêtre est affichée au-dessus de tout (NavHost).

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
    val scope = rememberCoroutineScope()
    // Dernière qualité choisie, retenue : la fenêtre passe directement aux sources (sauf si « Lire » depuis le serveur est possible)
    val prefs = remember { context.getSharedPreferences("lumio_stream_picker", android.content.Context.MODE_PRIVATE) }
    var quality by remember(req) {
        mutableStateOf<Int?>(if (req.onServer == null) prefs.getInt("quality", 0).takeIf { it == 1080 || it == 2160 } else null)
    }
    val pickQuality: (Int) -> Unit = { q -> prefs.edit().putInt("quality", q).apply(); quality = q }
    var sources by remember(req) { mutableStateOf<List<LumioStreamSource>?>(null) }
    var error by remember(req) { mutableStateOf<String?>(null) }
    var opening by remember(req) { mutableStateOf<String?>(null) }
    val close = { LumioStreamPicker.request = null }
    val label = if (req.type == "tv" && req.season != null) "${req.title} · S${req.season}E${req.episode}" else req.title

    LaunchedEffect(quality) {
        val q = quality ?: return@LaunchedEffect
        sources = null
        error = null
        runCatching { client.watchList(req, q) }
            .onSuccess { (list, why) ->
                val auto = list.firstOrNull { it.autoplay }
                if (auto != null) {
                    // Abonnement IPTV : lecture directe
                    opening = "IPTV"
                    // À la maison : lu directement sur le serveur, sans passer par internet
                    runCatching { client.watchPick(auto.id).let { u -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nuvio.tv.lumio.LumioLan.rewrite(u) } } }
                        .onSuccess { url -> close(); onPlay(url, label) }
                        .onFailure { opening = null; sources = list; error = it.message ?: "IPTV indisponible" }
                    return@onSuccess
                }
                sources = list; if (list.isEmpty()) error = why ?: "Aucune source en ${if (q == 2160) "4K" else "1080p"} pour l'instant"
            }
            .onFailure { error = it.message ?: "Recherche impossible" }
    }

    val qLabel = if (quality == 2160) "4K" else "1080p"
    LumioSheet(
        onDismiss = close,
        title = label,
        subtitle = when {
            quality == null -> "Choisis la qualité"
            opening != null -> "Ouverture : $opening…"
            sources == null && error == null -> "Recherche en $qLabel dans les caches et sur les sites…"
            error != null -> "Streaming $qLabel"
            else -> {
                val n = sources.orEmpty().size
                // Ce qu'a donné l'abonnement IPTV (cherché en premier)
                val iptv = when (client.lastIptvNote) {
                    "absent" -> " · pas dans ton IPTV"
                    "loading" -> " · catalogue IPTV en chargement"
                    "busy" -> " · IPTV occupée (Live TV)"
                    else -> ""
                }
                "Streaming $qLabel · $n source${if (n > 1) "s" else ""}$iptv"
            }
        }
    ) {
        val first = remember { FocusRequester() }
        when {
            quality == null -> {
                // Étape 1 : la qualité (et « Lire » quand le titre est déjà sur le serveur)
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
                    modifier = if (server == null) Modifier.focusRequester(first) else Modifier
                ) { pickQuality(1080) }
                LumioOption(
                    title = "Streaming 4K",
                    detail = "Meilleure image, plus lourd",
                    icon = androidx.compose.material.icons.Icons.Rounded.HighQuality
                ) { pickQuality(2160) }
            }
            opening != null || (sources == null && error == null) -> {
                Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.Center) {
                    LumioGoogleSpinner(size = 34.dp, stroke = 3.dp)
                }
            }
            error != null -> {
                LaunchedEffect(error) { delay(120); runCatching { first.requestFocus() } }
                Text(error ?: "", color = Color.White, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 18.dp))
                LumioSheetActions {
                    LumioSheetButton("Autre qualité", Modifier.focusRequester(first), primary = true) { quality = null; error = null }
                    LumioSheetButton("Fermer") { close() }
                }
            }
            else -> {
                // Étape 2 : les sources, la première déjà sélectionnée → un seul « OK »
                LaunchedEffect(sources) { delay(150); runCatching { first.requestFocus() } }
                // Copie figée de la liste : « Autre qualité » remet sources à null pendant que la liste se dessine encore
                // (lire sources!! ici faisait planter l'appli)
                val shown = sources.orEmpty()
                val firstId = shown.firstOrNull()?.id
                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.heightIn(max = 420.dp)) {
                    items(shown, key = { it.id }) { s ->
                        LumioOption(
                            title = listOfNotNull(s.res ?: s.quality, s.lang).joinToString(" · ").ifBlank { s.name },
                            detail = s.name.takeIf { it != s.service },
                            trailing = listOfNotNull(s.via ?: s.service, s.sizeBytes.takeIf { it > 0 }?.let { formatSize(it) }).joinToString(" · "),
                            modifier = if (s.id == firstId) Modifier.focusRequester(first) else Modifier
                        ) {
                            opening = s.service
                            scope.launch {
                                runCatching { client.watchPick(s.id).let { u -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.nuvio.tv.lumio.LumioLan.rewrite(u) } } }
                                    .onSuccess { url -> close(); onPlay(url, label) }
                                    .onFailure { opening = null; error = it.message ?: "Source indisponible" }
                            }
                        }
                    }
                    // La qualité est retenue : on peut en changer ici
                    item(key = "autre-qualite") {
                        LumioSheetDivider()
                        LumioOption(title = "Autre qualité", icon = androidx.compose.material.icons.Icons.Rounded.Tune) {
                            error = null; quality = null
                        }
                    }
                }
            }
        }
    }
}

private fun formatSize(bytes: Long): String {
    val gb = bytes / 1_073_741_824.0
    return if (gb >= 1) String.format(java.util.Locale.FRANCE, "%.1f Go", gb) else "${bytes / 1_048_576} Mo"
}
