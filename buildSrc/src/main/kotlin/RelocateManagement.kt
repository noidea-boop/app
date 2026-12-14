import com.android.build.api.instrumentation.AsmClassVisitorFactory
import com.android.build.api.instrumentation.ClassContext
import com.android.build.api.instrumentation.ClassData
import com.android.build.api.instrumentation.InstrumentationParameters
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.commons.ClassRemapper
import org.objectweb.asm.commons.Remapper

/**
 * Android has no java.lang.management. The Kotlin compiler (and the IntelliJ core inside it) calls it.
 * Rewrite every reference in every dependency class to javx.lang.management, which app/src/main/java implements.
 */
abstract class RelocateManagement : AsmClassVisitorFactory<InstrumentationParameters.None> {
    override fun createClassVisitor(classContext: ClassContext, nextClassVisitor: ClassVisitor): ClassVisitor =
        ClassRemapper(nextClassVisitor, object : Remapper() {
            override fun map(internalName: String): String =
                if (internalName.startsWith(FROM)) TO + internalName.substring(FROM.length) else internalName
        })

    override fun isInstrumentable(classData: ClassData): Boolean = !classData.className.startsWith("javx.")

    private companion object {
        const val FROM = "java/lang/management/"
        const val TO = "javx/lang/management/"
    }
}
