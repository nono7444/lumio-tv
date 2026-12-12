package com.nuvio.tv.ui.screens.lumio

// Lumio TV : mise à jour en un clic. Au lancement (au plus une fois toutes les 6 h), l'appli regarde la dernière
// version publiée sur GitHub (nono7444/lumio-tv). Si elle est plus récente : fenêtre « Mettre à jour » →
// téléchargement de l'APK adapté à la box (armeabi-v7a / arm64) avec la progression, puis l'installateur d'Android.
// L'APK est effacé au lancement suivant (peu de place sur un Chromecast). Code original Lumio.

import android.content.Context
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import android.view.WindowManager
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

data class LumioRelease(val version: String, val number: Int, val apkUrl: String, val size: Long, val notes: List<String> = emptyList())

/** État partagé : la fenêtre (lancement) et le bouton des Réglages s'en servent. */
object LumioUpdates {
    /** Version plus récente que celle installée (null = à jour ou pas encore vérifié). */
    var available by mutableStateOf<LumioRelease?>(null)
    /** La fenêtre « Mise à jour disponible » est ouverte. */
    var showing by mutableStateOf(false)
    var checking by mutableStateOf(false)
    var lastCheck by mutableStateOf<Long?>(null)
    var checkError by mutableStateOf<String?>(null)
    /** Message d'Android si l'installation est refusée */
    var installError by mutableStateOf<String?>(null)

    /** Vérifie maintenant ; [open] ouvre la fenêtre s'il y a une nouvelle version. */
    suspend fun check(open: Boolean) {
        if (checking) return
        checking = true
        checkError = null
        val r = latestRelease()
        checking = false
        lastCheck = System.currentTimeMillis()
        if (r == null) { checkError = "GitHub injoignable, réessaie plus tard."; return }
        available = if (r.number > buildNumber(BuildConfig.VERSION_NAME)) r else null
        if (open && available != null) showing = true
    }
}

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
            LumioRelease(tag.removePrefix("v"), buildNumber(tag), url, size, notesSince(buildNumber(BuildConfig.VERSION_NAME), tag))
        } finally { c.disconnect() }
    }.getOrNull()
}

/** Nouveautés : les messages des changements publiés depuis la version installée (sans les « Build : »). */
private fun notesSince(mine: Int, tag: String): List<String> = runCatching {
    val c = URL("https://api.github.com/repos/nono7444/lumio-tv/compare/v1.0.$mine...$tag").openConnection() as HttpURLConnection
    c.connectTimeout = 8_000
    c.readTimeout = 10_000
    c.setRequestProperty("User-Agent", "Lumio TV")
    try {
        if (c.responseCode != 200) return@runCatching emptyList()
        val commits = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optJSONArray("commits") ?: return@runCatching emptyList()
        (commits.length() - 1 downTo 0).mapNotNull { i ->
            commits.optJSONObject(i)?.optJSONObject("commit")?.optString("message")?.lineSequence()?.firstOrNull()
                ?.replace(Regex("""\s*\[skip ci]"""), "")?.trim()
                ?.takeIf { it.isNotBlank() && !it.startsWith("Build", true) && !it.startsWith("Merge", true) }
        }.distinct().take(5)
    } finally { c.disconnect() }
}.getOrDefault(emptyList<String>())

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

/** À poser une fois à la racine de l'appli : vérifie à chaque lancement et ouvre la fenêtre s'il y a une version. */
@Composable
fun LumioUpdatePrompt() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        // APK de la mise à jour précédente : déjà installé, on libère la place
        withContext(Dispatchers.IO) { updatesDir(context).listFiles()?.forEach { it.delete() } }
        delay(3_000) // l'appli démarre d'abord
        LumioUpdates.check(open = true)
    }
    val r = LumioUpdates.available
    if (LumioUpdates.showing && r != null) UpdateDialog(r) { LumioUpdates.showing = false }
}

