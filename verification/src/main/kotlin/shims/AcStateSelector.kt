package mozilla.components.browser.state.selector

import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.TabSessionState

/** Mirrors mozilla.components.browser.state.selector.selectedTab. */
val BrowserState.selectedTab: TabSessionState?
    get() = selectedTabId?.let { id -> tabs.find { it.id == id } }
