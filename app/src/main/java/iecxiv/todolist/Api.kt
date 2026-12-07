package iecxiv.todolist

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

object Api {
    fun sync(c: Conn, d: Doc): Doc {
        val base = c.url.trim().trimEnd('/')
        val http = URL("$base/api/sync").openConnection() as HttpURLConnection
        try {
            http.requestMethod = "POST"
            http.connectTimeout = 8000
            http.readTimeout = 10000
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            when (c.mode) {
                AuthMode.BASIC -> {
                    val tok = Base64.getEncoder().encodeToString("${c.user}:${c.pass}".toByteArray())
                    http.setRequestProperty("Authorization", "Basic $tok")
                }
                AuthMode.HEADERS -> c.headers.filter { it.first.isNotBlank() }
                    .forEach { http.setRequestProperty(it.first.trim(), it.second.trim()) }
                AuthMode.NONE -> {}
            }
            http.outputStream.use { it.write(d.toJson().toString().toByteArray()) }
            val code = http.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val text = http.inputStream.bufferedReader().use { it.readText() }
            return Doc.fromJson(JSONObject(text))
        } finally {
            http.disconnect()
        }
    }
}
