plugins {
    id("module")
}

dependencies {
    api(projects.detektKotlinAnalysisEngine)
    api(projects.detektKotlinAnalysisApi)
    implementation(projects.detektKotlinAnalysisApiStandalone)

    testImplementation(libs.assertj.core)
}
