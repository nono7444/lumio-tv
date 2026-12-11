@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

// Lumio TV : onglet Live TV façon appli de chaîne (Canal+, Molotov…).
// En haut : le programme en cours de la chaîne sélectionnée, en grand (image, titre, horaire, progression, à suivre).
// En dessous : une grille de vignettes 16:9 — image du programme, logo de la chaîne, titre, temps restant, barre de progression.
// Le programme vient du serveur Lumio (/api/iptv/guide : guide de la source IPTV, images TMDB).

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.lumio.LumioClient
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class GuideProg(val start: Long, val end: Long, val title: String, val desc: String, val img: String?)

/** Programme d'une chaîne (en cours d'abord). */
data class GuideChannel(val name: String, val logo: String?, val progs: List<GuideProg>) {
    fun current(now: Long): GuideProg? = progs.firstOrNull { it.start <= now && it.end > now }
    fun next(now: Long): GuideProg? = progs.firstOrNull { it.start > now }
}

/** « TF1 », « tf1 · FHD », « TF1 HD » → « tf1 » : pour relier les chaînes de la liste et celles du guide. */
fun guideKey(name: String): String =
    splitVariant(name).first.lowercase(Locale.FRANCE)
        .replace(Regex("""[^a-z0-9+]"""), "")

/**
 * Guide d'une chaîne de la liste : son nom, puis sans « FR » ni qualité (« FR - TF1 FHD » → TF1),
 * et pour les chaînes « +1 » (même programme une heure plus tard) le guide de la chaîne d'origine décalé d'une heure.
 */
fun guideFor(guide: Map<String, GuideChannel>, name: String): GuideChannel? {
    val k = guideKey(name)
    guide[k]?.let { return it }
    val clean = k.removePrefix("fr").replace(Regex("""(fhd|uhd|hd|4k|sd|hevc|h265|raw|backup|vip)+$"""), "")
    guide[clean]?.let { return it }
    val base = clean.removeSuffix("+1")
    if (base != clean && base.isNotEmpty()) {
        val g = guide[base] ?: guide["fr$base"] ?: return null
        val h = 3_600_000L
        return g.copy(name = "${g.name} +1", progs = g.progs.map { it.copy(start = it.start + h, end = it.end + h) })
    }
    return null
}

private val HOUR = SimpleDateFormat("HH:mm", Locale.FRANCE)
private fun hour(t: Long) = HOUR.format(Date(t))

private fun parseGuide(json: JSONObject): Map<String, GuideChannel> {
    val arr = json.optJSONArray("channels") ?: return emptyMap()
    val out = HashMap<String, GuideChannel>()
    for (i in 0 until arr.length()) {
        val c = arr.optJSONObject(i) ?: continue
        val pa = c.optJSONArray("progs")
        val progs = (0 until (pa?.length() ?: 0)).mapNotNull { j ->
            val p = pa!!.optJSONObject(j) ?: return@mapNotNull null
            val title = p.optString("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            GuideProg(
                start = p.optLong("start"),
                end = p.optLong("end"),
                title = title,
                desc = p.optString("desc"),
                img = p.optString("img").takeIf { it.startsWith("https://") }
            )
        }
        val name = c.optString("name")
        if (name.isNotBlank()) out[guideKey(name)] = GuideChannel(name, c.optString("logo").takeIf { it.startsWith("http") }, progs)
    }
    return out
}

/** Heure actuelle, mise à jour toutes les 30 s (barres de progression, « encore 12 min »). */
@Composable
fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/**
 * Guide des chaînes de la catégorie affichée (serveur Lumio). Les catégories déjà lues restent en mémoire ;
 * relu toutes les 10 minutes. Vide si la source n'est pas celle du serveur (pas de guide).
 */
@Composable
fun rememberLiveGuide(client: LumioClient, group: String?, enabled: Boolean, personal: Boolean = false): Map<String, GuideChannel> {
    var guide by remember { mutableStateOf<Map<String, GuideChannel>>(emptyMap()) }
    LaunchedEffect(group, enabled, personal) {
        if (!enabled) return@LaunchedEffect
        // « Toutes » et « Favoris » : les généralistes (les plus regardées)
        val g = group?.takeIf { !it.startsWith("★") && it != "Toutes" && it != "4K" } ?: "Généralistes"
        while (true) {
            runCatching { client.iptvGuide(g, personal) }.getOrNull()?.let { guide = guide + parseGuide(it) }
            delay(10 * 60_000L)
        }
    }
    return guide
}

private val Live = Color(0xFFFF453A)

