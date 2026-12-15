package com.nuvio.tv.lumio

import android.content.Context
import android.os.Build
import android.util.Log
import com.nuvio.tv.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Erreurs Lumio (même idée que GlitchTip / Sentry, écrit pour Lumio) : plantages, erreurs de lecture et images figées
 * de Lumio TV envoyés au serveur Lumio, qui les regroupe pour l'admin (Lumio → Profil → Serveur → Erreurs des applis).
 * Rien ne part ailleurs. Un plantage est d'abord écrit dans l'appareil, puis envoyé au lancement suivant.
 */
object LumioErrors {
    private const val TAG = "LumioErrors"
    private const val FILE = "lumio-errors-pending.json"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var installed = false
    private lateinit var appContext: Context

    /** Au démarrage de l'appli (après Sentry, qui reste éteint sans adresse). */
    fun install(context: Context) {
        if (installed) return
        installed = true
        appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Écrit tout de suite : l'appli se ferme juste après
            runCatching { addPending(item("crash", error.toString(), Log.getStackTraceString(error), mapOf("fil" to thread.name))) }
            previous?.uncaughtException(thread, error)
        }
        scope.launch { flush() }
    }

    /** Envoie une erreur (gardée dans l'appareil si le serveur ne répond pas). */
    fun report(kind: String, message: String, error: Throwable? = null, context: Map<String, Any?> = emptyMap()) {
        if (!installed) return
        scope.launch {
            runCatching { addPending(item(kind, message, error?.let { Log.getStackTraceString(it) } ?: "", context)) }
            flush()
        }
    }

    private fun item(kind: String, message: String, stack: String, context: Map<String, Any?>): JSONObject {
        val ctx = JSONObject()
        context.forEach { (k, v) -> if (v != null && v.toString().isNotBlank()) ctx.put(k, v.toString()) }
        ctx.put("quand", java.time.Instant.now().toString())
        return JSONObject()
            .put("app", "lumio-tv")
            .put("kind", kind)
            .put("message", message.take(500))
            .put("stack", stack.take(6000))
            .put("version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            .put("os", "Android ${Build.VERSION.RELEASE}")
            .put("context", ctx)
    }

    private val lock = Any()
    private fun file() = File(appContext.filesDir, FILE)
    private fun readPending(): JSONArray = runCatching { JSONArray(file().readText()) }.getOrDefault(JSONArray())
    private fun addPending(o: JSONObject) = synchronized(lock) {
        val list = readPending()
        list.put(o)
        val keep = JSONArray()
        for (i in maxOf(0, list.length() - 20) until list.length()) keep.put(list.get(i))
        file().writeText(keep.toString())
    }

    private suspend fun flush() {
        val list = synchronized(lock) { readPending().also { if (it.length() > 0) file().writeText("[]") } }
        if (list.length() == 0) return
        val client = runCatching { LumioClient.get(appContext) }.getOrNull()
        val left = JSONArray()
        for (i in 0 until list.length()) {
            val o = list.getJSONObject(i)
            val ok = client != null && runCatching { client.reportError(o) }.isSuccess
            if (!ok) left.put(o)
        }
        if (left.length() > 0) synchronized(lock) {
            val now = readPending()
            for (i in 0 until now.length()) left.put(now.get(i))
            val keep = JSONArray()
            for (i in maxOf(0, left.length() - 20) until left.length()) keep.put(left.get(i))
            file().writeText(keep.toString())
        }
    }
}
