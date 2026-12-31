package moe.shizuku.manager.widget

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.max

/**
 * Hosts the Home/Terminal pages and turns a horizontal drag above the bottom navigation into a
 * tab change. Vertical scrolling and other child gestures keep working because the container only
 * intercepts after the drag is clearly horizontal.
 */
class SwipeTabContainer @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var onSwipeLeft: (() -> Boolean)? = null
    var onSwipeRight: (() -> Boolean)? = null

    private val swipeThreshold = max(
        ViewConfiguration.get(context).scaledTouchSlop * 2f,
        48f * resources.displayMetrics.density
    )

    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var swiped = false

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || event.pointerCount > 1) {
            tracking = false
            return false
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                tracking = true
                swiped = false
            }
            MotionEvent.ACTION_MOVE -> if (tracking && !swiped) {
                val dx = event.x - downX
                val dy = event.y - downY
                if (abs(dx) >= swipeThreshold && abs(dx) > abs(dy) * 1.4f) {
                    val handled = if (dx < 0f) {
                        onSwipeLeft?.invoke() == true
                    } else {
                        onSwipeRight?.invoke() == true
                    }
                    if (handled) {
                        swiped = true
                        tracking = false
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> tracking = false
        }

        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            tracking = false
            swiped = false
        }
        return true
    }
}
