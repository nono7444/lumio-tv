package com.nuvio.tv.ui.screens.lumio

// Lumio TV : mise à jour en un clic. Au lancement (au plus une fois toutes les 6 h), l'appli regarde la dernière
// version publiée sur GitHub (nono7444/lumio-tv). Si elle est plus récente : fenêtre « Mettre à jour » →
// téléchargement de l'APK adapté à la box (armeabi-v7a / arm64) avec la progression, puis l'installateur d'Android.
// L'APK est effacé au lancement suivant (peu de place sur un Chromecast). Code original Lumio.

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.tv.material3.Text
import com.nuvio.tv.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val RELEASES = "https://api.github.com/repos/nono7444/lumio-tv/releases/latest"

private data class LumioRelease(val version: String, val number: Int, val apkUrl: String, val size: Long)

/** « v1.0.115 » / « 1.0.115 » → 115 (le dernier nombre). */
private fun buildNumber(v: String): Int = Regex("""(\d+)\D*$""").find(v)?.groupValues?.get(1)?.toIntOrNull() ?: 0

private fun updatesDir(context: Context) = File(context.filesDir, "updates").apply { mkdirs() }

/** APK de la bonne architecture : 64 bits si la box sait les faire tourner, sinon 32 bits, sinon l'APK universel. */
private fun pickApk(assets: org.json.JSONArray): Pair<String, Long>? {
    val all = (0 until assets.length()).map { assets.getJSONObject(it) }
        .filter { it.optString("name").endsWith(".apk") }
    val abis = Build.SUPPORTED_ABIS.toList()
    for (abi in abis) all.firstOrNull { it.optString("name").contains(abi) }?.let { return it.optString("browser_download_url") to it.optLong("size") }
    return all.firstOrNull { it.optString("name") == "lumio-tv.apk" }?.let { it.optString("browser_download_url") to it.optLong("size") }
}

private suspend fun latestRelease(): LumioRelease? = withContext(Dispatchers.IO) {
    runCatching {
        val c = URL(RELEASES).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "Lumio TV")
        try {
            if (c.responseCode != 200) return@runCatching null
            val j = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val tag = j.optString("tag_name")
            val (url, size) = pickApk(j.optJSONArray("assets") ?: return@runCatching null) ?: return@runCatching null
            LumioRelease(tag.removePrefix("v"), buildNumber(tag), url, size)
        } finally { c.disconnect() }
    }.getOrNull()
}

/** Télécharge l'APK (progression 0..1), en suivant les redirections de GitHub. */
private suspend fun download(context: Context, r: LumioRelease, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
    val dir = updatesDir(context)
    dir.listFiles()?.forEach { it.delete() }
    val out = File(dir, "lumio-tv-${r.number}.apk")
    var url = r.apkUrl
    var conn: HttpURLConnection
    var hops = 0
    while (true) {
        conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 15_000
        conn.readTimeout = 60_000
        conn.setRequestProperty("User-Agent", "Lumio TV")
        val code = conn.responseCode
        if (code in 300..399 && hops++ < 5) {
            url = conn.getHeaderField("Location") ?: break
            conn.disconnect()
            continue
        }
        if (code !in 200..299) { conn.disconnect(); throw java.io.IOException("GitHub répond $code") }
        break
    }
    try {
        val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.size
        conn.inputStream.use { input ->
            out.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                var last = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                    done += n
                    if (total > 0 && done - last > 512 * 1024) { last = done; onProgress((done.toFloat() / total).coerceIn(0f, 1f)) }
                }
            }
        }
    } catch (e: Exception) {
        out.delete()
        throw e
    } finally { conn.disconnect() }
    onProgress(1f)
    out
}

private fun canInstall(context: Context) =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

private fun askInstallPermission(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

private fun install(context: Context, apk: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
    context.startActivity(
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

/** À poser une fois à la racine de l'appli : vérifie au lancement et propose la mise à jour. */
@Composable
fun LumioUpdatePrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var release by remember { mutableStateOf<LumioRelease?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var needsPermission by remember { mutableStateOf(false) }
    var apk by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(Unit) {
        // APK de la mise à jour précédente : déjà installé, on libère la place
        withContext(Dispatchers.IO) { updatesDir(context).listFiles()?.forEach { it.delete() } }
        val prefs = context.getSharedPreferences("lumio_update", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("checked_at", 0) < 6 * 3600_000L) return@LaunchedEffect
        delay(4_000) // l'appli démarre d'abord
        val r = latestRelease() ?: return@LaunchedEffect
        prefs.edit().putLong("checked_at", now).apply()
        val mine = buildNumber(BuildConfig.VERSION_NAME)
        if (r.number > mine) release = r
    }

    val r = release ?: return
    val close = {
        // « Plus tard » : reproposée au prochain lancement après 6 h
        if (progress == null) release = null
    }
    fun start() {
        error = null
        if (!canInstall(context)) { needsPermission = true; askInstallPermission(context); return }
        needsPermission = false
        val ready = apk
        if (ready != null && ready.exists()) { install(context, ready); return }
        progress = 0f
        scope.launch {
            runCatching { download(context, r) { p -> progress = p } }
                .onSuccess { f -> apk = f; progress = null; install(context, f) }
                .onFailure { e -> progress = null; error = "Téléchargement impossible : ${e.message ?: "erreur réseau"}" }
        }
    }

    val focus = remember { FocusRequester() }
    val mo = if (r.size > 0) " · ${r.size / 1_000_000} Mo" else ""
    LumioSheet(
        onDismiss = close,
        title = "Mise à jour disponible",
        subtitle = "Lumio TV ${r.version} (tu as ${BuildConfig.VERSION_NAME})$mo",
        width = 600.dp
    ) {
        val p = progress
        when {
            p != null -> {
                Text("Téléchargement… ${(p * 100).toInt()} %", color = Color(0x99FFFFFF), fontSize = 16.sp)
                Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(6.dp).background(Color(0x22FFFFFF), RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth(p.coerceAtLeast(0.02f)).height(6.dp).background(Color.White, RoundedCornerShape(3.dp)))
                }
            }
            needsPermission -> Text(
                "Autorise Lumio TV à installer des applis (« Sources inconnues ») dans la fenêtre qui s'ouvre, reviens puis choisis Installer.",
                color = Color(0x99FFFFFF), fontSize = 16.sp
            )
            error != null -> Text(error!!, color = Color(0xFFFF8A80), fontSize = 16.sp)
            apk != null -> Text("Téléchargée. Si l'installation n'a pas démarré, choisis Installer.", color = Color(0x99FFFFFF), fontSize = 16.sp)
        }
        if (p == null) {
            LumioSheetActions {
                LumioSheetButton(if (needsPermission || apk != null) "Installer" else "Mettre à jour", Modifier.focusRequester(focus), primary = true) { start() }
                LumioSheetButton("Plus tard") { close() }
            }
            LaunchedEffect(needsPermission, apk, error) { runCatching { focus.requestFocus() } }
        }
    }
}
