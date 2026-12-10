package com.nuvio.tv.ui.screens.lumio

// Lumio TV : Live TV au design d'OwnTV (https://github.com/ahXN00/OwnTV, GPL-3.0 — en-tête, lignes de chaînes,
// plaque du logo, scène de droite avec l'aperçu vidéo, le programme, sa progression et la suite, d'après
// features/live/LiveStage.kt), branché sur les chaînes et le guide du serveur Lumio.

import android.net.Uri
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.tv.material3.Text
import com.nuvio.tv.owntv.ChannelLogoTile
import com.nuvio.tv.owntv.OwnTVIcon
import com.nuvio.tv.owntv.StageColors
import com.nuvio.tv.owntv.StageLiveBadge
import com.nuvio.tv.owntv.StageProgress
import com.nuvio.tv.owntv.StageRadii
import com.nuvio.tv.owntv.StageRow
import com.nuvio.tv.owntv.StageSheetItem
import com.nuvio.tv.owntv.StageSpecChip
import com.nuvio.tv.owntv.StageTag
import com.nuvio.tv.owntv.drawBoxShadow
import com.nuvio.tv.owntv.drawInnerRing
import com.nuvio.tv.owntv.mpx
import com.nuvio.tv.owntv.mpxSp
import com.nuvio.tv.owntv.stageAccent
import com.nuvio.tv.owntv.stageGlass
import com.nuvio.tv.owntv.stageShadow
import com.nuvio.tv.owntv.stageText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val Tabular = "tnum"
private val HourFmt = SimpleDateFormat("HH:mm", Locale.FRANCE)
private val DayFmt = SimpleDateFormat("EEE d MMM", Locale.FRANCE)
private fun hhmm(t: Long) = HourFmt.format(Date(t))

/** « 4 min restantes », « 1 h 24 restantes ». */
fun timeLeftText(min: Long): String =
    if (min >= 60) "${min / 60} h ${(min % 60).toString().padStart(2, '0')} restantes" else "$min min restantes"

fun minutesLeft(p: GuideProg, nowMs: Long): Long = ((p.end - nowMs).coerceAtLeast(0) + 59_999) / 60_000
fun progressOf(p: GuideProg, nowMs: Long): Float = ((nowMs - p.start).toFloat() / (p.end - p.start).coerceAtLeast(1)).coerceIn(0f, 1f)

/** L'heure, mise à jour à chaque minute. */
@Composable
fun rememberMinuteClock(): Long {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - (System.currentTimeMillis() % 60_000))
            nowMs = System.currentTimeMillis()
        }
    }
    return nowMs
}

/** « Live TV » 46/800, puis « ‹ Généralistes · 42 chaînes ». */
@Composable
fun OwnLiveHeader(category: String, count: Int?, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(22.mpx), verticalAlignment = Alignment.Bottom) {
        Text("Live TV", style = stageText(46, 800, (-1).mpxSp), color = StageColors.Text, maxLines = 1)
        Row(Modifier.padding(bottom = 3.mpx), horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = Alignment.CenterVertically) {
            OwnTVIcon(OwnTVIcon.CHEVRON_LEFT, StageColors.Muted, Modifier.size(20.mpx))
            Text(category, style = stageText(20, 700), color = stageAccent.accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (count != null) Text("· $count chaîne${if (count > 1) "s" else ""}", style = stageText(20, 500), color = StageColors.Muted, maxLines = 1)
        }
    }
}

/** Heure en accent 48/800, date en dessous (en haut à droite). */
@Composable
fun OwnClock(nowMs: Long, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(hhmm(nowMs), style = stageText(48, 800, (-1).mpxSp).copy(fontFeatureSettings = Tabular), color = stageAccent.accent)
        Text(DayFmt.format(Date(nowMs)).replaceFirstChar { it.uppercase() }, style = stageText(17, 500), color = StageColors.Muted)
    }
}

