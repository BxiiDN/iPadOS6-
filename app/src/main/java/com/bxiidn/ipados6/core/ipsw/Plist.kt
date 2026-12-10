package com.bxiidn.ipados6.core.ipsw

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.InputStream
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A reader for Apple's XML property lists (BuildManifest.plist, Restore.plist).
 * dict -> Map<String, Any?>, array -> List<Any?>, string -> String, integer -> Long, real -> Double,
 * true/false -> Boolean, data -> ByteArray, date -> String.
 */
object Plist {

    fun parse(input: InputStream): Any? {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = false
        f.isValidating = false
        runCatching { f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false) }
        f.isExpandEntityReferences = false
        val doc = f.newDocumentBuilder().parse(input)
        val root = doc.documentElement
        val first = root.childElements().firstOrNull() ?: return null
        return value(first)
    }

    private fun Element.childElements(): List<Element> {
        val out = ArrayList<Element>()
        val n = childNodes
        for (i in 0 until n.length) {
            val c = n.item(i)
            if (c.nodeType == Node.ELEMENT_NODE) out += c as Element
        }
        return out
    }

    private fun value(e: Element): Any? = when (e.tagName) {
        "dict" -> {
            val m = LinkedHashMap<String, Any?>()
            val kids = e.childElements()
            var i = 0
            while (i + 1 < kids.size) {
                if (kids[i].tagName == "key") {
                    m[kids[i].textContent] = value(kids[i + 1])
                    i += 2
                } else {
                    i++
                }
            }
            m
        }
        "array" -> e.childElements().map { value(it) }
        "string", "date" -> e.textContent
        "integer" -> e.textContent.trim().toLongOrNull()
        "real" -> e.textContent.trim().toDoubleOrNull()
        "true" -> true
        "false" -> false
        "data" -> Base64.getMimeDecoder().decode(e.textContent.filterNot { it.isWhitespace() })
        else -> null
    }
}

@Suppress("UNCHECKED_CAST")
fun Any?.asMap(): Map<String, Any?> = this as? Map<String, Any?> ?: emptyMap()

@Suppress("UNCHECKED_CAST")
fun Any?.asList(): List<Any?> = this as? List<Any?> ?: emptyList()
