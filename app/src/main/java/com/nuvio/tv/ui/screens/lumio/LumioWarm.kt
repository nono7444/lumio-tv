package com.nuvio.tv.ui.screens.lumio

// Lumio : mise en réserve anti-coupure d'une chaîne du serveur Lumio avant d'ouvrir le lecteur
// (partagée par la Live TV et l'onglet Matchs). Spinner Google, progression en quatre couleurs, « Retour » annule.

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

@Stable
class LumioWarmState(private val onPlay: (LiveChannel) -> Unit) {
    var warming by mutableStateOf<LiveChannel?>(null)
    var buffered by mutableFloatStateOf(0f)
    var want by mutableFloatStateOf(15f)
    var error by mutableStateOf<String?>(null)

    /** Chaîne relayée par le serveur Lumio : mise en réserve d'abord ; autre lien : lecture directe. */
    fun play(ch: LiveChannel) {
        if (warming != null) return
        if (ch.url.contains("/api/iptv/r/") && ch.url.endsWith(".ts")) {
            buffered = 0f
            error = null
            warming = ch
        } else onPlay(ch)
    }

    internal fun open(ch: LiveChannel) = onPlay(ch)
}

@Composable
fun rememberLumioWarm(onPlay: (LiveChannel) -> Unit): LumioWarmState {
    val state = remember { LumioWarmState(onPlay) }
    val ch0 = state.warming
    LaunchedEffect(ch0) {
        val ch = ch0 ?: return@LaunchedEffect
        // À la maison : lien local du serveur (pas d'aller-retour par internet)
        val url = withContext(Dispatchers.IO) { com.nuvio.tv.lumio.LumioLan.rewrite(ch.url) }
        val base = url.removeSuffix(".ts")
        val result = withContext(Dispatchers.IO) {
            runCatching {
                fun get(u: String): Pair<Int, String> {
                    val c = URL(u).openConnection() as HttpURLConnection
                    c.connectTimeout = 15_000
                    c.readTimeout = 30_000
                    return try {
                        val code = c.responseCode
                        code to ((if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: "")
                    } finally { c.disconnect() }
                }
                val (wc, wb) = get("$base/warm")
                if (wc !in 200..299) throw IllegalStateException(runCatching { JSONObject(wb).optString("error") }.getOrNull()?.ifBlank { null } ?: "Erreur $wc")
                val t0 = System.currentTimeMillis()
                while (state.warming === ch) {
                    val st = JSONObject(get("$base/state").second)
                    st.optString("error").takeIf { it.isNotBlank() && it != "null" }?.let { throw IllegalStateException(it) }
                    state.buffered = st.optDouble("buffered", 0.0).toFloat()
                    state.want = st.optDouble("want", 15.0).toFloat()
                    if (st.optBoolean("ready") || (!st.optBoolean("open") && System.currentTimeMillis() - t0 > 3000) || System.currentTimeMillis() - t0 > 60_000) break
                    Thread.sleep(400)
                }
            }
        }
        if (state.warming !== ch) return@LaunchedEffect
        result.onSuccess { state.warming = null; state.open(if (url != ch.url) ch.copy(url = url) else ch) }
            .onFailure { state.error = it.message ?: "Chaîne indisponible" }
    }
    BackHandler(enabled = state.warming != null) { state.warming = null }
    return state
}

@Composable
fun LumioWarmOverlay(state: LumioWarmState) {
    val ch = state.warming ?: return
    Box(modifier = Modifier.fillMaxSize().background(Color(0xF2000000)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (state.error == null) LumioGoogleSpinner(size = 84.dp, stroke = 7.dp)
            Text(ch.name, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
            if (state.error != null) {
                Text(state.error ?: "", color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Text("Retour pour revenir", color = Color(0x99FFFFFF), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    "Mise en réserve contre les coupures… ${state.buffered.toInt()} / ${state.want.toInt()} s",
                    color = Color(0xCCFFFFFF),
                    style = MaterialTheme.typography.bodyLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.width(320.dp).height(8.dp)) {
                    LumioGoogleColors.forEachIndexed { i, c ->
                        val part = ((state.buffered / state.want.coerceAtLeast(1f)) * 4f - i).coerceIn(0f, 1f)
                        Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0x26FFFFFF), RoundedCornerShape(4.dp))) {
                            Box(modifier = Modifier.fillMaxWidth(part).fillMaxHeight().background(c, RoundedCornerShape(4.dp)))
                        }
                    }
                }
                Text("Retour pour annuler", color = Color(0x80FFFFFF), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