/** Fenêtre « Nouvelle version » : logo, version, nouveautés, progression, Mettre à jour / Plus tard. */
@Composable
private fun UpdateDialog(r: LumioRelease, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var needsPermission by remember { mutableStateOf(false) }
    var apk by remember { mutableStateOf<File?>(null) }
    val close = { if (progress == null) onClose() }

    var installing by remember { mutableStateOf(false) }
    fun download() {
        error = null
        progress = 0f
        scope.launch {
            runCatching { download(context, r) { p -> progress = p } }
                .onSuccess { f -> apk = f; progress = null }
                .onFailure { e -> progress = null; error = "Téléchargement impossible : ${e.message ?: "erreur réseau"}" }
        }
    }
    fun relaunch() {
        val f = apk ?: return download()
        if (!canInstall(context)) { needsPermission = true; askInstallPermission(context); return }
        needsPermission = false
        installing = true
        error = null
        scope.launch {
            // Android remplace l'appli puis la relance (LumioUpdateReceiver) ; sinon, l'installateur classique
            runCatching { withContext(Dispatchers.IO) { installSession(context, f) } }
                .onFailure { runCatching { install(context, f) }; installing = false }
        }
    }
    LaunchedEffect(LumioUpdates.installError) {
        LumioUpdates.installError?.let { error = "Installation refusée : $it"; installing = false; LumioUpdates.installError = null }
    }

    val focus = remember { FocusRequester() }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.setDimAmount(0.8f)
        }
        Row(
            Modifier
                .width(760.dp)
                .background(Color(0xFF17181C), RoundedCornerShape(28.dp))
                .padding(32.dp),
            horizontalArrangement = Arrangement.spacedBy(28.dp)
        ) {
            Image(
                painter = painterResource(com.nuvio.tv.R.mipmap.ic_launcher),
                contentDescription = null,
                modifier = Modifier.size(112.dp).clip(RoundedCornerShape(26.dp))
            )
            Column(Modifier.weight(1f)) {
                Text("NOUVELLE VERSION", color = Color(0x99FFFFFF), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Spacer(Modifier.height(4.dp))
                Text("Lumio TV ${r.version}", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Tu as la ${BuildConfig.VERSION_NAME}" + (if (r.size > 0) " · ${r.size / 1_000_000} Mo" else ""),
                    color = Color(0x99FFFFFF), fontSize = 17.sp
                )
                if (r.notes.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Text("Nouveautés", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    r.notes.forEach { n ->
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text("•", color = Color(0x99FFFFFF), fontSize = 17.sp, modifier = Modifier.width(18.dp))
                            Text(n, color = Color(0xDDFFFFFF), fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
                val p = progress
                when {
                    p != null -> {
                        Text("Téléchargement ${(p * 100).toInt()} %", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(10.dp).background(Color(0x22FFFFFF), RoundedCornerShape(5.dp))) {
                            Box(Modifier.fillMaxWidth(p.coerceAtLeast(0.02f)).height(10.dp).background(Color.White, RoundedCornerShape(5.dp)))
                        }
                    }
                    installing -> Text("Installation… Lumio TV va se fermer puis se rouvrir à jour.", color = Color.White, fontSize = 18.sp)
                    needsPermission -> Text(
                        "Autorise Lumio TV à installer des applis dans la fenêtre qui s'ouvre, reviens, puis choisis « Relancer l'application ».",
                        color = Color(0x99FFFFFF), fontSize = 17.sp
                    )
                    error != null -> Text(error ?: "", color = Color(0xFFFF8A80), fontSize = 17.sp)
                    apk != null -> Text("Mise à jour téléchargée. Relance l'application pour l'installer.", color = Color.White, fontSize = 18.sp)
                }
                if (p == null && !installing) {
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (apk != null) LumioSheetButton("Relancer l'application", Modifier.focusRequester(focus), primary = true) { relaunch() }
                        else LumioSheetButton("Installer la mise à jour", Modifier.focusRequester(focus), primary = true) { download() }
                        LumioSheetButton("Plus tard") { close() }
                    }
                    LaunchedEffect(needsPermission, apk, error) { runCatching { focus.requestFocus() } }
                }
            }
        }
    }
}

/** Installe l'APK par une session Android : une fois l'appli devenue sa propre source d'installation, la mise à jour
 *  se fait sans écran de confirmation (Android 12+) ; sinon Android affiche « Installer » (LumioUpdateReceiver). */
private fun installSession(context: Context, apk: File) {
    val pi = context.packageManager.packageInstaller
    val params = android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(context.packageName)
        setSize(apk.length())
        if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(android.content.pm.PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    }
    val id = pi.createSession(params)
    pi.openSession(id).use { session ->
        session.openWrite("lumio-tv", 0, apk.length()).use { out ->
            apk.inputStream().use { it.copyTo(out) }
            session.fsync(out)
        }
        val intent = Intent(context, LumioUpdateReceiver::class.java).setAction(LumioUpdateReceiver.ACTION_STATUS)
        val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) android.app.PendingIntent.FLAG_MUTABLE else 0)
        session.commit(android.app.PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
    }
}

/** Rubrique des Réglages : version installée, vérification et mise à jour à la demande. */
@Composable
fun LumioUpdatePane() {
    val scope = rememberCoroutineScope()
    val r = LumioUpdates.available
    LaunchedEffect(Unit) { if (LumioUpdates.lastCheck == null) LumioUpdates.check(open = false) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("Mise à jour", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Version installée : ${BuildConfig.VERSION_NAME}", color = Color(0x99FFFFFF), fontSize = 18.sp)
        Spacer(Modifier.height(22.dp))
        Text(
            when {
                LumioUpdates.checking -> "Recherche d'une nouvelle version…"
                LumioUpdates.checkError != null -> LumioUpdates.checkError ?: ""
                r != null -> "Lumio TV ${r.version} est disponible."
                LumioUpdates.lastCheck != null -> "Lumio TV est à jour."
                else -> ""
            },
            color = if (r != null) Color.White else Color(0x99FFFFFF),
            fontSize = 20.sp,
            fontWeight = if (r != null) FontWeight.SemiBold else FontWeight.Normal
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (r != null) LumioSheetButton("Mettre à jour", primary = true) { LumioUpdates.showing = true }
            LumioSheetButton("Rechercher une mise à jour", enabled = !LumioUpdates.checking) {
                scope.launch { LumioUpdates.check(open = true) }
            }
        }
    }
}
