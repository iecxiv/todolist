package iecxiv.todolist

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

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

object CollapsedPref {
    private const val KEY = "collapsed_items"

    fun get(ctx: Context): Set<String> =
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).getStringSet(KEY, emptySet())?.toSet() ?: emptySet()

    fun set(ctx: Context, v: Set<String>) {
        ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE).edit().putStringSet(KEY, v.toSet()).apply()
    }
}

@Suppress("DEPRECATION")
fun appVersion(ctx: Context): String = try {
    val pm = ctx.packageManager
    val info = if (Build.VERSION.SDK_INT >= 33)
        pm.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(0))
    else pm.getPackageInfo(ctx.packageName, 0)
    info.versionName ?: "?"
} catch (e: Exception) { "?" }
