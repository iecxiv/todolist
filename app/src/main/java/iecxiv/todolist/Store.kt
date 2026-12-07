package iecxiv.todolist

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class AuthMode { NONE, BASIC, HEADERS }

data class Conn(
    val url: String = "",
    val mode: AuthMode = AuthMode.NONE,
    val user: String = "",
    val pass: String = "",
    val headers: List<Pair<String, String>> = emptyList()
)

class Store(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)
    private val file = File(ctx.filesDir, "doc.json")

    var lastList: String
        get() = prefs.getString("last_list", "main") ?: "main"
        set(v) { prefs.edit().putString("last_list", v).apply() }

    fun loadDoc(): Doc = try {
        if (file.exists()) Doc.fromJson(JSONObject(file.readText())) else Doc.empty()
    } catch (e: Exception) { Doc.empty() }

    fun saveDoc(d: Doc) {
        val tmp = File(file.parentFile, "doc.json.tmp")
        tmp.writeText(d.toJson().toString())
        tmp.renameTo(file)
    }

    fun loadConn(): Conn {
        val hs = try {
            val a = JSONArray(prefs.getString("headers", "[]"))
            (0 until a.length()).map { a.getJSONObject(it).let { o -> o.getString("k") to o.getString("v") } }
        } catch (e: Exception) { emptyList() }
        return Conn(
            prefs.getString("url", "") ?: "",
            runCatching { AuthMode.valueOf(prefs.getString("mode", "NONE")!!) }.getOrDefault(AuthMode.NONE),
            prefs.getString("user", "") ?: "",
            prefs.getString("pass", "") ?: "",
            hs
        )
    }

    fun saveConn(c: Conn) {
        val a = JSONArray()
        c.headers.forEach { a.put(JSONObject().put("k", it.first).put("v", it.second)) }
        prefs.edit().putString("url", c.url).putString("mode", c.mode.name)
            .putString("user", c.user).putString("pass", c.pass).putString("headers", a.toString()).apply()
    }
}
