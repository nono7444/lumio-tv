@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.lumio

// Lumio TV : Live TV en trois colonnes (code original Lumio).
// À gauche les catégories (icône ronde, nom, nombre de chaînes), au milieu les chaînes en cartes
// (logo, nom, programme en cours, badges de qualité), à droite le programme en cours de la chaîne
// sélectionnée en grand (image, titre, résumé, progression avec horaires).

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

private val DeckBg = Color(0xFF15161C)
private val DeckCard = Color(0xFF1F2028)
private val DeckCardFocus = Color(0xFF2B2D37)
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

/** Colonne de gauche : catégories. La catégorie choisie est en grand. */
@Composable
fun LiveCategoryRail(
    groups: List<String>,
    counts: Map<String, Int>,
    selected: String?,
    onSelect: (String) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(vertical = 12.dp)
    ) {
        items(groups) { g ->
            CategoryRow(g, counts[g], g == selected) { onSelect(g) }
        }
        item { CategoryRow("Recharger", null, false, icon = Icons.Rounded.Refresh, onClick = onReload) }
    }
}

@Composable
private fun CategoryRow(name: String, count: Int?, on: Boolean, icon: ImageVector = categoryIcon(name), onClick: () -> Unit) {
    val shape = RoundedCornerShape(40.dp)
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1.03f),
        colors = CardDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color(0x1FFFFFFF)),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color(0x66FFFFFF)), shape = shape))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = if (on) 10.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            val size = if (on) 52.dp else 38.dp
            Box(
                Modifier.size(size).clip(CircleShape).background(if (on) Color.White else Color(0x1AFFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = if (on) Color.Black else Color(0xB3FFFFFF), modifier = Modifier.size(size * 0.5f))
            }
            Column {
                Text(
                    name,
                    color = if (on) Color.White else Color(0x99FFFFFF),
                    fontSize = if (on) 18.sp else 15.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (on && count != null) Text("$count chaîne${if (count > 1) "s" else ""}", color = Color(0x99FFFFFF), fontSize = 13.sp)
            }
        }
    }
}

/** Carte d'une chaîne : logo, nom, programme en cours, badges de qualité (et EPG quand le programme est connu). */
@Composable
fun LiveChannelCard(
    entry: LiveEntry,
    guide: GuideChannel?,
    now: Long,
    fav: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val cur = guide?.current(now)
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier.fillMaxWidth().height(124.dp).onFocusChanged { if (it.isFocused) onFocused() },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1.05f),
        colors = CardDefaults.colors(containerColor = DeckCard, focusedContainerColor = DeckCardFocus),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color(0x80FFFFFF)), shape = shape))
    ) {
        Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(
                Modifier.fillMaxHeight().width(124.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF111217)),
                contentAlignment = Alignment.Center
            ) {
                if (entry.logo != null) {
                    AsyncImage(model = entry.logo, contentDescription = entry.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(14.dp))
                } else {
                    Text(entry.name.take(3).uppercase(), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black)
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        cur?.title ?: "Pas de programme annoncé",
                        color = Color(0x99FFFFFF),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    entry.variants.map { it.quality.ifEmpty { "STD" } }.distinct().take(4).forEach { Badge(it) }
                    if (cur != null) Badge("EPG")
                    Spacer(Modifier.weight(1f))
                    if (fav) Icon(Icons.Rounded.Star, contentDescription = "Favori", tint = Color(0xFFFF8A3D), modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
private fun Badge(label: String) {
    val strong = label == "4K" || label == "8K" || label == "UHD"
    Box(
        Modifier.background(if (strong) Color(0xFFE6E6E6) else Color(0x33FFFFFF), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(label, color = if (strong) Color.Black else Color(0xE6FFFFFF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

/** Colonne de droite : le programme en cours de la chaîne sélectionnée, en grand. */
@Composable
fun LiveNowPanel(entry: LiveEntry?, guide: GuideChannel?, now: Long, modifier: Modifier = Modifier) {
    val cur = guide?.current(now)
    val next = guide?.next(now)
    Box(modifier.clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp)).background(DeckBg)) {
        if (cur?.img != null) {
            AsyncImage(model = cur.img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            // Fondu vers la gauche et vers le bas pour lire le texte
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to DeckBg, 0.35f to Color(0x8015161C), 1f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xF015161C))))
        } else if (entry?.logo != null) {
            AsyncImage(
                model = entry.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.align(Alignment.Center).fillMaxWidth(0.5f).fillMaxHeight(0.3f)
            )
        }
        Text(
            Clock.format(Date(now)),
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopEnd).padding(24.dp)
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 28.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (cur != null) {
                Text("En ce moment sur ${entry?.name ?: ""}", color = Color(0xB3FFFFFF), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(cur.title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 32.sp)
                if (cur.desc.isNotBlank()) {
                    Text(cur.desc, color = Color(0xB3FFFFFF), fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
                }
                Spacer(Modifier.height(6.dp))
                val f = ((now - cur.start).toFloat() / (cur.end - cur.start).coerceAtLeast(1)).coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x33FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(Color.White))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(Clock.format(Date(cur.start)), color = Color(0xCCFFFFFF), fontSize = 13.sp)
                    Text(Clock.format(Date(cur.end)), color = Color(0xCCFFFFFF), fontSize = 13.sp)
                }
                if (next != null) {
                    Text("Ensuite · ${Clock.format(Date(next.start))}  ${next.title}", color = Color(0x80FFFFFF), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else if (entry != null) {
                Text(entry.name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("Pas de programme annoncé pour cette chaîne", color = Color(0x99FFFFFF), fontSize = 15.sp)
            }
        }
    }
}
