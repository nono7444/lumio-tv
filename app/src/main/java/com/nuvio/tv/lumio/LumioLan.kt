package com.nuvio.tv.lumio

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * Lumio : à la maison, la Live TV est lue directement sur le serveur (192.168.x.x), sans passer par internet.
 * Sinon chaque TV de la maison utilise l'envoi de la box en plus des spectateurs à distance, et tout le monde se fige.
 * Le serveur donne son adresse locale dans /health ; on vérifie qu'elle répond (seulement possible à la maison).
 */
object LumioLan {
    private const val MARK = "/api/iptv/r/"
    @Volatile private var cache: Triple<String, String?, Long>? = null // adresse publique → adresse locale, date

    private fun get(url: String, timeoutMs: Int): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        try {
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally { c.disconnect() }
    }.getOrNull()

    /** Lien de chaîne relayée par le serveur → même lien en adresse locale si on est à la maison (appel bloquant). */
    fun rewrite(url: String): String {
        val i = url.indexOf(MARK)
        if (i <= 0) return url
        val public = url.substring(0, i)
        if (Regex("""^http://(192\.168\.|10\.|172\.(1[6-9]|2\d|3[01])\.)""").containsMatchIn(public)) return url
        val now = System.currentTimeMillis()
        val hit = cache?.takeIf { it.first == public && now - it.third < 5 * 60_000 }
        val lan = if (hit != null) hit.second else {
            val advertised = get("$public/health", 4000)?.let { runCatching { JSONObject(it).optString("lan") }.getOrNull() }
                ?.takeIf { it.startsWith("http://") }?.trimEnd('/')
            // L'adresse locale doit vraiment répondre (sinon on n'est pas à la maison)
            val ok = advertised?.takeIf { get("$it/health", 1500)?.contains("\"ok\"") == true }
            cache = Triple(public, ok, now)
            ok
        }
        return if (lan != null) lan + url.substring(i) else url
    }
}
