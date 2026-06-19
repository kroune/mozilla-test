import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.test.StandardTestDispatcher
import mozilla.components.browser.state.action.BrowserAction
import mozilla.components.browser.state.action.ContentAction
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.TabSessionState
import mozilla.components.browser.state.store.BrowserStore
import mozilla.components.browser.state.store.Middleware
import mozilla.components.browser.thumbnails.BrowserThumbnails
import mozilla.components.concept.engine.EngineView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Verification harness for the "delayed tab preview" fix. It compiles the *real*, unmodified
 * BrowserThumbnails.kt (copied verbatim from mozilla-unified) against minimal stand-ins for its
 * dependencies, and exercises both the load-completed capture path (start()) and the new
 * requestScreenshot completion-callback behaviour that lets the tabs tray wait for an up-to-date
 * thumbnail instead of reading a stale one.
 */
class BrowserThumbnailsFixVerificationTest {

    private val tabId = "test-tab"
    private val testDispatcher = StandardTestDispatcher()

    /** Records every action that flows through the store, like CaptureActionsMiddleware upstream. */
    private val recorded = mutableListOf<BrowserAction>()

    private lateinit var store: BrowserStore
    private lateinit var engineView: FakeEngineView
    private lateinit var thumbnails: BrowserThumbnails

    private class FakeEngineView(
        var bitmap: Bitmap? = null,
        var captureCount: Int = 0,
    ) : EngineView {
        override fun captureThumbnail(onFinish: (Bitmap?) -> Unit) {
            captureCount++
            onFinish(bitmap)
        }
    }

    @Before
    fun setup() {
        val recordingMiddleware: Middleware = { _, next, action ->
            recorded.add(action)
            next(action)
        }
        // Mirrors ThumbnailsMiddleware: swallows UpdateThumbnailAction (it would persist to disk).
        val thumbnailsMiddleware: Middleware = { _, next, action ->
            if (action !is ContentAction.UpdateThumbnailAction) {
                next(action)
            }
        }

        store = BrowserStore(
            BrowserState(
                tabs = listOf(TabSessionState(tabId)),
                selectedTabId = tabId,
            ),
            middleware = listOf(recordingMiddleware, thumbnailsMiddleware),
        )
        engineView = FakeEngineView()
        thumbnails = BrowserThumbnails(Context(), engineView, store, testDispatcher)
    }

    private fun thumbnailActions() = recorded.filterIsInstance<ContentAction.UpdateThumbnailAction>()

    @Test
    fun `feature captures thumbnail when a site finishes loading and first paint`() {
        val bitmap = Bitmap()
        engineView.bitmap = bitmap

        store.dispatch(ContentAction.UpdateLoadingStateAction(tabId, true))

        thumbnails.start()
        testDispatcher.scheduler.advanceUntilIdle()

        assertTrue("no thumbnail should be captured before load completes", thumbnailActions().isEmpty())

        store.dispatch(ContentAction.UpdateLoadingStateAction(tabId, false))
        store.dispatch(ContentAction.UpdateFirstContentfulPaintStateAction(tabId, true))
        testDispatcher.scheduler.advanceUntilIdle()

        val action = thumbnailActions().single()
        assertEquals(tabId, action.sessionId)
        assertEquals(bitmap, action.thumbnail)
    }

    @Test
    fun `requestScreenshot invokes completion callback with captured bitmap after updating the store`() {
        val bitmap = Bitmap()
        engineView.bitmap = bitmap

        var callbackInvoked = false
        var callbackResult: Bitmap? = null
        var storeUpdatedWhenCallbackRan = false

        thumbnails.requestScreenshot { result ->
            callbackInvoked = true
            callbackResult = result
            // The crux of the fix: by the time the callback runs, the new thumbnail is already in
            // the store, so a consumer (the tabs tray) navigating now reads a fresh preview.
            storeUpdatedWhenCallbackRan = thumbnailActions().any {
                it.sessionId == tabId && it.thumbnail == bitmap
            }
        }

        assertTrue(callbackInvoked)
        assertEquals(bitmap, callbackResult)
        assertTrue("store must be updated before the callback fires", storeUpdatedWhenCallbackRan)
    }

    @Test
    fun `requestScreenshot invokes completion callback with null when no bitmap is captured`() {
        engineView.bitmap = null

        var callbackInvoked = false
        var callbackResult: Bitmap? = Bitmap()

        thumbnails.requestScreenshot { result ->
            callbackInvoked = true
            callbackResult = result
        }

        assertTrue(callbackInvoked)
        assertNull(callbackResult)
        assertTrue("store must not be updated when there is no bitmap", thumbnailActions().isEmpty())
    }

    @Test
    fun `requestScreenshot invokes completion callback with null and does not capture when low on memory`() {
        thumbnails.testLowMemory = true

        var callbackInvoked = false
        var callbackResult: Bitmap? = Bitmap()

        thumbnails.requestScreenshot { result ->
            callbackInvoked = true
            callbackResult = result
        }

        assertTrue(callbackInvoked)
        assertNull(callbackResult)
        assertEquals("engine must not be asked for a screenshot", 0, engineView.captureCount)
    }

    @Test
    fun `requestScreenshot works without a completion callback`() {
        val bitmap = Bitmap()
        engineView.bitmap = bitmap

        // The pre-existing no-argument call site (e.g. swipe-to-switch-tabs) must keep working.
        thumbnails.requestScreenshot()

        val action = thumbnailActions().single()
        assertEquals(bitmap, action.thumbnail)
    }

    @Test
    fun `feature does not capture after being stopped`() {
        thumbnails.start()
        testDispatcher.scheduler.advanceUntilIdle()
        thumbnails.stop()

        val capturesBefore = engineView.captureCount

        store.dispatch(ContentAction.UpdateLoadingStateAction(tabId, false))
        store.dispatch(ContentAction.UpdateFirstContentfulPaintStateAction(tabId, true))
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(capturesBefore, engineView.captureCount)
        assertFalse(thumbnailActions().any())
    }
}
