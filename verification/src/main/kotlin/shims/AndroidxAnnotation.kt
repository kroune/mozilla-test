package androidx.annotation

/** Stand-in for androidx.annotation.VisibleForTesting (no-op marker). */
@Retention(AnnotationRetention.BINARY)
@Target(
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.CLASS,
)
annotation class VisibleForTesting
