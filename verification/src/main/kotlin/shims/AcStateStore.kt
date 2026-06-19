package mozilla.components.browser.state.store

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import mozilla.components.browser.state.action.BrowserAction
import mozilla.components.browser.state.action.ContentAction
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.state.ContentState

/** A middleware in the same shape as mozilla.components.lib.state.Middleware. */
typealias Middleware = (store: BrowserStore, next: (BrowserAction) -> Unit, action: BrowserAction) -> Unit

/**
 * A faithful-enough stand-in for the real BrowserStore: it exposes a [flow] of [BrowserState]
 * that emits on every state change, runs dispatched actions through a middleware chain and then a
 * reducer, exactly as relied upon by BrowserThumbnails.
 */
class BrowserStore(
    initialState: BrowserState = BrowserState(),
    private val middleware: List<Middleware> = emptyList(),
) {
    private val _flow = MutableStateFlow(initialState)
    val flow: StateFlow<BrowserState> get() = _flow.asStateFlow()
    val state: BrowserState get() = _flow.value

    fun dispatch(action: BrowserAction) {
        fun runReducer(a: BrowserAction) {
            _flow.value = reduce(_flow.value, a)
        }

        // Build the middleware chain ending in the reducer.
        var chain: (BrowserAction) -> Unit = ::runReducer
        for (mw in middleware.asReversed()) {
            val next = chain
            chain = { a -> mw(this, next, a) }
        }
        chain(action)
    }

    private fun reduce(state: BrowserState, action: BrowserAction): BrowserState = when (action) {
        is ContentAction.UpdateLoadingStateAction ->
            state.updateContent(action.sessionId) { it.copy(loading = action.loading) }
        is ContentAction.UpdateFirstContentfulPaintStateAction ->
            state.updateContent(action.sessionId) { it.copy(firstContentfulPaint = action.firstContentfulPaint) }
        else -> state
    }

    private fun BrowserState.updateContent(
        id: String,
        block: (ContentState) -> ContentState,
    ): BrowserState = copy(
        tabs = tabs.map { if (it.id == id) it.copy(content = block(it.content)) else it },
    )
}
