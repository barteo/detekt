package dev.detekt.analysis.engine

import com.intellij.openapi.project.Project

/**
 * Registers services in the project of a session that an [AnalysisEngine] opens.
 */
interface ProjectServices {

    /**
     * The project the services are registered in.
     */
    val project: Project

    /**
     * Registers [implementation] as the project's [serviceInterface] service.
     */
    fun <T : Any> register(serviceInterface: Class<T>, implementation: T)

    /**
     * Registers [serviceClass] as a project service, which the project instantiates when it is first requested.
     */
    fun register(serviceClass: Class<*>)
}
