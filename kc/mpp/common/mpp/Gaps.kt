package mpp

// Expect declarations of the shapes in kotlinx-coroutines-core where kc's
// findings differed from stock's, with their actual ones in
// jvm/mpp/GapActuals.kt, and the common code that uses them. Each mirrors
// the site in kotlinx.coroutines it is named after.

// DefaultExecutor's KEEP_ALIVE_NANOS: a private constant of the actual
// object, as the argument of a Java overload (UnnecessaryFullyQualifiedName).
expect object Keeper {
    fun keepAlive(): Long
}

// DiagnosticCoroutineContextException: a private nullable property of the
// actual class, of a constructor parameter's name (NullableToStringCall).
expect class DiagnosticException(context: Any) : RuntimeException

// SafeCollector.callerFrame: a safe cast to an expect interface whose
// actual is a typealias, of a private member of the actual class
// (CanBeNonNullable).
expect interface Frame

expect class Collector(tag: String) {
    fun collect(value: Any?)
}

// EventLoop.common.kt's nanoTime(), whose result is an argument
// (UnnamedParameterUse).
internal expect fun nanoTime(): Long

internal class Delayed(val nanoTime: Long, private val cont: Runnable) {
    fun run() = cont.run()
}

internal fun schedule(timeNanos: Long, task: Runnable) {
    val now = nanoTime()
    Delayed(now + timeNanos, task).also { delayed ->
        delayed.run()
    }
}

// Concurrent.common.kt's ReentrantLock.withLock, whose result is a
// nullable getter's (CanBeNonNullable), as BroadcastChannel.valueOrNull.
internal expect class ReentrantLock()

internal expect inline fun <T> ReentrantLock.withLock(action: () -> T): T

internal class Conflated<E>(private var value: Any?) {
    private val lock = ReentrantLock()
    private var closed = false

    @Suppress("UNCHECKED_CAST")
    val valueOrNull: E? get() = lock.withLock {
        if (closed) null else value as E
    }

    fun close() {
        closed = true
        value = null
    }
}

// SystemProps.common.kt: an expect function next to overloads of its name
// that aren't, as Debug.kt's DEBUG reads it (BooleanPropertyNaming).
internal fun systemProp(propertyName: String, defaultValue: Boolean): Boolean =
    systemProp(propertyName)?.toBoolean() ?: defaultValue

internal expect fun systemProp(propertyName: String): String?

internal expect val DEBUG: Boolean

// DispatchedContinuation.toString: an ambiguous call in a string template,
// whose error type has flexible nullability (NullableToStringCall).
internal expect fun Any.toDebugString(): String

internal class Described(private val target: Any) {
    override fun toString(): String = "Described[${target.toDebugString()}]"
}
