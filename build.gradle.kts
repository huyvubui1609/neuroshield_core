// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// NFR-03: the four core modules together stay at or under 1.8 MB uncompressed. Adapter modules and the
// runtime they bring into an app are measured and printed, not capped.
tasks.register("verifyAarSizes") {
    val coreModules = listOf("common", "ai", "security", "telemetry")
    val adapterModules = listOf("ai-litert", "genai")
    val limitBytes = 1_800_000L
    val aars = (coreModules + adapterModules).associateWith {
        layout.projectDirectory.file("core/$it/build/outputs/aar/$it-release.aar").asFile
    }
    val apk = layout.projectDirectory.file("app/build/outputs/apk/debug/app-debug.apk").asFile
    aars.keys.forEach { dependsOn(":core:$it:assembleRelease") }
    dependsOn(":app:assembleDebug")

    doLast {
        fun entries(file: File) = java.util.zip.ZipFile(file).use { zip ->
            zip.entries().asSequence().map { it.name to it.size }.toList()
        }
        val sizes = aars.mapValues { (_, file) -> entries(file).sumOf { it.second } }
        sizes.forEach { (module, bytes) -> println(":core:$module AAR uncompressed: $bytes bytes") }
        val coreBytes = coreModules.sumOf { sizes.getValue(it) }
        println("Core modules total: $coreBytes bytes (limit $limitBytes)")

        println("Native libraries in the arm64-v8a slice of app-debug.apk:")
        entries(apk).filter { it.first.startsWith("lib/arm64-v8a/") }.sortedByDescending { it.second }
            .forEach { (name, bytes) -> println("  ${name.substringAfterLast('/')}: $bytes bytes") }

        check(coreBytes <= limitBytes) { "Core AARs are $coreBytes bytes, over the $limitBytes byte budget (NFR-03)" }
    }
}
