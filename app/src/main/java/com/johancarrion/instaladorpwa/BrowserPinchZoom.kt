package com.johancarrion.instaladorpwa

import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.webkit.WebView
import com.johancarrion.core.PageZoom
import kotlin.math.roundToInt

internal fun enablePagePinchZoom(
    web: WebView,
    currentUrl: () -> String?,
    level: (String) -> Int,
    apply: (String, Int) -> Unit,
    save: (String, Int) -> Unit
) {
    web.settings.setSupportZoom(false)
    var multiTouch = false
    val detector = ScaleGestureDetector(web.context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        private var url: String? = null
        private var percent = 100f
        private var displayed = PageZoom.DEFAULT

        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            val site = currentUrl() ?: return false
            url = site
            displayed = level(site)
            percent = displayed.toFloat()
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val site = url ?: return false
            percent = (percent * detector.scaleFactor).coerceIn(50f, 200f)
            val next = percent.roundToInt()
            if (next != displayed) {
                displayed = next
                apply(site, next)
            }
            return true
        }

        override fun onScaleEnd(detector: ScaleGestureDetector) {
            url?.let { save(it, displayed) }
            url = null
        }
    }).apply { isQuickScaleEnabled = false }

    web.setOnTouchListener { view, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN) multiTouch = false
        if (!multiTouch && event.pointerCount > 1) {
            multiTouch = true
            MotionEvent.obtain(event).also {
                it.action = MotionEvent.ACTION_CANCEL
                view.onTouchEvent(it)
                it.recycle()
            }
        }
        detector.onTouchEvent(event)
        multiTouch
    }
}
