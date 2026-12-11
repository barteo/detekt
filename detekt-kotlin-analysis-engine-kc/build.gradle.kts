import java.util.Locale

// The analysis engine of kc's Analysis API (https://github.com/barteo/kotlin-compiler-go): kc-aa, which brings the
// Analysis API it implements (kc-aa-api) and kotlin-compiler, and libkc, the JNI library that answers it.

plugins {
    id("module")
}

/**
 * The platforms whose libkc this module brings at runtime, as libkc's classifiers name them (`<os>-<arch>`):
 * `-Pkc.natives=linux-x86_64,macos-aarch64,...`, by default the host's.
 */
val kcNatives: List<String> = providers.gradleProperty("kc.natives").orNull
    ?.split(',')
    ?.map(String::trim)
    ?.filter(String::isNotEmpty)
    ?: listOf(hostPlatform())

fun hostPlatform(): String {
    val os = System.getProperty("os.name").lowercase(Locale.ROOT).let {
        when {
            it.startsWith("linux") -> "linux"
            it.startsWith("mac") -> "macos"
            it.startsWith("windows") -> "windows"
            else -> error("kc has no libkc for OS $it")
        }
    }
    val arch = when (val a = System.getProperty("os.arch").lowercase(Locale.ROOT)) {
        "amd64", "x86_64" -> "x86_64"
        "aarch64", "arm64" -> "aarch64"
        else -> error("kc has no libkc for architecture $a")
    }
    return "$os-$arch"
}

dependencies {
    api(projects.detektKotlinAnalysisEngine)
    api(projects.detektKotlinAnalysisApi)
    api(libs.kotlin.compiler)
    implementation(libs.kc.aa)
    kcNatives.forEach { platform ->
        runtimeOnly(variantOf(libs.kc.libkc) { classifier("natives-$platform") })
    }

    testImplementation(libs.assertj.core)
}
