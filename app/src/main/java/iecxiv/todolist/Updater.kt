package iecxiv.todolist

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class Release(
    val tag: String, val name: String, val notes: String,
    val apkUrl: String, val size: Long, val page: String
)

object UpdatePref {
    private fun p(ctx: Context) = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    fun auto(ctx: Context) = p(ctx).getBoolean("auto_update", true)
    fun setAuto(ctx: Context, v: Boolean) = p(ctx).edit().putBoolean("auto_update", v).apply()
    fun last(ctx: Context) = p(ctx).getLong("update_last", 0L)
    fun setLast(ctx: Context, v: Long) = p(ctx).edit().putLong("update_last", v).apply()
}

object Updater {
    const val REPO = "iecxiv/todolist"

    private fun parse(s: String) =
        s.trim().trimStart('v', 'V').split('-', '+')[0].split('.').map { it.toIntOrNull() ?: 0 }

    fun isNewer(remote: String, local: String): Boolean {
        val a = parse(remote)
        val b = parse(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    suspend fun latest(): Release? = withContext(Dispatchers.IO) {
        val c = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000
            c.readTimeout = 10000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "iecxiv-todolist")
            val code = c.responseCode
            if (code == 404) return@withContext null
            if (code !in 200..299) throw IOException("HTTP $code")
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            val assets = o.optJSONArray("assets") ?: JSONArray()
            var apk: JSONObject? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val n = a.optString("name")
                if (n.endsWith(".apk") && (apk == null || n.contains("release"))) apk = a
            }
            if (apk == null) return@withContext null
            Release(
                o.optString("tag_name"), o.optString("name"), o.optString("body"),
                apk.getString("browser_download_url"), apk.optLong("size"), o.optString("html_url")
            )
        } finally {
            c.disconnect()
        }
    }

    suspend fun download(ctx: Context, r: Release, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val out = File(dir, "todolist-${r.tag}.apk")
            val c = URL(r.apkUrl).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10000
                c.readTimeout = 20000
                c.setRequestProperty("User-Agent", "iecxiv-todolist")
                if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode}")
                val total = if (c.contentLengthLong > 0) c.contentLengthLong else r.size
                c.inputStream.use { inp ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(32 * 1024)
                        var done = 0L
                        var last = -1
                        while (true) {
                            val n = inp.read(buf)
                            if (n < 0) break
                            o.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != last) { last = pct; onProgress(pct / 100f) }
                            }
                        }
                    }
                }
                if (total > 0 && out.length() != total) throw IOException(ctx.getString(R.string.upd_incomplete))
                out
            } finally {
                c.disconnect()
            }
        }

    fun install(ctx: Context, f: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return true
    }
}

class UpdateController {
    var release by mutableStateOf<Release?>(null)
    var message by mutableStateOf("")
    var isError by mutableStateOf(false)
    var checking by mutableStateOf(false)
    var progress by mutableStateOf<Float?>(null)
    var showDialog by mutableStateOf(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun autoCheck(ctx: Context) {
        val app = ctx.applicationContext
        if (!UpdatePref.auto(app)) return
        if (System.currentTimeMillis() - UpdatePref.last(app) < 1 * 3600 * 1000L) return
        check(app, false)
    }

    fun check(ctx: Context, manual: Boolean) {
        if (checking) return
        val app = ctx.applicationContext
        checking = true
        if (manual) { message = app.getString(R.string.upd_checking); isError = false }
        scope.launch {
            try {
                val r = Updater.latest()
                if (!manual) UpdatePref.setLast(app, System.currentTimeMillis())
                val cur = appVersion(app)
                if (r != null && Updater.isNewer(r.tag, cur)) {
                    release = r
                    message = app.getString(R.string.upd_available, r.tag)
                    isError = false
                    showDialog = true
                } else {
                    release = null
                    if (manual) { message = app.getString(R.string.upd_latest, cur); isError = false }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (manual) {
                    message = app.getString(R.string.upd_error, e.message ?: e.javaClass.simpleName)
                    isError = true
                }
            } finally {
                checking = false
            }
        }
    }

    fun install(ctx: Context) {
        val r = release ?: return
        if (progress != null) return
        val app = ctx.applicationContext
        progress = 0f
        isError = false
        scope.launch {
            try {
                val f = Updater.download(app, r) { progress = it }
                progress = null
                if (Updater.install(app, f)) {
                    message = app.getString(R.string.upd_installing, r.tag)
                    showDialog = false
                } else {
                    message = app.getString(R.string.upd_permission)
                    isError = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                progress = null
                message = app.getString(R.string.upd_error, e.message ?: e.javaClass.simpleName)
                isError = true
            }
        }
    }
}

val updateCtl = UpdateController()

@Composable
fun UpdateDialog() {
    val r = updateCtl.release
    if (!updateCtl.showDialog || r == null) return
    val ctx = LocalContext.current
    val p = updateCtl.progress
    AlertDialog(
        onDismissRequest = { if (p == null) updateCtl.showDialog = false },
        title = { Text(stringResource(R.string.upd_new_version, r.tag)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.upd_installed, appVersion(ctx)), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline)
                if (r.notes.isNotBlank()) Text(r.notes.take(1500), style = MaterialTheme.typography.bodyMedium)
                if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                if (updateCtl.isError && updateCtl.message.isNotEmpty())
                    Text(updateCtl.message, color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { updateCtl.install(ctx) }, enabled = p == null) {
                Text(stringResource(if (p == null) R.string.upd_download else R.string.upd_downloading))
            }
        },
        dismissButton = {
            TextButton(onClick = { updateCtl.showDialog = false }, enabled = p == null) { Text(stringResource(R.string.upd_later)) }
        }
    )
}

@Composable
fun UpdateSettings() {
    val ctx = LocalContext.current
    var auto by remember { mutableStateOf(UpdatePref.auto(ctx)) }
    Text(stringResource(R.string.upd_title), style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.upd_auto), Modifier.weight(1f))
        Switch(checked = auto, onCheckedChange = { auto = it; UpdatePref.setAuto(ctx, it) })
    }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = { updateCtl.check(ctx, true) },
            enabled = !updateCtl.checking && updateCtl.progress == null
        ) { Text(stringResource(R.string.upd_check)) }
        if (updateCtl.message.isNotEmpty())
            Text(
                updateCtl.message,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = if (updateCtl.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
        if (updateCtl.release != null && !updateCtl.showDialog)
            TextButton(onClick = { updateCtl.showDialog = true }) { Text(stringResource(R.string.upd_view)) }
    }
}
