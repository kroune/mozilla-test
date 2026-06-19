package mozilla.components.support.base.feature

/** Mirrors mozilla.components.support.base.feature.LifecycleAwareFeature. */
interface LifecycleAwareFeature {
    fun start()
    fun stop()
}
