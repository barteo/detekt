@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package mpp

import kotlin.coroutines.Continuation

// A library's internal function, which only the file's suppression lets
// it call: FIR resolves the call to an error with the function its
// candidate, so its qualified name isn't unnecessary.
internal fun <T> probeCreated(completion: Continuation<T>): Continuation<T> =
    kotlin.coroutines.jvm.internal.probeCoroutineCreated(completion)
