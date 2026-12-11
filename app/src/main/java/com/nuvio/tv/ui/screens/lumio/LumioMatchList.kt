@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

// Lumio : onglet « Matchs » sur la TV (comme sur le téléphone) — tous les sports du jour (foot, rugby, tennis, F1,
// basket, UFC…), en direct d'abord puis rangés par compétition, avec les chaînes de l'IPTV du serveur qui les diffusent.
// « Mes équipes » : les matchs des équipes favorites en tête (choisies ici, gardées sur la box).

import android.content.Context
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.em
import com.nuvio.tv.owntv.OwnTVIcon
import com.nuvio.tv.owntv.StageColors
import com.nuvio.tv.owntv.StageLiveBadge
import com.nuvio.tv.owntv.StageRadii
import com.nuvio.tv.owntv.StageSurface
import com.nuvio.tv.owntv.StageTag
import com.nuvio.tv.owntv.StageTool
import com.nuvio.tv.owntv.drawInnerRing
import com.nuvio.tv.owntv.mpx
import com.nuvio.tv.owntv.mpxSp
import com.nuvio.tv.owntv.stageAccent
import com.nuvio.tv.owntv.stageText
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.lumio.LumioClient
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject

private data class MatchChan(val id: String, val name: String, val logo: String?, val url: String)
private data class MatchRow(
    val id: String, val title: String, val sport: String, val comp: String?, val home: String?, val away: String?,
    val homeId: String?, val awayId: String?,
    val homeLogo: String?, val awayLogo: String?, val score: String?, val clock: String?, val hour: String,
    val live: Boolean, val done: Boolean, val tv: List<String>, val channels: List<MatchChan>
)
private data class FavTeam(val id: String, val name: String, val logo: String?, val sport: String)

private fun JSONObject.str(k: String): String? = optString(k).takeIf { it.isNotBlank() && it != "null" }

private val SPORT_ICON = mapOf(
    "Football" to "⚽", "Rugby" to "🏉", "Basket" to "🏀", "Tennis" to "🎾", "Sport auto" to "🏎", "Combat" to "🥊",
    "Hand" to "🤾", "Hockey" to "🏒", "Football US" to "🏈", "Baseball" to "⚾", "Golf" to "⛳", "Cyclisme" to "🚴", "Autres sports" to "🏅"
)
private val SPORT_ORDER = listOf("Football", "Rugby", "Tennis", "Basket", "Sport auto", "Combat", "Hand", "Hockey", "Football US", "Baseball", "Golf", "Cyclisme")
private fun icon(s: String) = SPORT_ICON[s] ?: "🏆"

/** Nom simplifié pour comparer deux équipes (« Paris Saint-Germain » = « PSG », sans « FC », accents…). */
private fun teamKey(t: String?): String =
    java.text.Normalizer.normalize(t ?: "", java.text.Normalizer.Form.NFD)
        .replace(Regex("""\p{Mn}+"""), "")
        .lowercase()
        .replace(Regex("""paris saint[- ]germain|paris sg"""), "psg")
        .replace(Regex("""\b(fc|afc|cf|ac|as|sc|us|rc|ogc|losc|stade|olympique|club|de|du|la|le)\b"""), " ")
        .replace(Regex("""[^a-z0-9]+"""), " ")
        .trim()

private fun MatchRow.favOf(teams: List<FavTeam>): Boolean = teams.any { t ->
    val k = teamKey(t.name)
    when {
        (homeId != null && homeId == t.id) || (awayId != null && awayId == t.id) -> true
        k.isEmpty() -> false
        home != null || away != null -> teamKey(home) == k || teamKey(away) == k
        // Programme du guide TV (« Rugby : Angleterre - France ») : le nom dans le titre, même sport
        else -> (t.sport.isEmpty() || t.sport == sport || sport == "Sport" || sport == "Autres sports") && " ${teamKey(title)} ".contains(" $k ")
    }
}

