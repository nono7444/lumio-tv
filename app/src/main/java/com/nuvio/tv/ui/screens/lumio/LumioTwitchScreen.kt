@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

// Lumio TV : Twitch (compte admin seulement), même charte que l'univers Twitch du téléphone :
// fond violet nuit qui prend la couleur du live le plus regardé, onglets soulignés « Suivis · Live · Catégories »,
// pastille rouge des spectateurs, badge « Live », accent violet Twitch. Focus = carte agrandie avec contour blanc.
// Suivis : Live maintenant !, Regarder la suite, rediffusions enregistrées et par chaîne. Live : lives FR par catégorie.
// Catégories : jaquettes → lives de la catégorie. OK = lecture dans le lecteur de Lumio TV. Code original Lumio.

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.lumio.LumioClient
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch
import org.json.JSONObject

private val TwitchPurple = Color(0xFF9146FF)
private val TwitchSoft = Color(0xFFBF94FF)
private val TwRed = Color(0xFFEB0400)
private val TwGlass = Color.White.copy(alpha = 0.09f)

private fun viewersOf(n: Int): String = if (n >= 1000) String.format(java.util.Locale.FRANCE, if (n >= 10000) "%.0f k" else "%.1f k", n / 1000.0) else n.toString()
private fun liveThumb(login: String) = "https://static-cdn.jtvnw.net/previews-ttv/live_user_${login}-640x360.jpg?t=${System.currentTimeMillis() / 60000}"

private data class TwLive(val title: String, val viewers: Int, val game: String?)
private data class TwStream(val login: String, val name: String, val avatar: String?, val title: String, val viewers: Int, val game: String?, val thumb: String?)
private data class TwGame(val name: String, val label: String, val viewers: Int, val box: String?)
private enum class TwTab(val label: String) { FOLLOW("Suivis"), LIVE("Live"), CATS("Catégories") }
private data class TwVod(val id: String, val title: String, val length: Int, val createdAt: String, val thumb: String?, val games: List<String>, val progress: Float)
private data class TwChannel(val login: String, val name: String, val avatar: String?, val live: TwLive?, val vods: List<TwVod>)
private data class TwSaved(val title: String, val channel: String, val length: Int, val thumb: String?, val url: String, val progress: Float)

private fun thumbOf(raw: String?): String? =
    raw?.takeIf { it.startsWith("http") }
        ?.replace("%{width}", "640")?.replace("%{height}", "360")
        ?.replace("{width}", "640")?.replace("{height}", "360")

private fun parseChannels(json: JSONObject): List<TwChannel> {
    val arr = json.optJSONArray("channels") ?: return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        val c = arr.optJSONObject(i) ?: return@mapNotNull null
        val live = c.optJSONObject("live")?.let { TwLive(it.optString("title"), it.optInt("viewers"), it.optString("game").takeIf { g -> g.isNotBlank() && g != "null" }) }
        val va = c.optJSONArray("vods")
        val vods = (0 until (va?.length() ?: 0)).mapNotNull { j ->
            val v = va!!.optJSONObject(j) ?: return@mapNotNull null
            val ch = v.optJSONArray("chapters")
            val games = (0 until (ch?.length() ?: 0)).mapNotNull { k -> ch!!.optJSONObject(k)?.optString("game")?.takeIf { it.isNotBlank() } }.distinct()
            val pr = v.optJSONObject("progress")
            val len = v.optInt("length")
            TwVod(
                id = v.optString("id"),
                title = v.optString("title"),
                length = len,
                createdAt = v.optString("createdAt"),
                thumb = thumbOf(v.optString("thumb")),
                games = games,
                progress = if (pr == null || len <= 0) 0f else if (pr.optBoolean("done")) 1f else (pr.optDouble("pos", 0.0) / len).toFloat().coerceIn(0f, 1f)
            )
        }
        TwChannel(c.optString("login"), c.optString("name").ifBlank { c.optString("login") }, c.optString("avatar").takeIf { it.startsWith("http") }, live, vods)
    }
}

private fun duration(sec: Int): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    return if (h > 0) "$h h ${m.toString().padStart(2, '0')}" else "$m min"
}

