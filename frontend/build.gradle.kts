import java.util.zip.GZIPOutputStream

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
            testTask {
                useKarma {
                    useChromeHeadless()
                }
            }
        }
        binaries.executable()
    }

    sourceSets {
        wasmJsTest.dependencies {
            implementation(kotlin("test"))
        }
        wasmJsMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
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

val distribution = tasks.named("wasmJsBrowserDistribution")

// gzip variants of the bundle: the backend serves them as they are instead of compressing megabytes of wasm per request
val gzipDist =
    tasks.register("gzipDist") {
        val source = files(distribution)
        val target = layout.buildDirectory.dir("gzip")
        val compressible = setOf("wasm", "js", "html", "css", "map", "txt")
        inputs.files(source)
        outputs.dir(target)
        doLast {
            val targetDir = target.get().asFile
            targetDir.deleteRecursively()
            source.asFileTree.visit {
                if (!isDirectory && file.extension in compressible) {
                    val gzipped = targetDir.resolve("$path.gz")
                    gzipped.parentFile.mkdirs()
                    GZIPOutputStream(gzipped.outputStream()).use { output ->
                        file.inputStream().use { input -> input.copyTo(output) }
                    }
                }
            }
        }
    }

// the production bundle is handed to the backend as a jar that serves it from /static
val bundle =
    tasks.register<Jar>("bundleDist") {
        archiveBaseName.set("frontend")
        destinationDirectory.set(layout.buildDirectory.dir("jar"))
        from(distribution) {
            into("static")
        }
        from(gzipDist) {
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
