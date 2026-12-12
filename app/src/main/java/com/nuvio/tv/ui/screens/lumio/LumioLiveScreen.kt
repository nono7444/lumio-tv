@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder

// Lumio : onglet Live TV, comme sur l'iPhone. Les sources (listes IPTV M3U / Xtream) sont celles ajoutées
// dans Lumio sur le téléphone : il les envoie au serveur Lumio (sur ton compte), la TV les lit de là.
// Chaînes groupées (France d'abord), favoris, lecture dans le lecteur de Lumio TV.

import android.content.Context
import com.nuvio.tv.owntv.OwnTVIcon
import androidx.compose.foundation.lazy.itemsIndexed
import com.nuvio.tv.owntv.StageColors
import com.nuvio.tv.owntv.StageTool
import com.nuvio.tv.owntv.mpx
import com.nuvio.tv.owntv.stageBackground
import com.nuvio.tv.owntv.stageText
import androidx.compose.foundation.layout.Spacer
import org.json.JSONObject
import java.net.URLEncoder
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

internal const val FAVORITES = "Favoris"
internal const val ALL = "Toutes"

private fun attr(line: String, name: String): String? =
    Regex("""$name="([^"]*)"""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() }

/** Liste M3U étendue → chaînes en direct (les films / séries à la demande des listes Xtream sont ignorés).
 *  Lecture ligne par ligne : les listes Xtream complètes (films + séries) dépassent la mémoire d'une box ;
 *  [keep] reçoit seulement les lignes des chaînes en direct (pour une copie légère sur la box). */
private fun parseM3u(lines: Sequence<String>, sourceId: String, max: Int = 30_000, keep: ((List<String>) -> Unit)? = null): List<LiveChannel> {
    val out = ArrayList<LiveChannel>()
    val block = ArrayList<String>()
    var name: String? = null
    var logo: String? = null
    var group: String? = null
    var headers = HashMap<String, String>()
    for (raw in lines) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        if (line.startsWith("#EXTINF", ignoreCase = true)) block.clear()
        if (line.startsWith("#EXT", ignoreCase = true) && !line.startsWith("#EXTM3U", ignoreCase = true)) block += line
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
                    keep?.invoke(block + line)
                    if (out.size >= max) return out
                }
                name = null
                block.clear()
            }
        }
    }
    return out
}

private fun isFrench(group: String) = Regex("""\b(fr|france|français|french)\b""", RegexOption.IGNORE_CASE).containsMatchIn(group)

/** Liste gardée sur la box (dossier des fichiers, pas le cache vidé par Android) : affichée tout de suite au lancement. */
// Le « ?v=… » que le serveur ajoute (sa version, la vérification de la nuit) ne change pas de fichier :
// sinon chaque mise à jour du serveur effaçait la liste gardée et la Live TV rechargeait tout
private fun liveCacheKey(url: String) = url.replace(Regex("[?&]v=[^&]*"), "")
private fun liveCacheFile(context: Context, src: LiveSourceInfo) =
    File(context.filesDir, "live3-${src.id.ifBlank { "x" }}-${liveCacheKey(src.url).hashCode()}.m3u")
/** Adresse exacte de la dernière liste gardée : si elle a changé (nouvelle version), on rafraîchit derrière. */
private fun liveCacheUrlFile(context: Context, src: LiveSourceInfo) = File(liveCacheFile(context, src).path + ".url")

/** Chaînes déjà gardées sur la box (même anciennes), ou null. */
private suspend fun cachedChannels(context: Context, src: LiveSourceInfo): Pair<List<LiveChannel>, Long>? = withContext(Dispatchers.IO) {
    val f = liveCacheFile(context, src)
    if (!f.exists()) null else runCatching {
        // Version de la liste changée côté serveur : gardée quand même (affichée tout de suite), mais vue comme ancienne
        val same = runCatching { liveCacheUrlFile(context, src).readText() == src.url }.getOrDefault(false)
        f.bufferedReader().useLines { parseM3u(it, src.id) } to (if (same) f.lastModified() else 0L)
    }.getOrNull()
}

