package com.nuvio.tv.lumio

// Lumio : client du serveur Lumio (demandes façon Seerr), authentifié avec le jeton Jellyfin
// de la connexion déjà configurée dans l'appli. Aucune clé Radarr / Sonarr sur la TV.

import android.content.Context
import com.nuvio.tv.data.mediaserver.ServerRepository
import com.nuvio.tv.data.mediaserver.ServerSession
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

@EntryPoint
@InstallIn(SingletonComponent::class)
interface LumioEntryPoint {
    fun serverRepository(): ServerRepository
    fun watchProgressRepository(): com.nuvio.tv.domain.repository.WatchProgressRepository
    fun playerSettingsDataStore(): com.nuvio.tv.data.local.PlayerSettingsDataStore
}

/** Valeurs identiques à Seerr. */
object MediaStatus {
    const val UNKNOWN = 1
    const val PENDING = 2
    const val PROCESSING = 3
    const val PARTIALLY_AVAILABLE = 4
    const val AVAILABLE = 5
}

object RequestStatus {
    const val PENDING = 1
    const val APPROVED = 2
    const val DECLINED = 3
    const val FAILED = 4
    const val COMPLETED = 5
}

data class LumioSeason(val number: Int, val status: Int)
/** Un fichier proposé par Lumio Secour (raw : l'objet renvoyé tel quel au serveur quand on le choisit). */
/** « Regarder » : lien de lecture directe renvoyé par le serveur Lumio (torrent du site trouvé dans le cache TorBox). */
data class LumioWatchNow(val url: String, val quality: String?, val language: String?, val downloading: Boolean, val positionMs: Long = 0L, val durationMs: Long = 0L, val requested: Boolean = false, val origin: String = "")

/**
 * Streaming d'un titre absent en cours sur cette TV : sa position est envoyée au serveur Lumio (toutes les 20 s au plus),
 * pour reprendre au même endroit sur un autre appareil, puis dans Jellyfin quand le fichier est arrivé.
 */
object LumioStreamSession {
    data class Session(val url: String, val type: String, val tmdbId: Int, val season: Int?, val episode: Int?, val title: String)
    @Volatile var current: Session? = null
    /** Plusieurs flux proposés en même temps (1080p, 4K) : la session suit celui qui est lu */
    val byUrl = java.util.concurrent.ConcurrentHashMap<String, Session>()
    @Volatile private var lastSent = 0L
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    fun report(context: Context, streamUrl: String, positionMs: Long, durationMs: Long) {
        val s = byUrl[streamUrl] ?: current ?: return
        if (s.url != streamUrl || positionMs < 5000L) return
        val now = System.currentTimeMillis()
        if (now - lastSent < 20_000L) return
        lastSent = now
        val app = context.applicationContext
        scope.launch { runCatching { LumioClient.get(app).watchProgress(s, positionMs, durationMs) } }
    }
}
/**
 * Reprise entre appareils : position gardée par le serveur Lumio (regardé sur le téléphone ou une autre TV),
 * posée avant d'ouvrir le lecteur et lue au démarrage de la lecture (en ms, par adresse du flux).
 */
object LumioResume {
    val byUrl = java.util.concurrent.ConcurrentHashMap<String, Long>()
    fun get(url: String): Long = byUrl[url] ?: 0L
}
/** Ouvre le lecteur depuis un bouton Lumio (branché par la navigation). */
object LumioPlayBus {
    @Volatile var navigate: ((String) -> Unit)? = null
}
data class LumioLink(val raw: JSONObject, val quality: String, val language: String, val size: String, val sizeBytes: Long, val hoster: String, val source: String, val cached: Boolean)
/** Suivi Radarr / Sonarr d'une demande validée : searching, downloading, importing, warning. */
/** via = « secour » : Radarr / Sonarr hors service, Lumio Secour télécharge à leur place (title = étape en cours). */
data class LumioDownload(val state: String, val progress: Int?, val message: String?, val count: Int, val via: String? = null, val title: String? = null)
data class LumioRequest(
    val id: String,
    val status: Int,
    val requestedBy: String,
    val seasons: List<Int>,
    val mine: Boolean,
    val download: LumioDownload? = null
)
/** Sortie d'un titre (calendrier puis TMDB, côté serveur) : pas encore sorti → « Demander » avec la date, sinon « Télécharger ». */
data class LumioRelease(val upcoming: Boolean, val label: String?)

data class LumioMedia(
    val status: Int,
    val tmdbId: Int?,
    val tvdbId: Int?,
    val seasons: List<LumioSeason>,
    val requests: List<LumioRequest>
)
/** Une demande de la liste « Demandes ». */
data class LumioListedRequest(
    val id: String,
    val type: String,
    val title: String,
    val year: String?,
    val poster: String?,
    val status: Int,
    val requestedBy: String,
    val mine: Boolean,
    val seasons: List<Int>,
    val download: LumioDownload?,
    val error: String?,
    val reason: String?
)
data class LumioFolder(val path: String, val freeSpace: Long?)
/** Un titre de la liste « À voir ». */
data class LumioWatchItem(
    val type: String,
    val tmdbId: Int,
    val title: String,
    val year: String?,
    val poster: String?,
    val backdrop: String?,
    val status: Int,
    /** « anime » (animation japonaise), « cartoon » (autre animation) ou null — donné par le serveur */
    val kind: String? = null
)
data class LumioMe(val admin: Boolean, val autoApprove: Boolean, val quotaRemaining: Int?, val quotaLimit: Int, val quotaDays: Int)

