package com.dauvalter.mapflare.core

/**
 * Walks through the elements of an XML file. Just enough for files with data: names lose their prefix, and
 * entities that a file defines itself are not known.
 *
 * @param onStart Gets the name and the attributes of an element.
 * @param onEnd Gets the text right inside the element that ends.
 */
internal fun readXml(text: String, onStart: (String, Map<String, String>) -> Unit, onEnd: (String) -> Unit) {
    val open = mutableListOf<OpenElement>()
    var hasRoot = false
    var i = if (text.startsWith('﻿')) 1 else 0

    fun after(end: String, from: Int): Int {
        val found = text.indexOf(end, from)
        require(found >= 0) { "the XML ends too early" }
        return found + end.length
    }

    while (i < text.length) {
        if (text[i] != '<') {
            val next = text.indexOf('<', i).let { if (it < 0) text.length else it }
            val element = open.lastOrNull()
            if (element != null) {
                element.text.append(text.substring(i, next).withoutEntities())
            } else {
                require(text.substring(i, next).isBlank()) { "this is not XML" }
            }
            i = next
        } else if (text.startsWith("<!--", i)) {
            i = after("-->", i + 4)
        } else if (text.startsWith("<![CDATA[", i)) {
            val end = after("]]>", i)
            open.lastOrNull()?.text?.append(text, i + 9, end - 3)
            i = end
        } else if (text.startsWith("<?", i)) {
            i = after("?>", i)
        } else if (text.startsWith("<!", i)) {
            i = after(">", i)
        } else if (text.startsWith("</", i)) {
            val end = after(">", i)
            val name = text.substring(i + 2, end - 1).trim().substringAfter(':')
            val element = open.removeLastOrNull()
            require(element?.name == name) { "</$name> closes <${element?.name}>" }
            onEnd(element.text.toString())
            i = end
        } else {
            require(open.isNotEmpty() || !hasRoot) { "the XML has more than one root" }
            hasRoot = true
            val tag = readTag(text, i + 1)
            onStart(tag.name, tag.attributes)
            if (tag.isClosed) onEnd("") else open += OpenElement(tag.name)
            i = tag.end
        }
    }
    require(hasRoot && open.isEmpty()) { if (hasRoot) "<${open.last().name}> is never closed" else "this is not XML" }
}

private class OpenElement(val name: String) {
    val text = StringBuilder()
}

private class Tag(val name: String, val attributes: Map<String, String>, val isClosed: Boolean, val end: Int)

/** Reads what follows a `<`. */
private fun readTag(text: String, start: Int): Tag {
    var i = start

    fun char(): Char {
        require(i < text.length) { "the XML ends too early" }
        return text[i]
    }

    fun name(): String {
        val from = i
        while (!char().isWhitespace() && char() !in "=/><") i++
        require(i > from) { "expected a name in the XML at character $i" }
        return text.substring(from, i).substringAfter(':')
    }

    fun skipSpace() {
        while (char().isWhitespace()) i++
    }

    val name = name()
    val attributes = mutableMapOf<String, String>()
    while (true) {
        skipSpace()
        if (char() == '>') return Tag(name, attributes, isClosed = false, end = i + 1)
        if (text.startsWith("/>", i)) return Tag(name, attributes, isClosed = true, end = i + 2)
        val attribute = name()
        skipSpace()
        require(char() == '=') { "the attribute $attribute has no value" }
        i++
        skipSpace()
        val quote = char()
        require(quote == '"' || quote == '\'') { "the attribute $attribute has no quotes" }
        val end = text.indexOf(quote, i + 1)
        require(end >= 0) { "the XML ends too early" }
        attributes[attribute] = text.substring(i + 1, end).withoutEntities()
        i = end + 1
    }
}

private val entity = Regex("&(#x[0-9a-fA-F]{1,6}|#[0-9]{1,7}|lt|gt|amp|quot|apos);")

private fun String.withoutEntities(): String = if ('&' !in this) {
    this
} else {
    entity.replace(this) { match ->
        when (val name = match.groupValues[1]) {
            "lt" -> "<"
            "gt" -> ">"
            "amp" -> "&"
            "quot" -> "\""
            "apos" -> "'"
            else -> characterOf(if (name[1] == 'x') name.drop(2).toInt(16) else name.drop(1).toInt())
        }
    }
}

private fun characterOf(code: Int): String = when (code) {
    in 0..0xFFFF -> code.toChar().toString()

    in 0x10000..0x10FFFF -> charArrayOf(
        (0xD800 + ((code - 0x10000) shr 10)).toChar(),
        (0xDC00 + ((code - 0x10000) and 0x3FF)).toChar(),
    ).concatToString()

    else -> "�"
}
