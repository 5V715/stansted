plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
    alias(libs.plugins.ktlint)
}

repositories {
    google()
    mavenCentral()
}

kotlin {
    wasmJs {
        outputModuleName = "frontend"
        browser {
            commonWebpackConfig {
                outputFileName = "frontend.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        wasmJsMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(project.dependencies.platform(libs.ktor.bom))
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.js)
            implementation(libs.ktor.client.websockets)
            implementation(libs.ktor.client.content.negotiation)
            implementation(libs.ktor.serialization.kotlinx.json)
        }
    }
}

ktlint {
    version.set(libs.versions.ktlint)
}

// the production bundle is handed to the backend as a jar that serves it from /static
val bundle =
    tasks.register<Jar>("bundleDist") {
        archiveBaseName.set("frontend")
        destinationDirectory.set(layout.buildDirectory.dir("jar"))
        from(tasks.named("wasmJsBrowserDistribution")) {
            into("static")
        }
    }

val output =
    configurations.create("output") {
        isCanBeResolved = false
    }

artifacts {
    add(output.name, bundle)
}
