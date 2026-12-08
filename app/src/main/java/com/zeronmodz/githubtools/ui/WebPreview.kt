package com.zeronmodz.githubtools.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Rendered preview (WebView) for Markdown and HTML files.
 *
 * - Markdown: converted to HTML by [markdownToHtml] (GitHub-style,
 *   theme-coloured) and shown here.
 * - HTML: the file's own HTML, loaded live — scripts run, so a page
 *   preview behaves like the real page. [baseUrl] lets relative
 *   images/links resolve (the file's raw.githubusercontent.com
 *   directory).
 *
 * The WebView reloads only when the content hash changes, so typing
 * in the editor does not reload the preview on every keystroke.
 */
@Composable
fun WebPreview(
    html: String,
    baseUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val contentHash = remember(html) { html.hashCode() }
    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                webViewClient = WebViewClient()
            }
        },
        update = { webView ->
            if (webView.tag != contentHash) {
                webView.tag = contentHash
                webView.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
            }
        },
        onRelease = { it.destroy() }
    )
}

/** Rendered Markdown preview (theme-coloured). */
@Composable
fun MarkdownPreview(
    markdown: String,
    isDark: Boolean,
    colors: ColorScheme,
    modifier: Modifier = Modifier
) {
    val html = remember(markdown, isDark, colors) {
        markdownToHtml(markdown, isDark, colors)
    }
    WebPreview(html = html, modifier = modifier)
}
