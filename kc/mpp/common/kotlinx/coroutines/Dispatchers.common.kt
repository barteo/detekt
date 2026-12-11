package kotlinx.coroutines

// As kotlinx.coroutines: Dispatchers.IO is an expect extension property in
// common code and a member of the actual object on the JVM, whose actual
// extension, hidden, returns the member. InjectDispatcher reports a
// dispatcher read by its type, CoroutineDispatcher.

public abstract class CoroutineDispatcher {
    public abstract fun dispatch(block: Runnable)
}

public expect object Dispatchers {
    public val Default: CoroutineDispatcher
}

public expect val Dispatchers.IO: CoroutineDispatcher
