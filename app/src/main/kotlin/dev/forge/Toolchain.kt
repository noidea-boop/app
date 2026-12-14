package dev.forge

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Everything the generated app compiles against, downloaded once, then fully offline:
 *  android.jar, resolved library jars, synthesized R classes, and all of that pre-dexed.
 */
class Toolchain(private val root: File, private val log: Logger) {
    val androidJar = File(root, "android.jar")
    val pluginJar = File(root, "forge-plugin.jar")
    var libJars: List<File> = emptyList(); private set

    val stringsFile = File(root, "forge-strings.txt")   // library strings keyed by fake R id, shipped inside every compiled apk
    val dedupJar = File(root, "dedup.jar")      // every class once; the only thing D8 ever sees
    private val libsDir = File(root, "libs")
    private val rDir = File(root, "rclasses")
    private val dexDir = File(root, "dex")
    private val servicesDir = File(root, "services")
    private val libList = File(root, "libs.txt")
    private val stamp = File(root, "ready.stamp")

    fun ensure() {
        root.mkdirs()
        val want = Config.seeds.joinToString(",") + "|" + Config.PLATFORM_PACKAGE + "|strings1"
        if (stamp.exists() && stamp.readText() == want && libList.exists() && dexDir.exists()) {
            libJars = libList.readLines().filter { it.isNotBlank() }.map(::File)
            writePluginJar()
            log("toolchain cached, fully offline")
            return
        }
        stamp.delete()
        fetchAndroidJar()
        val resolver = Resolver(File(root, "m2"), log)
        // newest first: when two jars contain the same class (activity-ktx 1.7 vs activity 1.12), the newer one wins
        val arts = resolver.resolve(Config.seeds).sortedWith(compareByDescending(resolver.versionOrder) { it.version })
        unpack(arts)
        log("dexing libraries (one-off, slow)")
        val inputs = listOf(dedupJar.toPath()) +
            rDir.walkTopDown().filter { it.isFile && it.extension == "class" }.map { it.toPath() }
        Dex.run(inputs, emptyList(), androidJar, dexDir, release = true, log = log)
        writePluginJar()
        stamp.writeText(want)
    }

    fun dexFiles(): List<File> = Dex.sortedDex(dexDir)

    fun services(): Map<String, ByteArray> =
        (servicesDir.listFiles() ?: emptyArray()).associate { it.name to it.readBytes() }

    // ---------------------------------------------------------------------------------------

