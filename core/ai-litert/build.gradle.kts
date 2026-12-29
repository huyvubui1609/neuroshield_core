plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "dev.antigravity.neuroshield.core.ai.litert"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    implementation(project(":core:common"))

    // litert-api asks for lifecycle-runtime 2.10.0. In a consuming app that pulls Compose runtime up to 1.9,
    // past the Compose BOM, and its lint checks crash AGP 8.7.2. LiteRT touches lifecycle only in
    // ModelProvider and ModelSelector (AI pack downloads), which this adapter never calls, so LiteRT gets
    // the catalog's lifecycle version instead.
    // shortcut: drop the excludes once the catalog is on lifecycle 2.10 or newer, which needs a newer AGP
    implementation(libs.litert) { exclude(group = "androidx.lifecycle", module = "lifecycle-runtime") }
    implementation(libs.litert.gpu) { exclude(group = "androidx.lifecycle", module = "lifecycle-runtime") }
    runtimeOnly(libs.androidx.lifecycle.runtime)
    constraints {
        implementation(libs.guava) {
            because("LiteRT 2.5.0 asks for Guava 33.5.0, which has GHSA-xxph-c9ww-hj94 (fixed in 33.7.2)")
        }
    }

    testImplementation(kotlin("test"))
}
