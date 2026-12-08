package com.zeronmodz.githubtools.ui

import android.content.Context
import io.github.rosemoe.sora.lang.Language
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.zeronmodz.githubtools.ui.theme.editorTokenPalette
import com.zeronmodz.githubtools.ui.theme.tonalColorScheme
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

    /** Emits true once TextMate init finished with at least one
        grammar loaded. Editors collect this and re-apply their
        language if they opened before init finished (v1.2 opened
        files in the first seconds with only the fallback). */
    private val _readyFlow = MutableStateFlow(false)
    // Read-only view of _readyFlow. (asStateFlow() did not resolve
    // in this build's coroutines setup, so expose it directly —
    // a MutableStateFlow IS a StateFlow.)
    val readyFlow: StateFlow<Boolean>
        get() = _readyFlow

    /** (language name, asset path, verified root scope). Grammars
        are vendored from VS Code core (microsoft/vscode, MIT) and
        fwcd/vscode-kotlin (MIT) — see assets/textmate/README.md. */
    val GRAMMARS = listOf(
        Triple("kotlin", "textmate/kotlin/syntaxes/kotlin.tmLanguage.json", "source.kotlin"),
        Triple("java", "textmate/java/syntaxes/java.tmLanguage.json", "source.java"),
        Triple("javascript", "textmate/javascript/syntaxes/JavaScript.tmLanguage.json", "source.js"),
        Triple("typescript", "textmate/typescript/syntaxes/TypeScript.tmLanguage.json", "source.ts"),
        Triple("html", "textmate/html/syntaxes/html.tmLanguage.json", "text.html.basic"),
        Triple("css", "textmate/css/syntaxes/css.tmLanguage.json", "source.css"),
        Triple("xml", "textmate/xml/syntaxes/xml.tmLanguage.json", "text.xml"),
        Triple("json", "textmate/json/syntaxes/JSON.tmLanguage.json", "source.json"),
        Triple("python", "textmate/python/syntaxes/MagicPython.tmLanguage.json", "source.python"),
        Triple("markdown", "textmate/markdown/syntaxes/markdown.tmLanguage.json", "text.html.markdown"),
        Triple("shell", "textmate/shell/syntaxes/shell-unix-bash.tmLanguage.json", "source.shell"),
        Triple("c", "textmate/c/syntaxes/c.tmLanguage.json", "source.c"),
        Triple("cpp", "textmate/cpp/syntaxes/cpp.tmLanguage.json", "source.cpp"),
        Triple("yaml", "textmate/yaml/syntaxes/yaml.tmLanguage.json", "source.yaml"),
        // A-to-Z (v1.3): VS Code core grammars, scope names read
        // from the files themselves (2026-12-08).
        Triple("bat", "textmate/bat/syntaxes/batchfile.tmLanguage.json", "source.batchfile"),
        Triple("clojure", "textmate/clojure/syntaxes/clojure.tmLanguage.json", "source.clojure"),
        Triple("coffeescript", "textmate/coffeescript/syntaxes/coffeescript.tmLanguage.json", "source.coffee"),
        Triple("csharp", "textmate/csharp/syntaxes/csharp.tmLanguage.json", "source.cs"),
        Triple("diff", "textmate/diff/syntaxes/diff.tmLanguage.json", "source.diff"),
        Triple("dockerfile", "textmate/dockerfile/syntaxes/docker.tmLanguage.json", "source.dockerfile"),
        Triple("fsharp", "textmate/fsharp/syntaxes/fsharp.tmLanguage.json", "source.fsharp"),
        Triple("go", "textmate/go/syntaxes/go.tmLanguage.json", "source.go"),
        Triple("groovy", "textmate/groovy/syntaxes/groovy.tmLanguage.json", "source.groovy"),
        Triple("handlebars", "textmate/handlebars/syntaxes/Handlebars.tmLanguage.json", "text.html.handlebars"),
        Triple("ini", "textmate/ini/syntaxes/ini.tmLanguage.json", "source.ini"),
        Triple("jsx", "textmate/jsx/syntaxes/JavaScriptReact.tmLanguage.json", "source.js.jsx"),
        Triple("jsonc", "textmate/jsonc/syntaxes/JSONC.tmLanguage.json", "source.json.comments"),
        Triple("julia", "textmate/julia/syntaxes/julia.tmLanguage.json", "source.julia"),
        Triple("latex", "textmate/latex/syntaxes/LaTeX.tmLanguage.json", "text.tex.latex"),
        Triple("less", "textmate/less/syntaxes/less.tmLanguage.json", "source.css.less"),
        Triple("log", "textmate/log/syntaxes/log.tmLanguage.json", "text.log"),
        Triple("lua", "textmate/lua/syntaxes/lua.tmLanguage.json", "source.lua"),
        Triple("makefile", "textmate/makefile/syntaxes/make.tmLanguage.json", "source.makefile"),
        Triple("objective-c", "textmate/objective-c/syntaxes/objective-c.tmLanguage.json", "source.objc"),
        Triple("perl", "textmate/perl/syntaxes/perl.tmLanguage.json", "source.perl"),
        Triple("php", "textmate/php/syntaxes/php.tmLanguage.json", "source.php"),
        Triple("powershell", "textmate/powershell/syntaxes/powershell.tmLanguage.json", "source.powershell"),
        Triple("pug", "textmate/pug/syntaxes/pug.tmLanguage.json", "text.pug"),
        Triple("r", "textmate/r/syntaxes/r.tmLanguage.json", "source.r"),
        Triple("ruby", "textmate/ruby/syntaxes/ruby.tmLanguage.json", "source.ruby"),
        Triple("rust", "textmate/rust/syntaxes/rust.tmLanguage.json", "source.rust"),
        Triple("scss", "textmate/scss/syntaxes/scss.tmLanguage.json", "source.css.scss"),
        Triple("shaderlab", "textmate/shaderlab/syntaxes/shaderlab.tmLanguage.json", "source.shaderlab"),
        Triple("sql", "textmate/sql/syntaxes/sql.tmLanguage.json", "source.sql"),
        Triple("swift", "textmate/swift/syntaxes/swift.tmLanguage.json", "source.swift"),
        Triple("tsx", "textmate/tsx/syntaxes/TypeScriptReact.tmLanguage.json", "source.tsx"),
        Triple("vb", "textmate/vb/syntaxes/asp-vb-net.tmLanguage.json", "source.asp.vb.net"),
        // Community grammars (v1.4): scope names read from the
        // files themselves (2026-12-08). See assets/textmate/README.md.
        Triple("assembly", "textmate/assembly/syntaxes/asm.tmLanguage.json", "source.x86asm-intel"),
        Triple("cmake", "textmate/cmake/syntaxes/CMake.tmLanguage.json", "source.cmake"),
        Triple("crystal", "textmate/crystal/syntaxes/crystal.json", "source.crystal"),
        Triple("cython", "textmate/cython/syntaxes/Cython.tmLanguage.json", "source.cython"),
        Triple("dart", "textmate/dart/syntaxes/dart.json", "source.dart"),
        Triple("elixir", "textmate/elixir/syntaxes/elixir.json", "source.elixir"),
        Triple("elm", "textmate/elm/syntaxes/elm-syntax.json", "source.elm"),
        Triple("erlang", "textmate/erlang/syntaxes/erlang.tmLanguage.json", "source.erlang"),
        Triple("graphql", "textmate/graphql/syntaxes/graphql.json", "source.graphql"),
        Triple("haskell", "textmate/haskell/syntaxes/Haskell.tmLanguage.json", "source.haskell"),
        Triple("hcl", "textmate/terraform/syntaxes/hcl.tmGrammar.json", "source.hcl"),
        Triple("nginx", "textmate/nginx/syntaxes/nginx.tmLanguage.json", "source.nginx"),
        Triple("nim", "textmate/nim/syntaxes/nim.json", "source.nim"),
        Triple("ocaml", "textmate/ocaml/syntaxes/ocaml.json", "source.ocaml"),
        Triple("proto", "textmate/proto/syntaxes/proto3.tmLanguage.json", "source.proto"),
        Triple("scala", "textmate/scala/syntaxes/Scala.tmLanguage.json", "source.scala"),
        Triple("solidity", "textmate/solidity/syntaxes/solidity.json", "source.solidity"),
        Triple("terraform", "textmate/terraform/syntaxes/terraform.tmGrammar.json", "source.hcl.terraform"),
        Triple("toml", "textmate/toml/syntaxes/toml.tmLanguage.json", "source.toml"),
        Triple("vue", "textmate/vue/syntaxes/vue.tmLanguage.json", "source.vue"),
        Triple("zig", "textmate/zig/syntaxes/zig.tmLanguage.json", "source.zig")
    )

    /** Guard for theme-registry access: init() and reloadTheme()
        both load themes into the same ThemeRegistry, and they run on
        different background threads (MainActivity starts both). A
        concurrent loadTheme could leave the registry half-loaded, so
        all theme loads go through this lock. */
    private val themeLock = Any()

    /** Seed reloadTheme() was asked for before init() finished — it
        is applied at the end of init() instead of racing it. */
    private var pendingSeed: Long? = null

    fun init(context: Context) {
        if (textMateReady) return
        // One bad grammar or theme must never kill ALL highlighting
        // (v1.1/v1.2 loaded everything in one call, so a single
        // failure left textMateReady=false and only Java — the
        // built-in JavaLanguage fallback — showed colors). Load
        // every item on its own, and keep whatever loaded.
        try {
            FileProviderRegistry.getInstance().addFileProvider(
                AssetsFileResolver(context.assets)
            )
        } catch (t: Throwable) {
            _readyFlow.value = false
            return
        }
        synchronized(themeLock) {
            loadThemeSafe("material-light", isDark = false)
            loadThemeSafe("material-dark", isDark = true)
        }
        var loaded = 0
        for ((name, path, scope) in GRAMMARS) {
            if (loadGrammarSafe(name, path, scope)) loaded++
        }
        textMateReady = loaded > 0
        _readyFlow.value = textMateReady
        // A theme reload asked for during init: apply it now that
        // the static themes are in place (it replaces them with the
        // seed-generated ones).
        val seed = synchronized(themeLock) { pendingSeed.also { pendingSeed = null } }
        if (seed != null) reloadTheme(seed)
    }

    private fun loadThemeSafe(name: String, isDark: Boolean) {
        try {
            loadTheme(name, isDark)
        } catch (_: Throwable) {
        }
    }

    /** Loads one grammar. Returns false (and only disables that
        language) if this grammar fails to parse. */
    private fun loadGrammarSafe(name: String, grammarPath: String, scope: String): Boolean {
        return try {
            GrammarRegistry.getInstance().loadGrammars(languages {
                language(name) {
                    grammar = grammarPath
                    scopeName = scope
                }
            })
            true
        } catch (_: Throwable) {
            false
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

    /** Seed the dynamic theme was last generated from (skip re-parsing). */
    private var lastReloadSeed: Long? = null

    /**
     * Rebuild the TextMate themes from the app's seed colour and load
     * them into the registry (replacing the static material-light /
     * material-dark JSONs). TextMate token colours come ONLY from the
     * theme JSON (tm4e, types >= 255) — setColor() on EditorColorScheme
     * IDs cannot change them — so this is the mechanism that makes
     * code colours follow the theme, including a custom wallpaper
     * theme. The token palette gives every token type its own hue
     * (tag, attribute-name and string are all different, like the
     * reference editor). Safe to call repeatedly: it no-ops when the
     * seed has not changed. Call on a background thread.
     */
    fun reloadTheme(seedArgb: Long) {
        if (lastReloadSeed == seedArgb) return
        // Never race init(): if the static themes are not in yet,
        // remember the seed and let init() apply it when it finishes
        // — otherwise a half-loaded registry can leave the editor
        // with no token colours at all (v1.4 XML showed plain text).
        if (!textMateReady) {
            synchronized(themeLock) { pendingSeed = seedArgb }
            return
        }
        try {
            val registry = ThemeRegistry.getInstance()
            synchronized(themeLock) {
                for ((name, isDark) in listOf("material-light" to false, "material-dark" to true)) {
                    val json = buildThemeJson(isDark, seedArgb)
                    val stream = java.io.ByteArrayInputStream(
                        json.toByteArray(StandardCharsets.UTF_8)
                    )
                    registry.loadTheme(
                        ThemeModel(
                            IThemeSource.fromInputStream(stream, "textmate/$name.json", StandardCharsets.UTF_8),
                            name
                        ).apply { this.isDark = isDark }
                    )
                }
            }
            lastReloadSeed = seedArgb
        } catch (_: Throwable) {
            // Static JSON themes (loaded in init) stay in place.
        }
    }

    /** Build a VS Code theme JSON from the seed colour: the `colors`
        map (editor chrome) from the tonal scheme, the `tokenColors`
        from the distinct-hue editor token palette. */
    private fun buildThemeJson(isDark: Boolean, seedArgb: Long): String {
        val scheme = tonalColorScheme(seedArgb, isDark)
        val palette = editorTokenPalette(seedArgb, isDark)
        fun hex(color: androidx.compose.ui.graphics.Color, alpha: String = ""): String {
            val base = String.format("#%06X", 0xFFFFFF and color.toArgb())
            return base + alpha
        }
        val colors = org.json.JSONObject()
            .put("editor.background", hex(scheme.surface))
            .put("editor.foreground", hex(scheme.onSurface))
            .put("editor.invisibles", hex(scheme.onSurfaceVariant, "80"))
            .put("editor.lineHighlightBackground", hex(scheme.primary, "12"))
            .put("editor.selectionBackground", hex(scheme.primary, "40"))
            .put("editorCursor.foreground", hex(scheme.primary))
            .put("editorLineNumber.foreground", hex(scheme.onSurfaceVariant))
            .put("editorLineNumber.activeForeground", hex(scheme.primary))
        fun rule(scope: String, color: String, fontStyle: String? = null): org.json.JSONObject {
            val settings = org.json.JSONObject().put("foreground", color)
            if (fontStyle != null) settings.put("fontStyle", fontStyle)
            return org.json.JSONObject().put("scope", scope).put("settings", settings)
        }
        val tokenColors = org.json.JSONArray()
            .put(rule("keyword, storage, storage.type, storage.modifier, keyword.control, keyword.operator", palette.keyword))
            .put(rule("comment, comment.line, comment.block", palette.comment, "italic"))
            .put(rule("string, string.quoted, string.template, string.quoted.double, string.quoted.single", palette.string))
            .put(rule("constant.numeric, constant.language, constant.character, constant.other", palette.number))
            .put(rule("entity.name.function, support.function, meta.function-call", palette.function))
            .put(rule("entity.name.type, entity.name.class, support.type, support.class, entity.name.namespace, entity.name.struct, entity.name.enum", palette.type))
            .put(rule("variable, variable.parameter, variable.other, support.variable, variable.language", palette.variable))
            .put(rule("entity.name.tag, markup.heading, entity.name.section", palette.tag))
            .put(rule("entity.other.attribute-name, entity.other.attribute-name.html", palette.attributeName))
            .put(rule("punctuation, punctuation.definition, punctuation.separator, punctuation.terminator", palette.punctuation))
            .put(rule("string.regexp, string.regexp.character-class", palette.string))
            .put(rule("markup.bold", palette.variable, "bold"))
            .put(rule("markup.italic", palette.variable, "italic"))
            .put(rule("markup.inserted, markup.changed", palette.string))
            .put(rule("markup.deleted, invalid, invalid.illegal, invalid.deprecated", palette.error))
            .put(rule("meta.preprocessor, keyword.preprocessor, entity.name.preprocessor", palette.preprocessor))
            .put(rule("support.constant, variable.other.constant", palette.number))
        return org.json.JSONObject()
            .put("name", if (isDark) "material-dark" else "material-light")
            .put("type", if (isDark) "dark" else "light")
            .put("colors", colors)
            .put("tokenColors", tokenColors)
            .toString()
    }
}

/**
 * Language for a file path. TextMate (vendored grammars) first,
 * JavaLanguage for .java as the zero-asset fallback, null = plain
 * text (EmptyLanguage). Scope names are the verified root scopes
 * of the vendored grammar files.
 */
fun languageForPath(path: String): Language? {
    val fileName = path.substringAfterLast('/').lowercase()
    val ext = path.substringAfterLast('.', "").lowercase()
    if (SoraSetup.textMateReady) {
        // Files with no extension but a known name.
        val scopeByName = when (fileName) {
            "dockerfile" -> "source.dockerfile"
            "makefile", "gnumakefile" -> "source.makefile"
            "gemfile", "rakefile" -> "source.ruby"
            "cmakelists.txt" -> "source.cmake"
            "nginx.conf" -> "source.nginx"
            else -> null
        }
        val scope = scopeByName ?: when (ext) {
            "kt", "kts" -> "source.kotlin"
            "java" -> "source.java"
            "js", "mjs", "cjs" -> "source.js"
            "jsx" -> "source.js.jsx"
            "ts" -> "source.ts"
            "tsx" -> "source.tsx"
            "html", "htm" -> "text.html.basic"
            "css" -> "source.css"
            "scss" -> "source.css.scss"
            "less" -> "source.css.less"
            "xml" -> "text.xml"
            "json", "json5" -> "source.json"
            "jsonc" -> "source.json.comments"
            "py" -> "source.python"
            "md", "markdown" -> "text.html.markdown"
            "sh", "bash", "zsh" -> "source.shell"
            "c", "h" -> "source.c"
            "cpp", "cc", "cxx", "hpp" -> "source.cpp"
            "yml", "yaml" -> "source.yaml"
            "bat", "cmd" -> "source.batchfile"
            "clj", "cljs", "edn" -> "source.clojure"
            "coffee" -> "source.coffee"
            "cs" -> "source.cs"
            "diff", "patch" -> "source.diff"
            "fs", "fsx", "fsi" -> "source.fsharp"
            "go" -> "source.go"
            "groovy", "gradle" -> "source.groovy"
            "hbs", "handlebars" -> "text.html.handlebars"
            "ini", "cfg", "conf" -> "source.ini"
            "jl" -> "source.julia"
            "tex", "latex", "sty" -> "text.tex.latex"
            "log" -> "text.log"
            "lua" -> "source.lua"
            "mk", "make" -> "source.makefile"
            "m", "mm" -> "source.objc"
            "pl", "pm" -> "source.perl"
            "php" -> "source.php"
            "ps1", "psm1" -> "source.powershell"
            "pug", "jade" -> "text.pug"
            "r" -> "source.r"
            "rb", "rake" -> "source.ruby"
            "rs" -> "source.rust"
            "shader", "cginc" -> "source.shaderlab"
            "sql" -> "source.sql"
            "swift" -> "source.swift"
            "vb", "bas" -> "source.asp.vb.net"
            "asm", "s" -> "source.x86asm-intel"
            "cmake" -> "source.cmake"
            "cr", "ecr" -> "source.crystal"
            "pyx", "pxd", "pxi" -> "source.cython"
            "dart" -> "source.dart"
            "ex", "exs", "eex", "heex" -> "source.elixir"
            "elm" -> "source.elm"
            "erl", "hrl" -> "source.erlang"
            "graphql", "gql" -> "source.graphql"
            "hs", "lhs" -> "source.haskell"
            "hcl" -> "source.hcl"
            "nim", "nims", "nimble" -> "source.nim"
            "ml", "mli" -> "source.ocaml"
            "proto" -> "source.proto"
            "scala", "sc", "sbt" -> "source.scala"
            "sol" -> "source.solidity"
            "tf", "tfvars" -> "source.hcl.terraform"
            "toml" -> "source.toml"
            "vue" -> "source.vue"
            "zig" -> "source.zig"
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
        // TextMate tokens get theirs from the dynamic theme JSON
        // (SoraSetup.reloadTheme) — setColor() cannot change them.
        scheme.setColor(EditorColorScheme.KEYWORD, c(colors.primary))
        scheme.setColor(EditorColorScheme.COMMENT, c(colors.onSurfaceVariant))
        scheme.setColor(EditorColorScheme.LITERAL, c(colors.tertiary))
        scheme.setColor(EditorColorScheme.OPERATOR, c(colors.onSurface))
        scheme.setColor(EditorColorScheme.IDENTIFIER_NAME, c(colors.onSurface))
        scheme.setColor(EditorColorScheme.IDENTIFIER_VAR, c(colors.onSurface))
        scheme.setColor(EditorColorScheme.FUNCTION_NAME, c(colors.secondary))
        scheme.setColor(EditorColorScheme.ANNOTATION, c(colors.secondary))
        scheme.setColor(EditorColorScheme.ATTRIBUTE_NAME, c(colors.secondary))
        scheme.setColor(EditorColorScheme.ATTRIBUTE_VALUE, c(colors.tertiary))
        scheme.setColor(EditorColorScheme.HTML_TAG, c(colors.primary))
    }
    return scheme
}
