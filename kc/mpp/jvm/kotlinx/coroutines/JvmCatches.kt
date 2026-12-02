package kotlinx.coroutines

suspend fun jvmWork(): Int = 2

suspend fun jvmSwallows(): Int {
    try {
        return jvmWork()
    } catch (e: Throwable) {
        println(e)
        return 0
    }
}

fun jvmInstanceOf(block: () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        if (e is CancellationException) {
            println("cancelled")
        }
    }
}
