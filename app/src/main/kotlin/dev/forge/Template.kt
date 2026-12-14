package dev.forge

import android.content.Context
import java.io.File

/** Copies assets/template/** into Android/data/dev.forge/files/template on first run. Never overwrites your edits. */
object Template {
    fun ensure(ctx: Context, dest: File) = copy(ctx, "template", dest)

    private fun copy(ctx: Context, assetPath: String, dest: File) {
        val kids = ctx.assets.list(assetPath) ?: emptyArray()
        if (kids.isEmpty()) {
            if (!dest.exists()) {
                dest.parentFile?.mkdirs()
                ctx.assets.open(assetPath).use { i -> dest.outputStream().use { i.copyTo(it) } }
            }
        } else {
            dest.mkdirs()
            for (k in kids) copy(ctx, "$assetPath/$k", File(dest, k))
        }
    }
}
