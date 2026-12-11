// kc's Analysis API (https://github.com/barteo/kotlin-compiler-go): kc-aa-api, the Analysis API that kc implements,
// which detekt compiles against. kc's engine, detekt-kotlin-analysis-engine-kc, brings its implementation at runtime.
//
// kc-aa-api's Gradle module metadata declares the capabilities of JetBrains' analysis-api-for-ide and
// analysis-api-platform-interface-for-ide, so a class path that gets those too fails to resolve.

plugins {
    id("packaging")
}

dependencies {
    api(libs.kc.aa.api)
}

java {
    targetCompatibility = JavaVersion.VERSION_17
}

dependencyAnalysis {
    issues {
        // This module has no code: it only gives the rest of the build kc-aa-api, with what kc-aa-api needs at
        // runtime, under detekt's name.
        onUnusedDependencies {
            exclude("io.github.barteo.kc:kc-aa-api")
        }
        onUsedTransitiveDependencies {
            severity("ignore")
        }
    }
}
