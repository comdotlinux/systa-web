plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
    alias(libs.plugins.vaadin)
    alias(libs.plugins.graalvm.native) apply false
}

// GraalVM native image: ./gradlew -Pnative bootBuildImage (the pom's -Pnative profile)
if (providers.gradleProperty("native").isPresent) {
    apply(plugin = libs.plugins.graalvm.native.get().pluginId)
}

group = "io.github.comdotlinux"
version = "1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
    maven("https://maven.vaadin.com/vaadin-addons")
}

dependencyManagement {
    imports {
        mavenBom(libs.vaadin.bom.get().toString())
    }
}

dependencies {
    // Only the free (Apache-2.0) components: the full platform bundles commercial ones that don't fit GPL-3.0
    implementation(libs.vaadin.core)
    // The pom's <optional>: on the bootRun and test classpaths, left out of the boot jar
    testAndDevelopmentOnly(libs.vaadin.dev)
    implementation(libs.vaadin.spring.boot.starter)
    implementation(libs.hilla.spring.boot.starter)
    // FakeSTouchDisplay (embedded SystaPi core) imports jakarta.json
    implementation(libs.jakarta.json.api)
    // Cloudflare Access in front: per-request identity from its JWT (SecurityConfig)
    implementation(libs.spring.boot.starter.security)
    implementation(libs.spring.security.oauth2.jose)
    // Heating values as metrics, pushed over OTLP (off by default): the metrics module alone, no actuator endpoints
    implementation(libs.spring.boot.micrometer.metrics)
    implementation(libs.micrometer.registry.otlp)
    // Boot's OTLP metrics export only starts with this module's OpenTelemetryProperties on the classpath. Micrometer
    // sends the metrics, so the OpenTelemetry SDK it brings stays out (memory on the Pi)
    implementation(libs.spring.boot.opentelemetry) {
        exclude(group = "io.opentelemetry")
    }
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.browserless.test.spring)
    testImplementation(libs.opentelemetry.proto)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

// Only the executable jar, like the Maven build
tasks.jar {
    enabled = false
}

tasks.test {
    useJUnitPlatform()
}

// Agent tools write their state (.omc/, with session transcripts) into the directory they run in; .gitignore keeps it
// out of git, this keeps it out of the jar (found in it 2026-12-06).
// Directory guides (AGENTS.md) may sit in any source directory; they do not belong in the jar.
tasks.processResources {
    exclude("**/.omc/**", "**/AGENTS.md")
}

// The production build writes styles.css.br/.gz next to styles.css, which browsers get instead of it; without this
// input a CSS-only change left the compressed copies stale (2026-12-06)
tasks.named("vaadinBuildFrontend") {
    inputs.dir("src/main/resources/META-INF/resources")
}
