package com.nuvio.tv.lumio

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Lumio : flou logiciel pour les box sous Android 11 et moins (pas de RenderEffect).
 * L'image est réduite (~160 px de large) puis floutée par trois passes de moyenne ; affichée agrandie,
 * elle donne un flou doux et ne coûte presque rien.
 */
object LumioSoftBlur {
    fun blur(source: Bitmap, targetWidth: Int = 160, radius: Int = 3): Bitmap? = runCatching {
        val soft = if (source.config == Bitmap.Config.ARGB_8888) source else source.copy(Bitmap.Config.ARGB_8888, false)
        val w = targetWidth.coerceAtMost(soft.width).coerceAtLeast(8)
        val h = (soft.height * w / soft.width.toFloat()).toInt().coerceAtLeast(8)
        val small = Bitmap.createScaledBitmap(soft, w, h, true)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        repeat(3) {
            boxPass(px, tmp, w, h, radius, horizontal = true)
            boxPass(tmp, px, w, h, radius, horizontal = false)
        }
        val out = if (small.isMutable) small else small.copy(Bitmap.Config.ARGB_8888, true)
        out.setPixels(px, 0, w, 0, 0, w, h)
        out
    }.getOrNull()

    private fun boxPass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val lines = if (horizontal) h else w
        val len = if (horizontal) w else h
        val div = 2 * r + 1
        for (line in 0 until lines) {
            fun idx(i: Int): Int {
                val c = i.coerceIn(0, len - 1)
                return if (horizontal) line * w + c else c * w + line
            }
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) { val p = src[idx(i)]; sr += (p shr 16) and 0xFF; sg += (p shr 8) and 0xFF; sb += p and 0xFF }
            for (i in 0 until len) {
                dst[idx(i)] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val a = src[idx(i - r)]; val b = src[idx(i + r + 1)]
                sr += ((b shr 16) and 0xFF) - ((a shr 16) and 0xFF)
                sg += ((b shr 8) and 0xFF) - ((a shr 8) and 0xFF)
                sb += (b and 0xFF) - (a and 0xFF)
            }
        }
    }
}

/** Lumio : sous-menu « Plus » du menu de gauche (ouvert / fermé). */
object LumioDrawerMenu {
    const val MORE_ROUTE = "lumio_more"
    var open by mutableStateOf(false)
    /** Live TV affichée : le fond « Stage » est peint sous toute l'appli et la barre de gauche devient translucide. */
    var stageRoot by mutableStateOf(false)
}
