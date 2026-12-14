package forge.support

import android.content.res.Resources
import androidx.activity.ComponentActivity

/**
 * Base class for activities compiled by Forge.
 *
 * Forge-built apks have no resources.arsc, so library strings (Material3 accessibility labels, date picker text, ...)
 * would throw Resources.NotFoundException. Forge ships those strings in assets/forge-strings.txt, keyed by the same
 * fake ids it put in the generated R classes, and this class answers getString() from that table when the real lookup fails.
 *
 * Use it instead of ComponentActivity.
 */
open class ForgeActivity : ComponentActivity() {
    private var patched: Resources? = null

    override fun getResources(): Resources {
        patched?.let { return it }
        val base = super.getResources()
        val table = runCatching { loadTable(base) }.getOrDefault(emptyMap())
        return ForgeResources(base, table).also { patched = it }
    }

    private fun loadTable(base: Resources): Map<Int, String> {
        val out = HashMap<Int, String>()
        base.assets.open("forge-strings.txt").bufferedReader().useLines { lines ->
            for (line in lines) {
                val tab = line.indexOf('\t')
                if (tab < 0) continue
                val id = line.substring(0, tab).removePrefix("0x").toLongOrNull(16)?.toInt() ?: continue
                out[id] = unescape(line.substring(tab + 1))
            }
        }
        return out
    }

    private fun unescape(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                i++
                when (s[i]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    else -> sb.append(s[i])
                }
            } else {
                sb.append(c)
            }
            i++
        }
        return sb.toString()
    }
}

@Suppress("DEPRECATION")
private class ForgeResources(base: Resources, private val table: Map<Int, String>) :
    Resources(base.assets, base.displayMetrics, base.configuration) {

    override fun getText(id: Int): CharSequence =
        try {
            super.getText(id)
        } catch (e: Resources.NotFoundException) {
            table[id] ?: throw e
        }

    override fun getText(id: Int, def: CharSequence?): CharSequence? =
        try {
            super.getText(id)
        } catch (e: Resources.NotFoundException) {
            table[id] ?: def
        }
}
