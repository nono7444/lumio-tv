package com.nuvio.tv.lumio

/**
 * Séries ouvertes en mode streaming (jamais demandées sur le disque) : leurs épisodes se lisent par le serveur Lumio,
 * même si Jellyfin en garde une trace (fichiers d'avant, souvent supprimés).
 */
object LumioStreamFirst {
    private val ids = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    fun set(tmdbId: Int, on: Boolean) { if (on) ids.add(tmdbId.toString()) else ids.remove(tmdbId.toString()) }
    fun has(tmdbId: String?): Boolean = tmdbId != null && ids.contains(tmdbId)
}
