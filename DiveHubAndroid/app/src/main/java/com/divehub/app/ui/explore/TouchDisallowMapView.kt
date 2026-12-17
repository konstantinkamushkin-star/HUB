package com.divehub.app.ui.explore

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import org.osmdroid.views.MapView

/**
 * MapView that tells scrollable parents (Compose verticalScroll, ModalBottomSheet)
 * not to steal vertical pans / pinches.
 */
class TouchDisallowMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MapView(context, attrs) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_MOVE,
            -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_POINTER_UP,
            MotionEvent.ACTION_CANCEL,
            -> parent?.requestDisallowInterceptTouchEvent(false)
        }
        return super.dispatchTouchEvent(ev)
    }
}
