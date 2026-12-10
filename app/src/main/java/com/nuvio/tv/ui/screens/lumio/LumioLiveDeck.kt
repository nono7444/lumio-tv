@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

// Lumio TV : Live TV façon « IPTV deck » (code original Lumio, d'après une maquette fournie par Norman).
// Fond bleu nuit ; à gauche une colonne d'icônes rondes (Chaînes, Favoris, Matchs) ; puis les catégories
// (pastille ronde colorée, la catégorie choisie au centre, en grand, cerclée de blanc, avec son nombre de chaînes) ;
// au milieu les chaînes en cartes (la carte sélectionnée plus large, plus claire, barre blanche à gauche) ;
// à droite, sur toute la hauteur, l'image du programme en cours avec « En ce moment… », titre, résumé, progression.

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val DeckBg = Color(0xFF1D1E27)
private val DeckCard = Color(0xFF262732)
private val DeckCardOn = Color(0xFF353744)
private val DeckLogo = Color(0xFF17181F)
private val DeckCircle = Color(0xFF30313C)
private val Clock = SimpleDateFormat("HH:mm", Locale.FRANCE)

/** Icône d'une catégorie d'après son nom. */
fun categoryIcon(name: String): ImageVector {
    val n = name.lowercase(Locale.FRANCE)
    return when {
        name == FAVORITES -> Icons.Rounded.Star
        name == ALL -> Icons.Rounded.Apps
        "4k" in n || "uhd" in n -> Icons.Rounded.HighQuality
        "sport" in n || "foot" in n || "ligue" in n -> Icons.Rounded.SportsSoccer
        "info" in n || "news" in n || "actu" in n -> Icons.Rounded.Newspaper
        "ciné" in n || "cine" in n || "film" in n -> Icons.Rounded.Movie
        "série" in n || "serie" in n -> Icons.Rounded.Theaters
        "jeunesse" in n || "enfant" in n || "kid" in n || "dessin" in n -> Icons.Rounded.ChildCare
        "doc" in n || "découverte" in n || "nature" in n -> Icons.Rounded.Park
        "musique" in n || "music" in n -> Icons.Rounded.MusicNote
        "monde" in n || "inter" in n || "world" in n -> Icons.Rounded.Language
        else -> Icons.Rounded.LiveTv
    }
}

/** Couleur de la pastille ronde d'une catégorie (à la place des drapeaux de la maquette). */
private fun categoryColor(name: String): Color {
    val palette = listOf(0xFF2F6FED, 0xFFE5484D, 0xFF2BA36B, 0xFFF2A23C, 0xFF8E5CF7, 0xFF12A4B8, 0xFFE3628F, 0xFF5B6BF0)
    if (name == FAVORITES) return Color(0xFFF2A23C)
    if (name == ALL) return Color(0xFF5B6070)
    return Color(palette[(name.hashCode() and 0x7fffffff) % palette.size])
}