/** Le logo de la chaîne, rayon 12 (plaque seulement si le logo serait illisible sur le fond sombre). */
@Composable
fun OwnLivePlate(logoUrl: String?, width: Dp, height: Dp, radius: Dp = StageRadii.Plate) {
    Box(Modifier.size(width, height).clip(RoundedCornerShape(radius))) {
        ChannelLogoTile(logoUrl = logoUrl, modifier = Modifier.fillMaxSize(), fill = StageColors.ControlFill) {
            OwnTVIcon(OwnTVIcon.LIVE_TV, tint = StageColors.Dim, modifier = Modifier.align(Alignment.Center).size(height * 0.5f))
        }
    }
}

/**
 * Ligne de chaîne : 84 de haut — numéro (50, 20/600), logo 76×54, nom 22/700, « programme · temps restant »
 * 17, barre 300×4 ; puis les étiquettes de qualité et ♥ si favori. Focus = FX.
 */
@Composable
fun OwnLiveRow(
    entry: LiveEntry,
    number: Int,
    now: GuideProg?,
    isFavorite: Boolean,
    nowMs: Long,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StageRow(
        onClick = onClick,
        onLongClick = onLongClick,
        height = 84.mpx,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) onFocus() },
    ) { focused ->
        Text(
            number.toString(),
            style = stageText(20, 600).copy(textAlign = TextAlign.End, fontFeatureSettings = Tabular),
            color = if (focused) StageColors.FxLine else StageColors.Dim,
            maxLines = 1,
            modifier = Modifier.width(50.mpx),
        )
        OwnLivePlate(entry.logo, 76.mpx, 54.mpx)
        Column(Modifier.weight(1f)) {
            Text(entry.name, style = stageText(22, 700), color = if (focused) StageColors.FxText else StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (now != null) {
                val left = timeLeftText(minutesLeft(now, nowMs))
                Spacer(Modifier.height(2.mpx))
                Text(
                    buildAnnotatedString {
                        append(now.title)
                        withStyle(SpanStyle(color = (if (focused) StageColors.FxLine else StageColors.Muted).copy(alpha = 0.6f))) { append(" · $left") }
                    },
                    style = stageText(17, 400), color = if (focused) StageColors.FxLine else StageColors.Muted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.mpx))
                StageProgress(progressOf(now, nowMs), Modifier.width(300.mpx), flat = true)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.mpx), verticalAlignment = Alignment.CenterVertically) {
            entry.variants.map { it.quality.ifEmpty { "SD" } }.distinct().take(3).forEach { StageTag(it) }
            if (isFavorite) OwnTVIcon(OwnTVIcon.FAVORITE, stageAccent.accent, Modifier.size(22.mpx), filled = true)
        }
    }
}

/**
 * Aperçu vidéo de la chaîne sélectionnée (ExoPlayer, avec le son), lancé un court instant après la sélection
 * pour ne pas ouvrir chaque chaîne survolée. [onState] : chargement, lecture, erreur ; [onSpecs] : « 1080p », « 25 FPS ».
 */
@Composable
private fun LivePreviewVideo(url: String?, onPlaying: (Boolean) -> Unit, onSpecs: (List<String>) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_OFF
            volume = 1f
        }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { onPlaying(isPlaying) }
            override fun onPlayerError(error: PlaybackException) { onPlaying(false) }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                val specs = mutableListOf<String>()
                if (videoSize.height > 0) specs += "${videoSize.height}p"
                player.videoFormat?.frameRate?.takeIf { it > 0f }?.let { specs += "${Math.round(it)} FPS" }
                onSpecs(specs)
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(url) {
        player.stop()
        player.clearMediaItems()
        onPlaying(false)
        onSpecs(emptyList())
        val u = url ?: return@LaunchedEffect
        delay(650)
        val local = withContext(Dispatchers.IO) { com.nuvio.tv.lumio.LumioLan.rewrite(u) }
        player.setMediaItem(MediaItem.fromUri(Uri.parse(local)))
        player.prepare()
        player.playWhenReady = true
    }
    AndroidView(factory = { ctx -> TextureView(ctx).also { player.setVideoTextureView(it) } }, modifier = modifier)
}

