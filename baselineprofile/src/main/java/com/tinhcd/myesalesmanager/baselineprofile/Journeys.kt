package com.tinhcd.myesalesmanager.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until

const val PACKAGE = "com.tinhcd.myesalesmanager"

/** The app's window, on a cold start. */
private const val WINDOW_TIMEOUT_MS = 10_000L

/** The team's figures, which come over the network on a cold start. */
private const val CONTENT_TIMEOUT_MS = 15_000L

/** A fifth of the width kept clear at each edge, so a fling is not read as the system's back gesture. */
private const val GESTURE_MARGIN_PARTS = 5

/**
 * The first screen settled: whatever the app opens on -- the sign-in form, or
 * Tổng quan for a manager already signed in -- has its content and stopped moving.
 *
 * The content, not just the window: Tổng quan shows a skeleton until the day's
 * figures arrive, and only then builds its list. Scrolling before that would
 * fling nothing, and the app, reporting itself fully drawn when the figures
 * land, would do so after the journey had stopped drawing frames, which leaves
 * the benchmark no frame to time the full display by.
 */
fun MacrobenchmarkScope.awaitFirstScreen() {
    device.wait(Until.hasObject(By.pkg(PACKAGE).depth(0)), WINDOW_TIMEOUT_MS)
    device.wait(Until.hasObject(By.pkg(PACKAGE).scrollable(true)), CONTENT_TIMEOUT_MS)
    device.waitForIdle()
}

/**
 * What a supervisor does first thing: open the app and scroll what it shows. The
 * scroll is what pulls the list, card and image code into the profile, which
 * is where a cold app stutters. Found by behaviour, not by text, so the
 * journey runs in either language.
 *
 * The list can be replaced while the journey runs, which leaves an object found
 * earlier stale; so it is looked up again for each fling, and a fling at a list
 * that has just gone is skipped rather than failing the run.
 */
@Suppress("SwallowedException") // a stale list is expected, and nothing to report
fun MacrobenchmarkScope.scrollFirstScreen() {
    for (direction in listOf(Direction.DOWN, Direction.DOWN, Direction.UP)) {
        val list = device.findObject(By.scrollable(true)) ?: return
        try {
            list.setGestureMargin(device.displayWidth / GESTURE_MARGIN_PARTS)
            list.fling(direction)
        } catch (e: StaleObjectException) {
            // Replaced mid-fling: the next pass finds the new one.
        }
        device.waitForIdle()
    }
}
