@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

// Lumio TV : onglet Twitch (compte admin seulement, comme sur le téléphone).
// En haut, les chaînes suivies en direct ; puis les rediffusions enregistrées sur le serveur ;
// puis, pour chaque chaîne, ses rediffusions (jeux joués, durée, avancement). OK = lecture dans le lecteur de Lumio TV.

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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

private data class TwLive(val title: String, val viewers: Int, val game: String?)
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
    var channels by remember { mutableStateOf<List<TwChannel>?>(null) }
    var saved by remember { mutableStateOf<List<TwSaved>>(emptyList()) }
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

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 28.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Twitch", style = MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary)
                opening?.let {
                    LumioGoogleSpinner(size = 24.dp, stroke = 3.dp)
                    Text("Ouverture : $it…", color = Color(0xB3FFFFFF), fontSize = 16.sp)
                }
            }
        }
        val list = channels
        when {
            list == null -> item { Row(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalArrangement = Arrangement.Center) { LumioGoogleSpinner() } }
            list.isEmpty() -> item {
                Text(error ?: "Aucune chaîne suivie. Ajoute tes chaînes dans Lumio sur le téléphone (Réglages → Twitch).", color = NuvioTheme.colors.TextSecondary, fontSize = 18.sp)
            }
            else -> {
                val lives = list.filter { it.live != null }
                item {
                    Section("En direct") {
                        if (lives.isEmpty()) {
                            Text("Aucune de tes chaînes n'est en direct pour le moment.", color = Color(0x99FFFFFF), fontSize = 16.sp)
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                                items(lives, key = { it.login }) { c ->
                                    LiveTile(c) { open(c.name, "${c.name} · en direct") { client.twitchLiveUrl(c.login) } }
                                }
                            }
                        }
                    }
                }
                if (saved.isNotEmpty()) item {
                    Section("Enregistrées sur le serveur") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            items(saved, key = { it.url }) { v ->
                                VodTile(v.thumb, v.title, listOf(v.channel, duration(v.length)).filter { it.isNotBlank() }.joinToString(" · "), v.progress) {
                                    open(v.title, v.title) { v.url }
                                }
                            }
                        }
                    }
                }
                items(list.filter { it.vods.isNotEmpty() }, key = { "vods-" + it.login }) { c ->
                    Section("Rediffusions · ${c.name}", avatar = c.avatar) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(vertical = 6.dp)) {
                            items(c.vods, key = { it.id }) { v ->
                                val meta = listOf(dayOf(v.createdAt), duration(v.length), v.games.take(2).joinToString(", ")).filter { it.isNotBlank() }.joinToString(" · ")
                                VodTile(v.thumb, v.title, meta, v.progress) { open(v.title, "${c.name} · ${v.title}") { client.twitchVodUrl(v.id) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, avatar: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (avatar != null) AsyncImage(model = avatar, contentDescription = null, modifier = Modifier.size(32.dp).clip(CircleShape))
            Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        content()
    }
}

@Composable
private fun LiveTile(c: TwChannel, onClick: () -> Unit) {
    val live = c.live ?: return
    Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    TileFrame(onClick) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF2A1450), Color(0xFF120A24)))))
        if (c.avatar != null) {
            AsyncImage(model = c.avatar, contentDescription = c.name, contentScale = ContentScale.Crop, modifier = Modifier.align(Alignment.Center).size(92.dp).clip(CircleShape))
        }
        Row(
            Modifier.align(Alignment.TopStart).padding(10.dp).background(Color(0xFFEB0400), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { Text("EN DIRECT", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        Text(
            "${live.viewers} spectateurs",
            color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).background(Color(0xB3000000), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
    TileText(c.name + (live.game?.let { " · $it" } ?: ""), live.title)
    }
}

@Composable
private fun VodTile(thumb: String?, title: String, meta: String, progress: Float, onClick: () -> Unit) {
    Column(Modifier.width(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TileFrame(onClick) {
            if (thumb != null) AsyncImage(model = thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(Color(0xFF1B1C21)))
            if (progress > 0f) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp).background(Color(0x55FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(TwitchPurple))
                }
            }
        }
        TileText(title, meta)
    }
}

@Composable
private fun TileFrame(onClick: () -> Unit, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Card(
        onClick = onClick,
        modifier = Modifier.width(300.dp).aspectRatio(16f / 9f),
        shape = CardDefaults.shape(shape),
        border = CardDefaults.border(focusedBorder = Border(border = BorderStroke(3.dp, Color.White), shape = shape)),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        colors = CardDefaults.colors(containerColor = Color(0xFF1B1C21), focusedContainerColor = Color(0xFF24262D))
    ) {
        Box(Modifier.fillMaxSize(), content = content)
    }
}

@Composable
private fun TileText(title: String, sub: String) {
    Column(Modifier.width(300.dp).padding(horizontal = 2.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) Text(sub, color = Color(0x99FFFFFF), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