/**
 * La scène de droite : l'aperçu (16:9, rayon 28) avec le badge EN DIRECT, les infos du flux et la chaîne en bas ;
 * puis le titre du programme 42/800, ses horaires, la progression et le temps restant, le résumé, et la suite.
 */
@Composable
fun OwnLiveStagePane(
    entry: LiveEntry?,
    number: Int?,
    guide: GuideChannel?,
    previewUrl: String?,
    nowMs: Long,
    modifier: Modifier = Modifier,
) {
    var playing by remember { mutableStateOf(false) }
    var specs by remember { mutableStateOf<List<String>>(emptyList()) }
    val videoR = 28.mpx
    val videoShadow = stageShadow(0.55f)
    Column(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .drawBehind { drawBoxShadow(videoShadow, 80.mpx.toPx(), videoR.toPx(), dy = 30.mpx.toPx()) }
                .clip(RoundedCornerShape(videoR))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (entry != null && !playing) {
                ChannelLogoTile(logoUrl = entry.logo, modifier = Modifier.size(288.mpx), fill = Color.Transparent) {
                    OwnTVIcon(OwnTVIcon.LIVE_TV, tint = StageColors.Dim, modifier = Modifier.size(56.mpx))
                }
            }
            LivePreviewVideo(previewUrl, onPlaying = { playing = it }, onSpecs = { specs = it }, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.58f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f))))
            Box(Modifier.fillMaxSize().drawBehind { drawInnerRing(Color.White.copy(alpha = 0.08f), 1.mpx.toPx(), videoR.toPx()) })
            if (entry != null) {
                Box(Modifier.align(Alignment.TopStart).padding(start = 24.mpx, top = 22.mpx)) { StageLiveBadge("EN DIRECT") }
                if (playing && specs.isNotEmpty()) {
                    Row(Modifier.align(Alignment.TopEnd).padding(end = 22.mpx, top = 22.mpx), horizontalArrangement = Arrangement.spacedBy(6.mpx)) {
                        specs.forEach { StageSpecChip(it) }
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomStart).padding(start = 26.mpx, bottom = 22.mpx),
                    horizontalArrangement = Arrangement.spacedBy(14.mpx),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OwnLivePlate(entry.logo, 64.mpx, 46.mpx)
                    Column {
                        if (number != null) Text(number.toString(), style = stageText(15, 600), color = Color(0xFFCFD8D4), maxLines = 1)
                        Text(entry.name, style = stageText(22, 700), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        val now = guide?.current(nowMs)
        Column(Modifier.fillMaxWidth().padding(start = 4.mpx, end = 4.mpx, top = 34.mpx)) {
            if (now != null) {
                Text(now.title, style = stageText(42, 800, (-0.5).mpxSp), color = StageColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "${hhmm(now.start)} – ${hhmm(now.end)}",
                    style = stageText(19, 400), color = StageColors.Muted, maxLines = 1,
                    modifier = Modifier.padding(top = 8.mpx, bottom = 16.mpx),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
                    StageProgress(progressOf(now, nowMs), Modifier.weight(1f))
                    Text(timeLeftText(minutesLeft(now, nowMs)), style = stageText(17, 400).copy(fontFeatureSettings = Tabular), color = StageColors.Muted, maxLines = 1)
                }
                now.desc.takeIf { it.isNotBlank() }?.let {
                    Text(
                        it, style = stageText(19, 400).copy(lineHeight = (19 * 1.55f).mpxSp), color = Color(0xFFCCD6D2),
                        maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 18.mpx),
                    )
                }
            } else if (entry != null) {
                Text(entry.name, style = stageText(42, 800, (-0.5).mpxSp), color = StageColors.Text, maxLines = 1)
                Text("Pas de programme annoncé pour cette chaîne", style = stageText(19, 400), color = StageColors.Muted, modifier = Modifier.padding(top = 8.mpx))
            }
            val upcoming = guide?.progs?.filter { it.start >= (now?.end ?: nowMs) }.orEmpty()
            val next = upcoming.getOrNull(0)
            val later = upcoming.getOrNull(1)
            if (next != null) {
                Row(Modifier.padding(top = 22.mpx).offset(x = (-12).mpx), horizontalArrangement = Arrangement.spacedBy(6.mpx)) {
                    ScheduleItem(next, accentTime = true)
                    if (later != null) ScheduleItem(later, accentTime = false)
                }
            }
        }
    }
}

/** « 20:30  Titre » sous la scène : la suite en accent, le reste atténué. */
@Composable
private fun ScheduleItem(p: GuideProg, accentTime: Boolean) {
    val a = stageAccent
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontFeatureSettings = Tabular, color = if (accentTime) a.accent else StageColors.Muted)) { append(hhmm(p.start)) }
            append("  ")
            append(p.title)
        },
        style = stageText(18, 400), color = if (accentTime) StageColors.Text else StageColors.Muted,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 12.mpx, vertical = 6.mpx),
    )
}

