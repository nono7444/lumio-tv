@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder

// Lumio : onglet Live TV, comme sur l'iPhone. Les sources (listes IPTV M3U / Xtream) sont celles ajoutées
// dans Lumio sur le téléphone : il les envoie au serveur Lumio (sur ton compte), la TV les lit de là.
// Chaînes groupées (France d'abord), favoris, lecture dans le lecteur de Lumio TV.

import android.content.Context
import org.json.JSONObject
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.focus.focusRequester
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
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class LiveChannel(val key: String, val name: String, val logo: String?, val group: String, val url: String, val headers: Map<String, String>)
private data class LiveSourceInfo(val id: String, val name: String, val kind: String, val url: String)

private const val FAVORITES = "★ Favoris"
private const val ALL = "Toutes"

private fun attr(line: String, name: String): String? =
    Regex("""$name="([^"]*)"""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

/** Liste M3U étendue → chaînes en direct (les films / séries à la demande des listes Xtream sont ignorés). */
private fun parseM3u(text: String, sourceId: String, max: Int = 30_000): List<LiveChannel> {
    val out = ArrayList<LiveChannel>()
    var name: String? = null
    var logo: String? = null
    var group: String? = null
    var headers = HashMap<String, String>()
    for (raw in text.lineSequence()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        when {
            line.startsWith("#EXTINF", ignoreCase = true) -> {
                val comma = line.lastIndexOf(',')
                name = (if (comma >= 0) line.substring(comma + 1) else "").trim().ifBlank { attr(line, "tvg-name") ?: "Chaîne" }
                logo = attr(line, "tvg-logo")
                group = attr(line, "group-title")
                headers = HashMap()
            }
            line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                val kv = line.substring(11)
                val k = kv.substringBefore('=')
                val v = kv.substringAfter('=', "")
                if (k.contains("user-agent", true)) headers["User-Agent"] = v
                if (k.contains("referrer", true) || k.contains("referer", true)) headers["Referer"] = v
            }
            line.startsWith("#EXTGRP:", ignoreCase = true) -> if (group == null) group = line.substring(8).trim()
            !line.startsWith("#") -> {
                val n = name
                if (n != null && !Regex("""/(movie|series)/""", RegexOption.IGNORE_CASE).containsMatchIn(line)) {
                    out += LiveChannel("$sourceId:${out.size}:$n", n, logo, group ?: "Autres", line, headers)
                    if (out.size >= max) return out
                }
                name = null
            }
        }
    }
    return out
}

private fun isFrench(group: String) = Regex("""\b(fr|france|français|french)\b""", RegexOption.IGNORE_CASE).containsMatchIn(group)

/** Liste gardée sur la box (dossier des fichiers, pas le cache vidé par Android) : affichée tout de suite au lancement. */
private fun liveCacheFile(context: Context, src: LiveSourceInfo) =
    File(context.filesDir, "live2-${src.id.ifBlank { "x" }}-${src.url.hashCode()}.m3u")

/** Chaînes déjà gardées sur la box (même anciennes), ou null. */
private suspend fun cachedChannels(context: Context, src: LiveSourceInfo): Pair<List<LiveChannel>, Long>? = withContext(Dispatchers.IO) {
    val f = liveCacheFile(context, src)
    if (!f.exists()) null else runCatching { parseM3u(f.readText(), src.id) to f.lastModified() }.getOrNull()
}

/** Télécharge la liste (et la garde sur la box). */
private suspend fun loadChannels(context: Context, src: LiveSourceInfo, force: Boolean): List<LiveChannel> = withContext(Dispatchers.IO) {
    val cache = liveCacheFile(context, src)
    val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < 6 * 3600_000
    val text = if (fresh && !force) cache.readText() else {
        val conn = URL(src.url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("User-Agent", "Lumio TV")
        val body = try {
            val code = conn.responseCode
            // Jamais l'adresse dans le message : elle contient les identifiants IPTV
            if (code !in 200..299) throw java.io.IOException("le fournisseur répond $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally { conn.disconnect() }
        runCatching { cache.writeText(body) }
        body
    }
    parseM3u(text, src.id)
}

/** Live TV : un seul onglet du menu, avec en haut « Chaînes » et « Matchs » (moins d'onglets dans la barre latérale). */
@Composable
fun LumioLiveScreen(onPlay: (LiveChannel) -> Unit) {
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0) }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(start = 48.dp, end = 48.dp, top = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Live TV", style = MaterialTheme.typography.headlineLarge, color = NuvioTheme.colors.TextPrimary, modifier = Modifier.padding(end = 16.dp))
            TabPill("📺  Chaînes", tab == 0) { tab = 0 }
            TabPill("⚽  Matchs", tab == 1) { tab = 1 }
        }
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            if (tab == 0) LumioChannels(onPlay) else LumioMatchesScreen(onPlay, showTitle = false)
        }
    }
}

