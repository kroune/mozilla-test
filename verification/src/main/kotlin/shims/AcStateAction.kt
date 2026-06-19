package mozilla.components.browser.state.action

import android.graphics.Bitmap

/** Subset of the real browser action hierarchy used in these tests. */
sealed class BrowserAction

sealed class ContentAction : BrowserAction() {
    data class UpdateThumbnailAction(val sessionId: String, val thumbnail: Bitmap) : ContentAction()
    data class UpdateLoadingStateAction(val sessionId: String, val loading: Boolean) : ContentAction()
    data class UpdateFirstContentfulPaintStateAction(
        val sessionId: String,
        val firstContentfulPaint: Boolean,
    ) : ContentAction()
}
