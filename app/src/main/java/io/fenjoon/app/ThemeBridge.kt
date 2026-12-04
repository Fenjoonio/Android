package io.fenjoon.app

import android.app.Activity
import android.webkit.JavascriptInterface
import androidx.compose.ui.graphics.Color

internal data class WebTheme(val isDark: Boolean, val background: Color?)

internal class ThemeBridge(
    private val activity: Activity,
    private val onThemeChanged: (WebTheme) -> Unit
) {
    @JavascriptInterface
    fun setTheme(isDark: Boolean, cssBackground: String?) {
        val background = cssBackground
            ?.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) }
            ?.substring(1)
            ?.toInt(16)
            ?.let { Color(0xFF000000.toInt() or it) }
        activity.runOnUiThread { onThemeChanged(WebTheme(isDark, background)) }
    }
}
