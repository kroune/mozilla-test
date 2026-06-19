package mozilla.components.browser.state.state

/** Subset of the real ContentState used by BrowserThumbnails. */
data class ContentState(
    val loading: Boolean = false,
    val firstContentfulPaint: Boolean = false,
)

data class TabSessionState(
    val id: String,
    val content: ContentState = ContentState(),
)

data class BrowserState(
    val tabs: List<TabSessionState> = emptyList(),
    val selectedTabId: String? = null,
)
