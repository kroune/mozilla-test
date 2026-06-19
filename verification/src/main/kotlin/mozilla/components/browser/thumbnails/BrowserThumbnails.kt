/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package mozilla.components.browser.thumbnails

import android.content.Context
import android.graphics.Bitmap
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.map
import mozilla.components.browser.state.action.ContentAction
import mozilla.components.browser.state.selector.selectedTab
import mozilla.components.browser.state.state.ContentState
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.concept.engine.EngineView
import mozilla.components.lib.state.ext.flowScoped
import mozilla.components.support.base.feature.LifecycleAwareFeature
import mozilla.components.support.ktx.android.content.isOSOnLowMemory
import mozilla.components.support.ktx.kotlinx.coroutines.flow.ifAnyChanged

/**
 * Feature implementation for automatically taking thumbnails of sites.
 * The feature will take a screenshot when the page finishes loading,
 * and will add it to the [ContentState.thumbnail] property.
 *
 * If the OS is under low memory conditions, the screenshot will be not taken.
 * Ideally, this should be used in conjunction with `SessionManager.onLowMemory` to allow
 * free up some [ContentState.thumbnail] from memory.
 */
class BrowserThumbnails(
    private val context: Context,
    private val engineView: EngineView,
    private val store: BrowserStore,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main,
) : LifecycleAwareFeature {

    private var scope: CoroutineScope? = null

    /**
     * Starts observing the selected session to listen for when a session finishes loading.
     */
    override fun start() {
        scope = store.flowScoped(dispatcher = dispatcher) { flow ->
            flow.map { it.selectedTab }
                .ifAnyChanged { arrayOf(it?.content?.loading, it?.content?.firstContentfulPaint) }
                .collect { state ->
                    if (state?.content?.loading == false && state.content.firstContentfulPaint) {
                        requestScreenshot()
                    }
                }
        }
    }

    /**
     * Requests a screenshot to be taken that can be observed from [BrowserStore] if successful. The request can fail
     * if the device is low on memory or if there is no tab attached to the [EngineView].
     *
     * @param onScreenshotResult Optional callback that is always invoked once the capture attempt
     * has completed. It receives the freshly captured [Bitmap], or `null` if no screenshot could be
     * taken (for example when the device is low on memory, when there is no tab attached to the
     * [EngineView], or when the engine returned no bitmap).
     *
     * When a non-null bitmap is provided, the [BrowserStore] has already been updated with the new
     * thumbnail before this callback runs. This lets callers wait for an up-to-date thumbnail
     * before acting on it - for example, navigating to the tabs tray only once the current tab's
     * preview reflects the latest state of the page instead of a stale, previously captured one.
     */
    fun requestScreenshot(onScreenshotResult: ((Bitmap?) -> Unit)? = null) {
        if (isLowOnMemory()) {
            onScreenshotResult?.invoke(null)
            return
        }

        // Create a local reference to prevent capturing "this" in the lambda
        // which would leak the context if the view is destroyed before the
        // callback is invoked. This is a workaround for:
        // https://bugzilla.mozilla.org/show_bug.cgi?id=1678364
        val store = this.store
        engineView.captureThumbnail { bitmap ->
            val tabId = store.state.selectedTabId
            if (bitmap != null && tabId != null) {
                store.dispatch(ContentAction.UpdateThumbnailAction(tabId, bitmap))
                onScreenshotResult?.invoke(bitmap)
            } else {
                onScreenshotResult?.invoke(null)
            }
        }
    }

    /**
     * Stops observing the selected session.
     */
    override fun stop() {
        scope?.cancel()
    }

    @VisibleForTesting
    internal var testLowMemory = false

    private fun isLowOnMemory() = testLowMemory || context.isOSOnLowMemory()
}