    private fun fetchAndroidJar() {
        if (androidJar.exists() && androidJar.length() > 0) return
        val base = "https://dl.google.com/android/repository/"
        log("looking up ${Config.PLATFORM_PACKAGE}")
        val rel = findPlatformUrl(base + "repository2-3.xml") ?: error("platform ${Config.PLATFORM_PACKAGE} not in SDK index")
        val zip = File(root, "platform.zip")
        log("downloading $rel (big)")
        check(Http.download(base + rel, zip)) { "404 for $rel" }
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            var e = z.nextEntry
            while (e != null) {
                if (e.name.endsWith("/android.jar")) {
                    androidJar.outputStream().use { z.copyTo(it) }
                    break
                }
                e = z.nextEntry
            }
        }
        zip.delete()
        check(androidJar.exists() && androidJar.length() > 0) { "android.jar not found in platform zip" }
    }

    private fun findPlatformUrl(indexUrl: String): String? {
        val c = Http.open(indexUrl)
        try {
            c.inputStream.use { ins ->
                val p = Xml.newPullParser()
                p.setInput(ins, null)
                var inPkg = false
                while (p.next() != XmlPullParser.END_DOCUMENT) {
                    if (p.eventType != XmlPullParser.START_TAG) continue
                    if (p.name == "remotePackage") inPkg = p.getAttributeValue(null, "path") == Config.PLATFORM_PACKAGE
                    else if (inPkg && p.name == "url") return p.nextText().trim()
                }
            }
        } finally {
            c.disconnect()
        }
        return null
    }

    private fun unpack(arts: List<Artifact>) {
        libsDir.deleteRecursively(); libsDir.mkdirs()
        servicesDir.deleteRecursively(); servicesDir.mkdirs()
        val jars = ArrayList<File>()
        val rtxts = ArrayList<Pair<String, String>>()
        val strings = LinkedHashMap<String, String>()          // name -> text, first (newest) library wins
        for (a in arts) {
            if (!a.isAar) { jars += a.file; continue }
            ZipFile(a.file).use { z ->
                val cj = z.getEntry("classes.jar") ?: return@use          // resource-only aar
                val dest = File(libsDir, "${a.group}_${a.name}-${a.version}.jar")
                z.getInputStream(cj).use { i -> dest.outputStream().use { i.copyTo(it) } }
                jars += dest
                val rt = z.getEntry("R.txt")
                val mf = z.getEntry("AndroidManifest.xml")
                if (rt != null && mf != null) {
                    val manifest = z.getInputStream(mf).readBytes().decodeToString()
                    val pkg = Regex("package=\"([^\"]+)\"").find(manifest)?.groupValues?.get(1)
                    if (pkg != null) rtxts += pkg to z.getInputStream(rt).readBytes().decodeToString()
                }
                for (e in z.entries()) {
                    if (!e.isDirectory && e.name.startsWith("res/values/") && e.name.endsWith(".xml")) {
                        runCatching { z.getInputStream(e).use { parseStrings(it, strings) } }
                    }
                }
            }
        }
        // merge META-INF/services (coroutines' Main dispatcher etc. need them at runtime)
        val services = LinkedHashMap<String, LinkedHashSet<String>>()
        for (j in jars) ZipFile(j).use { z ->
            for (e in z.entries()) {
                if (e.isDirectory || !e.name.startsWith("META-INF/services/")) continue
                val name = e.name.removePrefix("META-INF/services/")
                if (name.isEmpty() || '/' in name) continue
                z.getInputStream(e).bufferedReader().readLines()
                    .map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                    .forEach { services.getOrPut(name) { LinkedHashSet() }.add(it) }
            }
        }
        for ((n, impls) in services) File(servicesDir, n).writeText(impls.joinToString("\n") + "\n")

        val rgen = RGen()
        rgen.generate(rtxts, rDir)
        writeStrings(rgen, strings)
        libJars = jars
        dedupe(jars, dedupJar)
        libList.writeText(jars.joinToString("\n") { it.absolutePath })
        log("${jars.size} jars, ${rtxts.size} R.txt, ${services.size} service files")
    }

    private fun writeStrings(rgen: RGen, strings: Map<String, String>) {
        fun resolve(v: String, depth: Int = 0): String =
            if (v.startsWith("@string/") && depth < 5) resolve(strings[v.removePrefix("@string/")] ?: v, depth + 1) else v
        val sb = StringBuilder()
        var n = 0
        for ((name, raw) in strings) {
            val id = rgen.stringId(name) ?: continue
            val text = resolve(raw).replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")
            sb.append("0x%08x".format(id)).append('\t').append(text).append('\n')
            n++
        }
        stringsFile.writeText(sb.toString())
        log("$n library strings")
    }

    /** Reads <string name="x">text</string> from an AAR's res/values/*.xml, undoing aapt's escaping. */
    private fun parseStrings(ins: InputStream, out: MutableMap<String, String>) {
        val p = Xml.newPullParser()
        p.setInput(ins, null)
        var name: String? = null
        var depth = 0
        val sb = StringBuilder()
        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> {
                    if (name == null && p.name == "string") {
                        name = p.getAttributeValue(null, "name"); sb.setLength(0); depth = 1
                    } else if (name != null) depth++
                }
                XmlPullParser.TEXT -> if (name != null) sb.append(p.text)
                XmlPullParser.END_TAG -> if (name != null) {
                    depth--
                    if (depth == 0) { out.putIfAbsent(name, unescape(sb.toString())); name = null }
                }
                XmlPullParser.END_DOCUMENT -> return
            }
        }
    }

    private fun unescape(raw: String): String {
        val s = raw.trim().replace(Regex("\\s+"), " ")
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < s.length -> {
                    i++
                    when (s[i]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'u' -> if (i + 4 < s.length) {
                            s.substring(i + 1, i + 5).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            i += 4
                        }
                        else -> sb.append(s[i])
                    }
                }
                c == '"' -> {}
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    /** D8 aborts on duplicate classes. Keep the first copy of each (jars are ordered newest-first). */
    private fun dedupe(jars: List<File>, out: File) {
        val seen = HashSet<String>()
        var dups = 0
        ZipOutputStream(out.outputStream().buffered()).use { zo ->
            for (j in jars) ZipFile(j).use { z ->
                for (e in z.entries()) {
                    val n = e.name
                    if (e.isDirectory || !n.endsWith(".class") || n.startsWith("META-INF/") || n == "module-info.class") continue
                    if (!seen.add(n)) { dups++; continue }
                    zo.putNextEntry(ZipEntry(n))
                    z.getInputStream(e).use { it.copyTo(zo) }
                    zo.closeEntry()
                }
            }
        }
        log("dedupe: ${seen.size} classes, dropped $dups duplicates")
    }

    /**
     * ART cannot defineClass() from .class bytes, so the compiler's usual "-Xplugin=<real jar>" loading
     * would die. Trick: the compose plugin is already dexed inside THIS apk. Hand kotlinc a stub jar that only
     * contains the ServiceLoader file; its URLClassLoader delegates parent-first and finds the real class.
     */
    private fun writePluginJar() {
        val cls = Config.composeRegistrars.firstOrNull { runCatching { Class.forName(it) }.isSuccess }
            ?: error("Compose compiler plugin registrar not found in host apk; check Config.composeRegistrars")
        ZipOutputStream(pluginJar.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("META-INF/services/org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar"))
            z.write("$cls\n".toByteArray())
            z.closeEntry()
        }
    }
}
