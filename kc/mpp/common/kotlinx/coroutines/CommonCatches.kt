package kotlinx.coroutines

suspend fun commonWork(): Int = 1

suspend fun commonSwallows(): Int {
    try {
        return commonWork()
    } catch (e: Throwable) {
        println(e)
        return 0
    }
}

fun commonInstanceOf(block: () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        if (e is CancellationException) {
            println("cancelled")
        }
    }
}
