package com.zeronmodz.githubtools.ui

import android.content.Context
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.langs.java.JavaLanguage
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.dsl.languages
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import org.eclipse.tm4e.core.registry.IThemeSource
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import java.nio.charset.StandardCharsets
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * One-time sora-editor setup: TextMate grammars + Material VS Code
 * themes, both shipped in app/src/main/assets/textmate/.
 *
 * Grammars are vendored from VS Code core
 * (microsoft/vscode, MIT) and fwcd/vscode-kotlin (MIT) — see
 * assets/textmate/README.md. Their root scope names were verified
 * against the files themselves (2026-12-08).
 *
 * If anything here fails (bad asset, missing grammar), the editor
 * still works: [textMateReady] stays false and files fall back to
 * JavaLanguage for .java, plain text otherwise.
 */
object SoraSetup {

    @Volatile
    var textMateReady = false
        private set

    fun init(context: Context) {
        if (textMateReady) return
        try {
            FileProviderRegistry.getInstance().addFileProvider(
                AssetsFileResolver(context.assets)
            )
            loadTheme("material-light", isDark = false)
            loadTheme("material-dark", isDark = true)
            GrammarRegistry.getInstance().loadGrammars(languages {
                language("kotlin") {
                    grammar = "textmate/kotlin/syntaxes/kotlin.tmLanguage.json"
                    scopeName = "source.kotlin"
                }
                language("java") {
                    grammar = "textmate/java/syntaxes/java.tmLanguage.json"
                    scopeName = "source.java"
                }
                language("javascript") {
                    grammar = "textmate/javascript/syntaxes/JavaScript.tmLanguage.json"
                    scopeName = "source.js"
                }
                language("typescript") {
                    grammar = "textmate/typescript/syntaxes/TypeScript.tmLanguage.json"
                    scopeName = "source.ts"
                }
                language("html") {
                    grammar = "textmate/html/syntaxes/html.tmLanguage.json"
                    scopeName = "text.html.basic"
                }
                language("css") {
                    grammar = "textmate/css/syntaxes/css.tmLanguage.json"
                    scopeName = "source.css"
                }
                language("xml") {
                    grammar = "textmate/xml/syntaxes/xml.tmLanguage.json"
                    scopeName = "text.xml"
                }
                language("json") {
                    grammar = "textmate/json/syntaxes/JSON.tmLanguage.json"
                    scopeName = "source.json"
                }
                language("python") {
                    grammar = "textmate/python/syntaxes/MagicPython.tmLanguage.json"
                    scopeName = "source.python"
                }
                language("markdown") {
                    grammar = "textmate/markdown/syntaxes/markdown.tmLanguage.json"
                    scopeName = "text.html.markdown"
                }
                language("shell") {
                    grammar = "textmate/shell/syntaxes/shell-unix-bash.tmLanguage.json"
                    scopeName = "source.shell"
                }
                language("c") {
                    grammar = "textmate/c/syntaxes/c.tmLanguage.json"
                    scopeName = "source.c"
                }
                language("cpp") {
                    grammar = "textmate/cpp/syntaxes/cpp.tmLanguage.json"
                    scopeName = "source.cpp"
                }
                language("yaml") {
                    grammar = "textmate/yaml/syntaxes/yaml.tmLanguage.json"
                    scopeName = "source.yaml"
                }
            })
            textMateReady = true
        } catch (t: Throwable) {
            // Never let sora init kill the launch (v1.1 did): fall back
            // to JavaLanguage / plain text.
            textMateReady = false
        }
    }

    private fun loadTheme(name: String, isDark: Boolean) {
        val path = "textmate/$name.json"
        val stream = FileProviderRegistry.getInstance().tryGetInputStream(path)
            ?: return
        ThemeRegistry.getInstance().loadTheme(
            ThemeModel(
                IThemeSource.fromInputStream(stream, path, StandardCharsets.UTF_8), name
            ).apply { this.isDark = isDark }
        )
    }

    /** Switch the active TextMate theme (call before building a scheme). */
    fun selectTheme(isDark: Boolean) {
        if (!textMateReady) return
        ThemeRegistry.getInstance()
            .setTheme(if (isDark) "material-dark" else "material-light")
    }
}

/**
 * Language for a file path. TextMate (vendored grammars) first,
 * JavaLanguage for .java as the zero-asset fallback, null = plain
 * text (EmptyLanguage). Scope names are the verified root scopes
 * of the vendored grammar files.
 */
fun languageForPath(path: String): Language? {
    val ext = path.substringAfterLast('.', "").lowercase()
    if (SoraSetup.textMateReady) {
        val scope = when (ext) {
            "kt", "kts" -> "source.kotlin"
            "java" -> "source.java"
            "js", "mjs", "cjs" -> "source.js"
            "ts", "tsx" -> "source.ts"
            "html", "htm" -> "text.html.basic"
            "css" -> "source.css"
            "xml" -> "text.xml"
            "json", "json5" -> "source.json"
            "py" -> "source.python"
            "md", "markdown" -> "text.html.markdown"
            "sh", "bash", "zsh" -> "source.shell"
            "c", "h" -> "source.c"
            "cpp", "cc", "cxx", "hpp" -> "source.cpp"
            "yml", "yaml" -> "source.yaml"
            else -> null
        }
        if (scope != null) return TextMateLanguage.create(scope, true)
    }
    if (ext == "java") return JavaLanguage()
    return null
}

