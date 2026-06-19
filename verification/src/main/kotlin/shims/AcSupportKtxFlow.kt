package mozilla.components.support.ktx.kotlinx.coroutines.flow

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Mirrors mozilla.components.support.ktx.kotlinx.coroutines.flow.ifAnyChanged: only emits a value
 * when any of the values returned by [transform] changed compared to the previous emission.
 */
fun <T> Flow<T>.ifAnyChanged(transform: (T) -> Array<Any?>): Flow<T> = flow {
    var last: Array<Any?>? = null
    collect { value ->
        val current = transform(value)
        if (last == null || !current.contentEquals(last)) {
            last = current
            emit(value)
        }
    }
}
