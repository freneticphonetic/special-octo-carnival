package com.alex.storyshelf

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.roundToInt

/** Device smoke for platform-visible labels, headlined content, and touch bounds. */
class AccessibilitySmoke : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        val result = Bundle()
        try {
            val context = targetContext
            startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val import = awaitNode("Import book")
            requireTouchSize(import)
            val menu = awaitNode("Library options")
            check(requireTouchSize(menu).performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Cannot open options" }
            val settings = awaitNode("Settings")
            val control = requireTouchSize(settings)
            check(control.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { "Cannot invoke Settings" }
            awaitNode("Reading and listening defaults")
            result.putString("stream", "\nStoryShelf platform accessibility smoke passed.\n")
            finish(Activity.RESULT_OK, result)
        } catch (t: Throwable) {
            result.putString("stream", "\nStoryShelf accessibility smoke failed: ${t.message}\n")
            finish(Activity.RESULT_CANCELED, result)
        }
    }

    private fun awaitNode(label: String): AccessibilityNodeInfo {
        val expires = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < expires) {
            val automation = uiAutomation
            val root = automation.rootInActiveWindow
            val match = root?.findAccessibilityNodeInfosByText(label)?.firstOrNull {
                it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.toString() == label)
            }
            if (match != null) return match
            SystemClock.sleep(100)
        }
        error("Missing platform accessibility label: $label")
    }

    private fun requireTouchSize(node: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var actionable = node
        while (!actionable.isClickable) actionable = actionable.parent ?: error("Control has no click action")
        val bounds = Rect()
        actionable.getBoundsInScreen(bounds)
        val minimum = (48 * targetContext.resources.displayMetrics.density).roundToInt()
        check(bounds.width() >= minimum && bounds.height() >= minimum) { "Target smaller than 48 dp: $bounds" }
        return actionable
    }
}
