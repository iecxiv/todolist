package iecxiv.todolist

import android.content.Context

object TitlePref {
    const val DEFAULT = "TodoList"
    fun get(ctx: Context): String =
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).getString("title", DEFAULT)
            ?.takeIf { it.isNotBlank() } ?: DEFAULT

    fun set(ctx: Context, v: String) {
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit()
            .putString("title", v.trim().ifBlank { DEFAULT }).apply()
    }
}

object HidePref {
    fun get(ctx: Context): Boolean =
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).getBoolean("hide_checked", false)

    fun set(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putBoolean("hide_checked", v).apply()
    }
}