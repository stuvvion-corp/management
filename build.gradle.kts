plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.spring)
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.dependency.management)
}

group = "org.stuvvion"
version = "0.0.1-SNAPSHOT"
description = "management"

kotlin {
    jvmToolchain((findProperty("javaVersion") as String? ?: System.getenv("JAVA_VERSION") ?: "25").toInt())
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=param-property")
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // Web reactivo (WebFlux es obligatorio: no añadir spring-boot-starter-web)
    implementation(libs.boot.webflux)
    implementation(libs.boot.validation)
    implementation(libs.boot.security)
    implementation(libs.boot.oauth2.resource.server)
    implementation(libs.boot.actuator)
    implementation(libs.boot.mail)
    implementation(libs.springdoc.webflux.ui)

    // Persistencia reactiva: R2DBC. JDBC existe SOLO para que Flyway migre.
    implementation(libs.boot.data.r2dbc)
    implementation(libs.r2dbc.postgresql)
    implementation(libs.boot.flyway)
    implementation(libs.flyway.postgresql)
    runtimeOnly(libs.postgresql.jdbc)

    // Caché: Caffeine (dev) o Redis (producción), elegida con management.cache.provider
    implementation(libs.caffeine)
    implementation(libs.boot.data.redis.reactive)

    // Observabilidad
    implementation(libs.micrometer.prometheus)
    implementation(libs.micrometer.tracing.otel)
    implementation(libs.otel.exporter.otlp)

    implementation(libs.jackson.kotlin)
    implementation(libs.kotlin.reflect)
    implementation(libs.reactor.kotlin)
    implementation(libs.coroutines.core)
    implementation(libs.coroutines.reactor)
    implementation(libs.serialization.json)

    testImplementation(libs.boot.test)
    testImplementation(libs.reactor.test)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.security.test)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.testcontainers.postgresql)
    testImplementation(libs.testcontainers.junit)
    testImplementation(libs.archunit.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}


tasks.withType<Test> {
    useJUnitPlatform()
}

tasks.test {
    useJUnitPlatform { excludeTags("integration") }
}

// Requires Docker (Testcontainers). Run: ./gradlew integrationTest
tasks.register<Test>("integrationTest") {
    description = "Integration tests with a real PostgreSQL instance (Testcontainers)."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    shouldRunAfter(tasks.test)
}

tasks.bootJar {
    archiveFileName.set("management.jar")
}