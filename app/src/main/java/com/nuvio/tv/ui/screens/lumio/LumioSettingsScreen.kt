@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

// Lumio TV : écran Réglages, à la place des paramètres de Nuvio.
// À gauche les rubriques, à droite le détail. Le compte admin a les onglets « Réglages » de Lumio (ex-Lumio Auto)
// comme sur le téléphone : Performance, Demandes, Seed, qBittorrent, Disques, Serveur, Lecture, Lumio Auto.
// Tout le monde a « Application » (mise à jour de Lumio TV, affiches, accueil, état des serveurs).

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import com.nuvio.tv.lumio.LumioClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

private enum class Tab(val label: String, val icon: ImageVector, val admin: Boolean) {
    PERF("Performance", Icons.Rounded.Speed, true),
    UPDATE("Mise à jour", Icons.Rounded.SystemUpdate, false),
    DEMANDES("Demandes", Icons.Rounded.Inbox, true),
    PROPOSALS("Propositions", Icons.Rounded.AutoAwesome, true),
    SEED("Seed", Icons.Rounded.Upload, true),
    QBIT("qBittorrent", Icons.Rounded.SwapVert, true),
    DISKS("Disques", Icons.Rounded.Storage, true),
    SERVER("Serveur", Icons.Rounded.Dns, true),
    PLAYING("Lecture", Icons.Rounded.PlayCircle, true),
    AUTO("Lumio Auto", Icons.Rounded.Tune, true),
    APP("Application", Icons.Rounded.Settings, false)
}

private val Green = Color(0xFF30D158)
private val Orange = Color(0xFFFF9F0A)
private val Red = Color(0xFFFF453A)
private val Blue = Color(0xFF3D8BFF)
private val Dim = Color(0x99FFFFFF)

// ——— Formats ———
private fun gb(b: Double): String = when {
    b >= 1e12 -> String.format(java.util.Locale.FRANCE, "%.2f To", b / 1e12)
    b >= 1e9 -> String.format(java.util.Locale.FRANCE, "%.1f Go", b / 1e9)
    else -> "${(b / 1e6).toLong()} Mo"
}
private fun speed(b: Double): String = if (b >= 1e6) String.format(java.util.Locale.FRANCE, "%.1f Mo/s", b / 1e6) else "${(b / 1e3).toLong()} ko/s"
private fun ratio(r: Double): String = String.format(java.util.Locale.FRANCE, "%.2f", r)
private fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

/** Relit une route du serveur toutes les [everyMs] tant que la rubrique est affichée ; [tick] force une relecture. */
@Composable
private fun <T> rememberPoll(tick: Int, everyMs: Long, load: suspend () -> T): Pair<T?, String?> {
    var value by remember { mutableStateOf<T?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tick) {
        while (true) {
            runCatching { load() }
                .onSuccess { value = it; error = null }
                .onFailure { error = it.message ?: "Serveur Lumio injoignable" }
            delay(everyMs)
        }
    }
    return value to error
}

