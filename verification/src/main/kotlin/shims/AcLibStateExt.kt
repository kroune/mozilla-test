package mozilla.components.lib.state.ext

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import mozilla.components.browser.state.state.BrowserState
import mozilla.components.browser.state.store.BrowserStore

/**
 * Mirrors mozilla.components.lib.state.ext.flowScoped: launches collection of the store's state
 * flow in a new [CoroutineScope] bound to [dispatcher] and returns that scope so it can be
 * cancelled later.
 */
fun BrowserStore.flowScoped(
    dispatcher: CoroutineDispatcher,
    block: suspend (Flow<BrowserState>) -> Unit,
): CoroutineScope {
    val scope = CoroutineScope(dispatcher)
    scope.launch { block(flow) }
    return scope
}