/** EditorColorScheme's (Boolean) constructor is protected in 0.24.4, so a dark
 * scheme needs a tiny subclass. The public no-arg constructor is light. */
private class DarkEditorColorScheme : EditorColorScheme(true)

/**
 * Builds a sora color scheme from the *current* Material 3
 * ColorScheme, so dynamic color, the chosen seed colour and AMOLED
 * black all flow through. [isDark] must be the app's effective
 * dark mode. Token colors come from the VS Code theme JSON on the
 * TextMate path; the chrome keys below are overridden live from
 * Material roles either way.
 */
fun buildSoraScheme(colors: ColorScheme, isDark: Boolean): EditorColorScheme {
    val useTextMate = SoraSetup.textMateReady
    val scheme: EditorColorScheme = if (useTextMate) {
        SoraSetup.selectTheme(isDark)
        TextMateColorScheme.create(ThemeRegistry.getInstance())
    } else {
        if (isDark) DarkEditorColorScheme() else EditorColorScheme()
    }
    fun c(color: Color) = color.toArgb()
    scheme.setColor(EditorColorScheme.WHOLE_BACKGROUND, c(colors.background))
    scheme.setColor(EditorColorScheme.TEXT_NORMAL, c(colors.onSurface))
    scheme.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, c(colors.surfaceContainerLowest))
    scheme.setColor(EditorColorScheme.LINE_NUMBER, c(colors.onSurfaceVariant))
    scheme.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, c(colors.primary))
    scheme.setColor(EditorColorScheme.LINE_DIVIDER, c(colors.outlineVariant))
    scheme.setColor(
        EditorColorScheme.CURRENT_LINE,
        c(colors.primary.copy(alpha = if (isDark) 0.12f else 0.07f))
    )
    scheme.setColor(EditorColorScheme.SELECTION_INSERT, c(colors.primary))
    scheme.setColor(
        EditorColorScheme.SELECTED_TEXT_BACKGROUND,
        c(colors.primary.copy(alpha = if (isDark) 0.35f else 0.25f))
    )
    scheme.setColor(EditorColorScheme.TEXT_SELECTED, c(colors.onSurface))
    scheme.setColor(EditorColorScheme.SCROLL_BAR_THUMB, c(colors.outline))
    scheme.setColor(EditorColorScheme.SCROLL_BAR_TRACK, c(Color.Transparent))
    scheme.setColor(EditorColorScheme.BLOCK_LINE, c(colors.outlineVariant))
    scheme.setColor(EditorColorScheme.BLOCK_LINE_CURRENT, c(colors.primary))
    scheme.setColor(EditorColorScheme.SIDE_BLOCK_LINE, c(colors.outlineVariant))
    scheme.setColor(EditorColorScheme.MATCHED_TEXT_BACKGROUND, c(colors.tertiaryContainer))
    scheme.setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, c(colors.surfaceContainerHigh))
    scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, c(colors.onSurface))
    scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, c(colors.onSurfaceVariant))
    scheme.setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, c(colors.primaryContainer))
    scheme.setColor(EditorColorScheme.COMPLETION_WND_TEXT_MATCHED, c(colors.primary))
    scheme.setColor(EditorColorScheme.UNDERLINE, c(colors.error))
    scheme.setColor(EditorColorScheme.NON_PRINTABLE_CHAR, c(colors.onSurfaceVariant.copy(alpha = 0.5f)))
    scheme.setColor(EditorColorScheme.PROBLEM_ERROR, c(colors.error))
    scheme.setColor(EditorColorScheme.PROBLEM_WARNING, c(colors.tertiary))
    scheme.setColor(EditorColorScheme.PROBLEM_TYPO, c(colors.error))
    scheme.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, c(colors.primary))
    scheme.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_BACKGROUND, c(colors.primary.copy(alpha = 0.12f)))
    scheme.setColor(EditorColorScheme.TEXT_ACTION_WINDOW_BACKGROUND, c(colors.surfaceContainerHigh))
    scheme.setColor(EditorColorScheme.TEXT_ACTION_WINDOW_ICON_COLOR, c(colors.onSurfaceVariant))
    if (!useTextMate) {
        // Token colors only apply on the plain-scheme path (JavaLanguage).
        scheme.setColor(EditorColorScheme.KEYWORD, c(colors.primary))
        scheme.setColor(EditorColorScheme.COMMENT, c(colors.onSurfaceVariant))
        scheme.setColor(EditorColorScheme.LITERAL, c(colors.tertiary))
        scheme.setColor(EditorColorScheme.OPERATOR, c(colors.onSurface))
        scheme.setColor(EditorColorScheme.IDENTIFIER_NAME, c(colors.onSurface))
        scheme.setColor(EditorColorScheme.IDENTIFIER_VAR, c(colors.onSurface))
        scheme.setColor(EditorColorScheme.FUNCTION_NAME, c(colors.primary))
        scheme.setColor(EditorColorScheme.ANNOTATION, c(colors.secondary))
        scheme.setColor(EditorColorScheme.ATTRIBUTE_NAME, c(colors.secondary))
        scheme.setColor(EditorColorScheme.ATTRIBUTE_VALUE, c(colors.tertiary))
        scheme.setColor(EditorColorScheme.HTML_TAG, c(colors.primary))
    }
    return scheme
}
