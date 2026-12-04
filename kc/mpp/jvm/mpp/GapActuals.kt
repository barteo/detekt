package mpp

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import kotlin.concurrent.withLock as withLockJvm

actual object Keeper {
    private const val DEFAULT_KEEP_ALIVE_MS = 1000L

    private val keepAliveNanos = TimeUnit.MILLISECONDS.toNanos(
        try {
            java.lang.Long.getLong("mpp.keepAlive", DEFAULT_KEEP_ALIVE_MS)
        } catch (e: SecurityException) {
            DEFAULT_KEEP_ALIVE_MS
        })

    actual fun keepAlive(): Long = keepAliveNanos
}

actual class DiagnosticException actual constructor(context: Any) : RuntimeException() {
    @Transient
    private val context: Any? = context

    override fun getLocalizedMessage(): String {
        return context.toString()
    }
}

actual typealias Frame = kotlin.coroutines.jvm.internal.CoroutineStackFrame

actual class Collector actual constructor(tag: String) : kotlin.coroutines.jvm.internal.CoroutineStackFrame {
    private var completion: Any? = tag

    override val callerFrame: Frame? get() = completion as? Frame

    override fun getStackTraceElement(): StackTraceElement? = null

    actual fun collect(value: Any?) {
        completion = value
    }
}

internal actual fun nanoTime(): Long = System.nanoTime()

internal actual typealias ReentrantLock = java.util.concurrent.locks.ReentrantLock

internal actual inline fun <T> ReentrantLock.withLock(action: () -> T) = this.withLockJvm(action)

internal actual fun systemProp(propertyName: String): String? = System.getProperty(propertyName)

internal actual val DEBUG = systemProp("mpp.debug").let { value ->
    when (value) {
        "on", "" -> true
        else -> false
    }
}

// FastServiceLoader.parse: use on a reader inside the lambda of the object's
// own JarFile.use, returning from parse (MissingUseCall).
internal object Loader {
    fun parse(url: URL): List<String> {
        val path = url.toString()
        if (path.startsWith("jar")) {
            val pathToJar = path.substringAfter("jar:file:").substringBefore('!')
            val entry = path.substringAfter("!/")
            (JarFile(pathToJar, false)).use { file ->
                BufferedReader(InputStreamReader(file.getInputStream(ZipEntry(entry)), "UTF-8")).use { r ->
                    return parseFile(r)
                }
            }
        }
        return BufferedReader(InputStreamReader(url.openStream())).use { reader ->
            parseFile(reader)
        }
    }

    private inline fun <R> JarFile.use(block: (JarFile) -> R): R {
        try {
            return block(this)
        } finally {
            close()
        }
    }

    private fun parseFile(r: BufferedReader): List<String> = r.readLines()
}

internal actual fun Any.toDebugString(): String = "$this@${hashCode()}"
