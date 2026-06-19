package mozilla.components.support.ktx.android.content

import android.content.Context

/**
 * Mirrors mozilla.components.support.ktx.android.content.isOSOnLowMemory. In the real code this
 * inspects ActivityManager.MemoryInfo; the tests drive the low-memory path via
 * BrowserThumbnails.testLowMemory instead, so this stand-in simply reports "not low".
 */
fun Context.isOSOnLowMemory(): Boolean = false
