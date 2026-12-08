package com.prismglass.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions

/** Use the actual gesture now that the app-list button is intentionally removed. */
fun SemanticsNodeInteractionsProvider.openDrawer() {
    val reservedArea = onAllNodesWithTag("appDrawerGestureArea").fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    val start = reservedArea?.center ?: onNodeWithTag("desktopPager").fetchSemanticsNode().boundsInRoot.let {
        Offset(it.center.x, it.bottom - 10f)
    }
    onNodeWithTag("launcherRoot").performTouchInput { swipe(start, start - Offset(0f, 260f), 350) }
}

fun SemanticsNodeInteractionsProvider.openDesktopOptions() {
    onNodeWithTag("desktopPager").performSemanticsAction(SemanticsActions.OnLongClick) { it() }
}
fun SemanticsNodeInteractionsProvider.openSettings() { openDesktopOptions(); onNodeWithTag("desktopSettings").performClick() }
fun SemanticsNodeInteractionsProvider.drawerAction(tag: String) {
    onNodeWithTag("drawerMore").performClick()
    onNodeWithTag(tag).performClick()
}
fun SemanticsNodeInteractionsProvider.openLayout() { openDesktopOptions(); onNodeWithTag("desktopGrid").performClick() }
fun SemanticsNodeInteractionsProvider.addWorkspacePage() { openDesktopOptions(); onNodeWithTag("desktopAddPage").performClick() }