private fun loadTeams(prefs: android.content.SharedPreferences): List<FavTeam> = runCatching {
    val a = JSONArray(prefs.getString("teams_json", "[]"))
    (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { FavTeam(it.optString("id"), it.optString("name"), it.str("logo"), it.optString("sport")) } }
}.getOrDefault(emptyList())

private fun saveTeams(prefs: android.content.SharedPreferences, teams: List<FavTeam>) {
    val a = JSONArray()
    teams.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("logo", it.logo ?: JSONObject.NULL).put("sport", it.sport)) }
    prefs.edit().putString("teams_json", a.toString()).apply()
}

private enum class Filter { TV, ALL, FAV }

@Composable
fun LumioMatchesScreen(onPlay: (LiveChannel) -> Unit, showTitle: Boolean = true) {
    val context = LocalContext.current
    val client = remember { LumioClient.get(context) }
    val prefs = remember { context.getSharedPreferences("lumio_live", Context.MODE_PRIVATE) }
    val warm = rememberLumioWarm(onPlay)
    var matches by remember { mutableStateOf<List<MatchRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var teams by remember { mutableStateOf(loadTeams(prefs)) }
    var filter by remember { mutableStateOf(Filter.TV) }
    var sport by remember { mutableStateOf<String?>(null) }
    var picker by remember { mutableStateOf(false) }

    // Scores et horaires rafraîchis toutes les 2 min tant que l'écran est affiché
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { client.iptvMatches() }
                .onSuccess { json ->
                    val arr = json.optJSONArray("matches")
                    matches = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                        val m = arr!!.optJSONObject(i) ?: return@mapNotNull null
                        val ch = m.optJSONArray("channels")
                        val chans = (0 until (ch?.length() ?: 0)).mapNotNull { j ->
                            ch!!.optJSONObject(j)?.let { MatchChan(it.optString("id"), it.optString("name"), it.str("logo"), it.optString("url")) }
                        }
                        val tv = m.optJSONArray("tv")
                        MatchRow(
                            id = m.optString("id"), title = m.optString("title"), sport = m.optString("sport"), comp = m.str("comp"),
                            home = m.str("home"), away = m.str("away"), homeId = m.str("homeId"), awayId = m.str("awayId"),
                            homeLogo = m.str("homeLogo"), awayLogo = m.str("awayLogo"),
                            score = m.str("score"), clock = m.str("clock"), hour = m.optString("hour"), live = m.optBoolean("live"), done = m.optBoolean("done"),
                            tv = (0 until (tv?.length() ?: 0)).map { tv!!.optString(it) }, channels = chans
                        )
                    }
                    error = null
                }
                .onFailure { if (matches == null) error = it.message ?: "Matchs indisponibles" }
            delay(120_000)
        }
    }

    fun toggleTeam(t: FavTeam) {
        val on = teams.any { it.id == t.id || teamKey(it.name) == teamKey(t.name) }
        teams = if (on) teams.filterNot { it.id == t.id || teamKey(it.name) == teamKey(t.name) } else teams + t
        saveTeams(prefs, teams)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize().padding(start = if (showTitle) 48.dp else 0.dp, end = if (showTitle) 48.dp else 0.dp, top = if (showTitle) 28.dp else 14.dp), verticalArrangement = Arrangement.spacedBy(12.mpx)) {
            if (showTitle) Text("Matchs", style = stageText(46, 800), color = StageColors.Text)
            val all = matches
            if (all == null) {
                Text(error ?: "Chargement des matchs du jour…", style = stageText(19, 400), color = StageColors.Muted)
                return@Column
            }
            val mine = all.filter { it.favOf(teams) }
            val sports = all.groupingBy { it.sport }.eachCount().toList()
                .sortedBy { (s, _) -> SPORT_ORDER.indexOf(s).let { if (it < 0) 99 else it } }
            // Filtres : mes équipes, à la télé (chaîne trouvée), tous ; puis les sports
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.mpx), contentPadding = PaddingValues(vertical = 4.dp)) {
                item { StageTool("Mes équipes${if (mine.isNotEmpty()) " · ${mine.size}" else ""}", OwnTVIcon.FAVORITE, active = filter == Filter.FAV, onClick = { filter = if (filter == Filter.FAV) Filter.TV else Filter.FAV }) }
                item { StageTool("À la télé", OwnTVIcon.LIVE_TV, active = filter == Filter.TV, onClick = { filter = Filter.TV }) }
                item { StageTool("Tous les matchs", OwnTVIcon.LIST, active = filter == Filter.ALL, onClick = { filter = Filter.ALL }) }
                item { StageTool("Choisir mes équipes", OwnTVIcon.ADD, onClick = { picker = true }) }
            }
            if (sports.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.mpx), contentPadding = PaddingValues(vertical = 2.dp)) {
                item { StageTool("Tous les sports", OwnTVIcon.SPORTS, active = sport == null, onClick = { sport = null }) }
                items(sports, key = { it.first }) { (s, n) -> StageTool("${icon(s)} $s · $n", OwnTVIcon.SPORTS, active = sport == s, onClick = { sport = if (sport == s) null else s }) }
            }
            val shown = all.filter { m ->
                (sport == null || m.sport == sport) && when (filter) {
                    Filter.FAV -> m.favOf(teams)
                    Filter.ALL -> true
                    Filter.TV -> !m.done && m.channels.isNotEmpty()
                }
            }
            val top = if (filter != Filter.FAV && sport == null) mine.filter { it.channels.isNotEmpty() || filter == Filter.ALL } else emptyList()
            val rest = shown.filterNot { it in top }
            // En direct, puis par compétition (dans l'ordre des horaires)
            val sections = buildList {
                if (top.isNotEmpty()) add("★ Mes équipes" to top)
                rest.filter { it.live }.takeIf { it.isNotEmpty() }?.let { add("● En direct" to it) }
                rest.filterNot { it.live || it.done }.groupBy { "${icon(it.sport)} ${it.comp ?: it.sport}" }.forEach { (k, v) -> add(k to v) }
                rest.filter { it.done }.takeIf { it.isNotEmpty() }?.let { add("✓ Terminés" to it) }
            }
            if (sections.isEmpty()) {
                Text(
                    when {
                        filter == Filter.FAV && teams.isEmpty() -> "Choisis tes équipes avec « ☆ Choisir mes équipes »."
                        filter == Filter.FAV -> "Aucun match de tes équipes aujourd'hui."
                        else -> "Aucun match diffusé sur tes chaînes pour le moment. « Tous les matchs » montre aussi les autres."
                    },
                    color = Color(0xB3FFFFFF)
                )
                return@Column
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 48.dp, top = 4.dp)) {
                sections.forEach { (title, list) ->
                    item(key = "h:$title") {
                        Text(
                            title.replace(Regex("^[^\\p{L}●]+"), "").uppercase(),
                            style = stageText(15, 800, 0.12.em),
                            color = if (title.startsWith("●")) Color(0xFFFF4D4D) else if (title.startsWith("★")) stageAccent.accent else StageColors.Muted,
                            modifier = Modifier.padding(top = 14.mpx, start = 6.mpx)
                        )
                    }
                    items(list, key = { "$title:${it.id}" }) { m -> MatchLine(m, m.favOf(teams)) { warm.play(it) } }
                }
            }
        }
        if (picker) TeamPicker(client = client, teams = teams, onToggle = { toggleTeam(it) }, onClose = { picker = false })
        LumioWarmOverlay(warm)
    }
}

