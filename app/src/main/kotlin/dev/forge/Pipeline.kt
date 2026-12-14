package dev.forge

import android.content.Context
import org.jetbrains.kotlin.cli.common.ExitCode
import org.jetbrains.kotlin.cli.jvm.K2JVMCompiler
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.util.zip.ZipEntry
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
        val cp = (listOf(tc.androidJar) + tc.libJars).joinToString(File.pathSeparator) { it.absolutePath }
        // ART has no .class resources, so kotlinc cannot locate its own jar. Give it a (empty) home dir instead.
        val home = File(ctx.filesDir, "kotlin-home").apply { File(this, "lib").mkdirs() }
        System.setProperty("idea.home.path", home.absolutePath)
        val args = arrayOf(
            "-no-stdlib", "-no-reflect", "-no-jdk",               // android.jar supplies java.*, libs supply kotlin.*
            "-kotlin-home", home.absolutePath,
            "-jvm-target", Config.JVM_TARGET,
            "-module-name", "app",
            "-Xplugin=${tc.pluginJar.absolutePath}",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-d", out.absolutePath,
            "-classpath", cp,
            src.absolutePath,
        )
        val err = ByteArrayOutputStream()
        val code = K2JVMCompiler().exec(PrintStream(err, true), *args)
        err.toString().trim().takeIf { it.isNotEmpty() }?.let(log)
        check(code == ExitCode.OK) { "kotlinc exited with $code" }
    }

    private inline fun step(name: String, block: () -> Unit) {
        log("== $name")
        val t = System.currentTimeMillis()
        block()
        log("   ${(System.currentTimeMillis() - t) / 1000.0}s")
    }
}
