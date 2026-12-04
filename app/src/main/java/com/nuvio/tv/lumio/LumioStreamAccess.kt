package com.nuvio.tv.lumio

import android.content.Context

/**
 * Streaming par le serveur Lumio : réservé au compte admin (le serveur le dit via /api/watch/now → « streaming »).
 * Gardé 5 minutes pour ne pas ralentir l'ouverture des sources.
 */
object LumioStreamAccess {
    @Volatile private var cached: Boolean? = null
    @Volatile private var at = 0L
    suspend fun allowed(context: Context): Boolean {
        val c = cached
        if (c != null && System.currentTimeMillis() - at < 5 * 60_000) return c
        val v = runCatching { LumioClient.get(context).watchNowEnabled() }.getOrDefault(false)
        // Un « non » est revérifié vite (serveur pas encore à jour, réseau) ; un « oui » est gardé 5 min
        cached = v
        at = if (v) System.currentTimeMillis() else System.currentTimeMillis() - 4 * 60_000
        return v
    }
}
