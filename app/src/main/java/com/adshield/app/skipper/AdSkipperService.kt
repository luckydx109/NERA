package com.adshield.app.skipper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Opt-in helper for the YouTube apps: presses "Skip" as soon as it appears and keeps the sound
 * off while an advert is on screen.
 *
 * Privacy: Android only sends this service events from the packages listed in
 * res/xml/ad_skipper_service.xml, and it looks for nothing but the skip button and ad markers.
 * Nothing it sees is stored or sent anywhere.
 */
class AdSkipperService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val inspectTask = Runnable { inspect() }
    private var checkQueued = false
    private var muting = false
    private var cleanChecks = 0
    private var lastTapAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        AdMuter.recover(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Video screens fire many events; one look every 150 ms is plenty.
        if (!checkQueued) {
            checkQueued = true
            handler.postDelayed(inspectTask, 150L)
        }
    }

    override fun onInterrupt() = stopMuting()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopMuting()
        super.onDestroy()
    }

    private fun inspect() {
        checkQueued = false
        val root = rootInActiveWindow
        val pkg = root?.packageName?.toString()

        var adOnScreen = false
        var skip: AccessibilityNodeInfo? = null
        if (root != null && pkg != null && pkg in AdRules.YOUTUBE_PACKAGES) {
            adOnScreen = AdRules.AD_MARKER_IDS.any { firstVisible(root, pkg, it) != null }
            skip = AdRules.SKIP_BUTTON_IDS.firstNotNullOfOrNull { firstVisible(root, pkg, it) }
                ?: findSkipByLabel(root, adOnScreen)
        }

        if (skip != null) press(skip)

        if (adOnScreen || skip != null) {
            cleanChecks = 0
            muting = true
            AdMuter.mute(this, OWNER)
        } else if (muting) {
            // Two clean looks in a row, so a half-drawn frame doesn't flash the sound back on.
            cleanChecks++
            if (cleanChecks >= 2) stopMuting()
        }

        if (muting && !checkQueued) {
            checkQueued = true
            handler.postDelayed(inspectTask, 400L)
        }
    }

    private fun stopMuting() {
        muting = false
        cleanChecks = 0
        AdMuter.release(this, OWNER)
    }

    private fun firstVisible(root: AccessibilityNodeInfo, pkg: String, id: String): AccessibilityNodeInfo? =
        root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").firstOrNull { it.isVisibleToUser }

    private fun findSkipByLabel(root: AccessibilityNodeInfo, adOnScreen: Boolean): AccessibilityNodeInfo? =
        root.findAccessibilityNodeInfosByText(if (adOnScreen) "Skip" else "Skip ad").firstOrNull {
            it.isVisibleToUser && AdRules.isSkipLabel(it.text, it.contentDescription, adOnScreen)
        }

    private fun press(node: AccessibilityNodeInfo) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTapAt < 800L) return
        lastTapAt = now

        var target: AccessibilityNodeInfo? = node
        var hops = 0
        while (target != null && !target.isClickable && hops < 4) {
            target = target.parent
            hops++
        }
        if (target?.isClickable == true && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return

        // Some versions ignore the click action, so tap the middle of the button instead.
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.isEmpty || bounds.centerX() < 0 || bounds.centerY() < 0) return
        val path = Path()
        path.moveTo(bounds.exactCenterX(), bounds.exactCenterY())
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 40L))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private companion object {
        const val OWNER = "youtube"
    }
}
