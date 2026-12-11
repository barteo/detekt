package mpp

import java.util.concurrent.TimeUnit

actual typealias Ref<V> = java.util.concurrent.atomic.AtomicReference<V>

actual class Box actual constructor(actual val size: Int) {
    actual fun grow(by: Int, times: Int): Box = Box(size + scaled(by, times))

    private fun scaled(by: Int, times: Int): Int = by * times * FACTOR

    private companion object {
        private const val FACTOR = 2
    }
}

actual object Executor : Runnable {
    private const val KEEP_ALIVE_MS = 1000L
    private const val FRESH = 0
    private const val SHUTDOWN = 4

    private val keepAliveNanos = TimeUnit.MILLISECONDS.toNanos(KEEP_ALIVE_MS)

    @Volatile
    private var status: Int = FRESH

    private val isShutDown: Boolean get() = status == SHUTDOWN

    actual fun enqueue(task: Runnable) {
        if (isShutDown) error("shut down after $keepAliveNanos ns")
        task.run()
    }

    override fun run() {
        status = SHUTDOWN
    }
}

actual fun platformName(upper: Boolean, short: Boolean): String =
    if (upper) "JVM" else if (short) "j" else "jvm"

actual inline fun <T> withPlatform(name: String, block: () -> T): T = block()

actual fun <T> identity(value: T, tag: String): T = value

actual fun platformFlag(): Boolean = true
