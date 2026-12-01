package mpp

// Calls that plain stock finds ambiguous, between an expect function and
// its actual one, and what follows them.

fun afterGeneric(): Int {
    val value = try {
        withPlatform("a") { 1 }
    } catch (e: IllegalStateException) {
        println(e)
        return 0
    }
    if (value != 2) {
        println(value)
    }
    return value
}

fun afterIdentity(): Int {
    val v = identity(3, "b")
    println(v)
    return v
}

fun afterFlag(): Boolean {
    val enabled = platformFlag()
    println(enabled)
    return enabled
}