/** Télécharge la liste (et la garde sur la box). */
private suspend fun loadChannels(context: Context, src: LiveSourceInfo, force: Boolean): List<LiveChannel> = withContext(Dispatchers.IO) {
    val cache = liveCacheFile(context, src)
    val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < 6 * 3600_000
    if (fresh && !force) return@withContext cache.bufferedReader().useLines { parseM3u(it, src.id) }
    val tmp = File(cache.path + ".part")
    try {
        // Lue au fil de l'eau : seules les chaînes en direct sont gardées (en mémoire et sur la box)
        val list = tmp.bufferedWriter().use { w ->
            w.write("#EXTM3U\n")
            val keep: (List<String>) -> Unit = { entry -> entry.forEach { w.write(it); w.write("\n") } }
            val xt = xtreamOf(src.url)
            // Abonnement Xtream : l'API ne renvoie que les chaînes en direct (bien plus léger que la liste complète)
            val viaApi = xt?.let { x ->
                runCatching { xtreamLines(x) }.getOrElse { e -> if ("limite" in (e.message ?: "")) throw e else null }
            }
            if (viaApi != null) parseM3u(viaApi.asSequence(), src.id, keep = keep)
            else httpGet(src.url).use { input -> input.bufferedReader().useLines { parseM3u(it, src.id, keep = keep) } }
        }
        runCatching { if (!tmp.renameTo(cache)) { tmp.copyTo(cache, overwrite = true); tmp.delete() } }
        runCatching { liveCacheUrlFile(context, src).writeText(src.url) }
        list
    } finally {
        tmp.delete()
    }
}

/** Ouvre une adresse ; jamais l'adresse dans le message d'erreur (elle contient les identifiants IPTV). */
private fun httpGet(url: String): java.io.InputStream {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 15_000
    conn.readTimeout = 60_000
    conn.setRequestProperty("User-Agent", "Lumio TV")
    val code = conn.responseCode
    if (code == 429) { conn.disconnect(); throw java.io.IOException("le fournisseur limite les téléchargements de la liste (trop d'essais). Réessaie dans 15 à 30 min.") }
    if (code !in 200..299) { conn.disconnect(); throw java.io.IOException("le fournisseur répond $code") }
    return conn.inputStream
}

private data class Xtream(val server: String, val user: String, val pass: String)

/** Lien Xtream « …/get.php?username=…&password=… » → serveur + identifiants, sinon null. */
private fun xtreamOf(url: String): Xtream? = runCatching {
    val u = android.net.Uri.parse(url)
    if (!(u.path ?: "").endsWith("get.php")) return@runCatching null
    val user = u.getQueryParameter("username") ?: return@runCatching null
    val pass = u.getQueryParameter("password") ?: return@runCatching null
    Xtream("${u.scheme}://${u.encodedAuthority}", user, pass)
}.getOrNull()

/** Chaînes en direct par l'API Xtream (lecture en flux, sans tout charger), écrites comme une liste M3U. */
private fun xtreamLines(x: Xtream): List<String> {
    val api = "${x.server}/player_api.php?username=${URLEncoder.encode(x.user, "UTF-8")}&password=${URLEncoder.encode(x.pass, "UTF-8")}"
    val cats = HashMap<String, String>()
    runCatching {
        httpGet("$api&action=get_live_categories").use { input ->
            android.util.JsonReader(input.reader()).use { r ->
                r.beginArray()
                while (r.hasNext()) {
                    var id: String? = null; var name: String? = null
                    r.beginObject()
                    while (r.hasNext()) when (r.nextName()) {
                        "category_id" -> id = r.nextStringOrNull()
                        "category_name" -> name = r.nextStringOrNull()
                        else -> r.skipValue()
                    }
                    r.endObject()
                    if (id != null && name != null) cats[id] = name
                }
                r.endArray()
            }
        }
    }
    val out = ArrayList<String>()
    val enc = { s: String -> URLEncoder.encode(s, "UTF-8").replace("+", "%20") }
    httpGet("$api&action=get_live_streams").use { input ->
        android.util.JsonReader(input.reader()).use { r ->
            r.beginArray()
            while (r.hasNext()) {
                var id: String? = null; var name: String? = null; var logo: String? = null; var cat: String? = null
                r.beginObject()
                while (r.hasNext()) when (r.nextName()) {
                    "stream_id" -> id = r.nextStringOrNull()
                    "name" -> name = r.nextStringOrNull()
                    "stream_icon" -> logo = r.nextStringOrNull()
                    "category_id" -> cat = r.nextStringOrNull()
                    else -> r.skipValue()
                }
                r.endObject()
                if (id == null || name.isNullOrBlank()) continue
                val group = cats[cat].orEmpty().replace("\"", "'")
                val icon = logo.orEmpty().replace("\"", "")
                out += "#EXTINF:-1 tvg-logo=\"$icon\" group-title=\"$group\",${name.replace("\n", " ").replace(',', '\u201A')}"
                out += "${x.server}/live/${enc(x.user)}/${enc(x.pass)}/$id.ts"
            }
            r.endArray()
        }
    }
    if (out.isEmpty()) throw java.io.IOException("aucune chaîne")
    return out
}

