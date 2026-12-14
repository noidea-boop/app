package dev.forge

import android.content.Context
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class Pipeline(private val ctx: Context, private val log: Logger) {

    fun run(): File {
        System.setProperty("java.awt.headless", "true")

        val ext = ctx.getExternalFilesDir(null) ?: error("no external files dir")   // Android/data/dev.forge/files
        val template = File(ext, "template")
        Template.ensure(ctx, template)
        log("template: ${template.absolutePath}")

        val tc = Toolchain(File(ctx.filesDir, "toolchain"), log)
        step("toolchain") { tc.ensure() }

        val work = File(ctx.cacheDir, "build").apply { deleteRecursively(); mkdirs() }
        val classes = File(work, "classes")
        val dex = File(work, "dex")

        step("kotlinc + compose plugin") { compile(tc, File(template, "src"), classes) }

        step("d8") {
            val files = classes.walkTopDown().filter { it.isFile && it.extension == "class" }.map { it.toPath() }.toList()
            require(files.isNotEmpty()) { "kotlinc produced no classes" }
            Dex.run(files, listOf(tc.dedupJar.toPath()), tc.androidJar, dex, release = false, log = log)
        }

        val apk = File(File(ext, "out").apply { mkdirs() }, "app-debug.apk")
        step("package + sign") {
            val manifest = File(template, "AndroidManifest.xml").readText()
            val unsigned = File(work, "unsigned.apk")
            ZipOutputStream(unsigned.outputStream().buffered()).use { z ->
                fun put(name: String, bytes: ByteArray) {
                    z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry()
                }
                put("AndroidManifest.xml", Axml.encode(manifest))
                if (tc.stringsFile.exists()) put("assets/forge-strings.txt", tc.stringsFile.readBytes())
                var n = 1
                fun dexName(i: Int) = if (i == 1) "classes.dex" else "classes$i.dex"
                for (f in Dex.sortedDex(dex) + tc.dexFiles()) put(dexName(n++), f.readBytes())
                for ((name, bytes) in tc.services()) put("META-INF/services/$name", bytes)
            }
            Signing.sign(unsigned, apk, File(ctx.filesDir, "keys"))
        }
        log("apk: ${apk.absolutePath} (${apk.length() / 1024} KB)")
        return apk
    }

    private fun compile(tc: Toolchain, src: File, out: File) {
        out.deleteRecursively(); out.mkdirs()
        require(src.isDirectory && src.walkTopDown().any { it.extension == "kt" }) { "no .kt files in $src" }
        // ART has no .class resources, so kotlinc cannot locate its own jar. Give it a (nearly empty) home dir instead.
        val home = File(ctx.filesDir, "kotlin-home").apply { File(this, "lib").mkdirs() }
        System.setProperty("idea.home.path", home.absolutePath)
        // kotlinc also hunts for META-INF/extensions/compiler.xml, falling back to "any classpath root that has it".
        // The file is a plain resource inside our own apk: copy it out and put that dir first on the classpath.
        extractCompilerExtensions(home)
        // If anything calls XMLInputFactory.newInstance(), point it at the compiler's shaded Woodstox instead of a lookup that finds nothing.
        for ((spi, impl) in listOf(
            "javax.xml.stream.XMLInputFactory" to "org.jetbrains.kotlin.com.ctc.wstx.stax.WstxInputFactory",
            "javax.xml.stream.XMLOutputFactory" to "org.jetbrains.kotlin.com.ctc.wstx.stax.WstxOutputFactory",
            "javax.xml.stream.XMLEventFactory" to "org.jetbrains.kotlin.com.ctc.wstx.stax.WstxEventFactory",
        )) if (runCatching { Class.forName(impl) }.isSuccess) System.setProperty(spi, impl)
        // base class shipped with Forge (ForgeActivity): compiled together with the user's sources every run
        val support = File(ctx.filesDir, "support").apply { mkdirs() }
        ctx.assets.open("support/ForgeActivity.kt").use { i -> File(support, "ForgeActivity.kt").outputStream().use { i.copyTo(it) } }
        val cp = (listOf(home, tc.androidJar) + tc.libJars).joinToString(File.pathSeparator) { it.absolutePath }
        val args = arrayOf(
            "-no-stdlib", "-no-reflect", "-no-jdk",               // android.jar supplies java.*, libs supply kotlin.*
            "-kotlin-home", home.absolutePath,
            "-Xintellij-plugin-root=${home.absolutePath}",         // skips PathUtil.getResourcePathForClass, which throws on ART
            "-jvm-target", Config.JVM_TARGET,
            "-module-name", "app",
            "-Xplugin=${tc.pluginJar.absolutePath}",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-d", out.absolutePath,
            "-classpath", cp,
            src.absolutePath,
            support.absolutePath,
        )
        val err = ByteArrayOutputStream()
        val code = K2JVMCompiler().exec(PrintStream(err, true), *args)
        err.toString().trim().takeIf { it.isNotEmpty() }?.let(log)
        check(code == ExitCode.OK) { "kotlinc exited with $code" }
    }

    private fun extractCompilerExtensions(home: File) {
        val marker = File(home, "META-INF/extensions/compiler.xml")
        if (marker.exists()) return
        var n = 0
        ZipFile(ctx.applicationInfo.sourceDir).use { z ->
            for (e in z.entries()) {
                if (e.isDirectory || !e.name.startsWith("META-INF/extensions/")) continue
                val f = File(home, e.name)
                f.parentFile?.mkdirs()
                z.getInputStream(e).use { i -> f.outputStream().use { i.copyTo(it) } }
                n++
            }
        }
        check(marker.exists()) { "META-INF/extensions/compiler.xml is not inside the apk (packaging excluded it?)" }
        log("extracted $n compiler extension files")
    }

    private inline fun step(name: String, block: () -> Unit) {
        log("== $name")
        val t = System.currentTimeMillis()
        block()
        log("   ${(System.currentTimeMillis() - t) / 1000.0}s")
    }
}