/** Colonne d'icônes rondes tout à gauche (Chaînes, Favoris, Matchs). */
@Composable
fun DeckSideIcons(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf(Icons.Rounded.LiveTv, Icons.Rounded.Star, Icons.Rounded.SportsSoccer).forEachIndexed { i, icon ->
            var focused by remember { mutableStateOf(false) }
            Card(
                onClick = { onSelect(i) },
                modifier = Modifier.size(56.dp).onFocusChanged { focused = it.isFocused },
                shape = CardDefaults.shape(CircleShape),
                scale = CardDefaults.scale(focusedScale = 1.1f),
                colors = CardDefaults.colors(
                    containerColor = if (i == selected) Color(0xFF4A4C5A) else DeckCircle,
                    focusedContainerColor = Color.White
                )
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (focused) Color.Black else if (i == selected) Color.White else Color(0xB3FFFFFF),
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/** Catégories : la choisie au centre de la colonne, en grand. */
@Composable
fun LiveCategoryRail(
    groups: List<String>,
    counts: Map<String, Int>,
    selected: String?,
    onSelect: (String) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state = rememberLazyListState()
    CenterOn(state, groups.indexOf(selected).coerceAtLeast(0))
    LazyColumn(
        modifier = modifier,
        state = state,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(vertical = 220.dp)
    ) {
        itemsIndexed(groups) { _, g ->
            CategoryRow(g, counts[g], g == selected) { onSelect(g) }
        }
        item { CategoryRow("Recharger", null, false, icon = Icons.Rounded.Refresh, color = DeckCircle, onClick = onReload) }
    }
}

@Composable
private fun CategoryRow(
    name: String,
    count: Int?,
    on: Boolean,
    icon: ImageVector = categoryIcon(name),
    color: Color = categoryColor(name),
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        shape = CardDefaults.shape(RoundedCornerShape(40.dp)),
        scale = CardDefaults.scale(focusedScale = 1f),
        colors = CardDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color(0x14FFFFFF))
    ) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = if (on) 14.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val size by animateDpAsState(if (on) 58.dp else 34.dp, label = "cat")
            Box(
                Modifier
                    .size(size)
                    .then(if (on) Modifier.border(3.dp, Color.White, CircleShape).padding(4.dp) else Modifier)
                    .clip(CircleShape)
                    .background(color),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(if (on) 24.dp else 17.dp))
            }
            Column {
                Text(
                    name,
                    color = if (on || focused) Color.White else Color(0x80FFFFFF),
                    fontSize = if (on) 19.sp else 15.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (on && count != null) Text("$count chaîne${if (count > 1) "s" else ""}", color = Color(0x99FFFFFF), fontSize = 13.sp)
            }
        }
    }
}

/** Garde l'élément [index] au centre de la liste. */
@Composable
private fun CenterOn(state: LazyListState, index: Int) {
    LaunchedEffect(index) {
        val info = state.layoutInfo
        val h = info.viewportSize.height
        val itemH = info.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: 150
        runCatching { state.animateScrollToItem(index, -(h / 2 - itemH / 2) + info.beforeContentPadding) }
    }
}

