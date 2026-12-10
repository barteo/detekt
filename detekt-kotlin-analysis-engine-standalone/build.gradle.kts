plugins {
    id("module")
}

dependencies {
    api(projects.detektKotlinAnalysisEngine)
    api(libs.kotlin.analysisApiIntellijApiSurfaceComponents)
    api(libs.kotlin.analysisApiSurface)
    implementation(libs.kotlin.analysisApiStandaloneSurface)
    runtimeOnly(libs.kotlin.analysisApiStandaloneImplementation)

    testImplementation(libs.assertj.core)
}