/** Indications des touches de la télécommande (« OK Regarder »…). */
@Composable
fun OwnKeyHints(hints: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(26.mpx), verticalAlignment = Alignment.CenterVertically) {
        hints.forEach { (key, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 34.mpx)
                        .height(30.mpx)
                        .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.mpx))
                        .padding(horizontal = 8.mpx),
                    contentAlignment = Alignment.Center,
                ) { Text(key, style = stageText(14, 800), color = StageColors.Text, maxLines = 1) }
                Spacer(Modifier.width(8.mpx))
                Text(label, style = stageText(17, 400), color = StageColors.Muted, maxLines = 1)
            }
        }
    }
}

/** Icône d'une catégorie (dessins d'OwnTV). */
fun ownCategoryIcon(name: String): OwnTVIcon {
    val n = name.lowercase(Locale.FRANCE)
    return when {
        name == FAVORITES -> OwnTVIcon.FAVORITE
        name == ALL -> OwnTVIcon.GRID
        "sport" in n || "foot" in n -> OwnTVIcon.SPORTS
        "4k" in n || "uhd" in n -> OwnTVIcon.SPARKLE
        "ciné" in n || "cine" in n || "film" in n -> OwnTVIcon.MOVIES
        "série" in n || "serie" in n -> OwnTVIcon.SERIES
        "info" in n || "news" in n -> OwnTVIcon.INFO
        "musique" in n || "music" in n -> OwnTVIcon.AUDIO
        "monde" in n || "inter" in n -> OwnTVIcon.LANGUAGE
        else -> OwnTVIcon.LIVE_TV
    }
}

/** Feuille des catégories (panneau de verre à gauche) : la catégorie choisie en accent avec son point. */
@Composable
fun OwnCategorySheet(
    groups: List<String>,
    counts: Map<String, Int>,
    selected: String?,
    onSelect: (String) -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(120); runCatching { first.requestFocus() } }
    androidx.activity.compose.BackHandler { onDismiss() }
    Box(Modifier.fillMaxSize().background(StageColors.Scrim)) {
        Column(
            Modifier
                .fillMaxHeight()
                .width(560.mpx)
                .padding(start = 40.mpx, top = 40.mpx, bottom = 40.mpx)
                .stageGlass(StageRadii.Sheet)
                .padding(24.mpx),
            verticalArrangement = Arrangement.spacedBy(6.mpx),
        ) {
            Text("Catégories", style = stageText(30, 800), color = StageColors.Text, modifier = Modifier.padding(start = 16.mpx, bottom = 14.mpx))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.mpx)) {
                itemsIndexed(groups) { i, g ->
                    val isSel = g == selected
                    StageSheetItem(
                        text = g,
                        icon = ownCategoryIcon(g),
                        count = counts[g]?.toString(),
                        selected = isSel,
                        onClick = { onSelect(g); onDismiss() },
                        modifier = if (isSel || (selected !in groups && i == 0)) Modifier.focusRequester(first) else Modifier,
                    )
                }
                item { StageSheetItem(text = "Recharger la liste", icon = OwnTVIcon.REFRESH, onClick = { onReload(); onDismiss() }) }
            }
        }
    }
}