data class LumioVote(val name: String, val stars: Int, val comment: String?, val mine: Boolean)
data class LumioRating(val avg: Double?, val count: Int, val mine: Int?, val votes: List<LumioVote>)

class LumioException(message: String) : Exception(message)

class LumioClient(private val context: Context) {
    private val prefs = context.getSharedPreferences("lumio", Context.MODE_PRIVATE)
    private val repository: ServerRepository by lazy {
        EntryPointAccessors.fromApplication(context.applicationContext, LumioEntryPoint::class.java).serverRepository()
    }

    /** Session Jellyfin active (jeton + adresse), ou null si aucun serveur Jellyfin n'est connecté. */
    private fun jellyfin(): ServerSession? {
        val conn = repository.enabledConnections().firstOrNull { it.providerId == "jellyfin" } ?: return null
        return repository.session(conn.id)
    }

    var serverUrlOverride: String?
        get() = prefs.getString("server_url", null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString("server_url", value?.trim()?.trimEnd('/')).apply()
        }

    /** Adresses candidates du serveur Lumio, devinées depuis celle de Jellyfin. */
    private fun candidates(jellyfinAddress: String): List<String> {
        val out = mutableListOf<String>()
        serverUrlOverride?.let { out += it }
        runCatching {
            val uri = URI(jellyfinAddress.trim())
            val host = uri.host ?: return@runCatching
            val isIp = host.matches(Regex("""\d+\.\d+\.\d+\.\d+""")) || host == "localhost"
            if (isIp) out += "http://$host:3456"
            else {
                val parts = host.split('.')
                if (parts.size >= 3) out += "https://lumio." + parts.drop(1).joinToString(".")
                out += "https://lumio.$host"
                out += "${uri.scheme ?: "http"}://$host:3456"
            }
        }
        return out.distinct()
    }

    @Volatile
    private var resolvedBase: String? = null

    private suspend fun base(session: ServerSession): String {
        resolvedBase?.let { return it }
        for (c in candidates(session.connection.address)) {
            val ok = runCatching {
                val json = JSONObject(http("GET", "$c/health", null, null))
                json.optJSONArray("features")?.let { arr -> (0 until arr.length()).any { arr.optString(it) == "requests" } } == true
            }.getOrDefault(false)
            if (ok) {
                resolvedBase = c
                return c
            }
        }
        throw LumioException("Serveur Lumio introuvable (essayé : ${candidates(session.connection.address).joinToString()})")
    }