@Composable
fun LumioSettingsScreen(
    onNavigateToCatalogOrder: () -> Unit,
    onNavigateToAddons: () -> Unit,
    onOpenMedia: (type: String, tmdbId: Int) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val client = remember { LumioClient.get(context) }
    var admin by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) { admin = runCatching { client.me().admin }.getOrDefault(false) }
    val tabs = Tab.values().filter { !it.admin || admin == true }
    var current by rememberSaveable { mutableStateOf(Tab.APP.name) }
    LaunchedEffect(admin) { if (admin == true && current == Tab.APP.name) current = Tab.PERF.name }
    val tab = Tab.valueOf(current)

    Row(Modifier.fillMaxSize().padding(start = 48.dp, top = 28.dp, end = 40.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        // Rubriques : la rubrique sélectionnée s'affiche dès qu'on passe dessus
        // Liste des rubriques qui défile (l'admin en a plus qu'il n'en tient à l'écran : « Mise à jour » était caché en bas)
        Column(Modifier.width(270.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Réglages", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, bottom = 14.dp))
            if (admin == null) LumioGoogleSpinner(size = 26.dp, stroke = 3.dp)
            tabs.forEach { t -> RailItem(t, t == tab) { current = t.name } }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (tab) {
                Tab.PERF -> PerfPane(client)
                Tab.DEMANDES -> DemandesPane(client)
                Tab.PROPOSALS -> ProposalsPane(client, onOpenMedia)
                Tab.SEED -> SeedPane(client)
                Tab.QBIT -> QbitPane(client)
                Tab.DISKS -> DisksPane(client)
                Tab.SERVER -> ServerPane(client)
                Tab.PLAYING -> PlayingPane(client)
                Tab.AUTO -> AutoPane(client)
                Tab.UPDATE -> LumioUpdatePane()
                Tab.APP -> Box(Modifier.fillMaxSize().padding(bottom = 24.dp)) {
                    com.nuvio.tv.ui.screens.settings.LumioSettingsContent(
                        onNavigateToCatalogOrder = onNavigateToCatalogOrder,
                        onNavigateToAddons = onNavigateToAddons
                    )
                }
            }
        }
    }
}

@Composable
private fun RailItem(t: Tab, selected: Boolean, onSelect: () -> Unit) {
    Button(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).onFocusChanged { if (it.isFocused) onSelect() },
        shape = ButtonDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ButtonDefaults.scale(focusedScale = 1.03f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (selected) Color(0x1FFFFFFF) else Color.Transparent,
            contentColor = if (selected) Color.White else Color(0xB3FFFFFF),
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black
        )
    ) {
        val c = LocalContentColor.current
        Icon(t.icon, contentDescription = null, tint = c, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(t.label, color = c, fontSize = 18.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        if (t == Tab.UPDATE && LumioUpdates.available != null) {
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(10.dp).background(Color(0xFF30D158), androidx.compose.foundation.shape.CircleShape))
        }
    }
}

// ——— Briques du panneau de droite ———

@Composable
private fun Pane(title: String, subtitle: String?, error: String?, loading: Boolean, content: LazyListScope.() -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Column(Modifier.padding(start = 18.dp, bottom = 12.dp)) {
                Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                if (!subtitle.isNullOrBlank()) Text(subtitle, color = Dim, fontSize = 16.sp)
                if (error != null) Text(error, color = Red, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
                if (loading && error == null) Box(Modifier.padding(top = 14.dp)) { LumioGoogleSpinner(size = 30.dp, stroke = 3.dp) }
            }
        }
        content()
    }
}

private fun LazyListScope.label(text: String) = item { LumioSheetLabel(text) }

/** Ligne d'information (sélectionnable pour faire défiler à la télécommande ; [onClick] ouvre une action si besoin). */
@Composable
private fun InfoRow(title: String, detail: String? = null, trailing: String? = null, icon: ImageVector? = null, onClick: () -> Unit = {}) {
    LumioOption(title = title, detail = detail, icon = icon, trailing = trailing, onClick = onClick)
}

@Composable
private fun Bar(fraction: Float, color: Color) {
    Box(Modifier.padding(horizontal = 18.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x22FFFFFF))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0.01f, 1f)).background(color))
    }
}

/** Fenêtre de confirmation (actions qui coupent quelque chose). */
@Composable
private fun Confirm(title: String, text: String, ok: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    LumioSheet(onDismiss = onDismiss, title = title, subtitle = text, width = 600.dp) {
        LumioSheetActions {
            LumioSheetButton("Annuler") { onDismiss() }
            LumioSheetButton(ok, primary = true) { onDismiss(); onOk() }
        }
    }
}

private fun toast(context: android.content.Context, msg: String) =
    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()