/** Valeur texte, nombre ou null (les champs Xtream changent de type selon les fournisseurs). */
private fun android.util.JsonReader.nextStringOrNull(): String? = when (peek()) {
    android.util.JsonToken.NULL -> { nextNull(); null }
    android.util.JsonToken.STRING, android.util.JsonToken.NUMBER -> nextString()
    android.util.JsonToken.BOOLEAN -> nextBoolean().toString()
    else -> { skipValue(); null }
}

/** Live TV : un seul onglet du menu, avec en haut « Chaînes » et « Matchs » (moins d'onglets dans la barre latérale). */
@Composable
fun LumioLiveScreen(onPlay: (LiveChannel) -> Unit) {
    // Design d'OwnTV (LumioOwnLive.kt, package owntv) : fond « Stage », liste des chaînes et scène à droite
    var matches by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // Fond « Stage » : peint sous toute l'appli (barre de gauche comprise) quand MainActivity le fait, sinon ici
    Box(modifier = Modifier.fillMaxSize().then(if (com.nuvio.tv.lumio.LumioDrawerMenu.stageRoot) Modifier else Modifier.stageBackground())) {
        if (matches) {
            androidx.activity.compose.BackHandler { matches = false }
            Column(Modifier.fillMaxSize().padding(start = 60.mpx, end = 60.mpx, top = 50.mpx)) {
                Row(horizontalArrangement = Arrangement.spacedBy(22.mpx), verticalAlignment = Alignment.CenterVertically) {
                    Text("Matchs", style = stageText(46, 800), color = StageColors.Text)
                    StageTool("Chaînes", OwnTVIcon.LIVE_TV, onClick = { matches = false })
                }
                LumioMatchesScreen(onPlay, showTitle = false)
            }
        } else LumioChannels(onPlay, onMatches = { matches = true })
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
private fun LumioChannels(onPlay: (LiveChannel) -> Unit, onMatches: () -> Unit) {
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
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val list = sources
        if (list == null) {
            // Chargement : l'animation Lumio, sans texte
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LumioLoadingBar(color = com.nuvio.tv.owntv.stageAccent.accent, glow = com.nuvio.tv.owntv.stageAccent.focus, track = com.nuvio.tv.owntv.StageColors.ControlFill) }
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
        val all = channels
        if (all == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (error != null) Text(error!!, color = NuvioTheme.colors.TextSecondary, textAlign = TextAlign.Center)
                else LumioLoadingBar(color = com.nuvio.tv.owntv.stageAccent.accent, glow = com.nuvio.tv.owntv.stageAccent.focus, track = com.nuvio.tv.owntv.StageColors.ControlFill)
            }
            return@Column
        }
        val groups = remember(all, favorites) {
            // Sources du serveur Lumio : catégories dans l'ordre du serveur (Généralistes, 4K, Sport…)
            val g = all.map { it.group }.filterNot { it.startsWith("⚽") || it.contains("Matchs du jour", true) }.distinct().let { d ->
                if (source?.id?.startsWith("lumio-relay") == true) d else d.sortedWith(compareBy({ !isFrench(it) }, { it.lowercase() }))
            }
            listOfNotNull(FAVORITES.takeIf { favorites.isNotEmpty() }, ALL) + g
        }
        val shown = remember(all, group, favorites) {
            when (group) {
                // Favoris : toutes les versions de la chaîne (une seule est enregistrée)
                FAVORITES -> mergeVariants(all.filterNot { it.group.startsWith("⚽") }).filter { e -> e.variants.any { it.ch.key in favorites } }
                ALL, null -> mergeVariants(all.filterNot { it.group.startsWith("⚽") }.take(3000))
                else -> mergeVariants(all.filter { it.group == group })
            }
        }
        // Programme TV (sources du serveur Lumio) et chaîne sélectionnée (affichée en grand à droite)
        // Serveur Lumio, ou abonnement perso (guide xmltvfr.fr par le serveur, catégories du même tri)
        val guide = rememberLiveGuide(
            client, group,
            enabled = source != null && source?.kind != "stremio",
            personal = source?.id?.startsWith("lumio-relay") != true
        )
        val now = rememberNow()
        var focused by remember(group) { mutableStateOf<LiveEntry?>(null) }
        val hero = focused ?: shown.firstOrNull()
        val counts = remember(all, groups, favorites) {
            groups.associateWith { g ->
                when (g) {
                    FAVORITES -> favorites.size
                    ALL -> all.size
                    else -> all.count { it.group == g }
                }
            }
        }
        // Design d'OwnTV : à gauche l'en-tête, les outils et les lignes de chaînes ; à droite l'heure,
        // l'aperçu vidéo en direct de la chaîne sélectionnée et son programme (LumioOwnLive.kt)
        var sheet by remember { mutableStateOf(false) }
        val nowMs = rememberMinuteClock()
        val heroIndex = shown.indexOfFirst { it.key == hero?.key }
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize().padding(start = 40.mpx, end = 60.mpx, top = 46.mpx), horizontalArrangement = Arrangement.spacedBy(44.mpx)) {
                Column(Modifier.weight(0.52f).fillMaxHeight()) {
                    OwnLiveHeader(if (group == ALL || group == null) "Toutes les chaînes" else group!!, shown.size)
                    Spacer(Modifier.height(20.mpx))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.mpx), verticalAlignment = Alignment.CenterVertically) {
                        StageTool("Catégories", OwnTVIcon.LIST, onClick = { sheet = true })
                        if (favorites.isNotEmpty()) StageTool("Favoris", OwnTVIcon.FAVORITE, active = group == FAVORITES, onClick = {
                            group = if (group == FAVORITES) groups.firstOrNull { it != FAVORITES && it != ALL } ?: ALL else FAVORITES
                        })
                        StageTool("Matchs", OwnTVIcon.SPORTS, onClick = onMatches)
                        if (list.size > 1) list.forEach { s ->
                            StageTool(s.name, OwnTVIcon.PLAYLIST, active = s.id == source?.id, onClick = {
                                source = s
                                prefs.edit().putString("source", s.id).apply()
                            })
                        }
                    }
                    Spacer(Modifier.height(18.mpx))
                    androidx.compose.foundation.lazy.LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.mpx),
                        contentPadding = PaddingValues(bottom = 40.mpx, top = 4.mpx)
                    ) {
                        itemsIndexed(shown, key = { _, e -> e.key }) { i, e ->
                            OwnLiveRow(
                                entry = e,
                                number = i + 1,
                                now = guideFor(guide, e.name)?.current(nowMs),
                                isFavorite = e.variants.any { it.ch.key in favorites },
                                nowMs = nowMs,
                                onFocus = { focused = e },
                                onClick = { play(e.default.ch) },
                                onLongClick = { menu = e }
                            )
                        }
                    }
                }
                Column(Modifier.weight(0.48f).fillMaxHeight()) {
                    OwnClock(nowMs, Modifier.align(Alignment.End))
                    Spacer(Modifier.height(16.mpx))
                    OwnLiveStagePane(
                        entry = hero,
                        number = if (heroIndex >= 0) heroIndex + 1 else null,
                        guide = hero?.let { guideFor(guide, it.name) },
                        // Aperçu vidéo seulement pour les chaînes du relais du serveur (une connexion partagée) :
                        // sur un abonnement perso (1 connexion), l'aperçu bloquerait l'ouverture de la chaîne
                        previewUrl = hero?.default?.ch?.url?.takeIf { "/api/iptv/r/" in it },
                        nowMs = nowMs
                    )
                    Spacer(Modifier.weight(1f))
                    OwnKeyHints(
                        listOf("OK" to "Regarder", "Maintenir OK" to "Qualité et favoris"),
                        Modifier.align(Alignment.End).padding(bottom = 34.mpx)
                    )
                }
            }
            if (sheet) OwnCategorySheet(
                groups = groups,
                counts = counts,
                selected = group,
                onSelect = { group = it },
                onReload = { reload++ },
                onDismiss = { sheet = false }
            )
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
