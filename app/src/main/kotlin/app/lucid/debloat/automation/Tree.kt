package app.lucid.debloat.automation

import android.view.accessibility.AccessibilityNodeInfo

/** Small helpers for reading Settings' screen. */
object Tree {
    private fun walk(node: AccessibilityNodeInfo?, depth: Int = 0, visit: (AccessibilityNodeInfo) -> Boolean): Boolean {
        if (node == null || depth > 40) return false
        if (visit(node)) return true
        for (i in 0 until node.childCount) {
            if (walk(node.getChild(i), depth + 1, visit)) return true
        }
        return false
    }

    fun hasLabel(root: AccessibilityNodeInfo, label: String): Boolean = walk(root) {
        TextMatcher.containsLabel(it.text, label) || TextMatcher.containsLabel(it.contentDescription, label)
    }

    /** The first node whose text (or description) is one of [candidates], promoted to its clickable parent. */
    fun findAction(root: AccessibilityNodeInfo, candidates: Set<String>): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        walk(root) {
            if (TextMatcher.matchesAny(it.text, candidates) || TextMatcher.matchesAny(it.contentDescription, candidates)) {
                found = clickable(it)
                true
            } else {
                false
            }
        }
        return found
    }

    /** The dialog's positive button: android:id/button1 first, then any clickable node with a confirm word. */
    fun findDialogConfirm(root: AccessibilityNodeInfo, confirm: Set<String>): AccessibilityNodeInfo? {
        var byId: AccessibilityNodeInfo? = null
        walk(root) {
            if (it.viewIdResourceName == "android:id/button1") { byId = it; true } else false
        }
        byId?.let { return it }
        return findAction(root, confirm)
    }

    fun findScrollable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var found: AccessibilityNodeInfo? = null
        walk(root) { if (it.isScrollable) { found = it; true } else false }
        return found
    }

    private fun clickable(n: AccessibilityNodeInfo): AccessibilityNodeInfo {
        var cur: AccessibilityNodeInfo? = n
        var hops = 0
        while (cur != null && hops < 5) {
            if (cur.isClickable) return cur
            cur = cur.parent
            hops++
        }
        return n
    }
}
