package com.zeronmodz.githubtools.ui

import org.json.JSONArray
import org.json.JSONObject

/**
 * One-tap code formatting for the editor (v1.5).
 *
 * - XML: pretty-print with 2-space indentation. Elements that only
 *   hold text stay on one line (<tag>text</tag>); nested elements,
 *   comments, CDATA, processing instructions and DOCTYPE are kept.
 * - JSON: 2-space indent via org.json.
 *
 * Both return null when the text cannot be parsed, so the editor
 * leaves the file untouched instead of mangling it.
 */
object CodeFormat {

    fun formatXml(text: String): String? {
        return try {
            val tokens = tokenizeXml(text) ?: return null
            val out = StringBuilder()
            var depth = 0
            var i = 0
            while (i < tokens.size) {
                val token = tokens[i]
                when (token) {
                    is XmlToken.Tag -> {
                        when (token.kind) {
                            XmlTagKind.CLOSE -> {
                                depth = (depth - 1).coerceAtLeast(0)
                                out.append(indent(depth)).append(token.raw).append('\n')
                            }
                            XmlTagKind.SELF_CLOSE,
                            XmlTagKind.COMMENT,
                            XmlTagKind.CDATA,
                            XmlTagKind.PI,
                            XmlTagKind.DOCTYPE -> {
                                out.append(indent(depth)).append(token.raw).append('\n')
                            }
                            XmlTagKind.OPEN -> {
                                // <tag>text</tag> stays on one line.
                                val next = tokens.getOrNull(i + 1)
                                val nextNext = tokens.getOrNull(i + 2)
                                if (next is XmlToken.Text && next.text.isNotBlank() &&
                                    nextNext is XmlToken.Tag && nextNext.kind == XmlTagKind.CLOSE
                                ) {
                                    out.append(indent(depth)).append(token.raw)
                                        .append(next.text.trim())
                                        .append(nextNext.raw).append('\n')
                                    i += 2
                                } else {
                                    out.append(indent(depth)).append(token.raw).append('\n')
                                    depth++
                                }
                            }
                        }
                    }
                    is XmlToken.Text -> {
                        if (token.text.isNotBlank()) {
                            out.append(indent(depth)).append(token.text.trim()).append('\n')
                        }
                    }
                }
                i++
            }
            val result = out.toString().trimEnd() + "\n"
            // Sanity: formatting must not lose or add tags.
            if (result.count { it == '<' } != text.count { it == '<' }) null else result
        } catch (_: Exception) {
            null
        }
    }

    fun formatJson(text: String): String? {
        val trimmed = text.trim()
        return try {
            if (trimmed.startsWith("{")) {
                JSONObject(trimmed).toString(2) + "\n"
            } else if (trimmed.startsWith("[")) {
                JSONArray(trimmed).toString(2) + "\n"
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun indent(depth: Int): String = "  ".repeat(depth.coerceAtLeast(0))

    private enum class XmlTagKind { OPEN, CLOSE, SELF_CLOSE, COMMENT, CDATA, PI, DOCTYPE }

    private sealed interface XmlToken {
        data class Tag(val raw: String, val kind: XmlTagKind) : XmlToken
        data class Text(val text: String) : XmlToken
    }

    /** Splits XML into tags and text. Returns null on unbalanced input. */
    private fun tokenizeXml(text: String): List<XmlToken>? {
        val tokens = mutableListOf<XmlToken>()
        var i = 0
        val n = text.length
        while (i < n) {
            if (text[i] == '<') {
                when {
                    text.startsWith("<!--", i) -> {
                        val end = text.indexOf("-->", i + 4)
                        if (end < 0) return null
                        tokens.add(XmlToken.Tag(text.substring(i, end + 3), XmlTagKind.COMMENT))
                        i = end + 3
                    }
                    text.startsWith("<![CDATA[", i) -> {
                        val end = text.indexOf("]]>", i + 9)
                        if (end < 0) return null
                        tokens.add(XmlToken.Tag(text.substring(i, end + 3), XmlTagKind.CDATA))
                        i = end + 3
                    }
                    text.startsWith("<!", i) -> {
                        // DOCTYPE (may contain [ ... ] with '>' inside).
                        var j = i + 2
                        var bracketDepth = 0
                        var end = -1
                        while (j < n) {
                            when (text[j]) {
                                '[' -> bracketDepth++
                                ']' -> bracketDepth--
                                '>' -> if (bracketDepth <= 0) {
                                    end = j
                                    break
                                }
                            }
                            j++
                        }
                        if (end < 0) return null
                        tokens.add(XmlToken.Tag(text.substring(i, end + 1), XmlTagKind.DOCTYPE))
                        i = end + 1
                    }
                    text.startsWith("<?", i) -> {
                        val end = text.indexOf("?>", i + 2)
                        if (end < 0) return null
                        tokens.add(XmlToken.Tag(text.substring(i, end + 2), XmlTagKind.PI))
                        i = end + 2
                    }
                    text.startsWith("</", i) -> {
                        val end = text.indexOf('>', i + 2)
                        if (end < 0) return null
                        tokens.add(XmlToken.Tag(text.substring(i, end + 1), XmlTagKind.CLOSE))
                        i = end + 1
                    }
                    else -> {
                        // Opening or self-closing tag: scan to '>',
                        // honouring quoted attribute values.
                        var j = i + 1
                        var quote: Char? = null
                        var end = -1
                        while (j < n) {
                            val c = text[j]
                            if (quote != null) {
                                if (c == quote) quote = null
                            } else if (c == '"' || c == '\'') {
                                quote = c
                            } else if (c == '>') {
                                end = j
                                break
                            }
                            j++
                        }
                        if (end < 0) return null
                        val raw = text.substring(i, end + 1)
                        val kind = if (raw.endsWith("/>")) XmlTagKind.SELF_CLOSE else XmlTagKind.OPEN
                        tokens.add(XmlToken.Tag(raw, kind))
                        i = end + 1
                    }
                }
            } else {
                val next = text.indexOf('<', i).let { if (it < 0) n else it }
                tokens.add(XmlToken.Text(text.substring(i, next)))
                i = next
            }
        }
        return tokens
    }
}
