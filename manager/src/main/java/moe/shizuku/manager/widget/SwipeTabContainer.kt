package moe.shizuku.manager.widget

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import kotlin.math.abs
import kotlin.math.max

/**
 * Hosts the Home/Terminal pages and turns a horizontal drag over the content into a tab change.
 * Vertical scrolling and other child gestures keep working because the container only intercepts
 * after the drag is clearly horizontal.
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
        16f * resources.displayMetrics.density
    )

    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var swiped = false
    private var touchInHorizontalScroller = false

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
                touchInHorizontalScroller = isInHorizontalScroller(this, event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> if (!touchInHorizontalScroller && tracking && !swiped) {
                val dx = event.x - downX
                val dy = event.y - downY
                if (abs(dx) >= swipeThreshold && abs(dx) > abs(dy) * 1.2f) {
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
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                touchInHorizontalScroller = false
            }
        }

        return false
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        // Scrollable children (the Home card list and the terminal output) ask their parent not
        // to intercept once they start a vertical scroll. Keep receiving their moves so a clear
        // horizontal swipe can still switch tabs; horizontal children, such as the terminal mode
        // chips, retain their own horizontal scrolling.
        if (disallowIntercept && !touchInHorizontalScroller) {
            return
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            tracking = false
            swiped = false
            touchInHorizontalScroller = false
        }
        return true
    }

    private fun isInHorizontalScroller(parent: ViewGroup, x: Float, y: Float): Boolean {
        for (i in parent.childCount - 1 downTo 0) {
            val child = parent.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue

            val childX = x + parent.scrollX - child.left
            val childY = y + parent.scrollY - child.top
            if (childX < 0f || childY < 0f || childX >= child.width || childY >= child.height) {
                continue
            }

            if (child is HorizontalScrollView &&
                (child.canScrollHorizontally(-1) || child.canScrollHorizontally(1))
            ) {
                return true
            }
            if (child is ViewGroup && isInHorizontalScroller(child, childX, childY)) {
                return true
            }
        }
        return false
    }
}