// ——— Performance ———
@Composable
private fun PerfPane(client: LumioClient) {
    val (data, error) = rememberPoll(0, 15_000) {
        val uptime = runCatching { client.getJson("/api/uptime") }.getOrNull()
        val ratio = runCatching { client.getJson("/api/auto/ratio") }.getOrNull()
        val disks = runCatching { client.getJson("/api/files/disks") }.getOrNull()
        val status = runCatching { client.publicStatus() }.getOrNull()
        val playing = runCatching { client.jellyfinSessions() }.getOrNull()?.let { a -> (0 until a.length()).count { a.optJSONObject(it)?.has("NowPlayingItem") == true } }
        listOf(uptime, ratio, disks, status, playing)
    }
    val uptime = data?.get(0) as? JSONObject
    val ratioJ = (data?.get(1) as? JSONObject)?.optJSONObject("qbit")
    val disks = (data?.get(2) as? JSONObject)?.optJSONArray("disks").objs()
    val machine = (data?.get(3) as? JSONObject)?.optJSONObject("machine")
    val playing = data?.get(4) as? Int
    val services = uptime?.optJSONArray("services").objs()
    val down = services.count { !it.optBoolean("ok") }
    Pane(
        "Performance",
        if (data == null) null else if (down == 0) "Tout fonctionne" else "$down service${if (down > 1) "s" else ""} en panne",
        error, data == null
    ) {
        if (machine != null) item {
            InfoRow(
                "Machine",
                listOfNotNull(
                    if (machine.isNull("cpu")) null else "Processeur ${machine.optInt("cpu")} %",
                    if (machine.isNull("temp")) null else "${machine.optInt("temp")} °C"
                ).joinToString(" · ").ifBlank { null },
                icon = Icons.Rounded.Speed
            )
        }
        if (playing != null) item { InfoRow("En lecture", if (playing == 0) "Personne ne regarde" else "$playing lecture${if (playing > 1) "s" else ""} en cours", icon = Icons.Rounded.PlayCircle) }
        if (ratioJ != null) item {
            InfoRow(
                "qBittorrent",
                "↓ ${speed(ratioJ.optDouble("downSpeed", 0.0))} · ↑ ${speed(ratioJ.optDouble("upSpeed", 0.0))}",
                trailing = if (ratioJ.isNull("ratio")) null else "ratio ${ratio(ratioJ.optDouble("ratio"))}",
                icon = Icons.Rounded.SwapVert
            )
        }
        if (disks.isNotEmpty()) {
            val free = disks.sumOf { it.optDouble("free", 0.0) }
            item { InfoRow("Disques", "${gb(free)} libres au total", trailing = "${disks.size} disque${if (disks.size > 1) "s" else ""}", icon = Icons.Rounded.Storage) }
        }
        if (services.isNotEmpty()) {
            label("Services")
            items(services) { s ->
                InfoRow(s.optString("name"), if (s.optBoolean("ok")) "En ligne" else "Hors ligne", icon = if (s.optBoolean("ok")) Icons.Rounded.CheckCircle else Icons.Rounded.Error)
            }
        }
    }
}

// ——— Demandes ———
@Composable
private fun DemandesPane(client: LumioClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val (data, error) = rememberPoll(tick, 10_000) {
        val pending = client.getJson("/api/requests?filter=pending&take=50&skip=0&sort=added").optJSONArray("results").objs()
        val grabs = runCatching { client.getJson("/api/auto/state") }.getOrNull()?.optJSONArray("grabs").objs()
            .filter { it.optString("state") in listOf("sent", "downloading", "importing") }
        pending to grabs
    }
    var open by remember { mutableStateOf<JSONObject?>(null) }
    val pending = data?.first.orEmpty()
    val grabs = data?.second.orEmpty()
    Pane(
        "Demandes",
        if (data == null) null else "${pending.size} à valider · ${grabs.size} en cours",
        error, data == null
    ) {
        label("À valider")
        if (data != null && pending.isEmpty()) item { InfoRow("Rien à valider", "Les demandes de la famille arrivent ici") }
        items(pending, key = { "p" + it.optString("id") }) { r ->
            val seasons = r.optJSONArray("seasons")?.let { a -> (0 until a.length()).map { a.optInt(it) } }.orEmpty()
            InfoRow(
                r.optString("title") + (r.optString("year").takeIf { it.isNotBlank() && it != "null" }?.let { " ($it)" } ?: ""),
                listOfNotNull(
                    if (r.optString("type") == "tv") "Série" else "Film",
                    seasons.takeIf { it.isNotEmpty() }?.let { "saisons ${it.joinToString(", ")}" },
                    if (r.optBoolean("uhd")) "4K" else null,
                    r.optJSONObject("requestedBy")?.optString("name")?.let { "par $it" }
                ).joinToString(" · "),
                icon = Icons.Rounded.Inbox
            ) { open = r }
        }
        label("En cours")
        if (data != null && grabs.isEmpty()) item { InfoRow("Aucun téléchargement en cours") }
        items(grabs, key = { "g" + it.optString("id") }) { g ->
            val st = g.optString("state")
            val p = g.optInt("progress")
            Column {
            InfoRow(
                g.optString("title"),
                when (st) {
                    "downloading" -> listOfNotNull("$p %", g.optDouble("speed", 0.0).takeIf { it > 0 }?.let { speed(it) }, g.optJSONObject("release")?.optString("indexer")).joinToString(" · ")
                    "importing" -> "Ajout au serveur…"
                    else -> "Envoyé au client"
                },
                trailing = g.optString("client").takeIf { it.isNotBlank() && it != "null" },
                icon = Icons.Rounded.CloudDownload
            )
            if (st == "downloading") Bar(p / 100f, if (g.optBoolean("paused")) Dim else Blue)
            }
        }
    }
    open?.let { r ->
        LumioSheet(onDismiss = { open = null }, title = r.optString("title"), subtitle = "Demandé par ${r.optJSONObject("requestedBy")?.optString("name") ?: "?"}", width = 600.dp) {
            fun act(path: String, msg: String) {
                open = null
                scope.launch {
                    runCatching { client.sendJson("POST", path) }
                        .onSuccess { toast(context, msg); tick++ }
                        .onFailure { toast(context, it.message ?: "Action impossible") }
                }
            }
            val first = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { delay(120); runCatching { first.requestFocus() } }
            LumioOption("Valider", detail = "Lumio Auto cherche et télécharge le titre", icon = Icons.Rounded.CheckCircle,
                modifier = Modifier.focusRequester(first)) { act("/api/requests/${r.optString("id")}/approve", "Demande validée") }
            LumioOption("Refuser", icon = Icons.Rounded.Close) { act("/api/requests/${r.optString("id")}/decline", "Demande refusée") }
        }
    }
}

