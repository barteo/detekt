plugins {
    id("module")
    id("public-api")
}

dependencies {
    api(libs.kotlin.analysisApiIntellijApiSurfaceComponents)
    api(libs.kotlin.analysisApiSurface)

    testImplementation(libs.assertj.core)
}
