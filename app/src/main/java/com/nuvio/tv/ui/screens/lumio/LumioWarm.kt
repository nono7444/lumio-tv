package com.nuvio.tv.ui.screens.lumio

// Lumio : ouverture d'une chaîne du serveur Lumio (Live TV et onglet Matchs) : lien local à la maison,
// puis lecteur directement (plus d'écran de mise en réserve).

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
        // Ouverture directe : plus de mise en réserve avant le lecteur (le serveur envoie l'image dès qu'elle arrive)
        if (state.warming !== ch) return@LaunchedEffect
        state.warming = null
        state.open(if (url != ch.url) ch.copy(url = url) else ch)
    }
    BackHandler(enabled = state.warming != null) { state.warming = null }
    return state
}

@Composable
fun LumioWarmOverlay(state: LumioWarmState) {
    // Plus d'écran de mise en réserve : la chaîne s'ouvre directement
}
