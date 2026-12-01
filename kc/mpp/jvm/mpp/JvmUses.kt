package mpp

// Calls from platform code of the expect declarations, which see the
// actual ones.

class JvmState {
    private val state = Ref<Any?>(null)

    fun swap(old: Any?, new: Any?): Boolean = state.compareAndSet(old, new)
}

fun jvmGrow(b: Box): Box = b.grow(3, 4)

fun jvmName(): String = platformName(false, true)
