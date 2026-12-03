plugins {
    id("module")
}

dependencies {
    api(projects.detektKotlinAnalysisEngine)
    api(libs.kotlin.compiler)
    implementation(projects.detektKotlinAnalysisApi)
    implementation(projects.detektKotlinAnalysisApiStandalone)

    testImplementation(libs.assertj.core)
}
