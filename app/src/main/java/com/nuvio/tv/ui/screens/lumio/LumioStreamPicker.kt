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
    val via: String? = null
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
            .onSuccess { (list, why) -> sources = list; if (list.isEmpty()) error = why ?: "Aucune source en ${if (q == 2160) "4K" else "1080p"} pour l'instant" }
            .onFailure { error = it.message ?: "Recherche impossible" }
    }

    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .width(760.dp)
                    .heightIn(max = 560.dp)
                    .background(Color(0xFF16171D), RoundedCornerShape(28.dp))
                    .padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(label, style = MaterialTheme.typography.headlineSmall, color = Color.White, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (quality == null) {
                    // Étape 1 : la qualité
                    Text("Choisis la qualité", color = Color(0xB3FFFFFF), style = MaterialTheme.typography.titleMedium)
                    val first = remember { FocusRequester() }
                    LaunchedEffect(Unit) { delay(150); runCatching { first.requestFocus() } }
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        val server = req.onServer
                        if (server != null) {
                            // Déjà sur le serveur : « Lire » en premier (Jellyfin, qualité d'origine)
                            QualityTile("Lire", "sur le serveur", Modifier.weight(1f).focusRequester(first)) { close(); server() }
                            QualityTile("1080p", "streaming", Modifier.weight(1f)) { pickQuality(1080) }
                        } else {
                            QualityTile("1080p", "rapide", Modifier.weight(1f).focusRequester(first)) { pickQuality(1080) }
                        }
                        QualityTile("4K", "plus lourd", Modifier.weight(1f)) { pickQuality(2160) }
                    }
                } else {
                    // Étape 2 : les sources
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Sources ${if (quality == 2160) "4K" else "1080p"}", color = Color(0xB3FFFFFF), style = MaterialTheme.typography.titleMedium)
                        if (sources == null && error == null) LumioGoogleSpinner(size = 22.dp, stroke = 3.dp)
                    }
                    when {
                        opening != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            LumioGoogleSpinner(size = 28.dp, stroke = 3.dp)
                            Text("Ouverture : $opening…", color = Color.White)
                        }
                        error != null -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(error ?: "", color = Color.White)
                            PickerButton("Autre qualité") { quality = null; error = null }
                        }
                        sources == null -> Text("Recherche dans les caches et sur les sites…", color = Color(0x99FFFFFF))
                        else -> {
                            val first = remember { FocusRequester() }
                            LaunchedEffect(sources) { delay(150); runCatching { first.requestFocus() } }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(sources!!, key = { it.id }) { s ->
                                    SourceRow(s, if (s == sources!!.first()) Modifier.focusRequester(first) else Modifier) {
                                        opening = s.service
                                        scope.launch {
                                            runCatching { client.watchPick(s.id) }
                                                .onSuccess { url -> close(); onPlay(url, label) }
                                                .onFailure { opening = null; error = it.message ?: "Source indisponible" }
                                        }
                                    }
                                }
                                // La qualité est retenue : on peut en changer ici
                                item(key = "autre-qualite") { PickerButton("Autre qualité") { quality = null; sources = null; error = null } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityTile(label: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.height(120.dp),
        shape = ButtonDefaults.shape(RoundedCornerShape(22.dp)),
        colors = ButtonDefaults.colors(
            containerColor = Color(0x1FFFFFFF),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black
        )
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text(sub, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun PickerButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.colors(containerColor = Color(0x22FFFFFF), contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color.Black)
    ) { Text(label) }
}

@Composable
private fun SourceRow(s: LumioStreamSource, modifier: Modifier, onClick: () -> Unit) {
    // Une ligne = ce qui compte : la qualité, la langue, et d'où vient le lien
    val via = s.via ?: s.service
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ButtonDefaults.shape(RoundedCornerShape(16.dp)),
        colors = ButtonDefaults.colors(
            containerColor = Color(0x14FFFFFF),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                s.res ?: s.quality ?: "?",
                modifier = Modifier.width(110.dp),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black
            )
            Text(
                s.lang ?: "Langue ?",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(via, style = MaterialTheme.typography.titleMedium)
        }
    }
}
