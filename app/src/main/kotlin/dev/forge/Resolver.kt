package dev.forge

import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.URI

class Artifact(val group: String, val name: String, val version: String, val file: File) {
    val isAar get() = file.name.endsWith(".aar")
}

/**
 * Minimal Maven resolver. Reads Gradle Module Metadata (.module) first, because KMP/androidx
 * publish their real graph there (root module -> "available-at" -> -android / -jvm module).
 * Falls back to plain POMs. Conflict rule: highest version wins. No exclusions, no BOMs, no ranges.
 */
class Resolver(private val cache: File, private val log: Logger) {

    private class Dep(val group: String, val name: String, val version: String)
    private class Described(val deps: List<Dep>, val filePath: String?)

    fun resolve(seeds: List<String>): List<Artifact> {
        val want = LinkedHashMap<String, MutableSet<String>>()          // "g:a" -> requested versions
        val done = HashMap<String, Described>()                         // "g:a:v" -> described
        for (s in seeds) {
            val (g, a, v) = s.split(":")
            want.getOrPut("$g:$a") { mutableSetOf() }.add(v)
        }
        var changed = true
        while (changed) {
            changed = false
            for (ga in want.keys.toList()) {
                val v = want.getValue(ga).maxWithOrNull(versionOrder)!!
                val key = "$ga:$v"
                if (key in done) continue
                val (g, a) = ga.split(":")
                log("resolve $key")
                val d = describe(g, a, v, 0)
                done[key] = d
                for (dep in d.deps) want.getOrPut("${dep.group}:${dep.name}") { mutableSetOf() }.add(dep.version)
                changed = true
            }
        }
        val out = ArrayList<Artifact>()
        for ((ga, versions) in want) {
            val v = versions.maxWithOrNull(versionOrder)!!
            val path = done["$ga:$v"]?.filePath ?: continue
            val f = fetch(path) ?: error("missing file $path")
            val (g, a) = ga.split(":")
            out += Artifact(g, a, v, f)
        }
        log("resolved ${out.size} artifacts")
        return out
    }

    // ---------------------------------------------------------------------------------------

    private fun describe(g: String, a: String, v: String, depth: Int): Described {
        val dir = "${g.replace('.', '/')}/$a/$v/"
        val mod = fetch("$dir$a-$v.module")
        if (mod != null && depth < 6) {
            val variant = pickVariant(JSONObject(mod.readText()).getJSONArray("variants"))
            if (variant != null) {
                variant.optJSONObject("available-at")?.let {
                    return describe(it.getString("group"), it.getString("module"), it.getString("version"), depth + 1)
                }
                val deps = ArrayList<Dep>()
                val arr = variant.optJSONArray("dependencies") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val d = arr.getJSONObject(i)
                    val ver = d.optJSONObject("version")
                    val raw = listOf("requires", "strictly", "prefers")
                        .firstNotNullOfOrNull { k -> ver?.optString(k, "")?.takeIf { it.isNotEmpty() } } ?: continue
                    deps += Dep(d.getString("group"), d.getString("module"), cleanVersion(raw))
                }
                val files = variant.optJSONArray("files") ?: JSONArray()
                var path: String? = null
                for (i in 0 until files.length()) {
                    val url = files.getJSONObject(i).optString("url")
                    if (url.endsWith(".aar") || (url.endsWith(".jar") && !url.contains("sources"))) {
                        path = URI.create(dir).resolve(url).path
                        break
                    }
                }
                return Described(deps, path)
            }
        }
        return fromPom(g, a, v, dir)
    }

    private fun attr(v: JSONObject, k: String): String? =
        v.optJSONObject("attributes")?.optString(k, "")?.takeIf { it.isNotEmpty() }

    private fun pickVariant(vs: JSONArray): JSONObject? {
        val rt = (0 until vs.length()).map { vs.getJSONObject(it) }.filter {
            attr(it, "org.gradle.usage") == "java-runtime" &&
                attr(it, "org.gradle.category").let { c -> c == null || c == "library" }
        }
        fun platform(v: JSONObject) = attr(v, "org.jetbrains.kotlin.platform.type")
        return rt.firstOrNull { platform(it) == "androidJvm" }
            ?: rt.firstOrNull { platform(it) == "jvm" }
            ?: rt.firstOrNull { platform(it) == null }
            ?: rt.firstOrNull()
    }

    private fun cleanVersion(v: String) = v.trim().trimStart('[', '(').substringBefore(',').trimEnd(']', ')')

    private fun fromPom(g: String, a: String, v: String, dir: String): Described {
        val pom = fetch("$dir$a-$v.pom") ?: error("cannot resolve $g:$a:$v")
        val p = Xml.newPullParser()
        p.setInput(pom.reader())
        var packaging = "jar"
        val deps = ArrayList<Dep>()
        val stack = ArrayList<String>()
        var cur = HashMap<String, String>()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    stack += p.name
                    if (stack.joinToString("/") == "project/dependencies/dependency") cur = HashMap()
                }
                XmlPullParser.TEXT -> {
                    val t = p.text.trim()
                    if (t.isNotEmpty()) {
                        val path = stack.joinToString("/")
                        if (path == "project/packaging") packaging = t
                        else if (stack.size == 4 && path.startsWith("project/dependencies/dependency/")) cur[stack.last()] = t
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (stack.joinToString("/") == "project/dependencies/dependency") {
                        val scope = cur["scope"]
                        val ver = cur["version"]
                        if ((scope == null || scope == "compile" || scope == "runtime") &&
                            cur["optional"] != "true" && ver != null && !ver.contains("$")
                        ) deps += Dep(cur.getValue("groupId"), cur.getValue("artifactId"), cleanVersion(ver))
                    }
                    stack.removeAt(stack.size - 1)
                }
            }
        }
        val ext = when (packaging) { "aar" -> "aar"; "pom" -> null; else -> "jar" }
        return Described(deps, ext?.let { "$dir$a-$v.$it" })
    }

    private fun fetch(path: String): File? {
        val f = File(cache, path)
        if (f.exists() && f.length() > 0) return f
        val order = if (path.startsWith("androidx/") || path.startsWith("com/android/")) Config.repos else Config.repos.reversed()
        for (r in order) if (Http.download(r + path, f)) return f
        return null
    }

    // ---- version ordering: numeric parts, then alpha < beta < rc < release ----
    private fun rank(q: String) = when {
        q.startsWith("alpha") -> 0
        q.startsWith("beta") -> 1
        q.startsWith("rc") -> 2
        else -> 3
    }

    private val versionOrder = Comparator<String> { a, b ->
        val pa = a.split('.', '-', '+')
        val pb = b.split('.', '-', '+')
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i)
            val y = pb.getOrNull(i)
            if (x == y) continue
            if (x == null) return@Comparator if (y!!.toIntOrNull() != null) -1 else 1
            if (y == null) return@Comparator if (x.toIntOrNull() != null) 1 else -1
            val xi = x.toIntOrNull()
            val yi = y.toIntOrNull()
            if (xi != null && yi != null) {
                if (xi != yi) return@Comparator xi.compareTo(yi)
                continue
            }
            if (xi != null) return@Comparator 1
            if (yi != null) return@Comparator -1
            val r = rank(x).compareTo(rank(y))
            return@Comparator if (r != 0) r else x.compareTo(y)
        }
        0
    }
}