@Composable
private fun TabPill(label: String, on: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.height(44.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (on) Color.White else Color(0x22FFFFFF),
            contentColor = if (on) Color.Black else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black
        )
    ) { Text(label, fontWeight = FontWeight.Bold, maxLines = 1) }
}

@Composable
private fun LumioChannels(onPlay: (LiveChannel) -> Unit) {
    val context = LocalContext.current
    val client = remember { LumioClient.get(context) }
    val prefs = remember { context.getSharedPreferences("lumio_live", Context.MODE_PRIVATE) }
    var sources by remember { mutableStateOf<List<LiveSourceInfo>?>(null) }
    var source by remember { mutableStateOf<LiveSourceInfo?>(null) }
    var channels by remember { mutableStateOf<List<LiveChannel>?>(null) }
    var group by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Chaîne du serveur Lumio : mise en réserve anti-coupure avant le lecteur (LumioWarm.kt)
    val warm = rememberLumioWarm(onPlay)
    fun play(ch: LiveChannel) = warm.play(ch)
    // Appui long : options de la chaîne (qualité, favori), comme « maintenir OK » sur IPTV Deck
    var menu by remember { mutableStateOf<LiveEntry?>(null) }
    androidx.activity.compose.BackHandler(enabled = menu != null && warm.warming == null) { menu = null }
    var favorites by remember { mutableStateOf(prefs.getStringSet("favorites", emptySet())!!.toSet()) }
    var reload by remember { mutableStateOf(0) }

    fun parseSources(json: JSONObject): List<LiveSourceInfo> {
        val arr = json.optJSONArray("sources")
        return (0 until (arr?.length() ?: 0)).mapNotNull { i ->
            arr!!.optJSONObject(i)?.let { LiveSourceInfo(it.optString("id"), it.optString("name"), it.optString("kind"), it.optString("url")) }
        }.filter { it.kind == "m3u" }
    }
    fun pickSource(list: List<LiveSourceInfo>) = list.firstOrNull { it.id == prefs.getString("source", null) } ?: list.firstOrNull()

    LaunchedEffect(Unit) {
        // Sources gardées sur la box : la liste s'affiche sans attendre le serveur
        prefs.getString("sources_json", null)?.let { saved ->
            runCatching { parseSources(JSONObject(saved)) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { list ->
                sources = list
                source = pickSource(list)
            }
        }
        runCatching { client.liveSources() }
            .onSuccess { json ->
                val list = parseSources(json)
                prefs.edit().putString("sources_json", json.toString()).apply()
                if (list != sources) {
                    sources = list
                    val keep = list.firstOrNull { it.id == source?.id && it.url == source?.url }
                    source = keep ?: pickSource(list)
                }
            }
            .onFailure { if (sources.isNullOrEmpty()) { error = it.message ?: "Serveur Lumio injoignable"; sources = emptyList() } }
    }
    LaunchedEffect(source?.id, source?.url, reload) {
        val src = source ?: return@LaunchedEffect
        error = null
        fun show(list: List<LiveChannel>) {
            channels = list
            val groups = list.map { it.group }.distinct()
            val g0 = group
            if (g0 == null || g0 !in groups + listOf(FAVORITES, ALL) || g0.startsWith("⚽")) group = when {
                favorites.any { f -> list.any { it.key == f } } -> FAVORITES
                src.id.startsWith("lumio-relay") -> groups.firstOrNull { !it.startsWith("⚽") && !it.contains("Matchs du jour", true) } ?: ALL
                else -> groups.firstOrNull(::isFrench) ?: groups.firstOrNull() ?: ALL
            }
        }
        // 1. Ce qui est gardé sur la box, tout de suite ; 2. la version fraîche en arrière-plan si elle a plus de 6 h
        val cached = if (reload == 0) cachedChannels(context, src) else null
        if (cached != null) {
            show(cached.first)
            // Serveur Lumio : liste rafraîchie toutes les 30 min (les matchs du jour changent) ; autres listes : 6 h
            val maxAge = if (src.id.startsWith("lumio-relay")) 30 * 60_000L else 6 * 3600_000L
            if (System.currentTimeMillis() - cached.second < maxAge) return@LaunchedEffect
        } else if (reload == 0) {
            channels = null
            group = null
        }
        runCatching { loadChannels(context, src, force = true) }
            .onSuccess { show(it) }
            .onFailure { if (cached == null) error = "Liste impossible à lire : ${(it.message ?: "erreur").replace(Regex("""https?://\S+"""), "(lien masqué)")}" }
    }

    fun toggleFavorite(ch: LiveChannel) {
        favorites = if (ch.key in favorites) favorites - ch.key else favorites + ch.key
        prefs.edit().putStringSet("favorites", favorites).apply()
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize().padding(start = 48.dp, end = 48.dp, top = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val list = sources
        if (list == null) {
            Text("Chargement…", color = NuvioTheme.colors.TextSecondary)
            return@Column
        }
        if (list.isEmpty()) {
            Text(
                error ?: "Aucune source Live TV. Sur ton téléphone : Lumio → Live TV → Sources, ajoute ta liste IPTV ; elle apparaîtra ici toute seule.",
                color = NuvioTheme.colors.TextSecondary,
                textAlign = TextAlign.Start
            )
            return@Column
        }
        // Sources (s'il y en a plusieurs) + recharger
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (list.size > 1) list.forEach { s ->
                Chip(s.name, s.id == source?.id) {
                    source = s
                    prefs.edit().putString("source", s.id).apply()
                }
            }
            Chip("↻ Recharger la liste", false) { reload++ }
        }
        val all = channels
        if (all == null) {
            Text(error ?: "Chargement des chaînes… (la première fois peut être un peu longue)", color = NuvioTheme.colors.TextSecondary)
            return@Column
        }
        val groups = remember(all, favorites) {
            // Sources du serveur Lumio : catégories dans l'ordre du serveur (Généralistes, 4K, Sport…)
            val g = all.map { it.group }.filterNot { it.startsWith("⚽") || it.contains("Matchs du jour", true) }.distinct().let { d ->
                if (source?.id?.startsWith("lumio-relay") == true) d else d.sortedWith(compareBy({ !isFrench(it) }, { it.lowercase() }))
            }
            listOfNotNull(FAVORITES.takeIf { favorites.isNotEmpty() }, ALL) + g
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            items(groups) { g -> Chip(g, g == group) { group = g } }
        }
        val shown = remember(all, group, favorites) {
            when (group) {
                // Favoris : toutes les versions de la chaîne (une seule est enregistrée)
                FAVORITES -> mergeVariants(all.filterNot { it.group.startsWith("⚽") }).filter { e -> e.variants.any { it.ch.key in favorites } }
                ALL, null -> mergeVariants(all.filterNot { it.group.startsWith("⚽") }.take(3000))
                else -> mergeVariants(all.filter { it.group == group })
            }
        }
        Text("${shown.size} chaîne${if (shown.size > 1) "s" else ""} · OK pour regarder · appui long : qualité et favoris", color = NuvioTheme.colors.TextTertiary, style = MaterialTheme.typography.labelMedium)
        LazyVerticalGrid(
            columns = GridCells.Fixed(6),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 48.dp, top = 4.dp)
        ) {
            items(shown, key = { it.key }) { e ->
                val shape = RoundedCornerShape(14.dp)
                val fav = e.variants.any { it.ch.key in favorites }
                Card(
                    onClick = { play(e.default.ch) },
                    onLongClick = { menu = e },
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 11f),
                    shape = CardDefaults.shape(shape),
                    border = CardDefaults.border(focusedBorder = Border(border = androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = shape)),
                    scale = CardDefaults.scale(focusedScale = 1.06f),
                    colors = CardDefaults.colors(containerColor = Color(0xFF16171D), focusedContainerColor = Color(0xFF262833))
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                            if (e.logo != null) {
                                AsyncImage(model = e.logo, contentDescription = e.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                            } else {
                                Text(e.name.take(2).uppercase(), color = Color.White, fontWeight = FontWeight.Black, style = MaterialTheme.typography.headlineSmall)
                            }
                        }
                        Text(
                            (if (fav) "★ " else "") + e.name,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        // Qualités disponibles (4K · FHD · HD) : la première est celle lancée par OK
                        if (e.variants.size > 1 || e.variants[0].quality.isNotEmpty()) {
                            Text(
                                e.variants.joinToString(" · ") { it.quality.ifEmpty { "STD" } },
                                color = Color(0x99FFFFFF),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }
    menu?.let { e ->
        val firstFocus = remember(e) { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(e) { kotlinx.coroutines.delay(150); runCatching { firstFocus.requestFocus() } }
        // Options de la chaîne : choisir la qualité, ajouter / retirer des favoris
        val fav = e.variants.any { it.ch.key in favorites }
        LumioSheet(onDismiss = { menu = null }, title = e.name, subtitle = "Qualité et favoris", width = 560.dp) {
            e.variants.forEachIndexed { i, v ->
                LumioOption(
                    title = "Regarder en ${v.quality.ifEmpty { "qualité standard" }}",
                    icon = androidx.compose.material.icons.Icons.Rounded.PlayArrow,
                    modifier = if (i == 0) Modifier.focusRequester(firstFocus) else Modifier
                ) { menu = null; play(v.ch) }
            }
            LumioSheetDivider()
            LumioOption(
                title = if (fav) "Retirer des favoris" else "Ajouter aux favoris",
                icon = if (fav) androidx.compose.material.icons.Icons.Rounded.Star else androidx.compose.material.icons.Icons.Rounded.StarBorder
            ) {
                favorites = if (fav) favorites - e.variants.map { it.ch.key }.toSet() else favorites + e.default.ch.key
                prefs.edit().putStringSet("favorites", favorites).apply()
                menu = null
            }
        }
    }
    LumioWarmOverlay(warm)
    }
}

@Composable
private fun Chip(label: String, on: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.height(40.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (on) Color.White else Color(0x22FFFFFF),
            contentColor = if (on) Color.Black else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black
        )
    ) { Text(label, maxLines = 1, fontWeight = FontWeight.SemiBold) }
}


@Composable
private fun MenuButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(48.dp),
        colors = ButtonDefaults.colors(
            containerColor = Color(0x1FFFFFFF),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black
        )
    ) { Text(label, maxLines = 1) }
}

// ——— Variantes d'une même chaîne (« TF1 · 4K », « TF1 · FHD », « TF1 · HD ») réunies en une seule tuile ———
data class LiveVariant(val ch: LiveChannel, val quality: String)
data class LiveEntry(val key: String, val name: String, val logo: String?, val variants: List<LiveVariant>) {
    /** Lancée par OK : la Full HD (la plus stable), sinon la HD, sinon la meilleure */
    val default: LiveVariant get() = variants.firstOrNull { it.quality == "FHD" } ?: variants.firstOrNull { it.quality == "HD" } ?: variants.first()
}
private val QUALITY = Regex("""^(.*?)\s*(?:[·|]|\s-)\s*(8K|4K|UHD|FHD|HD|SD|HEVC|H265|RAW|1080p?|720p?)\s*$""", RegexOption.IGNORE_CASE)
private val Q_ORDER = listOf("8K", "4K", "UHD", "FHD", "HD", "HEVC", "H265", "RAW", "SD", "")

fun splitVariant(name: String): Pair<String, String> {
    val m = QUALITY.find(name) ?: return name.trim() to ""
    val base = m.groupValues[1].trim()
    if (base.isEmpty()) return name.trim() to ""
    val q = m.groupValues[2].uppercase().let { if (it.startsWith("1080")) "FHD" else if (it.startsWith("720")) "HD" else it }
    return base to q
}

fun mergeVariants(list: List<LiveChannel>): List<LiveEntry> {
    val by = LinkedHashMap<String, MutableList<LiveVariant>>()
    val names = HashMap<String, String>()
    for (ch in list) {
        val (base, q) = splitVariant(ch.name)
        val k = "${ch.group}|${base.lowercase()}"
        by.getOrPut(k) { mutableListOf() } += LiveVariant(ch, q)
        names.putIfAbsent(k, base)
    }
    return by.map { (k, vs) ->
        val sorted = vs.sortedBy { v -> Q_ORDER.indexOf(v.quality).let { if (it < 0) Q_ORDER.size else it } }
        LiveEntry(key = k, name = names[k] ?: sorted.first().ch.name, logo = sorted.firstNotNullOfOrNull { it.ch.logo }, variants = sorted)
    }
}