// ——— Propositions : dernières sorties Netflix, Disney+… pas encore sur le serveur ———
@OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)
@Composable
private fun ProposalsPane(client: LumioClient, onOpen: (String, Int) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val (data, error) = rememberPoll(tick, 15 * 60_000L) { client.getJson("/api/proposals", readTimeoutMs = 90000) }
    var gone by remember { mutableStateOf(setOf<String>()) }
    var kind by remember { mutableStateOf("all") }
    var open by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(data) { if (data != null) runCatching { client.sendJson("POST", "/api/proposals/seen") } }
    val all = data?.optJSONArray("items").objs()
    val list = all.filter { x ->
        "${x.optString("type")}:${x.optInt("tmdbId")}" !in gone && (kind == "all" || x.optString("type") == kind)
    }
    val newCount = data?.optInt("newCount") ?: 0
    Pane(
        "Propositions",
        if (data == null) null else "${list.size} sorties Netflix, Disney+… pas encore sur ton serveur" + if (newCount > 0) " · $newCount nouvelles" else "",
        error, data == null
    ) {
        item {
            Row(Modifier.padding(start = 18.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "Tout", "movie" to "Films", "tv" to "Séries").forEach { (k, l) ->
                    Button(
                        onClick = { kind = k },
                        shape = ButtonDefaults.shape(RoundedCornerShape(50)),
                        scale = ButtonDefaults.scale(focusedScale = 1.05f),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                        colors = ButtonDefaults.colors(
                            containerColor = if (kind == k) Color(0x38FFFFFF) else Color(0x14FFFFFF),
                            contentColor = Color.White,
                            focusedContainerColor = Color.White,
                            focusedContentColor = Color.Black
                        )
                    ) { Text(l, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        if (data != null && list.isEmpty()) item { InfoRow("Tu n'as rien raté", "Tout ce qui est sorti récemment est sur ton serveur, demandé ou écarté", icon = Icons.Rounded.CheckCircle) }
        items(list.chunked(5), key = { row -> row.joinToString { "${it.optString("type")}:${it.optInt("tmdbId")}" } }) { row ->
            Row(Modifier.padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { x ->
                    Column(Modifier.width(132.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        androidx.tv.material3.Card(
                            onClick = { open = x },
                            shape = androidx.tv.material3.CardDefaults.shape(RoundedCornerShape(12.dp)),
                            border = androidx.tv.material3.CardDefaults.border(
                                focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(12.dp))
                            ),
                            scale = androidx.tv.material3.CardDefaults.scale(focusedScale = 1.06f),
                            modifier = Modifier.fillMaxWidth().height(198.dp)
                        ) {
                            Box(Modifier.fillMaxSize().background(Color(0xFF1C1C1E))) {
                                x.optString("poster").takeIf { it.startsWith("https://") }?.let { url ->
                                    coil3.compose.AsyncImage(model = url, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                                if (x.optBoolean("isNew")) {
                                    Text(
                                        "Nouveau", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(6.dp).background(Blue, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(x.optString("title"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        val pfs = x.optJSONArray("platforms")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                        Text(
                            listOfNotNull(if (x.optString("type") == "tv") "Série" else "Film", pfs.firstOrNull()).joinToString(" · "),
                            color = Dim, fontSize = 13.sp, maxLines = 1
                        )
                    }
                }
            }
        }
    }
    open?.let { x ->
        val key = "${x.optString("type")}:${x.optInt("tmdbId")}"
        val pfs = x.optJSONArray("platforms")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
        LumioSheet(
            onDismiss = { open = null },
            title = x.optString("title"),
            subtitle = listOfNotNull(if (x.optString("type") == "tv") "Série" else "Film", pfs.joinToString(", ").takeIf { it.isNotBlank() }, x.optString("date").takeIf { it.isNotBlank() && it != "null" }).joinToString(" · "),
            width = 600.dp
        ) {
            val first = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { delay(120); runCatching { first.requestFocus() } }
            LumioOption("Voir la fiche", detail = "Pour la regarder en streaming ou la télécharger", icon = Icons.Rounded.PlayCircle,
                modifier = Modifier.focusRequester(first)) {
                open = null
                onOpen(x.optString("type"), x.optInt("tmdbId"))
            }
            LumioOption("Pas intéressé", detail = "Ne plus la proposer", icon = Icons.Rounded.Close) {
                open = null
                gone = gone + key
                scope.launch {
                    runCatching {
                        client.sendJson("POST", "/api/proposals/dismiss", JSONObject().put("type", x.optString("type")).put("tmdbId", x.optInt("tmdbId")))
                    }.onFailure { gone = gone - key; toast(context, it.message ?: "Action impossible") }
                }
            }
        }
    }
}

// ——— Seed ———
@Composable
private fun SeedPane(client: LumioClient) {
    val (data, error) = rememberPoll(0, 20_000) {
        client.getJson("/api/auto/seed") to runCatching { client.getJson("/api/auto/ratio") }.getOrNull()
    }
    val seed = data?.first
    val seeding = seed?.optJSONObject("seeding")
    val guard = seed?.optJSONObject("guard")
    val sites = data?.second?.optJSONArray("sites").objs()
    val routes = seed?.optJSONArray("routes").objs()
    Pane(
        "Seed",
        seeding?.let { "${it.optInt("count")} en partage · ↑ ${speed(it.optDouble("upSpeed", 0.0))} · ${gb(it.optDouble("uploaded", 0.0))} envoyés" },
        error, data == null
    ) {
        if (guard != null) item {
            InfoRow(
                "Garde du ratio",
                if (guard.optBoolean("enabled")) "Active : en dessous de ${ratio(guard.optDouble("ratio", 1.0))}, Lumio passe par les caches" else "Désactivée",
                icon = Icons.Rounded.Tune
            )
        }
        if (sites.isNotEmpty()) {
            label("Ratio par site")
            items(sites, key = { "s" + it.optString("id") }) { s ->
                val l = s.optJSONObject("lumio")
                val r = l?.takeIf { !it.isNull("ratio") }?.optDouble("ratio")
                InfoRow(
                    s.optString("name"),
                    listOfNotNull(
                        l?.let { "↑ ${gb(it.optDouble("up", 0.0))} · ↓ ${gb(it.optDouble("down", 0.0))}" },
                        s.optInt("seeding").takeIf { it > 0 }?.let { "$it en partage" }
                    ).joinToString(" · "),
                    trailing = r?.let { "ratio ${ratio(it)}" },
                    icon = Icons.Rounded.Upload
                )
            }
        }
        if (routes.isNotEmpty()) {
            label("Derniers titres")
            items(routes.take(40), key = { "r" + it.optString("id") }) { x ->
                val via = when (x.optString("via")) { "alldebrid" -> "AllDebrid"; "torbox" -> "TorBox"; else -> "Torrent" }
                InfoRow(
                    x.optString("title"),
                    listOfNotNull(via, if (x.optBoolean("seeding")) "en partage" else null, x.optString("note").takeIf { it.isNotBlank() && it != "null" }).joinToString(" · "),
                    trailing = gb(x.optDouble("size", 0.0))
                )
            }
        }
    }
}

// ——— qBittorrent ———
private fun qbState(s: String): Pair<String, Color> = when (s) {
    "downloading", "forcedDL" -> "Téléchargement" to Blue
    "metaDL", "forcedMetaDL" -> "Infos…" to Dim
    "stalledDL" -> "Bloqué (pas de source)" to Orange
    "queuedDL" -> "En file" to Dim
    "pausedDL", "stoppedDL" -> "En pause" to Dim
    "checkingDL", "checkingUP" -> "Vérification" to Dim
    "uploading", "forcedUP", "stalledUP" -> "Partage" to Green
    "queuedUP" -> "Partage en file" to Dim
    "pausedUP", "stoppedUP" -> "Terminé (arrêté)" to Dim
    "error", "missingFiles" -> "Erreur" to Red
    else -> s to Dim
}

@Composable
private fun QbitPane(client: LumioClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val (data, error) = rememberPoll(tick, 8_000) { client.getJson("/api/auto/qbit") }
    var open by remember { mutableStateOf<JSONObject?>(null) }
    var confirmDelete by remember { mutableStateOf<JSONObject?>(null) }
    val torrents = data?.optJSONArray("torrents").objs()
        .sortedWith(compareBy({ if (it.optInt("progress") < 100) 0 else 1 }, { -it.optDouble("up", 0.0) }))
    val tr = data?.optJSONObject("transfer")
    Pane(
        "qBittorrent",
        when {
            data == null -> null
            data.optBoolean("ok", true).not() -> data.optString("error").ifBlank { "qBittorrent injoignable" }
            else -> "${torrents.size} torrents" + (tr?.let { " · ↓ ${speed(it.optDouble("dl", 0.0))} · ↑ ${speed(it.optDouble("up", 0.0))}" } ?: "")
        },
        error, data == null
    ) {
        items(torrents, key = { it.optString("hash") }) { t ->
            val (lab, col) = qbState(t.optString("state"))
            val p = t.optInt("progress")
            Column {
            InfoRow(
                t.optString("name"),
                if (p < 100) "$lab · $p % · ↓ ${speed(t.optDouble("dl", 0.0))}"
                else "$lab · ratio ${ratio(t.optDouble("ratio", 0.0))}" + (t.optDouble("up", 0.0).takeIf { it > 0 }?.let { " · ↑ ${speed(it)}" } ?: ""),
                trailing = gb(t.optDouble("size", 0.0))
            ) { open = t }
            if (p < 100) Bar(p / 100f, col)
            }
        }
    }
    fun act(t: JSONObject, action: String, msg: String) {
        scope.launch {
            val body = JSONObject().put("action", action).put("hashes", JSONArray().put(t.optString("hash")))
            runCatching { client.sendJson("POST", "/api/auto/qbit/action", body) }
                .onSuccess { toast(context, msg); tick++ }
                .onFailure { toast(context, it.message ?: "Action impossible") }
        }
    }
    open?.let { t ->
        val paused = t.optString("state").let { it.startsWith("paused") || it.startsWith("stopped") }
        LumioSheet(onDismiss = { open = null }, title = t.optString("name"), subtitle = qbState(t.optString("state")).first, width = 640.dp) {
            val first = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { delay(120); runCatching { first.requestFocus() } }
            if (paused) LumioOption("Reprendre", icon = Icons.Rounded.PlayArrow, modifier = Modifier.focusRequester(first)) { open = null; act(t, "resume", "Torrent repris") }
            else LumioOption("Mettre en pause", icon = Icons.Rounded.Pause, modifier = Modifier.focusRequester(first)) { open = null; act(t, "pause", "Torrent en pause") }
            LumioOption("Revérifier", icon = Icons.Rounded.Refresh) { open = null; act(t, "recheck", "Vérification lancée") }
            LumioSheetDivider()
            LumioOption("Retirer (garder les fichiers)", icon = Icons.Rounded.Delete) { open = null; act(t, "delete", "Torrent retiré") }
            LumioOption("Supprimer avec les fichiers", icon = Icons.Rounded.DeleteForever) { open = null; confirmDelete = t }
        }
    }
    confirmDelete?.let { t ->
        Confirm("Supprimer les fichiers ?", "« ${t.optString("name")} » et ses fichiers seront effacés du disque.", "Supprimer", { confirmDelete = null }) {
            act(t, "deleteFiles", "Torrent et fichiers supprimés")
        }
    }
}

// ——— Disques ———
@Composable
private fun DisksPane(client: LumioClient) {
    val (data, error) = rememberPoll(0, 30_000) { client.getJson("/api/files/disks").optJSONArray("disks").objs() }
    Pane("Disques", data?.let { "${gb(it.sumOf { d -> d.optDouble("free", 0.0) })} libres au total" }, error, data == null) {
        items(data.orEmpty(), key = { it.optString("name") }) { d ->
            val free = d.optDouble("free", 0.0)
            val total = d.optDouble("total", 0.0)
            Column {
            InfoRow(d.optString("name"), if (total > 0) "${gb(total - free)} utilisés sur ${gb(total)}" else null, trailing = "${gb(free)} libres", icon = Icons.Rounded.Storage)
            if (total > 0) Bar(((total - free) / total).toFloat(), if (free < 30e9) Red else if (free < 100e9) Orange else Green)
            }
        }
    }
}

// ——— Serveur ———
private data class ServerAction(val label: String, val detail: String, val path: String, val confirm: String, val ok: String, val icon: ImageVector)

private val SERVER_ACTIONS = listOf(
    ServerAction("Scanner les bibliothèques", "Jellyfin cherche les nouveaux fichiers", "/api/admin/jellyfin/scan", "Jellyfin va chercher les nouveaux fichiers sur les disques.", "Scanner", Icons.Rounded.Refresh),
    ServerAction("Redémarrer Jellyfin", "Coupe les lectures environ 1 minute", "/api/admin/jellyfin/restart", "Les lectures en cours seront coupées environ 1 minute.", "Redémarrer", Icons.Rounded.Refresh),
    ServerAction("Mettre à jour le serveur Lumio", "Dernière version, environ 1 minute de coupure", "/api/admin/server/update", "Le serveur télécharge sa dernière version et redémarre (environ 1 minute de coupure).", "Mettre à jour", Icons.Rounded.CloudDownload),
    ServerAction("Mettre à jour les conteneurs", "Jellyfin et les autres services", "/api/admin/server/containers", "La machine télécharge les dernières versions de tes conteneurs puis redémarre ceux qui ont changé. Quelques minutes, avec de courtes coupures.", "Mettre à jour", Icons.Rounded.CloudDownload),
    ServerAction("Redémarrer le PC serveur", "Tout est coupé 2 à 3 minutes", "/api/admin/host/reboot", "Tout sera coupé 2 à 3 minutes (Jellyfin, Lumio, téléchargements), puis tout redémarre tout seul.", "Redémarrer le PC", Icons.Rounded.PowerSettingsNew)
)

@Composable
private fun ServerPane(client: LumioClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (host, error) = rememberPoll(0, 30_000) { client.getJson("/api/admin/host/status") }
    var ask by remember { mutableStateOf<ServerAction?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    Pane(
        "Serveur",
        host?.optString("version")?.takeIf { it.isNotBlank() && it != "null" }?.let { "Serveur Lumio $it" } ?: "Redémarrer et mettre à jour",
        error, host == null && error == null
    ) {
        if (host?.optBoolean("rebootPending") == true) item { InfoRow("Redémarrage conseillé", "Des mises à jour du système attendent un redémarrage du PC", icon = Icons.Rounded.PowerSettingsNew) }
        if (host?.optBoolean("updatePending") == true) item { InfoRow("Mise à jour disponible", "Une nouvelle version du serveur Lumio est prête", icon = Icons.Rounded.CloudDownload) }
        items(SERVER_ACTIONS, key = { it.path }) { a ->
            InfoRow(a.label, if (busy == a.path) "En cours…" else a.detail, icon = a.icon) { if (busy == null) ask = a }
        }
    }
    ask?.let { a ->
        Confirm(a.label + " ?", a.confirm, a.ok, { ask = null }) {
            busy = a.path
            scope.launch {
                runCatching { client.sendJson("POST", a.path, readTimeoutMs = 120_000) }
                    .onSuccess { toast(context, it.optString("message").ifBlank { "C'est parti" }) }
                    .onFailure { toast(context, it.message ?: "Action impossible") }
                busy = null
            }
        }
    }
}

// ——— Lecture ———
@Composable
private fun PlayingPane(client: LumioClient) {
    val (data, error) = rememberPoll(0, 5_000) {
        client.jellyfinSessions().let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.has("NowPlayingItem") } }
    }
    Pane("Lecture", "Mis à jour toutes les 5 secondes", error, data == null) {
        if (data != null && data.isEmpty()) item { InfoRow("Personne ne regarde", "Les lectures en cours apparaissent ici") }
        items(data.orEmpty(), key = { it.optString("Id") }) { s ->
            val np = s.optJSONObject("NowPlayingItem")!!
            val st = s.optJSONObject("PlayState")
            val title = if (np.optString("Type") == "Episode")
                "${np.optString("SeriesName")} · S${np.optInt("ParentIndexNumber")}E${np.optInt("IndexNumber")}"
            else np.optString("Name")
            val pos = st?.optLong("PositionTicks") ?: 0L
            val len = np.optLong("RunTimeTicks")
            Column {
            val method = when (st?.optString("PlayMethod")) { "DirectPlay" -> "lecture directe"; "DirectStream" -> "flux direct"; "Transcode" -> "conversion"; else -> null }
            InfoRow(
                title,
                listOfNotNull(s.optString("UserName"), s.optString("DeviceName").takeIf { d -> d.isNotBlank() }, method, if (st?.optBoolean("IsPaused") == true) "en pause" else null).joinToString(" · "),
                trailing = if (len > 0) "${(pos * 100 / len)} %" else null,
                icon = if (st?.optBoolean("IsPaused") == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
            )
            if (len > 0) Bar(pos.toFloat() / len, if (st?.optString("PlayMethod") == "Transcode") Orange else Green)
            }
        }
    }
}

// ——— Lumio Auto (réglages principaux) ———
@Composable
private fun AutoPane(client: LumioClient) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val (st, error) = rememberPoll(tick, 30_000) { client.getJson("/api/auto/state") }
    var pick by remember { mutableStateOf<String?>(null) }
    fun save(body: JSONObject, msg: String) {
        scope.launch {
            runCatching { client.sendJson("PUT", "/api/auto/settings", body) }
                .onSuccess { toast(context, msg); tick++ }
                .onFailure { toast(context, it.message ?: "Réglage impossible") }
        }
    }
    val profile = st?.optJSONObject("profile")
    val clientName = when (st?.optString("client")) { "qbit" -> "qBittorrent"; "rdt" -> "rdt-client (AllDebrid)"; "alldebrid" -> "AllDebrid direct"; else -> "—" }
    val h265 = when (profile?.optString("h265")) { "required" -> "Obligatoire"; "preferred" -> "De préférence"; "any" -> "Peu importe"; else -> "—" }
    Pane("Lumio Auto", if (st == null) null else if (st.optBoolean("enabled")) "Actif : les demandes partent toutes seules" else "En pause : les demandes attendent", error, st == null && error == null) {
        if (st != null) {
            item {
                InfoRow(
                    "Lumio Auto",
                    if (st.optBoolean("enabled")) "Activé — OK pour mettre en pause" else "En pause — OK pour réactiver",
                    trailing = if (st.optBoolean("enabled")) "Activé" else "En pause",
                    icon = if (st.optBoolean("enabled")) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
                ) { save(JSONObject().put("enabled", !st.optBoolean("enabled")), if (st.optBoolean("enabled")) "Lumio Auto en pause" else "Lumio Auto réactivé") }
            }
            item { InfoRow("Client de téléchargement", "Où partent les téléchargements", trailing = clientName, icon = Icons.Rounded.SwapVert) { pick = "client" } }
            item { InfoRow("H.265", "Fichiers légers", trailing = h265, icon = Icons.Rounded.Tune) { pick = "h265" } }
            if (st.has("debridOnly")) item {
                InfoRow(
                    "Seulement par les caches",
                    "AllDebrid / TorBox uniquement, sans torrent",
                    trailing = if (st.optBoolean("debridOnly")) "Oui" else "Non",
                    icon = Icons.Rounded.CloudDownload
                ) { save(JSONObject().put("debridOnly", !st.optBoolean("debridOnly")), "Réglage enregistré") }
            }
            if (profile != null) {
                label("Profil")
                item { InfoRow("Résolution", trailing = "${profile.optInt("resolution")}p") }
                item { InfoRow("Taille maximale", "Film ${profile.optInt("maxMovieGb")} Go · épisode ${profile.optInt("maxEpisodeGb")} Go") }
                profile.optJSONArray("languages")?.let { a ->
                    item { InfoRow("Langues", (0 until a.length()).joinToString(", ") { a.optString(it).uppercase() }) }
                }
            }
            val indexers = st.optJSONArray("indexers").objs()
            if (indexers.isNotEmpty()) {
                label("Sites (indexeurs)")
                items(indexers, key = { "i" + it.optString("id") }) { ix ->
                    InfoRow(ix.optString("name").ifBlank { ix.optString("id") }, if (ix.optBoolean("enabled", true)) "Activé" else "Désactivé")
                }
            }
            item {
                Text(
                    "Les réglages détaillés (sites, dossiers, clients) restent dans Lumio sur le téléphone.",
                    color = Dim, fontSize = 14.sp, modifier = Modifier.padding(start = 18.dp, top = 14.dp)
                )
            }
        }
    }
    when (pick) {
        "client" -> LumioSheet(onDismiss = { pick = null }, title = "Client de téléchargement", width = 600.dp) {
            listOf("qbit" to "qBittorrent" to "Derrière le VPN, partage ensuite", "rdt" to "rdt-client" to "AllDebrid, sans partage", "alldebrid" to "AllDebrid direct" to "Sans client")
                .forEach { (kv, hint) ->
                    val (k, v) = kv
                    LumioOption(v, detail = hint, selected = st?.optString("client") == k) { pick = null; save(JSONObject().put("client", k), "Client : $v") }
                }
        }
        "h265" -> LumioSheet(onDismiss = { pick = null }, title = "H.265", width = 600.dp) {
            listOf("preferred" to "De préférence" to "Conseillé : léger, sans blocage", "required" to "Obligatoire" to "Sinon tu choisis à la main", "any" to "Peu importe" to "")
                .forEach { (kv, hint) ->
                    val (k, v) = kv
                    LumioOption(v, detail = hint, selected = profile?.optString("h265") == k) { pick = null; save(JSONObject().put("profile", JSONObject().put("h265", k)), "H.265 : $v") }
                }
        }
    }
}
