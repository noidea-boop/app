package dev.forge

import android.content.Context
import java.io.File

/**
 * Copies assets/template into Android/data/<package>/files/template.
 * Bump VERSION when the bundled template changes: older copies are renamed to *.bak and replaced.
 * Same version = never touches your files.
 */
object Template {
    const val VERSION = 3

    fun ensure(ctx: Context, dest: File) {
        val stamp = File(dest, ".template-version")
        val current = stamp.takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 0
        val overwrite = current < VERSION
        copy(ctx, "template", dest, overwrite)
        if (overwrite) {
            dest.mkdirs()
            stamp.writeText(VERSION.toString())
        }
    }

    private fun copy(ctx: Context, assetPath: String, dest: File, overwrite: Boolean) {
        val kids = ctx.assets.list(assetPath) ?: emptyArray()
        if (kids.isEmpty()) {
            if (dest.exists() && !overwrite) return
            if (dest.exists()) dest.renameTo(File(dest.path + ".bak"))
            dest.parentFile?.mkdirs()
            ctx.assets.open(assetPath).use { i -> dest.outputStream().use { i.copyTo(it) } }
        } else {
            dest.mkdirs()
            for (k in kids) copy(ctx, "$assetPath/$k", File(dest, k), overwrite)
        }
    }
}