/** Bandeau du haut, compact : programme en cours de la chaîne sélectionnée (laisse la place aux chaînes). */
@Composable
fun LiveHero(entry: LiveEntry?, guide: GuideChannel?, now: Long, modifier: Modifier = Modifier) {
    val cur = guide?.current(now)
    val next = guide?.next(now)
    Box(modifier = modifier.fillMaxWidth().height(118.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF141519))) {
        // Image du programme à droite, fondue vers la gauche sous le texte
        if (cur?.img != null) {
            AsyncImage(
                model = cur.img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxHeight().fillMaxWidth(0.5f).align(Alignment.CenterEnd)
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(0f to Color(0xFF141519), 0.5f to Color(0xFF141519), 0.8f to Color(0x66141519), 1f to Color(0x00141519))
                )
            )
        }
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            if (entry?.logo != null) {
                AsyncImage(model = entry.logo, contentDescription = entry.name, contentScale = ContentScale.Fit, modifier = Modifier.height(52.dp).width(92.dp))
            }
            Column(Modifier.weight(1f).fillMaxWidth(0.6f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(entry?.name ?: "", color = Color(0xCCFFFFFF), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    LiveDot()
                }
                if (cur != null) {
                    Text(cur.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${hour(cur.start)} – ${hour(cur.end)} · encore ${remaining(cur, now)}", color = Color(0xB3FFFFFF), fontSize = 15.sp, maxLines = 1)
                        ProgressBar(cur, now, Modifier.width(140.dp))
                    }
                    if (next != null) {
                        Text("Ensuite · ${hour(next.start)}  ${next.title}", color = Color(0x80FFFFFF), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else if (entry != null) {
                    // Pas de guide pour cette chaîne : discret, sans grand titre
                    Text("Pas de programme annoncé pour cette chaîne", color = Color(0x80FFFFFF), fontSize = 16.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun LiveDot() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(Live, CircleShape))
        Text("EN DIRECT", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
    }
}

private fun remaining(p: GuideProg, now: Long): String {
    val min = ((p.end - now) / 60_000L).coerceAtLeast(1)
    return if (min >= 60) "${min / 60} h ${(min % 60).toString().padStart(2, '0')}" else "$min min"
}

@Composable
private fun ProgressBar(p: GuideProg, now: Long, modifier: Modifier = Modifier) {
    val f = ((now - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)
    Box(modifier.height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(Color.White))
    }
}

/** Vignette d'une chaîne : image du programme en cours, logo, titre, temps restant, progression. */
@Composable
fun LiveCard(
    entry: LiveEntry,
    guide: GuideChannel?,
    now: Long,
    fav: Boolean,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val cur = guide?.current(now)
    val shape = RoundedCornerShape(14.dp)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).onFocusChanged { if (it.isFocused) onFocused() },
            shape = CardDefaults.shape(shape),
            border = CardDefaults.border(focusedBorder = Border(border = BorderStroke(3.dp, Color.White), shape = shape)),
            scale = CardDefaults.scale(focusedScale = 1.04f),
            colors = CardDefaults.colors(containerColor = Color(0xFF1B1C21), focusedContainerColor = Color(0xFF24262D))
        ) {
            Box(Modifier.fillMaxSize()) {
                if (cur?.img != null) {
                    AsyncImage(model = cur.img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color(0xD9000000))))
                    LogoBadge(entry, Modifier.align(Alignment.TopStart).padding(8.dp))
                } else {
                    // Pas d'image : le logo de la chaîne, centré
                    CenteredLogo(entry)
                }
                if (fav) Text("★", color = Color(0xFFFFC93C), fontSize = 18.sp, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                if (cur != null) {
                    ProgressBar(cur, now, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp))
                }
            }
        }
        Column(Modifier.padding(horizontal = 2.dp)) {
            Text(
                cur?.title ?: entry.name,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (cur != null) "${entry.name} · encore ${remaining(cur, now)}"
                else entry.variants.joinToString(" · ") { it.quality.ifEmpty { "STD" } },
                color = Color(0x99FFFFFF),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LogoBadge(entry: LiveEntry, modifier: Modifier) {
    Box(modifier.background(Color(0xB3000000), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp)) {
        if (entry.logo != null) {
            AsyncImage(model = entry.logo, contentDescription = entry.name, contentScale = ContentScale.Fit, modifier = Modifier.height(20.dp).width(44.dp))
        } else {
            Text(entry.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun BoxScope.CenteredLogo(entry: LiveEntry) {
    if (entry.logo != null) {
        AsyncImage(
            model = entry.logo,
            contentDescription = entry.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.5f).fillMaxHeight(0.5f)
        )
    } else {
        Text(entry.name.take(3).uppercase(), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black, modifier = Modifier.align(Alignment.Center))
    }
}
