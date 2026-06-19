package mozilla.components.concept.engine

import android.graphics.Bitmap

/** Subset of EngineView used by BrowserThumbnails. */
interface EngineView {
    fun captureThumbnail(onFinish: (Bitmap?) -> Unit)
}
