package com.johancarrion.core

import android.net.Uri
import android.webkit.WebView
import org.json.JSONObject

/** Aplica el ajuste de lectura de MiMo Studio al documento principal. */
class MimoResponseLayout(private val web: WebView) {
    private val script by lazy {
        val css = web.resources.openRawResource(R.raw.mimo_response_layout)
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        val scroll = web.resources.openRawResource(R.raw.mimo_scroll_guard)
            .bufferedReader(Charsets.UTF_8).use { it.readText() }
        """
            (() => {
                if (window !== top || location.origin !== "$ORIGIN") return;
                function apply() {
                    const existing = document.getElementById("mimo-android-layout");
                    if (location.pathname !== "/studio" && !location.pathname.startsWith("/studio/")) {
                        if (existing) existing.remove();
                        return;
                    }
                    if (!document.head || existing) return;
                    const style = document.createElement("style");
                    style.id = "mimo-android-layout";
                    style.textContent = ${JSONObject.quote(css)};
                    document.head.appendChild(style);
                    if (!window.__mimoAndroidScrollGuard) {
                        window.__mimoAndroidScrollGuard = true;
                        (${scroll})();
                    }
                }
                if (document.head) apply();
                else document.addEventListener("DOMContentLoaded", apply, { once: true });
            })()
        """.trimIndent()
    }

    fun apply(url: String?) {
        val page = Uri.parse(url ?: return)
        if (page.scheme == "https" && page.host.equals("mimo.mi.com", ignoreCase = true) &&
            (page.port == -1 || page.port == 443)
        ) {
            web.evaluateJavascript(script, null)
        }
    }

    private companion object {
        const val ORIGIN = "https://mimo.mi.com"
    }
}
