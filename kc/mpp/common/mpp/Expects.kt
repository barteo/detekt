package mpp

// Expect declarations, with their actual ones in jvm/mpp/Actuals.kt. Plain
// stock detekt-cli analyzes both in one module, where they are
// redeclarations; multiplatform stock resolves this fragment's bodies
// against them.

// An expect class whose actual is a typealias of a Java class, as
// kotlinx.coroutines' WorkaroundAtomicReference.
expect class Ref<V>(value: V) {
    fun get(): V
    fun compareAndSet(expected: V, value: V): Boolean
}

// An expect class with an actual class.
expect class Box(size: Int) {
    val size: Int
    fun grow(by: Int, times: Int): Box
}

// An expect object with an actual object, as kotlinx.coroutines'
// DefaultExecutor.
expect object Executor {
    fun enqueue(task: Runnable)
}

expect fun platformName(upper: Boolean, short: Boolean): String

// Generic expect functions, as kotlinx.coroutines' withCoroutineContext:
// plain stock finds calls of them ambiguous.
expect inline fun <T> withPlatform(name: String, block: () -> T): T

expect fun <T> identity(value: T, tag: String): T

expect fun platformFlag(): Boolean
