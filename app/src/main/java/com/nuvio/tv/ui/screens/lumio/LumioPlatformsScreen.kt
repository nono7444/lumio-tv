package com.nuvio.tv.ui.screens.lumio

// Lumio : plateformes (Netflix, Disney+, Prime Video, Apple TV+, Max, Canal+), comme sur le téléphone.
// Page d'une plateforme : en-tête aux couleurs de la marque (icône, nom, compte, tri), petites icônes pour changer
// de plateforme, puis deux rangées : « Sur ton serveur » (prêt à regarder) et « À demander », par date de sortie.

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.lumio.LumioClient
import com.nuvio.tv.ui.theme.NuvioTheme
import org.json.JSONObject

/** icon : icône officielle en couleur (carrée) ; color : couleur de la marque (« #E50914 ») */
data class LumioPlatform(val id: String, val name: String, val logo: String?, val icon: String? = null, val color: String? = null)

private fun JSONObject.toLumioPlatform() = LumioPlatform(
    optString("id"),
    optString("name"),
    optString("logo").takeIf { it.startsWith("http") },
    optString("icon").takeIf { it.startsWith("http") },
    optString("color").takeIf { it.startsWith("#") }
)

private fun brandColor(hex: String?): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex ?: "#333333")) }.getOrDefault(Color(0xFF333333))
data class LumioPlatformTitle(val type: String, val tmdbId: Int, val title: String, val year: String?, val date: String?, val poster: String?, val available: Boolean)

private fun JSONObject.titles(key: String): List<LumioPlatformTitle> {
    val arr = optJSONArray(key) ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        LumioPlatformTitle(
            type = o.optString("type", "movie"),
            tmdbId = o.optInt("tmdbId"),
            title = o.optString("title"),
            year = o.optString("year").takeIf { it.isNotBlank() && it != "null" },
            date = o.optString("date").takeIf { it.isNotBlank() && it != "null" },
            poster = o.optString("poster").takeIf { it.startsWith("http") },
            available = o.optBoolean("available")
        )
    }.filter { it.tmdbId > 0 }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LumioPlatformsScreen(
    showBuiltInHeader: Boolean = true,
    initialId: String? = null,
    onOpen: (type: String, tmdbId: Int) -> Unit
) {
    val context = LocalContext.current
    val client = remember { LumioClient.get(context) }
    var platforms by remember { mutableStateOf<List<LumioPlatform>?>(platformsCache) }
    var selected by remember { mutableStateOf(initialId) }
    var sort by remember { mutableStateOf("desc") }
    var shown by remember { mutableStateOf<List<LumioPlatformTitle>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val firstPoster = remember { FocusRequester() }
    var focusedOnce by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { client.platforms() }
            .onSuccess { json ->
                val arr = json.optJSONArray("platforms")
                platforms = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                    arr!!.optJSONObject(i)?.toLumioPlatform()
                }.also { platformsCache = it }
                if (selected == null) selected = platforms?.firstOrNull()?.id
            }
            .onFailure { error = it.message ?: "Serveur Lumio injoignable" }
    }
    LaunchedEffect(selected, sort) {
        val id = selected ?: return@LaunchedEffect
        shown = null
        runCatching { client.platformPage(id, sort) }
            .onSuccess {
                shown = if (it.has("items")) it.titles("items") else {
                    val latest = it.titles("latest")
                    val keys = latest.map { x -> "${x.type}:${x.tmdbId}" }.toSet()
                    val all = latest + it.titles("library").filter { x -> "${x.type}:${x.tmdbId}" !in keys }
                    if (sort == "asc") all.sortedBy { x -> x.date ?: "" } else all.sortedByDescending { x -> x.date ?: "" }
                }
                error = null
            }
            .onFailure { error = it.message ?: "Plateforme indisponible" }
    }
    // À l'ouverture : focus sur la première affiche (le choix utile), une seule fois
    LaunchedEffect(shown) {
        if (!focusedOnce && !shown.isNullOrEmpty()) {
            kotlinx.coroutines.delay(120)
            runCatching { firstPoster.requestFocus() }
            focusedOnce = true
        }
    }

    val pf = platforms?.firstOrNull { it.id == selected }
    val tint = brandColor(pf?.color)
    val list = shown
    val onServer = list?.filter { it.available }.orEmpty()
    val toRequest = list?.filter { !it.available }.orEmpty()
    val heroArt = list?.firstOrNull { it.poster != null }?.poster

    Box(Modifier.fillMaxSize().background(Color(0xFF07080A))) {
        // Fond : couleur de la marque qui s'efface + affiche de la sortie la plus récente, très atténuée, à droite
        Box(
            Modifier
                .fillMaxWidth()
                .height(360.dp)
                .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.38f), tint.copy(alpha = 0.10f), Color.Transparent)))
        )
        if (heroArt != null) {
            AsyncImage(
                model = heroArt,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.22f,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(520.dp)
                    .height(360.dp)
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .width(520.dp)
                    .height(360.dp)
                    .background(Brush.horizontalGradient(listOf(Color(0xFF07080A), Color.Transparent)))
            )
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .width(520.dp)
                    .height(360.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF07080A))))
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 36.dp, bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            // En-tête : icône, nom, compte ; tri à droite
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    if (pf != null) LumioPlatformIcon(pf, 76)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            pf?.name ?: "Plateformes",
                            color = Color.White,
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            when {
                                list == null -> "Chargement…"
                                else -> "${onServer.size} sur ton serveur · ${toRequest.size} à demander"
                            },
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 18.sp
                        )
                    }
                    SortToggle(sort) { sort = it }
                }
            }
            // Changer de plateforme : petites icônes, la plateforme ouverte est entourée
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp)
                ) {
                    items(platforms ?: emptyList(), key = { it.id }) { p ->
                        PlatformSwitch(p, on = p.id == selected) { selected = p.id }
                    }
                }
            }
            error?.let { e -> item { Text(e, color = NuvioTheme.colors.TextSecondary, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 48.dp)) } }
            when {
                list == null -> item {
                    Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
                        LumioGoogleSpinner(size = 56.dp, stroke = 5.dp)
                    }
                }
                list.isEmpty() -> item {
                    Text("Rien pour cette plateforme pour l'instant.", color = NuvioTheme.colors.TextSecondary, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 48.dp))
                }
                else -> {
                    if (onServer.isNotEmpty()) item {
                        PosterShelf("Sur ton serveur", "Prêt à regarder", onServer, onOpen, if (onServer.isNotEmpty()) firstPoster else null)
                    }
                    if (toRequest.isNotEmpty()) item {
                        PosterShelf(
                            "À demander",
                            if (sort == "desc") "Les dernières sorties" else "Les plus anciennes",
                            toRequest,
                            onOpen,
                            if (onServer.isEmpty()) firstPoster else null
                        )
                    }
                }
            }
        }
    }
}

