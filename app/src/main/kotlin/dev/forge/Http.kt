package dev.forge

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Http {
    fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "forge/0.1")
        }

    /** true = downloaded, false = 404, throws on anything else (so "no network" is loud, not silent). */
    fun download(url: String, dest: File): Boolean {
        val c = open(url)
        try {
            if (c.responseCode == 404) return false
            if (c.responseCode !in 200..299) throw IOException("HTTP ${c.responseCode} for $url")
            dest.parentFile?.mkdirs()
            val tmp = File(dest.path + ".part")
            c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
            if (!tmp.renameTo(dest)) throw IOException("rename failed: $dest")
            return true
        } finally {
            c.disconnect()
        }
    }
}