private fun dayOf(iso: String): String = runCatching {
    val d = java.time.OffsetDateTime.parse(iso).atZoneSameInstant(java.time.ZoneId.systemDefault()).toLocalDate()
    val today = java.time.LocalDate.now()
    when (d) {
        today -> "Aujourd'hui"
        today.minusDays(1) -> "Hier"
        else -> d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.FRANCE))
    }
}.getOrDefault("")

@Composable
fun LumioTwitchScreen(onPlay: (url: String, title: String) -> Unit) {
    val context = LocalContext.current
    val client = remember { LumioClient.get(context) }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(TwTab.FOLLOW) }
    var channels by remember { mutableStateOf<List<TwChannel>?>(null) }
    var saved by remember { mutableStateOf<List<TwSaved>>(emptyList()) }
    var games by remember { mutableStateOf<List<TwGame>?>(null) }
    var game by remember { mutableStateOf<String?>(null) }
    var lives by remember { mutableStateOf<List<TwStream>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { parseChannels(client.twitchChannels()) }
            .onSuccess { channels = it }
            .onFailure { error = it.message ?: "Twitch indisponible"; channels = emptyList() }
        saved = runCatching {
            client.twitchSaved().map { (o, url) ->
                val len = o.optInt("length")
                val pr = o.optJSONObject("progress")
                TwSaved(o.optString("title"), o.optString("channel"), len, thumbOf(o.optString("thumb")), url,
                    if (pr == null || len <= 0) 0f else (pr.optDouble("pos", 0.0) / len).toFloat().coerceIn(0f, 1f))
            }
        }.getOrDefault(emptyList())
        games = runCatching {
            val a = client.twitchGames().optJSONArray("games")
            (0 until (a?.length() ?: 0)).mapNotNull { i -> a!!.optJSONObject(i)?.let { TwGame(it.optString("name"), it.optString("label").ifBlank { it.optString("name") }, it.optInt("viewers"), thumbOf(it.optString("box"))) } }
        }.getOrDefault(emptyList())
    }
    LaunchedEffect(tab, game) {
        if (tab != TwTab.LIVE) return@LaunchedEffect
        lives = null
        lives = runCatching {
            val a = client.twitchBrowse(game, fr = true).optJSONArray("lives")
            (0 until (a?.length() ?: 0)).mapNotNull { i ->
                a!!.optJSONObject(i)?.let {
                    TwStream(it.optString("login"), it.optString("name"), it.optString("avatar").takeIf { x -> x.startsWith("http") }, it.optString("title"),
                        it.optInt("viewers"), it.optString("game").takeIf { g -> g.isNotBlank() && g != "null" }, thumbOf(it.optString("thumb")) ?: liveThumb(it.optString("login")))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun open(label: String, title: String, url: suspend () -> String) {
        if (opening != null) return
        opening = label
        scope.launch {
            runCatching { url() }
                .onSuccess { onPlay(it, title) }
                .onFailure { android.widget.Toast.makeText(context, it.message ?: "Lecture impossible", android.widget.Toast.LENGTH_LONG).show() }
            opening = null
        }
    }
    fun label(name: String?) = name?.let { n -> games?.firstOrNull { it.name == n }?.label ?: n }

    val onAir = remember(channels) {
        (channels ?: emptyList()).filter { it.live != null }
            .map { TwStream(it.login, it.name, it.avatar, it.live!!.title, it.live.viewers, it.live.game, liveThumb(it.login)) }
            .sortedByDescending { it.viewers }
    }
    val resume = remember(channels) {
        (channels ?: emptyList()).flatMap { c -> c.vods.filter { it.progress in 0.02f..0.97f }.map { c to it } }.take(12)
    }

    Box(Modifier.fillMaxSize()) {
        // Fond : le live le plus regardé, très flouté, sur un dégradé violet nuit (comme sur le téléphone)
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF3B1F6E), Color(0xFF12162A)))))
        val bg = onAir.firstOrNull()?.thumb ?: lives?.firstOrNull()?.thumb
        if (bg != null) AsyncImage(model = bg, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(60.dp), alpha = 0.55f)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x2615111F), Color(0x9915111F), Color(0xE615111F)))))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 28.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(26.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(34.dp)) {
                    TwTab.entries.forEach { t -> TabText(t.label, t == tab) { tab = t } }
                    if (opening != null) {
                        Spacer(Modifier.width(8.dp))
                        LumioLoadingBar(width = 140.dp, height = 4.dp, color = TwitchPurple, glow = TwitchSoft)
                    }
                }
            }
            val list = channels
            when (tab) {
                TwTab.FOLLOW -> when {
                    list == null -> item { Row(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalArrangement = Arrangement.Center) { LumioLoadingBar(color = TwitchPurple, glow = TwitchSoft) } }
                    list.isEmpty() -> item { Text(error ?: "Aucune chaîne suivie. Ajoute tes chaînes dans Lumio sur le téléphone (Twitch → Rediffs).", color = Color(0x99FFFFFF), fontSize = 18.sp) }
                    else -> {
                        item {
                            Section("Live maintenant !") {
                                if (onAir.isEmpty()) Text("Aucune de tes chaînes n'est en direct pour le moment.", color = Color(0x99FFFFFF), fontSize = 17.sp)
                                else LazyRow(horizontalArrangement = Arrangement.spacedBy(22.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                                    items(onAir, key = { it.login }) { l -> LiveCard(l, label(l.game)) { open(l.name, "${l.name} · en direct") { client.twitchLiveUrl(l.login) } } }
                                }
                            }
                        }
                        if (resume.isNotEmpty()) item {
                            Section("Regarder la suite") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(22.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                                    items(resume, key = { "r-" + it.second.id }) { (c, v) ->
                                        VodTile(v.thumb, v.title, listOf(c.name, dayOf(v.createdAt)).filter { it.isNotBlank() }.joinToString(" · "), v.progress, duration(v.length), c.avatar) {
                                            open(v.title, "${c.name} · ${v.title}") { client.twitchVodUrl(v.id) }
                                        }
                                    }
                                }
                            }
                        }
                        if (saved.isNotEmpty()) item {
                            Section("Enregistrées sur le serveur") {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(22.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                                    items(saved, key = { it.url }) { v ->
                                        VodTile(v.thumb, v.title, v.channel, v.progress, duration(v.length), null) { open(v.title, v.title) { v.url } }
                                    }
                                }
                            }
                        }
                        items(list.filter { it.vods.isNotEmpty() }, key = { "vods-" + it.login }) { c ->
                            Section(c.name, avatar = c.avatar) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(22.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                                    items(c.vods, key = { it.id }) { v ->
                                        VodTile(v.thumb, v.title, listOf(dayOf(v.createdAt), v.games.take(2).joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · "), v.progress, duration(v.length), null) {
                                            open(v.title, "${c.name} · ${v.title}") { client.twitchVodUrl(v.id) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                TwTab.LIVE -> {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                            item { Chip("Tout", game == null) { game = null } }
                            items((games ?: emptyList()).take(15), key = { "g-" + it.name }) { g -> Chip(g.label, game == g.name) { game = g.name } }
                        }
                    }
                    val l = lives
                    when {
                        l == null -> item { Row(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalArrangement = Arrangement.Center) { LumioLoadingBar(color = TwitchPurple, glow = TwitchSoft) } }
                        l.isEmpty() -> item { Text("Aucun live en français dans cette catégorie pour le moment.", color = Color(0x99FFFFFF), fontSize = 18.sp) }
                        else -> items(l.chunked(3), key = { "row-" + it.first().login }) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                                row.forEach { s -> LiveCard(s, label(s.game)) { open(s.name, "${s.name} · en direct") { client.twitchLiveUrl(s.login) } } }
                            }
                        }
                    }
                }
                TwTab.CATS -> {
                    val g = games
                    when {
                        g == null -> item { Row(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalArrangement = Arrangement.Center) { LumioLoadingBar(color = TwitchPurple, glow = TwitchSoft) } }
                        g.isEmpty() -> item { Text("Catégories indisponibles pour le moment.", color = Color(0x99FFFFFF), fontSize = 18.sp) }
                        else -> items(g.chunked(6), key = { "c-" + it.first().name }) { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                                row.forEach { c -> CategoryTile(c) { game = c.name; tab = TwTab.LIVE } }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Onglet texte souligné (« Suivis », « Live », « Catégories ») : blanc souligné quand choisi, violet clair au focus. */
@Composable
private fun TabText(text: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = Modifier.onFocusChanged { focused = it.isFocused },
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.06f)
    ) {
        Column(horizontalAlignment = Alignment.Start) {
            Text(text, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = when { focused -> TwitchSoft; selected -> Color.White; else -> Color(0xB3FFFFFF) })
            Spacer(Modifier.height(6.dp))
            Box(Modifier.width(if (selected) 100.dp else 0.dp).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (focused) TwitchSoft else Color.White))
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    androidx.tv.material3.Surface(
        onClick = onClick,
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(RoundedCornerShape(26.dp)),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = if (on) Color.White else TwGlass, contentColor = if (on) Color.Black else Color.White,
            focusedContainerColor = TwitchPurple, focusedContentColor = Color.White
        ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.06f)
    ) { Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)) }
}

@Composable
private fun Section(title: String, avatar: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (avatar != null) AsyncImage(model = avatar, contentDescription = null, modifier = Modifier.size(34.dp).clip(CircleShape))
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        content()
    }
}

/** Carte d'un live : vignette 16:9, badge « Live », spectateurs (pastille rouge), puis avatar, chaîne, titre, jeu. */
@Composable
private fun LiveCard(l: TwStream, game: String?, onClick: () -> Unit) {
    Column(Modifier.width(400.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TileFrame(onClick) {
            AsyncImage(model = l.thumb, contentDescription = l.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Row(Modifier.align(Alignment.TopEnd).padding(10.dp).background(Color(0x99000000), RoundedCornerShape(14.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(TwRed))
                Text("Live", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            Text("${viewersOf(l.viewers)} spectateurs", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).background(Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (l.avatar != null) AsyncImage(model = l.avatar, contentDescription = null, modifier = Modifier.size(42.dp).clip(CircleShape))
            Column(Modifier.weight(1f)) {
                Text(l.name, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(l.title, fontSize = 15.sp, color = Color(0xD9FFFFFF), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (game != null) Text(game, fontSize = 15.sp, color = Color(0x99EBEBF5), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Rediffusion : vignette avec la durée en bas à droite et la barre d'avancement, puis titre et infos. */
@Composable
private fun VodTile(thumb: String?, title: String, meta: String, progress: Float, length: String, avatar: String?, onClick: () -> Unit) {
    Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TileFrame(onClick) {
            if (thumb != null) AsyncImage(model = thumb, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(length, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color(0xB3000000), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp))
            if (progress > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color(0x40FFFFFF))) {
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Color.White))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (avatar != null) AsyncImage(model = avatar, contentDescription = null, modifier = Modifier.size(24.dp).clip(CircleShape))
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(meta, fontSize = 14.sp, color = Color(0x99EBEBF5), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Catégorie : jaquette 3:4, nom, spectateurs avec la pastille rouge. */
@Composable
private fun CategoryTile(g: TwGame, onClick: () -> Unit) {
    Column(Modifier.width(180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Card(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f),
            shape = CardDefaults.shape(RoundedCornerShape(8.dp)),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(8.dp))),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            colors = CardDefaults.colors(containerColor = TwGlass)
        ) { if (g.box != null) AsyncImage(model = g.box, contentDescription = g.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Text(g.label, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(TwRed))
            Text(viewersOf(g.viewers), fontSize = 14.sp, color = Color(0x99EBEBF5))
        }
    }
}

/** Cadre 16:9 focusable : agrandi avec contour blanc au focus. */
@Composable
private fun TileFrame(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
        shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(10.dp))),
        scale = CardDefaults.scale(focusedScale = 1.05f),
        colors = CardDefaults.colors(containerColor = TwGlass)
    ) { Box(Modifier.fillMaxSize(), content = content) }
}
