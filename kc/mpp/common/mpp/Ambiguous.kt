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

// Variants of afterGeneric, which show how far plain stock takes a try
// whose body calls an ambiguous function: with a catch that doesn't
// jump, with a finally, and as a statement.
fun afterNonJumpingCatch(): Int {
    val value = try {
        withPlatform("c") { 1 }
    } catch (e: IllegalStateException) {
        println(e)
        0
    }
    println(value)
    return value
}

fun afterFinally(): Int {
    val value = try {
        withPlatform("f") { 1 }
    } catch (e: IllegalStateException) {
        println(e)
        return 0
    } finally {
        println("f")
    }
    println(value)
    return value
}

fun afterStatementTry() {
    try {
        withPlatform("s") { 1 }
    } catch (e: IllegalStateException) {
        println(e)
        return
    }
    println("after")
}

// Undispatched.kt's startUndispatched: an annotated statement after it,
// whose expression FIR reports unreachable, not its annotation.
fun afterAnnotated(): Any {
    val value = try {
        withPlatform("n") { 1 }
    } catch (e: IllegalStateException) {
        println(e)
        return 0
    }
    @Suppress("UNCHECKED_CAST")
    println(value as Any)
    return value
}
