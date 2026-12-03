package kotlinx.coroutines

public actual object Dispatchers {
    public actual val Default: CoroutineDispatcher get() = Pool

    public val IO: CoroutineDispatcher get() = Pool
}

@Suppress("EXTENSION_SHADOWED_BY_MEMBER")
@Deprecated(message = "Should not be used directly", level = DeprecationLevel.HIDDEN)
public actual val Dispatchers.IO: CoroutineDispatcher get() = Dispatchers.IO

internal object Pool : CoroutineDispatcher() {
    override fun dispatch(block: Runnable) {
        block.run()
    }
}

// As kotlinx.coroutines' ExecutorCoroutineDispatcherImpl.dispatch.
internal class Rejecting(private val pool: java.util.concurrent.Executor) {
    fun dispatch(block: Runnable) {
        try {
            pool.execute(block)
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            println(e)
            Dispatchers.IO.dispatch(block)
        }
    }
}
