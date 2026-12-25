package com.example.ntuschedule.portal

import android.content.Context
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.core.view.doOnLayout

/** Compose can measure a WRAP_CONTENT WebView as full screen while Chromium
 * still reports a zero-height viewport to the university's 100vh / 100% MFA page. */
internal class PortalViewport(context: Context) : FrameLayout(context) {
    val browser = WebView(context)
    private var released = false

    init {
        layoutParams = LayoutParams(MATCH_PARENT, MATCH_PARENT)
        addView(browser, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    fun whenReady(load: (WebView) -> Unit) {
        browser.doOnLayout { if (!released) load(browser) }
    }

    fun release() {
        released = true
        removeView(browser)
        browser.destroy()
    }
}
