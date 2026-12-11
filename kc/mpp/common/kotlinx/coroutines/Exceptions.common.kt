package kotlinx.coroutines

// As kotlinx.coroutines: an expect class whose actual is a typealias of a
// Java class, which detekt's coroutine and exception rules look up by its
// ClassId (findTypeAlias). From common code, stock finds no typealias.
public expect open class CancellationException(message: String?) : IllegalStateException
