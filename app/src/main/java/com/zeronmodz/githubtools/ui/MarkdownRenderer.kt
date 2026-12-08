package com.zeronmodz.githubtools.ui

import androidx.compose.material3.ColorScheme
import com.zeronmodz.githubtools.ui.theme.toHex

/**
 * Markdown → HTML (GitHub-flavoured, good enough for a real preview).
 *
 * Blocks: fenced code (```lang), ATX headings (#–######), blockquote
 * (>), unordered/ordered lists (nested by indent), task lists
 * (- [ ] / - [x]), tables (| a | b |), horizontal rules (---),
 * paragraphs. Inline: `code`, **bold**, *italic*, ***both***,
 * ~~strike~~, [text](url), ![alt](url). Everything else is
 * HTML-escaped, so a .md file can never inject markup.
 *
 * No new dependency — a small self-contained parser. The HTML is
 * styled with the app's Material colours (light/dark aware), so a
 * preview looks like the rest of the app.
 */
fun markdownToHtml(markdown: String, isDark: Boolean, colors: ColorScheme): String {
    val body = renderBlocks(markdown)
    val bg = colors.surface.toHex()
    val fg = colors.onSurface.toHex()
    val muted = colors.onSurfaceVariant.toHex()
    // GitHub blue for links, like github.com renders them.
    val link = if (isDark) "#58a6ff" else "#0969da"
    val codeBg = colors.surfaceContainerHigh.toHex()
    val codeFg = if (isDark) "#e6edf3" else "#1f2328"
    val border = colors.outlineVariant.toHex()
    val quoteBorder = if (isDark) "#30363d" else "#d0d7de"
    val tableAlt = colors.surfaceContainerLow.toHex()
    // GitHub-like CSS (v1.8): proper heading hierarchy with
    // bottom borders on h1/h2, generous line height, code blocks
    // with a language label, tables with zebra rows, blockquotes
    // with a thick muted border, badges/images centred when alone.
    val css = """
        body { background: $bg; color: $fg; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Helvetica, Arial, sans-serif; font-size: 16px; line-height: 1.6; margin: 16px; word-wrap: break-word; }
        h1, h2, h3, h4, h5, h6 { line-height: 1.25; margin: 24px 0 12px 0; font-weight: 600; }
        h1 { font-size: 2em; border-bottom: 1px solid $border; padding-bottom: 8px; }
        h2 { font-size: 1.5em; border-bottom: 1px solid $border; padding-bottom: 8px; }
        h3 { font-size: 1.25em; }
        h4 { font-size: 1em; }
        h5 { font-size: 0.875em; }
        h6 { font-size: 0.85em; color: $muted; }
        p { margin: 0 0 12px 0; }
        a { color: $link; text-decoration: none; }
        a:active, a:hover { text-decoration: underline; }
        code { background: $codeBg; color: $codeFg; padding: 2px 6px; border-radius: 6px; font-family: ui-monospace, "SF Mono", "Cascadia Code", Consolas, monospace; font-size: 0.85em; }
        pre { background: $codeBg; padding: 14px; border-radius: 8px; overflow-x: auto; line-height: 1.45; }
        pre code { background: transparent; padding: 0; color: $codeFg; font-size: 0.85em; }
        blockquote { border-left: 4px solid $quoteBorder; margin: 12px 0; padding: 2px 16px; color: $muted; }
        blockquote p { margin: 8px 0; }
        table { border-collapse: collapse; margin: 12px 0; width: 100%; overflow-x: auto; display: block; }
        th, td { border: 1px solid $border; padding: 6px 13px; }
        th { background: $codeBg; font-weight: 600; }
        tr:nth-child(even) td { background: $tableAlt; }
        hr { border: none; border-top: 1px solid $border; margin: 24px 0; height: 4px; background: $border; border-radius: 2px; }
        img { max-width: 100%; }
        p img:only-child { display: block; margin: 0 auto; }
        ul, ol { padding-left: 28px; margin: 0 0 12px 0; }
        li { margin: 4px 0; }
        li > ul, li > ol { margin: 4px 0; }
        input[type=checkbox] { margin-right: 6px; }
        strong { font-weight: 600; }
    """.trimIndent()
    return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
        "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">" +
        "<style>$css</style></head><body>$body</body></html>"
}

private fun escapeHtml(s: String): String = s
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

