package mpp

// Calls from common code of the expect declarations.

class CommonState {
    private val state = Ref<Any?>(null)

    fun swap(old: Any?, new: Any?): Boolean = state.compareAndSet(old, new)

    fun current(): Any? = state.get()
}

fun commonGrow(b: Box): Box = b.grow(1, 2)

fun commonSize(b: Box): Int = b.size

fun commonName(): String = platformName(true, false)

fun commonEnqueue(task: Runnable) = Executor.enqueue(task)
