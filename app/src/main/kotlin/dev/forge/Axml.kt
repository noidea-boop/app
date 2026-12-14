package dev.forge

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.util.TreeMap

/**
 * Text AndroidManifest.xml -> binary XML, because there is no aapt2 on-device.
 * Supports only: android:* attributes in ATTR_IDS (string / int / boolean values), plain attributes (package).
 * No @references, no styles. Unknown android attribute = hard error rather than a silently broken apk.
 */
object Axml {
    private const val NS = "http://schemas.android.com/apk/res/android"

    private val ATTR_IDS = mapOf(
        "label" to 0x01010001, "name" to 0x01010003, "hasCode" to 0x0101000c, "debuggable" to 0x0101000f,
        "exported" to 0x01010010, "minSdkVersion" to 0x0101020c, "versionCode" to 0x0101021b,
        "versionName" to 0x0101021c, "targetSdkVersion" to 0x01010270, "allowBackup" to 0x01010280,
        "largeHeap" to 0x0101035a,
    )
    private val INTS = setOf("versionCode", "minSdkVersion", "targetSdkVersion")
    private val BOOLS = setOf("hasCode", "debuggable", "exported", "allowBackup", "largeHeap")

    private class Attr(val ns: String?, val name: String, val value: String)
    private class El(val name: String, val attrs: List<Attr>, val kids: MutableList<El> = ArrayList())

    private class Le {
        val b = ByteArrayOutputStream()
        fun size() = b.size()
        fun u8(v: Int) = b.write(v and 0xff)
        fun u16(v: Int) { u8(v); u8(v shr 8) }
        fun u32(v: Int) { u16(v and 0xffff); u16(v ushr 16) }
        fun bytes(x: ByteArray) = b.write(x)
    }

    private fun parse(xml: String): El {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        p.setInput(StringReader(xml))
        var root: El? = null
        val stack = ArrayList<El>()
        while (true) {
            when (p.next()) {
                XmlPullParser.START_TAG -> {
                    val attrs = (0 until p.attributeCount).map {
                        Attr(p.getAttributeNamespace(it).ifEmpty { null }, p.getAttributeName(it), p.getAttributeValue(it))
                    }
                    val el = El(p.name, attrs)
                    stack.lastOrNull()?.kids?.add(el)
                    if (root == null) root = el
                    stack += el
                }
                XmlPullParser.END_TAG -> stack.removeAt(stack.size - 1)
                XmlPullParser.END_DOCUMENT -> return root ?: error("empty manifest")
            }
        }
    }

    fun packageOf(xml: String): String =
        parse(xml).attrs.firstOrNull { it.ns == null && it.name == "package" }?.value ?: error("manifest has no package=")

    fun encode(xml: String): ByteArray {
        val root = parse(xml)

        // resource-id'd attribute names must be the first strings in the pool, in id order
        val idAttrs = TreeMap<Int, String>()
        fun scan(e: El) {
            for (a in e.attrs) if (a.ns == NS) {
                val id = ATTR_IDS[a.name] ?: error("unsupported attribute android:${a.name}")
                idAttrs[id] = a.name
            }
            e.kids.forEach(::scan)
        }
        scan(root)

        val pool = ArrayList<String>()
        val index = HashMap<String, Int>()
        fun s(x: String): Int = index.getOrPut(x) { pool.add(x); pool.size - 1 }
        idAttrs.values.forEach { s(it) }

        val body = Le()
        fun nsChunk(type: Int) {
            body.u16(type); body.u16(16); body.u32(24); body.u32(1); body.u32(-1)
            body.u32(s("android")); body.u32(s(NS))
        }

        fun emit(e: El) {
            val attrs = e.attrs.sortedWith(compareBy({ if (it.ns == NS) 0 else 1 }, { ATTR_IDS[it.name] ?: 0 }))
            body.u16(0x0102); body.u16(16); body.u32(36 + attrs.size * 20); body.u32(1); body.u32(-1)
            body.u32(-1); body.u32(s(e.name))
            body.u16(20); body.u16(20); body.u16(attrs.size); body.u16(0); body.u16(0); body.u16(0)
            for (a in attrs) {
                body.u32(if (a.ns == NS) s(NS) else -1)
                body.u32(s(a.name))
                when {
                    a.ns == NS && a.name in INTS -> {
                        body.u32(-1); body.u16(8); body.u8(0); body.u8(0x10); body.u32(a.value.trim().toInt())
                    }
                    a.ns == NS && a.name in BOOLS -> {
                        body.u32(-1); body.u16(8); body.u8(0); body.u8(0x12); body.u32(if (a.value.trim() == "true") -1 else 0)
                    }
                    else -> {
                        require(!a.value.startsWith("@")) { "@references unsupported (attribute ${a.name})" }
                        val i = s(a.value)
                        body.u32(i); body.u16(8); body.u8(0); body.u8(0x03); body.u32(i)
                    }
                }
            }
            e.kids.forEach(::emit)
            body.u16(0x0103); body.u16(16); body.u32(24); body.u32(1); body.u32(-1)
            body.u32(-1); body.u32(s(e.name))
        }

        nsChunk(0x0100)
        emit(root)
        nsChunk(0x0101)

        // string pool (UTF-16)
        val strs = Le()
        val offsets = IntArray(pool.size)
        pool.forEachIndexed { i, str ->
            offsets[i] = strs.size()
            strs.u16(str.length)
            str.forEach { strs.u16(it.code) }
            strs.u16(0)
        }
        while (strs.size() % 4 != 0) strs.u8(0)
        val stringsStart = 28 + 4 * pool.size
        val poolChunk = Le().apply {
            u16(0x0001); u16(28); u32(stringsStart + strs.size())
            u32(pool.size); u32(0); u32(0); u32(stringsStart); u32(0)
            offsets.forEach { u32(it) }
            bytes(strs.b.toByteArray())
        }
        val resMap = Le().apply {
            u16(0x0180); u16(8); u32(8 + 4 * idAttrs.size)
            idAttrs.keys.forEach { u32(it) }
        }
        val total = 8 + poolChunk.size() + resMap.size() + body.size()
        return Le().apply {
            u16(0x0003); u16(8); u32(total)
            bytes(poolChunk.b.toByteArray()); bytes(resMap.b.toByteArray()); bytes(body.b.toByteArray())
        }.b.toByteArray()
    }
}
