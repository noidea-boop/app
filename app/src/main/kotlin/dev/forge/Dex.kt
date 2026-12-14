package dev.forge

import com.android.tools.r8.CompilationMode
import com.android.tools.r8.D8
import com.android.tools.r8.D8Command
import com.android.tools.r8.Diagnostic
import com.android.tools.r8.DiagnosticsHandler
import com.android.tools.r8.OutputMode
import java.io.File
import java.nio.file.Path

object Dex {
    fun run(
        program: List<Path>,
        classpath: List<Path>,
        androidJar: File,
        out: File,
        release: Boolean,
        log: Logger,
    ) {
        out.deleteRecursively(); out.mkdirs()
        val handler = object : DiagnosticsHandler {
            override fun error(diagnostic: Diagnostic) = log("d8 error: ${diagnostic.diagnosticMessage}")
            override fun warning(diagnostic: Diagnostic) {}
            override fun info(diagnostic: Diagnostic) {}
        }
        val b = D8Command.builder(handler)
            .addProgramFiles(program)
            .addLibraryFiles(androidJar.toPath())
            .setMinApiLevel(Config.MIN_SDK)
            .setMode(if (release) CompilationMode.RELEASE else CompilationMode.DEBUG)
            .setOutput(out.toPath(), OutputMode.DexIndexed)
        if (classpath.isNotEmpty()) b.addClasspathFiles(classpath)
        D8.run(b.build())
    }

    /** classes.dex, classes2.dex ... in numeric order. */
    fun sortedDex(dir: File): List<File> =
        (dir.listFiles { f -> f.name.matches(Regex("classes\\d*\\.dex")) } ?: emptyArray())
            .sortedBy { it.name.removePrefix("classes").removeSuffix(".dex").ifEmpty { "1" }.toInt() }
}