@Composable
private fun Pill(label: String, on: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.height(40.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (on) Color.White else Color(0x22FFFFFF),
            contentColor = if (on) Color.Black else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black
        )
    ) { Text(label, maxLines = 1) }
}

/**
 * Un match, au design de la Live TV (thème « Stage » d'OwnTV) : à gauche l'heure 30/800 (ou EN DIRECT + minute),
 * la compétition en étiquette ; au milieu les deux équipes l'une sous l'autre (écusson, nom 22/700, score) ;
 * à droite les chaînes (la première en vert, focus = vert plein). Mes équipes : dégradé vert et anneau.
 */
@Composable
private fun MatchLine(m: MatchRow, fav: Boolean, onPlay: (LiveChannel) -> Unit) {
    val a = stageAccent
    val r = StageRadii.Row
    Row(
        modifier = Modifier.fillMaxWidth()
            .drawBehind {
                val cr = androidx.compose.ui.geometry.CornerRadius(r.toPx())
                if (fav) {
                    drawRoundRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(a.accent.copy(alpha = 0.26f), a.accent.copy(alpha = 0.08f))), cornerRadius = cr)
                    drawInnerRing(a.focus, 2.mpx.toPx(), r.toPx())
                } else drawRoundRect(Color.White.copy(alpha = 0.04f), cornerRadius = cr)
            }
            .padding(horizontal = 24.mpx, vertical = 18.mpx),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(28.mpx)
    ) {
        Column(modifier = Modifier.width(170.mpx), verticalArrangement = Arrangement.spacedBy(6.mpx)) {
            when {
                m.live -> {
                    StageLiveBadge("DIRECT")
                    m.clock?.let { Text(it, style = stageText(17, 700), color = Color(0xFFFF8A80)) }
                }
                m.done -> {
                    Text(m.hour, style = stageText(30, 800).copy(fontFeatureSettings = "tnum"), color = StageColors.Dim)
                    Text("Terminé", style = stageText(15, 700), color = StageColors.Dim)
                }
                else -> Text(m.hour, style = stageText(30, 800, (-0.5).mpxSp).copy(fontFeatureSettings = "tnum"), color = StageColors.Text)
            }
            StageTag("${icon(m.sport)} ${(m.comp ?: m.sport).uppercase()}")
        }
        val sc = m.score?.let { Regex("""(\d+)\D+(\d+)""").find(it)?.groupValues }
        if (m.home != null && m.away != null) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.mpx)) {
                TeamLine(m.home, m.homeLogo, sc?.get(1))
                TeamLine(m.away, m.awayLogo, sc?.get(2))
            }
        } else {
            Text(m.title, style = stageText(22, 700), color = StageColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        if (m.channels.isEmpty() || m.done) {
            Text(
                if (m.done) "" else if (m.tv.isNotEmpty()) m.tv.joinToString(" · ") + " — absente de ton IPTV" else "Pas de diffusion TV connue",
                style = stageText(16, 500), color = StageColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End,
                modifier = Modifier.width(520.mpx)
            )
        } else LazyRow(modifier = Modifier.width(620.mpx), horizontalArrangement = Arrangement.spacedBy(10.mpx, Alignment.End)) {
            items(m.channels.size, key = { m.channels[it].id }) { i ->
                val c = m.channels[i]
                StageSurface(
                    onClick = { onPlay(LiveChannel(key = "match:${m.id}:${c.id}", name = "${m.title} · ${c.name}", logo = c.logo, group = "match", url = c.url, headers = emptyMap())) },
                    radius = StageRadii.Tool,
                    modifier = Modifier.height(64.mpx),
                    idle = Modifier.drawBehind { drawRoundRect(if (i == 0) a.accent else Color.White.copy(alpha = 0.06f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(StageRadii.Tool.toPx())) },
                ) { focused ->
                    Row(Modifier.padding(horizontal = 14.mpx), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.mpx)) {
                        if (c.logo != null) AsyncImage(model = c.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(width = 52.mpx, height = 34.mpx))
                        else OwnTVIcon(OwnTVIcon.PLAY, if (focused || i == 0) a.onAccent else StageColors.Text, Modifier.size(18.mpx), filled = true)
                        Text(c.name, style = stageText(17, 800), color = if (focused || i == 0) a.onAccent else StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Une équipe : écusson sur une petite plaque, nom, score à droite. */
@Composable
private fun TeamLine(name: String, logo: String?, score: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.mpx)) {
        Box(Modifier.size(40.mpx).background(StageColors.ControlFill, RoundedCornerShape(8.mpx)), contentAlignment = Alignment.Center) {
            if (logo != null) AsyncImage(model = logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(30.mpx))
        }
        Text(name, style = stageText(22, 700), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (score != null) Text(score, style = stageText(24, 800).copy(fontFeatureSettings = "tnum"), color = StageColors.Text, modifier = Modifier.padding(end = 8.mpx))
    }
}

/** Choix des équipes : sport, puis compétition, puis les équipes (OK = ajouter / retirer). */
@Composable
private fun TeamPicker(client: LumioClient, teams: List<FavTeam>, onToggle: (FavTeam) -> Unit, onClose: () -> Unit) {
    var all by remember { mutableStateOf<List<FavTeamEntry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sport by remember { mutableStateOf<String?>(null) }
    var comp by remember { mutableStateOf<String?>(null) }
    BackHandler { onClose() }
    LaunchedEffect(Unit) {
        runCatching { client.iptvTeams() }
            .onSuccess { json ->
                val a = json.optJSONArray("teams")
                all = (0 until (a?.length() ?: 0)).mapNotNull { i ->
                    a!!.optJSONObject(i)?.let { FavTeamEntry(FavTeam(it.optString("id"), it.optString("name"), it.str("logo"), it.optString("sport")), it.str("comp") ?: it.optString("sport")) }
                }
            }
            .onFailure { error = it.message ?: "Équipes indisponibles" }
    }
    Box(modifier = Modifier.fillMaxSize().background(Color(0xF2050608))) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Mes équipes", style = MaterialTheme.typography.headlineMedium, color = Color.White, fontWeight = FontWeight.Black)
                Text(if (teams.isEmpty()) "aucune pour l'instant" else teams.joinToString(" · ") { it.name }, color = Color(0xFFFFB340), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Pill("Terminé", true) { onClose() }
            }
            val list = all
            if (list == null) {
                Text(error ?: "Chargement des équipes…", color = Color(0xB3FFFFFF))
                return@Column
            }
            val sports = list.map { it.team.sport }.distinct().sortedBy { s -> SPORT_ORDER.indexOf(s).let { if (it < 0) 99 else it } }
            val s0 = sport ?: sports.firstOrNull()
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(sports, key = { it }) { s -> Pill("${icon(s)} $s", s == s0) { sport = s; comp = null } }
            }
            val comps = list.filter { it.team.sport == s0 }.map { it.comp }.distinct()
            val c0 = comp?.takeIf { it in comps } ?: comps.firstOrNull()
            if (comps.size > 1) LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(comps, key = { it }) { c -> Pill(c, c == c0) { comp = c } }
            }
            val shown = list.filter { it.team.sport == s0 && it.comp == c0 }
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(bottom = 48.dp, top = 4.dp)
            ) {
                items(shown.size, key = { shown[it].team.id }) { i ->
                    val t = shown[i].team
                    val on = teams.any { it.id == t.id || teamKey(it.name) == teamKey(t.name) }
                    val shape = RoundedCornerShape(14.dp)
                    Card(
                        onClick = { onToggle(t) },
                        modifier = Modifier.fillMaxWidth().aspectRatio(1.2f),
                        shape = CardDefaults.shape(shape),
                        border = CardDefaults.border(
                            border = if (on) Border(BorderStroke(2.dp, Color(0xFFFFB340)), shape = shape) else Border.None,
                            focusedBorder = Border(border = BorderStroke(3.dp, Color.White), shape = shape)
                        ),
                        scale = CardDefaults.scale(focusedScale = 1.06f),
                        colors = CardDefaults.colors(containerColor = Color(0xFF16171D), focusedContainerColor = Color(0xFF262833))
                    ) {
                        Column(modifier = Modifier.fillMaxSize().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            if (t.logo != null) AsyncImage(model = t.logo, contentDescription = t.name, contentScale = ContentScale.Fit, modifier = Modifier.size(54.dp))
                            else Text(icon(t.sport), style = MaterialTheme.typography.headlineMedium)
                            Text((if (on) "★ " else "") + t.name, color = if (on) Color(0xFFFFB340) else Color.White, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }
    }
}

private data class FavTeamEntry(val team: FavTeam, val comp: String)
