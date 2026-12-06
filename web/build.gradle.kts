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
    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.browserless.test.spring)
    testRuntimeOnly(libs.junit.platform.launcher)
}

sourceSets {
    main {
        java {
            // Compile SystaPi's S-Touch core straight from the upstream tree, so fixes there go back as PRs
            srcDir("../SystaRESTServer/src")
            // Only the S-Touch core: never SystaPi's REST endpoints, which would bypass the edit lock
            include(
                "io/github/comdotlinux/**/*.java", // the include list covers the whole source set, our code too
                "de/freaklamarsch/systarest/ScreenTexts.java",
                "de/freaklamarsch/systarest/STouchCanvas.java",
                "de/freaklamarsch/systarest/FakeSTouch.java",
                "de/freaklamarsch/systarest/FakeSTouchDisplay.java",
                "de/freaklamarsch/systarest/STouchProtocol.java",
                "de/freaklamarsch/systarest/DeviceTouchSearch.java",
                "de/freaklamarsch/systarest/RTree.java",
                "de/freaklamarsch/systarest/RTreeNode.java",
                "de/freaklamarsch/systarest/ColorNamer.java",
            )
        }
    }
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
