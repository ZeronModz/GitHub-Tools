package com.zeronmodz.githubtools.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle

/**
 * Simple, real syntax highlighting: keyword / string / comment /
 * number colouring with regexes, per language. It is deliberately
 * small (no heavy highlighter library) but it colours actual code —
 * not a fake "highlighted" look.
 *
 * Colours are theme-aware: callers pass the palette from
 * MaterialTheme.colorScheme so light and dark both read well.
 */
data class CodePalette(
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val punctuation: Color,
    val plain: Color
)

private val KEYWORDS = setOf(
    // Kotlin / Java
    "package", "import", "class", "interface", "object", "fun", "val", "var",
    "if", "else", "when", "for", "while", "do", "return", "break", "continue",
    "try", "catch", "finally", "throw", "this", "super", "null", "true", "false",
    "public", "private", "protected", "internal", "open", "final", "abstract",
    "static", "void", "int", "long", "boolean", "extends", "implements",
    "new", "override", "suspend", "data", "sealed", "enum", "companion",
    "init", "by", "lateinit", "const", "in", "is", "as", "out", "where",
    // Gradle / Groovy-ish
    "plugins", "dependencies", "android", "apply", "def",
    // JSON / misc
    "import"
)

private val KEYWORD_REGEX = Regex(
    "\\b(${KEYWORDS.joinToString("|") { Regex.escape(it) }})\\b"
)
private val STRING_REGEX = Regex("\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'|`(?:\\\\.|[^`\\\\])*`")
private val COMMENT_REGEX = Regex("//.*|/\\*[\\s\\S]*?\\*/")
private val NUMBER_REGEX = Regex("\\b\\d[\\d_]*\\.?\\d*\\b")

/** Language guessed from the file extension. */
enum class CodeLanguage { KOTLIN, JAVA, XML, JSON, GRADLE, MARKDOWN, PLAIN }

fun languageFor(path: String): CodeLanguage {
    return when (path.substringAfterLast('.', "").lowercase()) {
        "kt", "kts" -> CodeLanguage.KOTLIN
        "java" -> CodeLanguage.JAVA
        "xml" -> CodeLanguage.XML
        "json" -> CodeLanguage.JSON
        "gradle" -> CodeLanguage.GRADLE
        "md", "markdown" -> CodeLanguage.MARKDOWN
        else -> CodeLanguage.PLAIN
    }
}

fun highlightCode(code: String, language: CodeLanguage, palette: CodePalette): AnnotatedString {
    if (language == CodeLanguage.PLAIN) {
        return AnnotatedString(code)
    }
    // Collect non-overlapping spans: comments and strings win over
    // keywords, keywords win over numbers.
    data class Span(val start: Int, val end: Int, val style: SpanStyle)
    val spans = mutableListOf<Span>()
    fun addAll(regex: Regex, style: SpanStyle) {
        for (m in regex.findAll(code)) {
            val s = m.range.first
            val e = m.range.last + 1
            if (spans.none { s < it.end && e > it.start }) {
                spans.add(Span(s, e, style))
            }
        }
    }
    val commentStyle = SpanStyle(color = palette.comment, fontStyle = FontStyle.Italic)
    val stringStyle = SpanStyle(color = palette.string)
    val keywordStyle = SpanStyle(color = palette.keyword)
    val numberStyle = SpanStyle(color = palette.number)

    when (language) {
        CodeLanguage.MARKDOWN -> {
            // Headings + code spans only — keeps .md readable.
            val heading = Regex("(?m)^(#{1,6}\\s.*)$")
            val codeSpan = Regex("`[^`]+`")
            addAll(heading, SpanStyle(color = palette.keyword))
            addAll(codeSpan, SpanStyle(color = palette.string))
        }
        CodeLanguage.XML -> {
            addAll(Regex("<!--[\\s\\S]*?-->"), commentStyle)
            addAll(Regex("\"[^\"]*\""), stringStyle)
            addAll(Regex("</?\\w+|/?>"), keywordStyle)
        }
        CodeLanguage.JSON -> {
            addAll(STRING_REGEX, stringStyle)
            addAll(NUMBER_REGEX, numberStyle)
            addAll(Regex("\\b(true|false|null)\\b"), keywordStyle)
        }
        else -> {
            addAll(COMMENT_REGEX, commentStyle)
            if (language == CodeLanguage.GRADLE) {
                addAll(Regex("#.*"), commentStyle)
            }
            addAll(STRING_REGEX, stringStyle)
            addAll(KEYWORD_REGEX, keywordStyle)
            addAll(NUMBER_REGEX, numberStyle)
        }
    }
    return buildAnnotatedString {
        append(code)
        for (span in spans.sortedBy { it.start }) {
            addStyle(span.style, span.start, span.end)
        }
    }
}

/** Numbered lines for the viewer: "  1 | code…". */
fun withLineNumbers(code: String): String {
    val lines = code.split("\n")
    val width = lines.size.toString().length
    return lines.mapIndexed { index, line ->
        "${(index + 1).toString().padStart(width)} │ $line"
    }.joinToString("\n")
}
