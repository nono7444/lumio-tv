@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

// Lumio : « Matchs du jour » sur la TV — une ligne par match (heure ou score en direct, équipes avec leurs
// logos, compétition) et les chaînes qui le diffusent ; OK sur une chaîne lance le direct (réserve anti-coupure).

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.lumio.LumioClient
import kotlinx.coroutines.delay
import org.json.JSONObject

private data class MatchChan(val id: String, val name: String, val logo: String?, val url: String)
private data class MatchRow(
    val id: String, val title: String, val sport: String, val comp: String?, val home: String?, val away: String?,
    val homeLogo: String?, val awayLogo: String?, val score: String?, val clock: String?, val hour: String,
    val live: Boolean, val tv: List<String>, val channels: List<MatchChan>
)

private fun JSONObject.str(k: String): String? = optString(k).takeIf { it.isNotBlank() && it != "null" }

private val SPORT_ICON = mapOf(
    "Football" to "⚽", "Rugby" to "🏉", "Basket" to "🏀", "Tennis" to "🎾", "Sport auto" to "🏎", "Combat" to "🥊",
    "Hand" to "🤾", "Hockey" to "🏒", "Football US" to "🏈", "Cyclisme" to "🚴", "Autres sports" to "🏅"
)

@Composable
fun LumioMatchList(client: LumioClient, onPlay: (LiveChannel) -> Unit) {
    var matches by remember { mutableStateOf<List<MatchRow>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Scores et horaires rafraîchis toutes les 2 min tant que la liste est affichée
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
                            home = m.str("home"), away = m.str("away"), homeLogo = m.str("homeLogo"), awayLogo = m.str("awayLogo"),
                            score = m.str("score"), clock = m.str("clock"), hour = m.optString("hour"), live = m.optBoolean("live"),
                            tv = (0 until (tv?.length() ?: 0)).map { tv!!.optString(it) }, channels = chans
                        )
                    }.filter { it.channels.isNotEmpty() }
                    error = null
                }
                .onFailure { if (matches == null) error = it.message ?: "Matchs indisponibles" }
            delay(120_000)
        }
    }
    val list = matches
    if (list == null) {
        Text(error ?: "Chargement des matchs du jour…", color = Color(0xB3FFFFFF))
        return
    }
    if (list.isEmpty()) {
        Text("Aucun match diffusé sur tes chaînes pour le moment.", color = Color(0xB3FFFFFF))
        return
    }
    Text("${list.size} match${if (list.size > 1) "s" else ""} · OK sur une chaîne pour regarder", color = Color(0x80FFFFFF), style = MaterialTheme.typography.labelMedium)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 48.dp, top = 4.dp)) {
        items(list, key = { it.id }) { m -> MatchLine(m, onPlay) }
    }
}

@Composable
private fun MatchLine(m: MatchRow, onPlay: (LiveChannel) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Color(0xFF1C1C1E), RoundedCornerShape(16.dp)).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Heure, ou DIRECT + minute
        Column(modifier = Modifier.width(110.dp)) {
            if (m.live) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(10.dp).background(Color(0xFFEA4335), CircleShape))
                    Text("DIRECT", color = Color(0xFFEA4335), fontWeight = FontWeight.Black, style = MaterialTheme.typography.labelLarge)
                }
                m.clock?.let { Text(it, color = Color(0xFFFF8A80), style = MaterialTheme.typography.labelMedium) }
            } else {
                Text(m.hour, color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge)
            }
            Text(
                "${SPORT_ICON[m.sport] ?: "🏆"} ${m.comp ?: m.sport}",
                color = Color(0x99FFFFFF), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall
            )
        }
        // Équipes et score
        if (m.home != null && m.away != null) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
                    Text(m.home, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                    m.homeLogo?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(34.dp)) }
                }
                Text(m.score ?: "vs", color = if (m.score != null) Color.White else Color(0x80FFFFFF), fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge, modifier = Modifier.width(70.dp), textAlign = TextAlign.Center)
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    m.awayLogo?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(34.dp)) }
                    Text(m.away, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            Text(m.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        }
        // Chaînes : OK pour regarder
        LazyRow(modifier = Modifier.width(420.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            items(m.channels, key = { it.id }) { c ->
                val shape = RoundedCornerShape(12.dp)
                Card(
                    onClick = {
                        onPlay(LiveChannel(key = "match:${m.id}:${c.id}", name = "${m.title} · ${c.name}", logo = c.logo, group = "match", url = c.url, headers = emptyMap()))
                    },
                    modifier = Modifier.width(150.dp).height(64.dp),
                    shape = CardDefaults.shape(shape),
                    border = CardDefaults.border(focusedBorder = Border(border = BorderStroke(3.dp, Color.White), shape = shape)),
                    scale = CardDefaults.scale(focusedScale = 1.08f),
                    colors = CardDefaults.colors(containerColor = Color(0xFF2C2C2E), focusedContainerColor = Color(0xFF3A3A3C))
                ) {
                    Row(modifier = Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (c.logo != null) AsyncImage(model = c.logo, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(width = 44.dp, height = 30.dp))
                        Text(c.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
