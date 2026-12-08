package com.nuvio.tv.ui.screens.lumio

// Lumio TV : un seul style pour toutes les fenêtres (Streaming, Télécharger / Demander, options d'une chaîne…).
// Fond assombri derrière, panneau sombre compact, choix en liste verticale (haut / bas à la télécommande),
// l'élément focalisé en blanc avec texte noir. Pas de grosses tuiles ni de couleurs décoratives.

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text

private val SheetBg = Color(0xFF1B1C20)
private val Dim = Color(0x99FFFFFF)
private val Faint = Color(0x14FFFFFF)

/** Fenêtre Lumio : fond assombri, panneau sombre centré, titre + sous-titre, puis le contenu. Retour = fermer. */
@Composable
fun LumioSheet(
    onDismiss: () -> Unit,
    title: String,
    subtitle: String? = null,
    width: Dp = 640.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Tout l'écran derrière est assombri (la fenêtre seule ne le faisait pas)
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.setDimAmount(0.78f)
        }
        Column(
            modifier = Modifier
                .width(width)
                .heightIn(max = 620.dp)
                .background(SheetBg, RoundedCornerShape(24.dp))
                .padding(horizontal = 28.dp, vertical = 26.dp)
        ) {
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, color = Dim, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(18.dp))
            content()
        }
    }
}

/** Petit titre de groupe dans une fenêtre (« Dossier », « Saisons »…). */
@Composable
fun LumioSheetLabel(text: String) {
    Text(
        text,
        color = Dim,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 18.dp, top = 10.dp, bottom = 4.dp)
    )
}

/** Fine ligne entre deux groupes. */
@Composable
fun LumioSheetDivider() {
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(Faint))
}

/**
 * Un choix de la liste : icône, titre, détail en dessous, texte à droite, coche si choisi.
 * Focalisé : fond blanc, texte noir, très léger agrandissement.
 */
@Composable
fun LumioOption(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector? = null,
    trailing: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 58.dp),
        shape = ButtonDefaults.shape(RoundedCornerShape(14.dp)),
        scale = ButtonDefaults.scale(focusedScale = 1.02f),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
        colors = ButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
            pressedContainerColor = Color(0xFFE5E5EA),
            pressedContentColor = Color.Black,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = Color(0x59FFFFFF)
        )
    ) {
        OptionContent(title, detail, icon, trailing, selected)
    }
}

@Composable
private fun RowScope.OptionContent(title: String, detail: String?, icon: ImageVector?, trailing: String?, selected: Boolean) {
    val c = LocalContentColor.current
    if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = c)
        Spacer(Modifier.width(16.dp))
    }
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
        Text(title, color = c, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!detail.isNullOrBlank()) {
            Text(detail, color = c.copy(alpha = 0.62f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (!trailing.isNullOrBlank()) {
        Spacer(Modifier.width(12.dp))
        Text(trailing, color = c.copy(alpha = 0.7f), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
    if (selected) {
        Spacer(Modifier.width(12.dp))
        Icon(Icons.Rounded.Check, contentDescription = "Choisi", modifier = Modifier.size(22.dp), tint = c)
    }
}

/** Boutons du bas (« Télécharger », « Annuler »), alignés à droite. */
@Composable
fun LumioSheetActions(content: @Composable RowScope.() -> Unit) {
    Spacer(Modifier.height(18.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** Bouton d'action en pilule. primary : un peu plus visible au repos. */
@Composable
fun LumioSheetButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp),
        shape = ButtonDefaults.shape(RoundedCornerShape(50)),
        scale = ButtonDefaults.scale(focusedScale = 1.04f),
        contentPadding = PaddingValues(horizontal = 26.dp, vertical = 10.dp),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) Color(0x33FFFFFF) else Faint,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
            disabledContainerColor = Faint,
            disabledContentColor = Color(0x59FFFFFF)
        )
    ) {
        Text(text, fontSize = 17.sp, fontWeight = if (primary) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
    }
}