    private fun http(method: String, url: String, token: String?, body: JSONObject?, readTimeoutMs: Int = 25000): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 8000
        conn.readTimeout = readTimeoutMs
        conn.setRequestProperty("Accept", "application/json")
        token?.let { conn.setRequestProperty("X-Jellyfin-Token", it) }
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val code = conn.responseCode
        val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        conn.disconnect()
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).optString("error") }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP $code"
            throw LumioException(msg)
        }
        return text
    }

    private suspend fun call(method: String, path: String, body: JSONObject? = null, readTimeoutMs: Int = 25000): String = withContext(Dispatchers.IO) {
        val session = jellyfin() ?: throw LumioException("Connecte d'abord ton serveur Jellyfin (Paramètres → Serveurs média).")
        http(method, base(session) + path, session.token, body, readTimeoutMs)
    }

    /** Watch Party Lumio : appel au serveur Lumio (même protocole que Nuvio), réponse brute. */
    suspend fun partyRpc(function: String, params: String): String =
        call("POST", "/api/party/rpc/$function", JSONObject(params), readTimeoutMs = 20000)

    /** Watch Party Lumio : messages et présence depuis [after] (attente longue, ~20 s au plus). */
    suspend fun partyPoll(partyId: String, memberId: String, after: Long): String =
        call("GET", "/api/party/$partyId/poll?member=" + java.net.URLEncoder.encode(memberId, "UTF-8") + "&after=$after", readTimeoutMs = 35000)

    /** Watch Party Lumio : envoie un message aux autres membres. */
    suspend fun partySend(partyId: String, memberId: String, event: String, payload: String) {
        call("POST", "/api/party/$partyId/send", JSONObject().put("member_id", memberId).put("event", event).put("payload", JSONObject(payload)), readTimeoutMs = 15000)
    }

    /** Watch Party Lumio : état de ce membre (prêt, en chargement…). */
    suspend fun partyTrack(partyId: String, memberId: String, payload: String) {
        call("POST", "/api/party/$partyId/track", JSONObject().put("member_id", memberId).put("payload", JSONObject(payload)), readTimeoutMs = 15000)
    }

    /** Identifiant local de la connexion Jellyfin (les titres partagés en Watch Party passent par « srv1:jf:… »). */
    fun jellyfinConnectionId(): String? = repository.enabledConnections().firstOrNull { it.providerId == "jellyfin" }?.id

    /** Réglages (admin) : lecture d'une route JSON du serveur Lumio. */
    suspend fun getJson(path: String, readTimeoutMs: Int = 30000): JSONObject = JSONObject(call("GET", path, readTimeoutMs = readTimeoutMs))

    /** Réglages (admin) : action sur le serveur Lumio (POST / PUT / DELETE), réponse JSON (vide si aucune). */
    suspend fun sendJson(method: String, path: String, body: JSONObject? = null, readTimeoutMs: Int = 60000): JSONObject {
        val text = call(method, path, body ?: JSONObject(), readTimeoutMs)
        return runCatching { JSONObject(text) }.getOrDefault(JSONObject())
    }

    /** Réglages → Lecture : ce qui est regardé en ce moment sur Jellyfin (toute la famille, compte admin). */
    suspend fun jellyfinSessions(): org.json.JSONArray = withContext(Dispatchers.IO) {
        val s = jellyfin() ?: throw LumioException("Jellyfin non connecté")
        val conn = URL(s.connection.address.trimEnd('/') + "/Sessions?ActiveWithinSeconds=900").openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("X-Emby-Token", s.token)
        try {
            if (conn.responseCode !in 200..299) throw LumioException("Jellyfin : HTTP ${conn.responseCode}")
            org.json.JSONArray(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    /** État public des serveurs (Lumio, Jellyfin, Radarr, Sonarr) : en ligne, disponibilité sur 24 h. */
    suspend fun publicStatus(): JSONObject = JSONObject(call("GET", "/status/public"))

    /** Sagas de Lumio (collections TMDB des films présents dans Jellyfin), calculées par le serveur. */
    suspend fun collections(): JSONObject = JSONObject(call("GET", "/api/collections"))

    /** Sources Live TV du compte (ajoutées sur le téléphone). */
    suspend fun liveSources(): JSONObject = JSONObject(call("GET", "/api/live/sources"))

    /** Twitch (admin) : chaînes suivies, avec leur live éventuel et leurs rediffusions. */
    suspend fun twitchChannels(): JSONObject = JSONObject(call("GET", "/api/twitch/channels", readTimeoutMs = 60000))

    /** Twitch (admin) : rediffusions enregistrées sur le serveur (adresse complète de lecture). */
    suspend fun twitchSaved(): List<Pair<JSONObject, String>> {
        val base = serverAddress()?.trimEnd('/') ?: return emptyList()
        val arr = JSONObject(call("GET", "/api/twitch/saved")).optJSONArray("saved") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            o to (if (url.startsWith("http")) url else base + url)
        }
    }

    /** Twitch (admin) : adresse du live d'une chaîne (relais sans pub si possible). */
    suspend fun twitchLiveUrl(login: String): String =
        JSONObject(call("GET", "/api/twitch/live/" + java.net.URLEncoder.encode(login, "UTF-8") + "/play", readTimeoutMs = 30000)).getString("url")

    /** Twitch (admin) : lives du moment (en français si [fr]), d'une catégorie si [game]. */
    suspend fun twitchBrowse(game: String?, fr: Boolean): JSONObject {
        val q = listOfNotNull(game?.let { "game=" + java.net.URLEncoder.encode(it, "UTF-8") }, if (fr) "fr=1" else null).joinToString("&")
        return JSONObject(call("GET", "/api/twitch/browse" + (if (q.isNotEmpty()) "?$q" else ""), readTimeoutMs = 30000))
    }

    /** Twitch (admin) : catégories les plus regardées (jaquette, nom français, spectateurs). */
    suspend fun twitchGames(): JSONObject = JSONObject(call("GET", "/api/twitch/games", readTimeoutMs = 30000))

    /** Twitch (admin) : adresse d'une rediffusion. */
    suspend fun twitchVodUrl(id: String): String =
        JSONObject(call("GET", "/api/twitch/vod/" + java.net.URLEncoder.encode(id, "UTF-8") + "/play", readTimeoutMs = 30000)).getString("url")

    /** Programme TV d'une catégorie (« Généralistes », « Sport »…) : en cours, à suivre, images. */
    suspend fun iptvGuide(group: String, personal: Boolean = false): JSONObject =
        JSONObject(call("GET", "/api/iptv/guide?group=" + java.net.URLEncoder.encode(group, "UTF-8") + (if (personal) "&src=perso" else ""), readTimeoutMs = 60000))

    /** Matchs du jour (scores, chaînes de diffusion reliées à l'IPTV du serveur). */
    suspend fun iptvMatches(): JSONObject = JSONObject(call("GET", "/api/iptv/matches", readTimeoutMs = 60000))

    /** Annuaire des équipes (championnats, sélections, joueurs du jour) pour choisir ses équipes favorites. */
    suspend fun iptvTeams(): JSONObject = JSONObject(call("GET", "/api/iptv/teams", readTimeoutMs = 60000))

    /** Moyennes des notes de la famille (clés « movie:123 », « tv:123 » et « imdb:tt… »). */
    suspend fun ratingSummary(): JSONObject = JSONObject(call("GET", "/api/ratings/summary"))

    /** Liste « À voir » de l'utilisateur (la même que sur son téléphone). */
    /** Calendrier : radar des sorties VOD d'amtVOD (disponible, sortie confirmée, au cinéma), lu par le serveur. */
    suspend fun radar(refresh: Boolean = false): LumioRadar {
        val j = JSONObject(call("GET", "/api/radar" + if (refresh) "?refresh=1" else "", readTimeoutMs = 60000))
        val sections = j.optJSONArray("sections").objects().map { s ->
            LumioRadarSection(
                id = s.optString("id"),
                name = s.optString("name"),
                status = s.optString("status", "other"),
                items = s.optJSONArray("items").objects().map { o ->
                    LumioRadarItem(
                        id = o.optString("id"),
                        type = o.optString("type", "movie"),
                        tmdbId = o.optInt("tmdbId").takeIf { it > 0 },
                        name = o.optString("name"),
                        poster = o.optString("poster").takeIf { it.startsWith("http") },
                        releaseInfo = o.optString("releaseInfo").takeIf { it.isNotBlank() && it != "null" },
                        description = o.optString("description").takeIf { it.isNotBlank() && it != "null" }
                    )
                }
            )
        }
        return LumioRadar(sections, j.optString("error").takeIf { it.isNotBlank() && it != "null" })
    }

    suspend fun watchlist(): List<LumioWatchItem> {
        val arr = JSONObject(call("GET", "/api/watchlist")).optJSONArray("items")
        return arr.objects().map { o ->
            LumioWatchItem(
                type = o.optString("type", "movie"),
                tmdbId = o.optInt("tmdbId"),
                title = o.optString("title"),
                year = o.optString("year").takeIf { it.isNotBlank() && it != "null" },
                poster = o.optString("poster").takeIf { it.startsWith("http") },
                backdrop = o.optString("backdrop").takeIf { it.startsWith("http") },
                status = o.optInt("status", MediaStatus.UNKNOWN),
                kind = o.optString("kind").takeIf { it == "anime" || it == "cartoon" }
            )
        }
    }

    suspend fun watchlistAdd(type: String, tmdbId: Int, title: String, year: String?, poster: String?, backdrop: String?) {
        call("POST", "/api/watchlist", JSONObject().apply {
            put("type", type); put("tmdbId", tmdbId); put("title", title)
            year?.let { put("year", it) }
            poster?.takeIf { it.startsWith("https://") }?.let { put("poster", it) }
            backdrop?.takeIf { it.startsWith("https://") }?.let { put("backdrop", it) }
        })
    }

    suspend fun watchlistRemove(type: String, tmdbId: Int) {
        call("DELETE", "/api/watchlist?type=$type&tmdbId=$tmdbId")
    }

    /** Recherche TMDB faite par le serveur Lumio (la clé reste sur le serveur). */
    /** « Regarder sur la TV » : lecture envoyée par le téléphone du même compte (null s'il n'y en a pas). */
    suspend fun castPoll(): LumioCast? = runCatching {
        JSONObject(call("GET", "/api/cast", readTimeoutMs = 8000)).optJSONObject("cast")?.let { c ->
            LumioCast(
                itemId = c.optString("itemId"),
                seriesId = c.optString("seriesId").ifBlank { null },
                episode = c.optString("type") == "episode",
                title = c.optString("title"),
                season = c.optInt("season").takeIf { it > 0 },
                episodeNumber = c.optInt("episode").takeIf { it > 0 },
                fromStart = c.optBoolean("fromStart")
            ).takeIf { it.itemId.isNotBlank() }
        }
    }.getOrNull()

    /** Plateformes (Netflix, Disney+…) : logos. */
    suspend fun platforms(): JSONObject = JSONObject(call("GET", "/api/platforms"))

    /** Une plateforme : ses titres sur le serveur (« library ») et ses dernières sorties (« latest »). */
    suspend fun platformPage(id: String, sort: String): JSONObject = JSONObject(call("GET", "/api/platforms/$id?sort=$sort"))

    /** Récompenses de la famille : points, rang (tier 0 à 9 = écusson), badges, classement. */
    suspend fun rewards(): JSONObject = JSONObject(call("GET", "/api/rewards"))

    /** « Regarder » un titre absent : le serveur le permet-il (clé TorBox, Lumio Auto) ? */
    /** État des services de streaming : true = au moins un marche, false = aucun, null = pas encore vérifié. */
    suspend fun watchNowHealth(): Boolean? =
        runCatching { JSONObject(call("GET", "/api/watch/now")).optJSONObject("health")?.let { if (it.has("ok")) it.optBoolean("ok") else null } }.getOrNull()

    /** Menu « Streaming » : d'où le flux peut venir, par qualité (1080 / 720) → texte court, ex. « TorBox · AllDebrid (serveur) ». */
    suspend fun watchProbe(type: String, tmdbId: Int, season: Int?, episode: Int?): Map<Int, String> {
        val body = JSONObject().put("type", type).put("tmdbId", tmdbId)
        if (season != null) body.put("season", season)
        if (episode != null) body.put("episode", episode)
        val j = JSONObject(call("POST", "/api/watch/probe", body, readTimeoutMs = 120000))
        return listOf(1080, 720).associateWith { q ->
            val o = j.optJSONObject(q.toString())
            if (o == null) "?" else listOfNotNull(
                if (o.optBoolean("loostream")) "LooStream (serveur)" else null,
                if (o.optBoolean("torbox")) "TorBox" else null,
                if (o.optBoolean("alldebrid")) "AllDebrid (serveur)" else null,
                if (o.optBoolean("wawacity")) "Wawacity (serveur)" else null
            ).joinToString(" · ").ifBlank { "rien trouvé" }
        }
    }

    /** Résultat de la recherche dans l'abonnement IPTV au dernier Streaming : absent, loading, busy (ou null). */
    @Volatile var lastIptvNote: String? = null

    /** Streaming (admin) : sources d'une qualité (TorBox, AllDebrid, sites WAStream). Renvoie la liste et, si vide, pourquoi. */
    suspend fun watchList(req: com.nuvio.tv.ui.screens.lumio.LumioStreamPicker.Req, quality: Int): Pair<List<com.nuvio.tv.ui.screens.lumio.LumioStreamSource>, String?> {
        val body = JSONObject()
            .put("type", req.type)
            .put("tmdbId", req.tmdbId ?: JSONObject.NULL)
            .put("imdbId", req.imdbId ?: JSONObject.NULL)
            .put("season", req.season ?: JSONObject.NULL)
            .put("episode", req.episode ?: JSONObject.NULL)
            .put("title", req.title)
            .put("year", req.year ?: JSONObject.NULL)
            .put("quality", quality)
        val j = JSONObject(call("POST", "/api/watch/list", body, readTimeoutMs = 120000))
        lastIptvNote = j.optString("iptv").takeIf { it.isNotBlank() && it != "null" }
        val arr = j.optJSONArray("sources")
        val list = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
            val o = arr!!.optJSONObject(i) ?: return@mapNotNull null
            com.nuvio.tv.ui.screens.lumio.LumioStreamSource(
                id = o.optString("id"),
                service = o.optString("service"),
                name = o.optString("name").ifBlank { o.optString("service") },
                quality = o.optString("quality").ifBlank { null }?.takeIf { it != "null" },
                language = o.optString("language").ifBlank { null }?.takeIf { it != "null" },
                sizeBytes = o.optLong("size", 0L),
                origin = o.optString("origin").ifBlank { null }?.takeIf { it != "null" },
                res = o.optString("res").ifBlank { null }?.takeIf { it != "null" },
                lang = o.optString("lang").ifBlank { null }?.takeIf { it != "null" },
                via = o.optString("via").ifBlank { null }?.takeIf { it != "null" },
                autoplay = o.optString("id") == j.optString("autoplay")
            )
        }
        val tried = j.optJSONArray("tried")
        val why = if (tried != null && tried.length() > 0) (0 until tried.length()).joinToString(" ; ") { tried.optString(it) } else null
        return list to why
    }

    /** Streaming (admin) : ouvre la source choisie et renvoie le lien à lire. */
    suspend fun watchPick(id: String): String {
        val j = JSONObject(call("POST", "/api/watch/pick", JSONObject().put("id", id), readTimeoutMs = 120000))
        return j.optString("url").ifBlank { throw LumioException("Pas de lien pour cette source") }
    }

    suspend fun watchNowEnabled(): Boolean =
        runCatching { JSONObject(call("GET", "/api/watch/now")).optBoolean("streaming", false) }.getOrDefault(false)

    /** Lien de lecture directe d'un titre absent du serveur ; le serveur lance aussi son téléchargement en arrière-plan. */
    /** Prépare un épisode en avance : la recherche du flux part tout de suite sur le serveur, « Lire » le retrouve prêt. */
    suspend fun watchPrepare(tmdbId: Int, season: Int, episode: Int) {
        val body = JSONObject().put("type", "tv").put("tmdbId", tmdbId).put("season", season).put("episode", episode)
        runCatching { call("POST", "/api/watch/prepare", body) }
    }

    suspend fun watchNow(type: String, tmdbId: Int, season: Int?, episode: Int?, title: String, year: String?, poster: String?, backdrop: String?, quality: Int? = null, streamOnly: Boolean = false): LumioWatchNow {
        val body = JSONObject()
            .put("streamOnly", streamOnly)
            .put("type", type)
            .put("quality", quality ?: JSONObject.NULL)
            .put("tmdbId", tmdbId)
            .put("title", title)
            .put("year", year ?: JSONObject.NULL)
            .put("poster", poster ?: JSONObject.NULL)
            .put("backdrop", backdrop ?: JSONObject.NULL)
        if (season != null) body.put("season", season)
        if (episode != null) body.put("episode", episode)
        // La recherche peut prendre un moment (site, puis cache TorBox)
        val j = JSONObject(call("POST", "/api/watch/now", body, readTimeoutMs = 95000))
        return LumioWatchNow(
            url = j.getString("url"),
            quality = j.optString("quality").takeIf { it.isNotBlank() && it != "null" },
            language = j.optString("language").takeIf { it.isNotBlank() && it != "null" },
            downloading = j.optJSONObject("download")?.optString("state") == "started",
            positionMs = (j.optDouble("position", 0.0) * 1000).toLong().coerceAtLeast(0L),
            durationMs = (j.optDouble("duration", 0.0) * 1000).toLong().coerceAtLeast(0L),
            requested = j.optJSONObject("download")?.optString("state") == "pending",
            // D'où vient le flux : LooStream (et le site), Wawacity, TorBox ou AllDebrid
            origin = when {
                j.optString("service") == "loostream" -> j.optString("source").takeIf { it.isNotBlank() && it != "null" } ?: "LooStream"
                j.optString("source") == "wawacity" -> "Wawacity"
                j.optString("service") == "torbox" -> "TorBox"
                else -> "AllDebrid"
            }
        )
    }

    /** Position d'un streaming en cours, gardée par le serveur Lumio (reprise sur un autre appareil). */
    suspend fun watchProgress(s: LumioStreamSession.Session, positionMs: Long, durationMs: Long) {
        val body = JSONObject()
            .put("type", s.type)
            .put("tmdbId", s.tmdbId)
            .put("title", s.title)
            .put("position", positionMs / 1000.0)
            .put("duration", durationMs / 1000.0)
        if (s.season != null) body.put("season", s.season)
        if (s.episode != null) body.put("episode", s.episode)
        call("POST", "/api/watch/progress", body)
    }

    /** Erreurs Lumio : une erreur de Lumio TV envoyée au serveur (voir LumioErrors). */
    suspend fun reportError(body: JSONObject) {
        call("POST", "/api/errors", body)
    }

    /** Où en est ce titre / cet épisode (position gardée par le serveur, Jellyfin compris), en ms. 0 = depuis le début. */
    suspend fun watchPosition(type: String, tmdbId: Int, season: Int?, episode: Int?): Long {
        val q = StringBuilder("/api/watch/progress?type=$type&tmdbId=$tmdbId")
        if (season != null) q.append("&season=$season")
        if (episode != null) q.append("&episode=$episode")
        return (JSONObject(call("GET", q.toString())).optDouble("position", 0.0) * 1000).toLong().coerceAtLeast(0L)
    }

    /** Admin, bouton « DL » : téléchargement direct par Lumio Secour (meilleur fichier, AllDebrid, disques). */
    suspend fun secourGrab(type: String, tmdbId: Int, title: String, year: String?, poster: String?, seasons: List<Int>?, pick: LumioLink? = null, source: String? = null, quality: Int? = null): Boolean {
        val body = JSONObject()
            .put("type", type)
            .put("tmdbId", tmdbId)
            .put("title", title)
            .put("year", year ?: JSONObject.NULL)
            .put("poster", poster ?: JSONObject.NULL)
        if (seasons != null) body.put("seasons", org.json.JSONArray(seasons))
        // Fichier choisi à la main (film) : le serveur télécharge celui-là
        if (pick != null) body.put("pick", pick.raw)
        // Source imposée (bouton « DL » : Wawacity)
        if (source != null) body.put("source", source)
        if (quality != null) body.put("quality", quality)
        return JSONObject(call("POST", "/api/secour/grab", body)).optBoolean("already", false)
    }

    /** Admin, bouton « Movix » : fichiers trouvés pour un film (Movix, Wawacity), les meilleurs d'abord côté serveur. */
    suspend fun secourLinks(tmdbId: Int): List<LumioLink> {
        val arr = JSONObject(call("GET", "/api/secour/links?type=movie&tmdbId=$tmdbId", readTimeoutMs = 95000)).optJSONArray("links") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            fun str(k: String) = o.optString(k).takeIf { it.isNotBlank() && it != "null" }
            LumioLink(
                raw = o,
                quality = str("quality") ?: "?",
                language = str("language") ?: "",
                size = str("size") ?: "",
                sizeBytes = o.optLong("sizeBytes", 0L),
                hoster = str("hoster") ?: "",
                source = str("source") ?: "",
                cached = o.optBoolean("cached", false)
            )
        }
    }

    /** Admin, « DL » d'une demande bloquée : Lumio Secour la télécharge à la place de Radarr / Sonarr. */
    suspend fun secourViaRequest(id: String) {
        call("POST", "/api/secour/requests/$id", JSONObject())
    }

    suspend fun tmdbSearch(type: String, query: String): JSONObject =
        JSONObject(call("GET", "/api/tmdb/search?type=$type&q=" + java.net.URLEncoder.encode(query, "UTF-8")))

    /** Adresse du serveur Lumio + jeton Jellyfin, pour passer les requêtes TMDB par le serveur. */
    suspend fun proxyInfo(): Pair<String, String>? = runCatching {
        withContext(Dispatchers.IO) { jellyfin()?.let { s -> base(s) to s.token } }
    }.getOrNull()

    /** Clé TMDB partagée par le serveur Lumio (null si l'admin ne l'a pas encore confiée au serveur). */
    suspend fun tmdbKey(): String? = parseTmdbKey(call("GET", "/api/config/tmdb"))

    /**
     * Segments d'un titre Jellyfin (intro, récap, générique…) détectés par l'extension « Intro Skipper » :
     * (type, début en s, fin en s). Liste vide si Jellyfin n'en a pas.
     */
    suspend fun mediaSegments(itemId: String): List<Triple<String, Double, Double>> = withContext(Dispatchers.IO) {
        val s = jellyfin() ?: return@withContext emptyList()
        runCatching {
            val base = s.connection.address.trimEnd('/')
            val conn = URL("$base/MediaSegments/${java.net.URLEncoder.encode(itemId, "UTF-8")}").openConnection() as HttpURLConnection
            conn.connectTimeout = 6000
            conn.readTimeout = 8000
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("X-Emby-Token", s.token)
            if (conn.responseCode !in 200..299) return@runCatching emptyList()
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            json.optJSONArray("Items").objects().mapNotNull { o ->
                val start = o.optLong("StartTicks", -1) / 10_000_000.0
                val end = o.optLong("EndTicks", -1) / 10_000_000.0
                if (start < 0 || end <= start) null else Triple(o.optString("Type"), start, end)
            }
        }.getOrDefault(emptyList())
    }

    /** Adresse du serveur Lumio trouvée (pour l'afficher). */
    suspend fun serverAddress(): String? = runCatching { withContext(Dispatchers.IO) { jellyfin()?.let { base(it) } } }.getOrNull()

    suspend fun isAvailable(): Boolean = runCatching { withContext(Dispatchers.IO) { jellyfin()?.let { base(it) } != null } }.getOrDefault(false)

    suspend fun media(type: String, tmdbId: Int?, imdbId: String?, seasons: List<Int>): LumioMedia {
        val q = buildString {
            append("/api/media?type=").append(type)
            tmdbId?.let { append("&tmdbId=").append(it) }
            imdbId?.let { append("&imdbId=").append(it) }
            if (seasons.isNotEmpty()) append("&seasons=").append(seasons.joinToString(","))
        }
        val json = JSONObject(call("GET", q))
        val me = jellyfin()?.connection?.remoteUserId
        return LumioMedia(
            status = json.optInt("status", MediaStatus.UNKNOWN),
            tmdbId = json.optInt("tmdbId").takeIf { it > 0 },
            tvdbId = json.optInt("tvdbId").takeIf { it > 0 },
            seasons = json.optJSONArray("seasons").objects().map { LumioSeason(it.optInt("seasonNumber"), it.optInt("status")) },
            requests = json.optJSONArray("requests").objects().map {
                val by = it.optJSONObject("requestedBy")
                LumioRequest(
                    id = it.optString("id"),
                    status = it.optInt("status"),
                    requestedBy = by?.optString("name").orEmpty(),
                    seasons = it.optJSONArray("seasons").ints(),
                    mine = by?.optString("id") == me,
                    download = it.optJSONObject("download")?.toDownload()
                )
            }
        )
    }

    /** Date de sortie : « Demander » (au cinéma, sortie numérique à venir) ou « Télécharger » (déjà sorti). */
    suspend fun release(type: String, tmdbId: Int): LumioRelease? = runCatching {
        val j = JSONObject(call("GET", "/api/release?type=$type&tmdbId=$tmdbId"))
        LumioRelease(upcoming = j.optString("state") == "upcoming", label = j.optString("label").takeIf { !j.isNull("label") && it.isNotBlank() })
    }.getOrNull()

    suspend fun me(): LumioMe {
        val json = JSONObject(call("GET", "/api/me"))
        val perm = json.optJSONObject("permissions") ?: JSONObject()
        val quota = json.optJSONObject("quota")
        val movie = quota?.optJSONObject("movie")
        return LumioMe(
            admin = json.optBoolean("admin"),
            autoApprove = perm.optBoolean("autoApprove", true),
            quotaRemaining = movie?.takeIf { !it.isNull("remaining") }?.optInt("remaining"),
            quotaLimit = movie?.optInt("limit") ?: 0,
            quotaDays = movie?.optInt("days") ?: 7
        )
    }

    suspend fun folders(type: String): Pair<List<LumioFolder>, String?> {
        val json = JSONObject(call("GET", "/api/arr/options?type=$type"))
        val list = json.optJSONArray("folders").objects().map {
            LumioFolder(it.optString("path"), it.optLong("freeSpace").takeIf { v -> v > 0 })
        }
        return list to json.optString("default").takeIf { it.isNotBlank() && it != "null" }
    }

    /** Envoie la demande ; renvoie le statut de la demande créée. */
    suspend fun request(
        type: String,
        tmdbId: Int?,
        imdbId: String?,
        tvdbId: Int?,
        title: String,
        year: String?,
        poster: String?,
        backdrop: String?,
        seasons: List<Int>,
        folder: String?
    ): Int {
        val body = JSONObject().apply {
            put("type", type)
            tmdbId?.let { put("tmdbId", it) }
            imdbId?.let { put("imdbId", it) }
            tvdbId?.let { put("tvdbId", it) }
            put("title", title)
            year?.let { put("year", it) }
            poster?.takeIf { it.startsWith("https://") }?.let { put("poster", it) }
            backdrop?.takeIf { it.startsWith("https://") }?.let { put("backdrop", it) }
            if (seasons.isNotEmpty()) put("seasons", JSONArray(seasons))
            folder?.let { put("rootFolderPath", it) }
        }
        return JSONObject(call("POST", "/api/requests", body)).optInt("status", RequestStatus.PENDING)
    }

    /** filter : all, pending, processing, available, declined, failed */
    suspend fun list(filter: String = "all"): List<LumioListedRequest> {
        val json = JSONObject(call("GET", "/api/requests?filter=$filter&take=60"))
        val me = jellyfin()?.connection?.remoteUserId
        return json.optJSONArray("results").objects().map {
            val by = it.optJSONObject("requestedBy")
            LumioListedRequest(
                id = it.optString("id"),
                type = it.optString("type", "movie"),
                title = it.optString("title"),
                year = it.optString("year").takeIf { y -> y.isNotBlank() && y != "null" },
                poster = it.optString("poster").takeIf { p -> p.startsWith("http") },
                status = it.optInt("status"),
                requestedBy = by?.optString("name").orEmpty(),
                mine = by?.optString("id") == me,
                seasons = it.optJSONArray("seasons").ints(),
                download = it.optJSONObject("download")?.toDownload(),
                error = it.optString("error").takeIf { e -> e.isNotBlank() && e != "null" },
                reason = it.optString("reason").takeIf { e -> e.isNotBlank() && e != "null" }
            )
        }
    }

    suspend fun retry(id: String) { call("POST", "/api/requests/$id/retry", JSONObject()) }

    suspend fun approve(id: String) { call("POST", "/api/requests/$id/approve", JSONObject()) }
    suspend fun decline(id: String) { call("POST", "/api/requests/$id/decline", JSONObject()) }
    suspend fun cancel(id: String) { call("DELETE", "/api/requests/$id") }

    /** Relance la recherche Radarr / Sonarr d'une demande en cours (recherche ou partielle). */
    suspend fun recheck(id: String): String {
        val json = JSONObject(call("POST", "/api/requests/$id/search", JSONObject()))
        return json.optString("message").takeIf { it.isNotBlank() } ?: "Recherche relancée"
    }

    // ——— Notes de la famille (1 à 10 étoiles) ———

    suspend fun rating(type: String, tmdbId: Int): LumioRating {
        val json = JSONObject(call("GET", "/api/ratings?type=$type&tmdbId=$tmdbId"))
        val mine = json.optJSONObject("mine")
        return LumioRating(
            avg = if (json.isNull("avg")) null else json.optDouble("avg"),
            count = json.optInt("count"),
            mine = mine?.optInt("stars")?.takeIf { it > 0 },
            votes = json.optJSONArray("list").objects().map { v ->
                LumioVote(name = v.optString("name"), stars = v.optInt("stars"), comment = v.optString("comment").takeIf { it.isNotBlank() }, mine = v.optBoolean("mine"))
            }
        )
    }

    suspend fun rate(type: String, tmdbId: Int, stars: Int, title: String?, poster: String?, imdb: String? = null) {
        val body = JSONObject().put("type", type).put("tmdbId", tmdbId).put("stars", stars)
        imdb?.takeIf { it.startsWith("tt") }?.let { body.put("imdb", it) }
        title?.let { body.put("title", it) }
        poster?.takeIf { it.startsWith("https://") }?.let { body.put("poster", it) }
        call("POST", "/api/ratings", body)
    }

    companion object {
        @Volatile
        private var instance: LumioClient? = null
        fun get(context: Context): LumioClient =
            instance ?: synchronized(this) { instance ?: LumioClient(context.applicationContext).also { instance = it } }
    }
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

private fun JSONArray?.ints(): List<Int> =
    if (this == null) emptyList() else (0 until length()).map { optInt(it) }

private fun JSONObject.toDownload(): LumioDownload = LumioDownload(
    state = optString("state", "searching"),
    progress = if (isNull("progress") || !has("progress")) null else optInt("progress"),
    message = optString("message").takeIf { m -> m.isNotBlank() && m != "null" },
    count = optInt("count", 1),
    via = optString("via").takeIf { it.isNotBlank() && it != "null" },
    title = optString("title").takeIf { it.isNotBlank() && it != "null" }
)

data class LumioRadarItem(val id: String, val type: String, val tmdbId: Int?, val name: String, val poster: String?, val releaseInfo: String?, val description: String?)
data class LumioRadarSection(val id: String, val name: String, val status: String, val items: List<LumioRadarItem>)
data class LumioRadar(val sections: List<LumioRadarSection>, val error: String?)

/** Lecture envoyée par le téléphone (« Regarder sur la TV »). */
data class LumioCast(
    val itemId: String,
    val seriesId: String?,
    val episode: Boolean,
    val title: String,
    val season: Int?,
    val episodeNumber: Int?,
    val fromStart: Boolean
)