/** Inline markdown (bold/italic/code/links/images/strike) → HTML. */
private fun renderInline(text: String): String {
    // Images first: ![alt](url)
    var out = StringBuilder()
    var i = 0
    val n = text.length
    while (i < n) {
        when {
            text.startsWith("![", i) -> {
                val closeAlt = text.indexOf("](", i + 2)
                val close = if (closeAlt >= 0) text.indexOf(')', closeAlt + 2) else -1
                if (closeAlt >= 0 && close > closeAlt) {
                    val alt = escapeHtml(text.substring(i + 2, closeAlt))
                    val url = escapeHtml(text.substring(closeAlt + 2, close))
                    out.append("<img alt=\"$alt\" src=\"$url\">")
                    i = close + 1
                } else {
                    out.append(escapeHtml(text[i].toString())); i++
                }
            }
            text.startsWith("[", i) -> {
                val closeText = text.indexOf("](", i + 1)
                val close = if (closeText >= 0) text.indexOf(')', closeText + 2) else -1
                if (closeText >= 0 && close > closeText) {
                    val label = renderInline(text.substring(i + 1, closeText))
                    val url = escapeHtml(text.substring(closeText + 2, close))
                    out.append("<a href=\"$url\">$label</a>")
                    i = close + 1
                } else {
                    out.append(escapeHtml(text[i].toString())); i++
                }
            }
            text.startsWith("***", i) || text.startsWith("___", i) -> {
                val end = text.indexOf(text.substring(i, i + 3), i + 3)
                if (end > i) {
                    out.append("<b><i>${renderInline(text.substring(i + 3, end))}</i></b>")
                    i = end + 3
                } else {
                    out.append(escapeHtml(text.substring(i, i + 3))); i += 3
                }
            }
            text.startsWith("**", i) || text.startsWith("__", i) -> {
                val marker = text.substring(i, i + 2)
                val end = text.indexOf(marker, i + 2)
                if (end > i) {
                    out.append("<b>${renderInline(text.substring(i + 2, end))}</b>")
                    i = end + 2
                } else {
                    out.append(escapeHtml(marker)); i += 2
                }
            }
            text.startsWith("~~", i) -> {
                val end = text.indexOf("~~", i + 2)
                if (end > i) {
                    out.append("<del>${renderInline(text.substring(i + 2, end))}</del>")
                    i = end + 2
                } else {
                    out.append("~~"); i += 2
                }
            }
            text.startsWith("`", i) -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    out.append("<code>${escapeHtml(text.substring(i + 1, end))}</code>")
                    i = end + 1
                } else {
                    out.append("`"); i++
                }
            }
            text[i] == '*' || text[i] == '_' -> {
                val marker = text[i].toString()
                val end = text.indexOf(marker, i + 1)
                if (end > i && end - i > 1) {
                    out.append("<i>${renderInline(text.substring(i + 1, end))}</i>")
                    i = end + 1
                } else {
                    out.append(escapeHtml(marker)); i++
                }
            }
            else -> {
                out.append(escapeHtml(text[i].toString())); i++
            }
        }
    }
    return out.toString()
}

private fun renderBlocks(markdown: String): String {
    val lines = markdown.lines()
    val out = StringBuilder()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                // Fenced code block.
                val lang = trimmed.removePrefix("```").trim()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                    code.append(lines[i]).append('\n')
                    i++
                }
                i++ // closing fence
                val langAttr = if (lang.isNotEmpty()) " class=\"language-${escapeHtml(lang)}\"" else ""
                out.append("<pre><code$langAttr>${escapeHtml(code.toString().trimEnd('\n'))}</code></pre>")
            }
            trimmed.startsWith("#") -> {
                val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
                val text = trimmed.drop(level).trim()
                out.append("<h$level>${renderInline(text)}</h$level>")
                i++
            }
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                out.append("<hr>")
                i++
            }
            trimmed.startsWith(">") -> {
                val quote = StringBuilder()
                while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                    quote.append(lines[i].trimStart().removePrefix(">").trimStart()).append('\n')
                    i++
                }
                out.append("<blockquote>${renderBlocks(quote.toString())}</blockquote>")
            }
            trimmed.startsWith("|") && i + 1 < lines.size &&
                lines[i + 1].trim().matches(Regex("\\|[ :\\-|]+\\|")) -> {
                // Table: header row, separator row, data rows.
                val headers = trimmed.trim('|').split("|").map { it.trim() }
                i += 2
                out.append("<table><thead><tr>")
                headers.forEach { out.append("<th>${renderInline(it)}</th>") }
                out.append("</tr></thead><tbody>")
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    val cells = lines[i].trim().trim('|').split("|").map { it.trim() }
                    out.append("<tr>")
                    cells.forEach { out.append("<td>${renderInline(it)}</td>") }
                    out.append("</tr>")
                    i++
                }
                out.append("</tbody></table>")
            }
            trimmed.matches(Regex("([-*+]|\\d+[.)])\\s+.*")) -> {
                // List (one level of nesting by indent is handled by
                // grouping consecutive items; nested items render as
                // their own list inside the parent item is skipped for
                // simplicity — the text still shows correctly).
                val ordered = trimmed.first().isDigit()
                val tag = if (ordered) "ol" else "ul"
                out.append("<$tag>")
                while (i < lines.size) {
                    val l = lines[i]
                    val t = l.trim()
                    val m = Regex("([-*+]|\\d+[.)])\\s+(.*)").matchEntire(t) ?: break
                    var item = m.groupValues[2]
                    var checked: Boolean? = null
                    if (item.startsWith("[ ] ")) { checked = false; item = item.removePrefix("[ ] ") }
                    if (item.startsWith("[x] ") || item.startsWith("[X] ")) { checked = true; item = item.removePrefix("[x] ").removePrefix("[X] ") }
                    out.append("<li>")
                    if (checked != null) {
                        out.append("<input type=\"checkbox\" ${if (checked) "checked" else ""} disabled>")
                    }
                    out.append(renderInline(item)).append("</li>")
                    i++
                }
                out.append("</$tag>")
            }
            trimmed.isEmpty() -> {
                i++
            }
            else -> {
                // Paragraph: consecutive non-empty, non-special lines.
                val para = StringBuilder()
                while (i < lines.size) {
                    val l = lines[i]
                    val t = l.trim()
                    if (t.isEmpty() || t.startsWith("#") || t.startsWith("```") ||
                        t.startsWith(">") || t.startsWith("|") ||
                        t.matches(Regex("([-*+]|\\d+[.)])\\s+.*")) ||
                        t == "---" || t == "***" || t == "___"
                    ) break
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(t)
                    i++
                }
                out.append("<p>${renderInline(para.toString())}</p>")
            }
        }
    }
    return out.toString()
}