/** Liste des chaînes : la carte sélectionnée reste au centre. */
@Composable
fun LiveChannelList(
    entries: List<LiveEntry>,
    selected: LiveEntry?,
    guideOf: (LiveEntry) -> GuideChannel?,
    now: Long,
    isFav: (LiveEntry) -> Boolean,
    onFocused: (LiveEntry) -> Unit,
    onClick: (LiveEntry) -> Unit,
    onLongClick: (LiveEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val state = rememberLazyListState()
    val idx = entries.indexOfFirst { it.key == selected?.key }
    if (idx >= 0) CenterOn(state, idx)
    LazyColumn(
        modifier = modifier,
        state = state,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(vertical = 200.dp)
    ) {
        itemsIndexed(entries, key = { _, e -> e.key }) { _, e ->
            LiveChannelCard(
                entry = e,
                on = e.key == selected?.key,
                guide = guideOf(e),
                now = now,
                fav = isFav(e),
                onFocused = { onFocused(e) },
                onClick = { onClick(e) },
                onLongClick = { onLongClick(e) }
            )
        }
    }
}

/** Carte d'une chaîne : logo, nom, programme en cours, badges (qualité, EPG), étoile si favori. */
@Composable
fun LiveChannelCard(
    entry: LiveEntry,
    on: Boolean,
    guide: GuideChannel?,
    now: Long,
    fav: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val cur = guide?.current(now)
    val inset by animateDpAsState(if (on) 0.dp else 24.dp, label = "inset")
    val height by animateDpAsState(if (on) 170.dp else 150.dp, label = "h")
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.fillMaxWidth()) {
        // Barre blanche à gauche de la carte sélectionnée
        if (on) Box(Modifier.align(Alignment.CenterStart).width(4.dp).height(72.dp).background(Color.White, RoundedCornerShape(2.dp)))
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier
                .padding(start = 16.dp + inset, end = inset)
                .fillMaxWidth()
                .height(height)
                .onFocusChanged { if (it.isFocused) onFocused() },
            shape = CardDefaults.shape(shape),
            scale = CardDefaults.scale(focusedScale = 1f),
            colors = CardDefaults.colors(containerColor = if (on) DeckCardOn else DeckCard, focusedContainerColor = DeckCardOn),
            border = CardDefaults.border(
                border = if (on) Border(BorderStroke(1.dp, Color(0x33FFFFFF)), shape = shape) else Border.None,
                focusedBorder = Border(BorderStroke(1.dp, Color(0x55FFFFFF)), shape = shape)
            )
        ) {
            Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Box(Modifier.fillMaxHeight().width(if (on) 138.dp else 124.dp).background(DeckLogo), contentAlignment = Alignment.Center) {
                    if (entry.logo != null) {
                        AsyncImage(model = entry.logo, contentDescription = entry.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(16.dp))
                    } else {
                        Text(entry.name.take(3).uppercase(), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 4.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(entry.name, color = Color.White, fontSize = if (on) 22.sp else 19.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(cur?.title ?: "Pas de programme annoncé", color = Color(0x80FFFFFF), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        entry.variants.map { it.quality.ifEmpty { "SD" } }.distinct().take(3).forEach { Badge(it) }
                        if (cur != null) Badge("EPG")
                        Spacer(Modifier.weight(1f))
                        if (fav) Icon(Icons.Rounded.Star, contentDescription = "Favori", tint = Color(0xFFFF7A2F), modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Badge(label: String) {
    Box(
        Modifier
            .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(3.dp))
            .background(Color(0x22FFFFFF), RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(label, color = Color(0xDDFFFFFF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** Partie droite, sur toute la hauteur : image du programme en cours de la chaîne sélectionnée. */
@Composable
fun BoxScope.LiveNowPanel(entry: LiveEntry?, guide: GuideChannel?, now: Long, widthFraction: Float = 0.36f) {
    val cur = guide?.current(now)
    Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(widthFraction)) {
        when {
            cur?.img != null -> AsyncImage(model = cur.img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            entry?.logo != null -> AsyncImage(
                model = entry.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.45f).fillMaxHeight(0.3f)
            )
        }
        // Fondu dans le fond à gauche, et vers le bas pour lire le texte
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to DeckBg, 0.18f to Color(0x661D1E27), 0.4f to Color.Transparent)))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xE61D1E27))))
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 28.dp, end = 48.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (cur != null) {
                Text("En ce moment…", color = Color(0xCCFFFFFF), fontSize = 15.sp)
                Text(cur.title, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 36.sp)
                if (cur.desc.isNotBlank()) {
                    Text(cur.desc, color = Color(0xB3FFFFFF), fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
                }
                Spacer(Modifier.height(10.dp))
                val f = ((now - cur.start).toFloat() / (cur.end - cur.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0x40FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(Color.White))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(Clock.format(Date(cur.start)), color = Color.White, fontSize = 14.sp)
                    Text(Clock.format(Date(cur.end)), color = Color.White, fontSize = 14.sp)
                }
            } else if (entry != null) {
                Text(entry.name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("Pas de programme annoncé pour cette chaîne", color = Color(0x99FFFFFF), fontSize = 15.sp)
            }
        }
    }
}

/** En-tête : titre à gauche, heure à droite (sur l'image). */
@Composable
fun BoxScope.DeckHeader(now: Long) {
    Text(
        "Live TV",
        color = Color.White,
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.align(Alignment.TopStart).padding(start = 40.dp, top = 30.dp)
    )
    Text(
        Clock.format(Date(now)),
        color = Color.White,
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.align(Alignment.TopEnd).padding(end = 48.dp, top = 30.dp)
    )
}
