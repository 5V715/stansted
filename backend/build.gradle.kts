import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.flywaydb.core.Flyway
import org.jooq.codegen.GenerationTool
import org.jooq.codegen.JavaGenerator
import org.jooq.meta.jaxb.Configuration
import org.jooq.meta.jaxb.Database
import org.jooq.meta.jaxb.Generator
import org.jooq.meta.jaxb.Jdbc
import org.jooq.meta.jaxb.Target

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktor)
    alias(libs.plugins.ktlint)
}

buildscript {
    dependencies {
        classpath(platform(libs.embedded.postgres.binaries.bom))
        classpath(libs.jooq.codegen)
        classpath(libs.flyway.core)
        classpath(libs.flyway.database.postgresql)
        classpath(libs.postgresql)
        classpath(libs.embedded.postgres)
    }
}

group = "dev.silas"

repositories {
    mavenCentral()
}

application {
    mainClass.set("dev.silas.App")
}

val otelAgent =
    configurations.create("otelAgent") {
        isCanBeConsumed = false
        isTransitive = false
    }

dependencies {

    implementation(project(":frontend")) {
        targetConfiguration = "output"
    }

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.reactor)
    implementation(libs.kotlinx.coroutines.reactive)

    // ktor
    implementation(platform(libs.ktor.bom))
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.sessions)
    implementation(libs.ktor.client.java)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.server.websockets)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.conditional.headers)
    implementation(libs.ktor.serialization.kotlinx.json)

    // config
    implementation(libs.hoplite.core)

    // database
    implementation(libs.r2dbc.postgresql)
    implementation(libs.r2dbc.pool)
    implementation(libs.jooq)
    implementation(libs.flyway.core)
    implementation(libs.flyway.database.postgresql)
    implementation(libs.postgresql)

    // logging
    implementation(libs.logback.classic)
    implementation(libs.kotlin.logging)

    // monitoring
    implementation(libs.ktor.server.metrics.micrometer)
    implementation(libs.micrometer.registry.prometheus)
    otelAgent(libs.opentelemetry.javaagent)

    testImplementation(kotlin("test"))
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.assertk)
    testImplementation(libs.mockk)
    testImplementation(platform(libs.embedded.postgres.binaries.bom))
    testImplementation(libs.embedded.postgres)
}

val migrationsDir = layout.projectDirectory.dir("src/main/resources/db/migration")
val jooqOutputDir = layout.buildDirectory.dir("jooq-generated")

// starts a throwaway postgres, applies the flyway migrations and generates the jooq model from the result
val generateJooqClasses =
    tasks.register("generateJooqClasses") {
        inputs.dir(migrationsDir).withPathSensitivity(PathSensitivity.RELATIVE)
        outputs.dir(jooqOutputDir)
        outputs.cacheIf { true }
        val migrations = migrationsDir.asFile
        val output = jooqOutputDir.map { it.asFile }
        doLast {
            val target = output.get()
            target.deleteRecursively()
            target.mkdirs()
            EmbeddedPostgres
                .builder()
                .setLocaleConfig("locale", "en_US.UTF-8")
                .start()
                .use { embedded ->
                    Flyway
                        .configure()
                        .dataSource(embedded.postgresDatabase)
                        .locations("filesystem:${migrations.absolutePath}")
                        .load()
                        .migrate()
                    GenerationTool.generate(
                        Configuration()
                            .withGenerator(
                                Generator()
                                    .withName(JavaGenerator::class.qualifiedName)
                                    .withDatabase(
                                        Database()
                                            .withInputSchema("public")
                                            .withExcludes("flyway_schema_history"),
                                    ).withTarget(
                                        Target()
                                            .withEncoding("UTF-8")
                                            .withPackageName("dev.silas.stansted.db.model")
                                            .withDirectory(target.absolutePath),
                                    ),
                            ).withJdbc(
                                Jdbc()
                                    .withUrl(embedded.getJdbcUrl("postgres", "postgres"))
                                    .withDriver("org.postgresql.Driver"),
                            ),
                    )
                }
        }
    }

sourceSets.main {
    java.srcDir(generateJooqClasses)
}

// the opentelemetry agent is resolved at build time instead of being checked in
val prepareOtelAgent =
    tasks.register<Sync>("prepareOtelAgent") {
        from(otelAgent)
        into(layout.buildDirectory.dir("container/otel"))
        rename { "opentelemetry-javaagent.jar" }
    }

tasks.matching { it.name.startsWith("jib") }.configureEach {
    dependsOn(prepareOtelAgent)
}

tasks.test {
    useJUnitPlatform {
        excludeTags("manual")
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

ktlint {
    version.set(libs.versions.ktlint)
    filter {
        exclude { it.file.path.contains("jooq-generated") }
    }
}

jib {
    from {
        image = "eclipse-temurin:21-jre"
        platforms {
            platform {
                architecture = "arm64"
                os = "linux"
            }
        }
    }
    to {
        image = "ghcr.io/5v715/stansted"
        tags =
            when (val versionString = version.toString()) {
                "unspecified" -> setOf("latest")
                else -> setOf("latest", versionString)
            }
    }
    extraDirectories {
        paths {
            path {
                setFrom(layout.buildDirectory.dir("container"))
                into = "/data"
            }
        }
    }
    container {
        jvmFlags = listOf("-javaagent:/data/otel/opentelemetry-javaagent.jar")
    }
}
