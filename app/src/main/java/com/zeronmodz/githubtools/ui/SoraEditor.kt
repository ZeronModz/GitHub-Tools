package com.zeronmodz.githubtools.ui

import android.graphics.Typeface
import android.view.ViewGroup
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.zeronmodz.githubtools.data.ThemeMode
import io.github.rosemoe.sora.widget.CodeEditor

/** The app's effective dark mode, from the user's theme setting. */
@Composable
fun effectiveDark(themeMode: ThemeMode): Boolean {
    val systemDark = isSystemInDarkTheme()
    return when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.SYSTEM -> systemDark
    }
}

/**
 * Sora-based code editor. [onEditorReady] hands the live CodeEditor
 * to the caller so the screen can read `editor.text.toString()` on
 * save and call `editor.undo()` / `editor.redo()`.
 *
 * Text is set only when the opened file changes, or when the file
 * finishes loading into an editor that is still empty (late load)
 * — never on plain recomposition and never over the user's typing.
 */
@Composable
fun SoraCodeEditor(
    filePath: String,
    initialText: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onEditorReady: (CodeEditor) -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    // `ready` is a remember key on purpose (v1.5 fix): if the editor
    // opens before TextMate init finishes, buildSoraScheme makes a
    // PLAIN scheme, and a TextMate language on a plain scheme shows
    // no token colours at all (v1.4 XML was plain text). Rebuilding
    // the scheme when init lands swaps in the TextMate scheme, and
    // the update block below re-applies the language with it.
    val ready by SoraSetup.readyFlow.collectAsState()
    val scheme = remember(colors, isDark, ready) { buildSoraScheme(colors, isDark) }
    // If the editor opened before TextMate init finished, it got the
    // fallback language — re-apply the real one when init lands.
    var textMateApplied by remember(filePath) { mutableStateOf(SoraSetup.textMateReady) }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            CodeEditor(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                typefaceText = Typeface.MONOSPACE
                setTextSize(14f)
                setTabWidth(4)
                setWordwrap(false)
                setLineNumberEnabled(true)
                setPinLineNumber(false)
                setEditable(true)
                setColorScheme(scheme)
                setEditorLanguage(languageForPath(filePath))
                setText(initialText)
                setSelection(0, 0)
                tag = filePath
                onEditorReady(this)
            }
        },
        update = { editor ->
            editor.setColorScheme(scheme)
            if (ready && !textMateApplied) {
                editor.setEditorLanguage(languageForPath(filePath))
                textMateApplied = true
            }
            val loadedText = editor.text.toString()
            if (editor.tag != filePath) {
                // A different file was opened.
                editor.setEditorLanguage(languageForPath(filePath))
                editor.setText(initialText)
                editor.setSelection(0, 0)
                editor.tag = filePath
            } else if (loadedText.isEmpty() && initialText.isNotEmpty()) {
                // The file finished loading after the editor opened.
                editor.setText(initialText)
                editor.setSelection(0, 0)
            }
        },
        onRelease = { it.release() } // mandatory — releases threads/resources
    )
}

/**
 * Read-only code previewer — the same editor, locked down.
 * Scrolling and text selection (copy) still work; no typing.
 */
@Composable
fun SoraCodePreviewer(
    filePath: String,
    text: String,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    // `ready` is a remember key on purpose (v1.5 fix) — see
    // SoraCodeEditor above: the scheme must rebuild into a
    // TextMate scheme when init lands, or the previewer stays plain.
    val ready by SoraSetup.readyFlow.collectAsState()
    val scheme = remember(colors, isDark, ready) { buildSoraScheme(colors, isDark) }
    // Same as the editor: re-apply the real language if the
    // previewer opened before TextMate init finished.
    var textMateApplied by remember(filePath) { mutableStateOf(SoraSetup.textMateReady) }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            CodeEditor(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                typefaceText = Typeface.MONOSPACE
                setTextSize(14f)
                setTabWidth(4)
                setWordwrap(false)
                setLineNumberEnabled(true)
                setPinLineNumber(false)
                setEditable(false)
                setColorScheme(scheme)
                setEditorLanguage(languageForPath(filePath))
                setText(text)
                setSelection(0, 0)
                tag = filePath
            }
        },
        update = { editor ->
            editor.setColorScheme(scheme)
            if (ready && !textMateApplied) {
                editor.setEditorLanguage(languageForPath(filePath))
                textMateApplied = true
            }
            if (editor.tag != filePath) {
                editor.setEditorLanguage(languageForPath(filePath))
                editor.setText(text)
                editor.setSelection(0, 0)
                editor.tag = filePath
            }
        },
        onRelease = { it.release() }
    )
}