/** Tri : « Récents » / « Anciens », deux pastilles collées. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SortToggle(sort: String, onChange: (String) -> Unit) {
    Row(
        Modifier
            .background(Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf("desc" to "Récents", "asc" to "Anciens").forEach { (key, label) ->
            val on = key == sort
            Button(
                onClick = { onChange(key) },
                shape = ButtonDefaults.shape(RoundedCornerShape(50)),
                scale = ButtonDefaults.scale(focusedScale = 1.05f),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                colors = ButtonDefaults.colors(
                    containerColor = if (on) Color.White.copy(alpha = 0.22f) else Color.Transparent,
                    contentColor = Color.White,
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black
                )
            ) { Text(label, fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
        }
    }
}

/** Petite icône pour passer d'une plateforme à l'autre. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlatformSwitch(pf: LumioPlatform, on: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(RoundedCornerShape(18.dp)),
        colors = CardDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
        border = CardDefaults.border(
            border = if (on) androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White.copy(alpha = 0.55f)), shape = RoundedCornerShape(18.dp))
            else androidx.tv.material3.Border.None,
            focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(18.dp))
        ),
        scale = CardDefaults.scale(focusedScale = 1.08f),
        modifier = Modifier.width(64.dp).height(64.dp)
    ) {
        Box(Modifier.fillMaxSize().padding(4.dp).graphicsLayer { alpha = if (on) 1f else 0.6f }) {
            LumioPlatformIcon(pf, 56)
        }
    }
}

/** Rangée d'affiches avec un titre et un sous-titre. */
@Composable
private fun PosterShelf(
    title: String,
    subtitle: String,
    titles: List<LumioPlatformTitle>,
    onOpen: (String, Int) -> Unit,
    firstFocus: FocusRequester?
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(horizontal = 48.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("$subtitle · ${titles.size}", color = Color.White.copy(alpha = 0.55f), fontSize = 16.sp, modifier = Modifier.padding(bottom = 3.dp))
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(horizontal = 48.dp, vertical = 10.dp)
        ) {
            items(titles.size, key = { i -> "${titles[i].type}:${titles[i].tmdbId}" }) { i ->
                PosterCard(titles[i], onOpen, if (i == 0) firstFocus else null)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PosterCard(t: LumioPlatformTitle, onOpen: (String, Int) -> Unit, focus: FocusRequester?) {
    var focused by remember { mutableStateOf(false) }
    Column(modifier = Modifier.width(150.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(
            onClick = { onOpen(t.type, t.tmdbId) },
            shape = CardDefaults.shape(RoundedCornerShape(14.dp)),
            border = CardDefaults.border(
                focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(14.dp))
            ),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            modifier = Modifier
                .fillMaxWidth()
                .height(225.dp)
                .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                .onFocusChanged { focused = it.hasFocus }
        ) {
            Box(Modifier.fillMaxSize().background(Color(0xFF1C1C1E))) {
                if (t.poster != null) {
                    AsyncImage(model = t.poster, contentDescription = t.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(t.title, color = Color.White, fontSize = 16.sp, modifier = Modifier.align(Alignment.Center).padding(10.dp))
                }
            }
        }
        // Titre lisible seulement pour l'affiche choisie (moins de texte à l'écran), année et type en dessous
        Text(
            t.title,
            color = if (focused) Color.White else Color.White.copy(alpha = 0.75f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            fontSize = 16.sp
        )
        Text(
            listOfNotNull(if (t.type == "tv") "Série" else "Film", t.year).joinToString(" · "),
            color = Color.White.copy(alpha = 0.5f),
            maxLines = 1,
            fontSize = 14.sp
        )
    }
}

/** Vignette d'une plateforme : verre noir, logo en blanc (façon Apple TV). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun LumioPlatformTile(pf: LumioPlatform, on: Boolean = false, onClick: () -> Unit) {
    // Comme sur l'iPhone : carte sombre teintée de la couleur de la marque, icône officielle en couleur, nom
    val tint = brandColor(pf.color)
    Card(
        onClick = onClick,
        shape = CardDefaults.shape(RoundedCornerShape(20.dp)),
        colors = CardDefaults.colors(containerColor = Color(0xFF0C0C0E), focusedContainerColor = Color(0xFF0C0C0E)),
        border = CardDefaults.border(
            focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(2.dp, Color.White.copy(alpha = 0.9f)), shape = RoundedCornerShape(20.dp))
        ),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        modifier = Modifier.width(236.dp).height(92.dp)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.40f), tint.copy(alpha = 0.10f), Color(0xFF0C0C0E))))
                .border(
                    width = if (on) 2.dp else 1.dp,
                    color = if (on) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(20.dp)
                )
        ) {
            // Reflet léger en haut
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.45f)
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent)))
            )
            Row(
                Modifier.fillMaxSize().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                LumioPlatformIcon(pf, 58)
                Text(
                    pf.name,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Icône carrée de la plateforme (ou ses initiales sur un serveur trop ancien). */
@Composable
fun LumioPlatformIcon(pf: LumioPlatform, size: Int) {
    val shape = RoundedCornerShape((size * 0.24f).dp)
    Box(
        Modifier
            .width(size.dp)
            .height(size.dp)
            .clip(shape)
            .background(brandColor(pf.color))
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
        contentAlignment = Alignment.Center
    ) {
        if (pf.icon != null) {
            AsyncImage(model = pf.icon, contentDescription = pf.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Text(pf.name.filter { it.isLetterOrDigit() || it == '+' }.take(3), color = Color.White, fontWeight = FontWeight.Black, fontSize = (size * 0.32f).sp)
        }
    }
}

/** Plateformes déjà chargées (gardées pour l'accueil). */
private var platformsCache: List<LumioPlatform>? = null

/** Accueil : rangée « Plateformes » ; un clic ouvre la page de la plateforme. */
@Composable
fun LumioPlatformsHomeRow(onOpenPlatform: (String) -> Unit) {
    val context = LocalContext.current
    val client = remember { LumioClient.get(context) }
    var platforms by remember { mutableStateOf(platformsCache) }
    LaunchedEffect(Unit) {
        if (platforms != null) return@LaunchedEffect
        runCatching { client.platforms() }.onSuccess { json ->
            val arr = json.optJSONArray("platforms")
            platforms = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                arr!!.optJSONObject(i)?.toLumioPlatform()
            }.also { platformsCache = it }
        }
    }
    val list = platforms ?: return
    if (list.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            "Plateformes",
            color = NuvioTheme.colors.TextPrimary,
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 48.dp)
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(horizontal = 48.dp, vertical = 6.dp)) {
            items(list, key = { it.id }) { pf -> LumioPlatformTile(pf) { onOpenPlatform(pf.id) } }
        }
    }
}

/** Ouvre la page d'une plateforme depuis l'accueil (fourni par la navigation). */
val LocalLumioOpenPlatform = androidx.compose.runtime.staticCompositionLocalOf<((String) -> Unit)?> { null }
