package com.nuvio.tv.lumio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Lumio : bouton micro / recherche de la télécommande → ouvre la recherche et lance l'écoute tout de suite.
 * [request] augmente à chaque appui ; [handled] retient le dernier appui traité (pour ne pas relancer l'écoute en revenant).
 */
object LumioVoice {
    var request by mutableIntStateOf(0)
    var handled = 0

    fun ask() {
        request += 1
    }
}
