package mpp

// Variants of kotlinx.coroutines' createMissingDispatcher
// (MainDispatchers.kt), whose elvis's right side the Analysis API reports
// as unreachable.

class Missing(val cause: Throwable?)

fun throwMissing(): Nothing = throw IllegalStateException("missing")

@Suppress("MayBeConstant")
private val SUPPORT_MISSING = true

private const val SUPPORT_MISSING_CONST = true

// As in MainDispatchers.kt: a non-const val condition, an implicit return type.
private fun createMissing(cause: Throwable? = null) =
    if (SUPPORT_MISSING) Missing(cause) else
        cause?.let { throw it } ?: throwMissing()

private fun createMissingConst(cause: Throwable? = null) =
    if (SUPPORT_MISSING_CONST) Missing(cause) else
        cause?.let { throw it } ?: throwMissing()

private fun createMissingTyped(cause: Throwable? = null): Missing =
    if (SUPPORT_MISSING) Missing(cause) else
        cause?.let { throw it } ?: throwMissing()

private fun elvisAlone(cause: Throwable?): Nothing =
    cause?.let { throw it } ?: throwMissing()

private fun elvisReturn(cause: Throwable?): Int {
    cause?.let { return 1 } ?: throwMissing()
}

fun useMissing(c: Throwable?) {
    println(createMissing(c))
    println(createMissingConst(c))
    println(createMissingTyped(c))
    println(elvisReturn(c))
    elvisAlone(c)
}
