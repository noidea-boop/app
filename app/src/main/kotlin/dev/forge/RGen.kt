package dev.forge

import org.jetbrains.org.objectweb.asm.ClassWriter
import org.jetbrains.org.objectweb.asm.Opcodes.*
import java.io.File

/**
 * Library bytecode does `getstatic <pkg>.R$id.some_tag`. We have no aapt2, so no R classes exist.
 * Synthesise them from each AAR's R.txt with arbitrary-but-consistent ids (high byte 0x7f, which is
 * all View.setTag(int, Object) checks). Resources themselves are NOT packaged: getString(R.string.x)
 * on a library string will throw. View-tag ids, the thing Compose actually needs, work.
 */
class RGen {
    private val typeIdx = LinkedHashMap<String, Int>()
    private val counters = HashMap<String, Int>()
    private val ids = HashMap<String, Int>()

    private fun id(type: String, name: String): Int = ids.getOrPut("$type/$name") {
        val t = typeIdx.getOrPut(type) { typeIdx.size + 1 }
        val n = (counters[type] ?: 0) + 1
        counters[type] = n
        0x7f000000 or (t shl 16) or n
    }

    fun stringId(name: String): Int? = ids["string/$name"]

    private class Acc {
        val ints = LinkedHashMap<String, LinkedHashMap<String, Int>>()   // type -> name -> value
        val arrays = LinkedHashSet<String>()                             // styleable int[] names
    }

    fun generate(libs: List<Pair<String, String>>, out: File) {
        out.deleteRecursively(); out.mkdirs()
        val byPkg = LinkedHashMap<String, Acc>()
        for ((pkg, txt) in libs) {
            val acc = byPkg.getOrPut(pkg) { Acc() }
            for (line in txt.lineSequence()) {
                val t = line.trim().split(' ')
                if (t.size < 3) continue
                when (t[0]) {
                    "int[]" -> if (t[1] == "styleable") acc.arrays += t[2]
                    "int" -> {
                        val type = t[1]
                        val name = t[2]
                        val value = if (type == "styleable") (t.getOrNull(3)?.let { Integer.decode(it) } ?: 0) else id(type, name)
                        acc.ints.getOrPut(type) { LinkedHashMap() }[name] = value
                    }
                }
            }
        }
        for ((pkg, acc) in byPkg) {
            val base = pkg.replace('.', '/') + "/R"
            writeClass(base, emptyMap(), emptySet(), out)
            for ((type, fields) in acc.ints) {
                writeClass("$base\$$type", fields, if (type == "styleable") acc.arrays else emptySet(), out)
            }
            if ("styleable" !in acc.ints && acc.arrays.isNotEmpty()) writeClass("$base\$styleable", emptyMap(), acc.arrays, out)
        }
    }

    private fun writeClass(internal: String, ints: Map<String, Int>, arrays: Set<String>, out: File) {
        val cw = ClassWriter(ClassWriter.COMPUTE_MAXS)
        cw.visit(V1_8, ACC_PUBLIC or ACC_FINAL or ACC_SUPER, internal, null, "java/lang/Object", null)
        for ((n, v) in ints) cw.visitField(ACC_PUBLIC or ACC_STATIC or ACC_FINAL, n, "I", null, v).visitEnd()
        if (arrays.isNotEmpty()) {
            for (n in arrays) cw.visitField(ACC_PUBLIC or ACC_STATIC, n, "[I", null, null).visitEnd()
            val mv = cw.visitMethod(ACC_STATIC, "<clinit>", "()V", null, null)
            mv.visitCode()
            for (n in arrays) {
                mv.visitInsn(ICONST_0)
                mv.visitIntInsn(NEWARRAY, T_INT)
                mv.visitFieldInsn(PUTSTATIC, internal, n, "[I")
            }
            mv.visitInsn(RETURN)
            mv.visitMaxs(1, 0)
            mv.visitEnd()
        }
        cw.visitEnd()
        File(out, "$internal.class").apply { parentFile?.mkdirs(); writeBytes(cw.toByteArray()) }
    }
}
