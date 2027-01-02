/*
 * Minosoft
 * Copyright (C) 2020-2026 Moritz Zwerger
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.kutil.base64.Base64Util.fromBase64
import de.bixilon.kutil.base64.Base64Util.toBase64
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.hash.HashUtil
import de.bixilon.kutil.os.Architectures
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.stream.InputStreamUtil.copy
import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import de.bixilon.kutil.string.WhitespaceUtil.removeMultipleWhitespaces
import de.bixilon.kutil.string.WhitespaceUtil.trimWhitespaces
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.gradle.api.tasks.testing.Test
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.stream.Collectors


plugins {
    // Not 2.5: kutil (up to 1.32) finds observed fields through a class of kotlin-reflect that 2.5 no longer uses.
    kotlin("jvm") version "2.4.21"
    `jvm-test-suite`
    application
    id("com.github.ben-manes.versions") version "0.67.0"
    id("net.ltgt.errorprone") version "5.2.0" apply false
}

val minosoftJavaVersion = JavaLanguageVersion.of(25)

allprojects {
    pluginManager.withPlugin("java") {
        extensions.configure<JavaPluginExtension> {
            toolchain.languageVersion.set(minosoftJavaVersion)
            sourceCompatibility = JavaVersion.VERSION_25
            targetCompatibility = JavaVersion.VERSION_25
        }
        tasks.withType<JavaCompile>().configureEach {
            options.encoding = StandardCharsets.UTF_8.name()
            options.release.set(minosoftJavaVersion.asInt())
            options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
        }
        tasks.withType<Test>().configureEach {
            jvmArgs("--enable-native-access=ALL-UNNAMED")
            jvmArgs("--sun-misc-unsafe-memory-access=allow")
        }
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_25)
            compilerOptions.allWarningsAsErrors.set(true)
        }
    }
}

// Error Prone is the Java lint gate. It runs inside javac for the Java-only modules, so `-Werror` turns every enabled
// check into a build failure; the pre-commit hook compiles whichever of these modules a commit touches.
val errorProneVersion = "2.54.0"
val javaLintProjects = setOf("debug-core", "play-util", "debug-server-fabric", "character-test-fabric", "reference-server-neoforge", "guardrails")

// Checks that existing code violated when the gate was introduced (2026-12-03). They stay off only for the listed
// module so that every other check is enforced there today. This is debt: fix the findings and delete the entry; never
// add a name to make a change compile.
val javaLintDebt = mapOf(
    "play-util" to listOf(
        "DefaultPackage", "PatternMatchingInstanceof", "EmptyCatch", "StringSplitter", "UnusedVariable", "NonApiType",
        "CanonicalDuration", "ReferenceEquality", "FutureReturnValueIgnored", "SystemConsoleNull", "StringConcatToTextBlock",
        "StringCaseLocaleUsage", "RefactorSwitch", "OperatorPrecedence", "Finally", "DefaultCharset", "ArrayRecordComponent",
    ),
    "debug-server-fabric" to listOf("FutureReturnValueIgnored", "ArrayRecordComponent"),
)

subprojects {
    if (name !in javaLintProjects) return@subprojects
    pluginManager.withPlugin("java") {
        pluginManager.apply("net.ltgt.errorprone")
        dependencies.add("errorprone", "com.google.errorprone:error_prone_core:$errorProneVersion")
        // Guava and other libraries reference these annotations from class files; `-Xlint:classfile` needs them resolvable.
        dependencies.add("compileOnly", "com.google.errorprone:error_prone_annotations:$errorProneVersion")
        dependencies.add("testCompileOnly", "com.google.errorprone:error_prone_annotations:$errorProneVersion")
        tasks.withType<JavaCompile>().configureEach {
            (options as ExtensionAware).extensions.configure<net.ltgt.gradle.errorprone.ErrorProneOptions> {
                disableWarningsInGeneratedCode.set(true)
                javaLintDebt[project.name].orEmpty().forEach { disable(it) }
            }
        }
    }
}

fun getProperty(name: String): String {
    val value = property(name) ?: throw NullPointerException("Can not find $name property")
    return value.toString()
}

group = "de.bixilon.minosoft"
version = "0.1-pre"
var stable = false

val javafxVersion = getProperty("javafx.version")
val lwjglVersion = getProperty("lwjgl.version")
val ikonliVersion = getProperty("ikonli.version")
val nettyVersion = getProperty("netty.version")
val jacksonVersion = getProperty("jackson.version")
val kutilVersion = getProperty("kutil.version")
val fabricLoaderVersion = getProperty("fabric.loader.version")

val updates = properties["minosoft.updates"]?.toBoolean() ?: false

val os = properties["platform"]?.let { OSTypes[it] } ?: PlatformInfo.OS
val architecture = properties["architecture"]?.let { Architectures[it] } ?: PlatformInfo.ARCHITECTURE

logger.info("Building for ${os.name.lowercase()}, ${architecture.name.lowercase()}")

repositories {
    mavenCentral()
    maven("https://maven.fabricmc.net/")
}

buildscript {
    dependencies {
        classpath("de.bixilon:kutil:1.31")
    }
}

enum class Rendering {
    OPENGL,
    ;
}

val renderings = properties["rendering"]?.let { it.toString().split(",", ";").map { Rendering.valueOf(it.lowercase()) }.toSet() } ?: Rendering.values().toSet()
logger.info("Render system backends: $renderings")

var lwjglNatives = ""
var zstdNatives = ""
var javafxNatives = ""

when (os) {
    OSTypes.LINUX -> {
        lwjglNatives += "linux"
        zstdNatives += "linux"
        javafxNatives += "linux"

        when (architecture) {
            Architectures.AMD64 -> {
                zstdNatives += "_amd64"
            }

            Architectures.AARCH64, Architectures.ARM -> {
                lwjglNatives += "-arm64"
                zstdNatives += "_aarch64"
                javafxNatives += "-aarch64"
            }

            else -> throw IllegalArgumentException("Can not determinate linux natives on $architecture")
        }
    }

    OSTypes.MAC -> {
        lwjglNatives += "macos"
        zstdNatives += "darwin"
        javafxNatives += "mac"

        when (architecture) {
            Architectures.AMD64, Architectures.X86 -> {
                zstdNatives += "_x86_64"
            }

            Architectures.AARCH64, Architectures.ARM -> {
                lwjglNatives += "-arm64"
                zstdNatives += "_aarch64"
                javafxNatives += "-aarch64"
            }

            else -> throw IllegalArgumentException("Can not determinate macos natives on $architecture")
        }
    }

    OSTypes.WINDOWS -> {
        lwjglNatives += "windows"
        zstdNatives += "win"
        javafxNatives += "win"

        when (architecture) {
            Architectures.AMD64 -> {
                zstdNatives += "_amd64"
            }

            Architectures.X86 -> {
                lwjglNatives += "-x86"
                zstdNatives += "_x86"
                javafxNatives += "-x86"
            }

            Architectures.AARCH64, Architectures.ARM -> {
                lwjglNatives += "-arm64"
                zstdNatives += "_aarch64"
                // TODO: javafx for Windows on arm is not yet supported
            }

            else -> throw IllegalArgumentException("Can not determinate windows natives on $architecture")
        }
    }

    else -> {
        throw IllegalArgumentException("Can not determinate natives for $os on $architecture")
    }
}


testing {
    suites {
        val test by getting(JvmTestSuite::class) {
            useJUnitJupiter("5.14.4")

            dependencies {
                implementation(project())
                implementation("de.bixilon:kutil:$kutilVersion")
                implementation("org.jetbrains.kotlin:kotlin-test:2.4.21")
                implementation("com.github.ajalt.clikt:clikt:5.2.1")
                runtimeOnly("org.slf4j:slf4j-nop:2.0.20")
            }

            targets {
                all {
                    testTask.configure {
                        if (
                            (
                                System.getenv("MINOSOFT_OPENGL_IRIS_COMPUTE_TEST") == "true" ||
                                    System.getenv("MINOSOFT_OPENGL_IRIS_TARGETS_TEST") == "true"
                                ) &&
                            System.getProperty("os.name").contains("mac", ignoreCase = true)
                        ) {
                            jvmArgs("-XstartOnFirstThread")
                        }
                        filter {
                            isFailOnNoMatchingTests = true
                        }
                        testLogging {
                            exceptionFormat = TestExceptionFormat.FULL
                            showExceptions = true
                            showStandardStreams = true
                            events(
                                TestLogEvent.PASSED,
                                TestLogEvent.FAILED,
                                TestLogEvent.SKIPPED,
                                TestLogEvent.STANDARD_OUT,
                                TestLogEvent.STANDARD_ERROR,
                            )
                        }
                    }
                }
            }
            sources {
                kotlin {
                    setSrcDirs(listOf("src/test/java"))
                }
            }
        }


        val integrationTest by registering(JvmTestSuite::class) {
            useTestNG("7.12.0")

            dependencies {
                implementation(project())
                implementation(project(":render-contracts"))
                implementation(project(":debug-core"))
                compileOnly("org.xeustechnologies:jcl-core:2.8")

                implementation("org.objenesis:objenesis:3.7")

                // ToDo: Include dependencies from project
                implementation("de.bixilon:kutil:$kutilVersion")
                implementation("it.unimi.dsi:fastutil-core:8.5.19")
                implementation(platform("org.lwjgl:lwjgl-bom:$lwjglVersion"))
                implementation("org.lwjgl:lwjgl")
                implementation("org.lwjgl:lwjgl-glfw")
                implementation("org.lwjgl:lwjgl-opengl")
                runtimeOnly("org.lwjgl:lwjgl:$lwjglVersion:natives-$lwjglNatives")
                runtimeOnly("org.lwjgl:lwjgl-glfw:$lwjglVersion:natives-$lwjglNatives")
                runtimeOnly("org.lwjgl:lwjgl-opengl:$lwjglVersion:natives-$lwjglNatives")
                runtimeOnly("org.slf4j:slf4j-nop:2.0.20")
                // Test-only oracle: the pinned IE artifact bundles its original model splitter.
                runtimeOnly("com.google.guava:guava:32.1.2-jre")
                runtimeOnly("org.apache.commons:commons-lang3:3.12.0")

                implementation("de.bixilon:mbf-kotlin:1.0.3") { exclude("com.github.luben", "zstd-jni") }

                // netty
                netty("buffer")
                netty("handler")

                jacksonCore("core")
                jacksonCore("databind")
                jackson("module", "kotlin")
                jackson("datatype", "jsr310")
            }

            targets {
                all {
                    testTask.configure {
                        maxHeapSize = "2G"
                        if (
                            (System.getenv("MINOSOFT_OPENGL_TESSELLATION_TEST") == "true" || System.getenv("MINOSOFT_JEI_GPU") == "1") &&
                            System.getProperty("os.name").contains("mac", ignoreCase = true)
                        ) {
                            jvmArgs("-XstartOnFirstThread")
                        }
                        filter {
                            isFailOnNoMatchingTests = true
                        }
                        testLogging {
                            exceptionFormat = TestExceptionFormat.FULL
                            showExceptions = true
                            showStandardStreams = true
                            events(
                                TestLogEvent.PASSED,
                                TestLogEvent.FAILED,
                                TestLogEvent.SKIPPED,
                                TestLogEvent.STANDARD_OUT,
                                TestLogEvent.STANDARD_ERROR,
                            )
                        }
                        options {
                            val options = this as TestNGOptions
                            options.preserveOrder = true
                        }
                    }
                }
            }
            sources {
                java {
                    setSrcDirs(listOf("src/integration-test/java"))
                }
                kotlin {
                    setSrcDirs(listOf("src/integration-test/kotlin"))
                }
                resources {
                    setSrcDirs(listOf("src/integration-test/resources"))
                }
            }
        }
        val benchmark by registering(JvmTestSuite::class) {
            useTestNG("7.7.1")

            dependencies {
                implementation(project())

                implementation("org.objenesis:objenesis:3.7")

                // ToDo: Include dependencies from project
                implementation("de.bixilon:kutil:$kutilVersion")
            }

            targets {
                all {
                    testTask.configure {
                        filter {
                            isFailOnNoMatchingTests = false
                        }
                        testLogging {
                            exceptionFormat = TestExceptionFormat.FULL
                            showExceptions = true
                            showStandardStreams = true
                            events(
                                TestLogEvent.PASSED,
                                TestLogEvent.FAILED,
                                TestLogEvent.SKIPPED,
                                TestLogEvent.STANDARD_OUT,
                                TestLogEvent.STANDARD_ERROR,
                            )
                        }
                    }
                }
            }
            sources {
                kotlin {
                    setSrcDirs(listOf("src/benchmark/kotlin"))
                }
            }
        }
    }
}

val standardUnitTest = tasks.named<Test>("test")
val standardIntegrationTest = tasks.named<Test>("integrationTest")

tasks.register<Test>("geckoReferenceTest") {
    group = "verification"
    description = "Compares animation easing with an exact GeckoLib 4.4.4 artifact."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.runtime.GeckoUpstreamEasingTest")
        isFailOnNoMatchingTests = true
    }
    val reference = providers.gradleProperty("geckoReferenceJar")
    outputs.upToDateWhen { false }
    doFirst {
        require(reference.isPresent) { "Supply -PgeckoReferenceJar=<GeckoLib 4.4.4 jar>." }
        systemProperty("gecko.referenceJar", reference.get())
    }
}

tasks.register<Test>("geckoGeometryReferenceTest") {
    group = "verification"
    description = "Compares a Blockbench geometry export with pinned GeckoLib and Minecraft."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamGeometryTest")
        isFailOnNoMatchingTests = true
    }
    val reference = providers.gradleProperty("geckoReferenceJar")
    val minecraft = providers.gradleProperty("geckoMinecraftJar")
    outputs.upToDateWhen { false }
    doFirst {
        require(reference.isPresent && minecraft.isPresent) {
            "Supply -PgeckoReferenceJar=<GeckoLib jar> and -PgeckoMinecraftJar=<pinned intermediary jar>."
        }
        systemProperty("gecko.referenceJar", reference.get())
        systemProperty("gecko.minecraftJar", minecraft.get())
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
    }
}

tasks.register<Test>("geckoBakedGeometryReferenceTest") {
    group = "verification"
    description = "Compares Minosoft cube bakes with GeckoLib 4.4.4 baked geometry."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidate*")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.captureReferenceVertices")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.placedWorldVertexPairing")
        isFailOnNoMatchingTests = true
    }
    val required = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
    outputs.upToDateWhen { false }
    doFirst {
        for (name in required) {
            val value = providers.gradleProperty(name)
            require(value.isPresent) { "Supply -P$name=<pinned reference jar>." }
            systemProperty("gecko.$name", value.get())
        }
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
        systemProperty("gecko.ladderGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-face-ladder/assets/acceptance/geo/fixture.geo.json").absolutePath)
    }
}

tasks.register<Test>("geckoCandidateReferenceTest") {
    group = "verification"
    description = "Compares a candidate geometry export with GeckoLib 4.4.4 baked geometry."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateBakedPositions")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateRenderedCubePositions")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateHierarchyNeutralPositions")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateAnimatedHierarchyPositions")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.candidateUpstreamProcessorPoses")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateAnimatedHierarchyRejectsUnsupportedSyntax")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateHierarchyNeutralUvs")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateHierarchyNeutralNormals")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateHierarchyNeutralOrder")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateRenderedCubeUvs")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateRenderedCubeNormals")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateRenderedCubeWinding")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateFacingPositions")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateFacingUvs")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.candidateRejectsChangedGeometry")
        isFailOnNoMatchingTests = true
    }
    val required = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
    outputs.upToDateWhen { false }
    doFirst {
        for (name in required) {
            val value = providers.gradleProperty(name)
            require(value.isPresent) { "Supply -P$name=<pinned reference jar>." }
            systemProperty("gecko.$name", value.get())
        }
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
        systemProperty("gecko.ladderGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-face-ladder/assets/acceptance/geo/fixture.geo.json").absolutePath)
        val candidate = providers.gradleProperty("geckoCandidate")
        require(candidate.isPresent) { "Supply -PgeckoCandidate=<export directory>." }
        systemProperty("gecko.candidateGeometry", candidate.get())
    }
}

tasks.register<Test>("geckoNaturalistGeometryReferenceTest") {
    group = "verification"
    description = "Compares a pinned Naturalist geometry snapshot with GeckoLib."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        for (method in listOf("candidateRenderedCubePositions", "candidateRenderedCubeUvs", "candidateRenderedCubeNormals", "candidateRenderedCubeWinding", "candidateHierarchyNeutralPositions", "candidateHierarchyNeutralUvs", "candidateHierarchyNeutralNormals", "candidateHierarchyNeutralOrder", "candidateBakedPositions", "candidateFacingPositions", "candidateFacingUvs")) {
            includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.$method")
        }
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        systemProperty("gecko.candidateGeometry", providers.gradleProperty("geckoNaturalistGeometry").orNull ?: error("Supply -PgeckoNaturalistGeometry=<verified snapshot>."))
    }
}

tasks.register<Test>("geckoNaturalistAlligatorGeometryReferenceTest") {
    group = "verification"
    description = "Compares the pinned Naturalist alligator geometry snapshot with GeckoLib."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        for (method in listOf("candidateRenderedCubePositions", "candidateRenderedCubeUvs", "candidateRenderedCubeNormals", "candidateRenderedCubeWinding", "candidateHierarchyNeutralPositions", "candidateHierarchyNeutralUvs", "candidateHierarchyNeutralNormals", "candidateHierarchyNeutralOrder", "candidateBakedPositions", "candidateFacingPositions", "candidateFacingUvs")) {
            includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.$method")
        }
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        systemProperty("gecko.candidateGeometry", providers.gradleProperty("geckoNaturalistAlligatorGeometry").orNull ?: error("Supply -PgeckoNaturalistAlligatorGeometry=<verified snapshot>."))
    }
}

tasks.register<Test>("geckoNaturalistExpressionsReferenceTest") {
    group = "verification"
    description = "Compares pinned Naturalist animation-time expressions through the GeckoLib animation processor."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistFlyingExpressions")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        systemProperty("gecko.naturalistJar", providers.gradleProperty("geckoNaturalistJar").orNull ?: error("Supply -PgeckoNaturalistJar=<pinned jar>."))
        systemProperty("gecko.fixtureAnimation", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/animations/fixture.animation.json").absolutePath)
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
    }
}

tasks.register<Test>("geckoNaturalistAnimationCorpusTest") {
    group = "verification"
    description = "Compares pinned Naturalist animation structure and numeric keyframe components with GeckoLib."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.naturalistAnimationCorpus")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        systemProperty("gecko.naturalistJar", providers.gradleProperty("geckoNaturalistJar").orNull ?: error("Supply -PgeckoNaturalistJar=<pinned jar>."))
    }
}

tasks.register<Test>("geckoNaturalistAnimationReferenceTest") {
    group = "verification"
    description = "Compares pinned Naturalist animation structure with GeckoLib."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.candidateAnimationStructure")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistFireflyProcessorPoses")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        systemProperty("gecko.candidateAnimation", providers.gradleProperty("geckoNaturalistGeometry").orNull ?: error("Supply -PgeckoNaturalistGeometry=<verified snapshot>."))
        systemProperty("gecko.candidateGeometry", providers.gradleProperty("geckoNaturalistGeometry").get())
    }
}

tasks.register<Test>("geckoNaturalistAlligatorAnimationReferenceTest") {
    group = "verification"
    description = "Compares pinned Naturalist alligator animations with GeckoLib."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.candidateAnimationStructure")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistAlligatorProcessorPoses")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        val snapshot = providers.gradleProperty("geckoNaturalistAlligatorGeometry").get()
        systemProperty("gecko.candidateAnimation", snapshot)
        systemProperty("gecko.candidateGeometry", snapshot)
    }
}

tasks.register<Test>("geckoNaturalistAlligatorGlowReferenceTest") {
    group = "verification"
    description = "Executes the pinned GeckoLib glow-mask processor on Naturalist's alligator textures."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter { includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistAlligatorGlowMaskReference"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) systemProperty("gecko.$name", providers.gradleProperty(name).get())
        systemProperty("gecko.candidateGeometry", providers.gradleProperty("geckoNaturalistAlligatorGeometry").get())
        systemProperty("gecko.glowReferenceOutput", providers.gradleProperty("geckoNaturalistAlligatorGlowOutput").get())
    }
}

tasks.register<Test>("geckoNaturalistAlligatorGlowRouteTest") {
    group = "verification"
    description = "Checks the retained alligator glow route against upstream derived textures."
    dependsOn(tasks.named("integrationTestClasses"), "geckoNaturalistAlligatorGlowReferenceTest")
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoaderTest.Naturalist alligator automatic glow route*"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.naturalistAlligatorGeometry", providers.gradleProperty("geckoNaturalistAlligatorGeometry").get())
        systemProperty("gecko.naturalistAlligatorGlowOutput", providers.gradleProperty("geckoNaturalistAlligatorGlowOutput").get())
    }
}

tasks.register<Test>("geckoNaturalistFireflyRouteTest") {
    group = "verification"
    description = "Checks the pinned firefly's retained texture layers and tracked glow selection."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoaderTest.Naturalist firefly route*"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.naturalistGeometry", providers.gradleProperty("geckoNaturalistGeometry").get())
    }
}

tasks.register<Test>("geckoNaturalistAlligatorCaptureTest") {
    group = "verification"
    description = "Captures pinned Naturalist alligator vertices from GeckoLib."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter { includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistAlligatorReferenceVertices"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) systemProperty("gecko.$name", providers.gradleProperty(name).get())
        systemProperty("gecko.candidateGeometry", providers.gradleProperty("geckoNaturalistAlligatorGeometry").get())
        systemProperty("gecko.candidateVerticesOutput", providers.gradleProperty("geckoNaturalistAlligatorVertices").get())
    }
}

tasks.register<Test>("geckoNaturalistAlligatorRenderTest") {
    group = "verification"
    description = "Renders pinned Naturalist alligator and upstream vertices."
    dependsOn(tasks.named("integrationTestClasses"), "geckoNaturalistAlligatorCaptureTest", "geckoNaturalistAlligatorGlowReferenceTest")
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.naturalistFixture", "alligator")
        systemProperty("gecko.candidate", providers.gradleProperty("geckoNaturalistAlligatorGeometry").get())
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoNaturalistAlligatorRenderOutput").get())
        systemProperty("gecko.candidateVertices", providers.gradleProperty("geckoNaturalistAlligatorVertices").get())
        systemProperty("gecko.naturalistAlligatorGlowOutput", providers.gradleProperty("geckoNaturalistAlligatorGlowOutput").get())
    }
}

tasks.register<Test>("geckoNaturalistAlligatorVisualParityTest") {
    group = "verification"
    description = "Compares pinned Naturalist alligator diagnostic pixels."
    dependsOn("geckoNaturalistAlligatorRenderTest")
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateVisualParityTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.naturalistFixture", "alligator")
        systemProperty("gecko.candidate", providers.gradleProperty("geckoNaturalistAlligatorGeometry").get())
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoNaturalistAlligatorRenderOutput").get())
        systemProperty("gecko.naturalistAlligatorGlowOutput", providers.gradleProperty("geckoNaturalistAlligatorGlowOutput").get())
    }
}

tasks.register<Test>("geckoNaturalistCaptureTest") {
    group = "verification"
    description = "Captures pinned Naturalist firefly vertices from GeckoLib."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter { includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistFireflyReferenceVertices"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) systemProperty("gecko.$name", providers.gradleProperty(name).get())
        systemProperty("gecko.candidateGeometry", providers.gradleProperty("geckoNaturalistGeometry").get())
        systemProperty("gecko.candidateVerticesOutput", providers.gradleProperty("geckoNaturalistVertices").get())
    }
}

tasks.register<Test>("geckoNaturalistRenderTest") {
    group = "verification"
    description = "Renders pinned Naturalist firefly and upstream vertices."
    dependsOn(tasks.named("integrationTestClasses"), "geckoNaturalistCaptureTest")
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.naturalistFixture", "true")
        systemProperty("gecko.minecraftJar", providers.gradleProperty("geckoMinecraftJar").get())
        systemProperty("gecko.candidate", providers.gradleProperty("geckoNaturalistGeometry").get())
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoNaturalistRenderOutput").get())
        systemProperty("gecko.candidateVertices", providers.gradleProperty("geckoNaturalistVertices").get())
    }
}

tasks.register<Test>("geckoNaturalistVisualParityTest") {
    group = "verification"
    description = "Compares paired pinned Naturalist diagnostic pixels."
    dependsOn("geckoNaturalistRenderTest")
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateVisualParityTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.naturalistFixture", "true")
        systemProperty("gecko.candidate", providers.gradleProperty("geckoNaturalistGeometry").get())
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoNaturalistRenderOutput").get())
    }
}

tasks.register<Test>("geckoReferenceCaptureTest") {
    group = "verification"
    description = "Captures GeckoLib renderer vertices for the face-ladder fixture."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.captureReferenceVertices")
        isFailOnNoMatchingTests = true
    }
    val required = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
    outputs.upToDateWhen { false }
    doFirst {
        for (name in required) {
            val value = providers.gradleProperty(name)
            require(value.isPresent) { "Supply -P$name=<pinned reference jar>." }
            systemProperty("gecko.$name", value.get())
        }
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
        systemProperty("gecko.ladderGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-face-ladder/assets/acceptance/geo/fixture.geo.json").absolutePath)
        val output = providers.gradleProperty("geckoReferenceOutput")
        require(output.isPresent) { "Supply -PgeckoReferenceOutput=<new JSON file>." }
        systemProperty("gecko.captureOutput", output.get())
        systemProperty("gecko.repository", projectDir.absolutePath)
    }
}

tasks.register<Test>("geckoAnimationReferenceTest") {
    group = "verification"
    description = "Compares Blockbench animation exports with pinned GeckoLib and Minecraft."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.Blockbench*")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.easingKeyframeComparisons")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.easingArgumentComparisons")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.easingBoundaryComparisons")
        isFailOnNoMatchingTests = true
    }
    val required = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar")
    outputs.upToDateWhen { false }
    doFirst {
        for (name in required) {
            val value = providers.gradleProperty(name)
            require(value.isPresent) { "Supply -P$name=<pinned reference jar>." }
            systemProperty("gecko.$name", value.get())
        }
        systemProperty("gecko.fixtureAnimation", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/animations/fixture.animation.json").absolutePath)
    }
}

tasks.register<Test>("geckoItemFeatureParityTest") {
    group = "verification"
    description = "Replay a Minecraft GeoItem trace through the routed Minosoft item feature."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoItemFeatureParityTest.itemFeatureMatchesCapturedClock")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst { systemProperty("gecko.repository", projectDir.absolutePath) }
}

tasks.register<Test>("geckoBlockFacingParityTest") {
    group = "verification"
    description = "Compare routed Gecko block facing transforms with the captured Minecraft renderer."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoItemFeatureParityTest.itemFeatureMatchesCapturedClock")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.repository", projectDir.absolutePath)
        systemProperty("gecko.blockFacingTrace", providers.gradleProperty("geckoWorldTrace").get())
        systemProperty("gecko.blockFacingOutput", providers.gradleProperty("geckoBlockFacingOutput").get())
    }
}

tasks.register<Test>("geckoBlockLightReferenceTest") {
    mustRunAfter("geckoPlacedWorldVertexTest")
    group = "verification"
    description = "Execute captured Minecraft world lighting and Minosoft shade on shared GPU normals."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoBlockLightReferenceTest.compareCapturedWorldLights")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.repository", projectDir.absolutePath)
        systemProperty("gecko.worldTrace", providers.gradleProperty("geckoWorldTrace").get())
        systemProperty("gecko.blockLightOutput", providers.gradleProperty("geckoBlockLightOutput").get())
        providers.gradleProperty("geckoPlacedVertexOutput").orNull?.let { systemProperty("gecko.placedVertexOutput", it) }
    }
}

tasks.register<Test>("geckoScaleNormalHistoryGpuTest") {
    mustRunAfter("geckoScaleLadderReferenceCaptureTest", "geckoNormalScaleRangeReferenceTest")
    group = "verification"
    description = "Replay positive-scale ladder normals through the experimental GPU candidate."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoScaleNormalHistoryGpuTest.replayLayeredScaleNormals")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.repository", projectDir.absolutePath)
        for (name in listOf("geckoScaleNormalReference", "geckoScaleNormalStages", "geckoScaleNormalLight", "geckoScaleNormalOutput"))
            systemProperty("gecko." + name.removePrefix("gecko").replaceFirstChar { it.lowercase() }, providers.gradleProperty(name).get())
        providers.gradleProperty("geckoNormalScaleRange").orNull?.let { systemProperty("gecko.normalScaleRange", it) }
    }
}

tasks.register<Test>("geckoBlockPaletteAuditTest") {
    group = "verification"
    description = "Compare Minecraft block palette states with the loaded Minosoft registry."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoBlockPaletteAuditTest.compareMinecraftPalette")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.worldTrace", providers.gradleProperty("geckoWorldTrace").get())
        systemProperty("gecko.paletteAuditOutput", providers.gradleProperty("geckoPaletteAuditOutput").get())
        systemProperty("gecko.referenceJar", providers.gradleProperty("geckoReferenceJar").get())
    }
}

tasks.register<Test>("geckoWorldFeatureParityTest") {
    group = "verification"
    description = "Compare live Minecraft entity poses with Minosoft's entity skeletal feature."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoWorldFeatureParityTest.featureUpdatesMatchWorldTrace")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.worldTrace", providers.gradleProperty("geckoWorldTrace").get())
        systemProperty("gecko.worldFeatureOutput", providers.gradleProperty("geckoWorldFeatureOutput").get())
        systemProperty("gecko.worldFixture", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror").absolutePath)
        systemProperty("gecko.repository", projectDir.absolutePath)
    }
}

tasks.register<Test>("geckoPlacedWorldVertexTest") {
    group = "verification"
    description = "Pair captured Minecraft block vertices with the Minosoft baked fixture."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter { includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest.placedWorldVertexPairing"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.worldTrace", providers.gradleProperty("geckoWorldTrace").get())
        providers.gradleProperty("geckoPlacedVertexOutput").orNull?.let { systemProperty("gecko.placedVertexOutput", it) }
        systemProperty("gecko.worldFixture", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror").absolutePath)
        systemProperty("gecko.repository", projectDir.absolutePath)
    }
}

tasks.register<Test>("geckoWorldPoseParityTest") {
    group = "verification"
    description = "Compare live Minecraft entity poses against the Minosoft animation evaluator."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoWorldPoseParityTest.worldWavePoseMatches")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        val trace = providers.gradleProperty("geckoWorldTrace").get()
        val output = providers.gradleProperty("geckoWorldPoseOutput").get()
        systemProperty("gecko.worldTrace", trace)
        systemProperty("gecko.worldPoseOutput", output)
        systemProperty("gecko.worldFixture", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror").absolutePath)
        systemProperty("gecko.repository", projectDir.absolutePath)
    }
}

tasks.register<Test>("geckoClipReplayTest") {
    group = "verification"
    description = "Replays captured diagnostic clip-space quads in isolated framebuffers."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoClipReplayTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.clipGame", providers.gradleProperty("geckoClipGame").get())
        systemProperty("gecko.clipNative", providers.gradleProperty("geckoClipNative").get())
        systemProperty("gecko.clipOutput", providers.gradleProperty("geckoClipOutput").get())
        systemProperty("gecko.clipRepository", projectDir.absolutePath)
    }
}

tasks.register<Test>("geckoWaveCoverageReplayTest") {
    group = "verification"
    description = "Replays the captured wave-face clip coordinates in a controlled framebuffer."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoWaveCoverageReplayTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.waveGame", providers.gradleProperty("geckoWaveGame").get())
        systemProperty("gecko.waveNative", providers.gradleProperty("geckoWaveNative").get())
        systemProperty("gecko.waveOutput", providers.gradleProperty("geckoWaveOutput").get())
        systemProperty("gecko.waveRepository", projectDir.absolutePath)
    }
}

tasks.register<Test>("geckoCandidateAnimationReferenceTest") {
    group = "verification"
    description = "Compares a candidate animation export with pinned GeckoLib and Minecraft."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.candidateAnimationStructure")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.candidateConstantEasedAnimation")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.candidateAnimationRejectsChangedBytes")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest.candidateUnsupportedAnimationIsNotClaimed")
        isFailOnNoMatchingTests = true
    }
    val required = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar")
    outputs.upToDateWhen { false }
    doFirst {
        for (name in required) {
            val value = providers.gradleProperty(name)
            require(value.isPresent) { "Supply -P$name=<pinned reference jar>." }
            systemProperty("gecko.$name", value.get())
        }
        systemProperty("gecko.fixtureAnimation", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/animations/fixture.animation.json").absolutePath)
        val candidate = providers.gradleProperty("geckoCandidate")
        require(candidate.isPresent) { "Supply -PgeckoCandidate=<export directory>." }
        systemProperty("gecko.candidateAnimation", candidate.get())
    }
}

tasks.register<Test>("geckoWorldDeltaClockControlTest") {
    group = "verification"
    description = "Confirms the previous delta clock reproduces the retained Minecraft timing mismatch."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.worldTimingDeltaClockControls")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        systemProperty("gecko.fixtureAnimation", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/animations/fixture.animation.json").absolutePath)
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
    }
}

tasks.register<Test>("geckoWorldClockReferenceTest") {
    group = "verification"
    description = "Replays retained Minecraft world timing against GeckoLib and the Minosoft controller."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.worldTimingTraces")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        systemProperty("gecko.fixtureAnimation", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/animations/fixture.animation.json").absolutePath)
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
    }
}

tasks.register<Test>("geckoItemClockReferenceTest") {
    group = "verification"
    description = "Replays a captured GeckoLib item clock against the Minosoft controller."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.itemClockTrace")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).orNull ?: error("Supply -P$name=<pinned jar>."))
        }
        systemProperty("gecko.fixtureAnimation", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/animations/fixture.animation.json").absolutePath)
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
    }
}

tasks.register<Test>("geckoControllerReferenceTest") {
    group = "verification"
    description = "Compares controller transitions with pinned GeckoLib and Minecraft."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamController*Test")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.candidate*")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.scaleLadderReferenceVertices")
        excludeTestsMatching("*positive determinant normal scale factors agree across broad finite inputs*")
        excludeTestsMatching("*reflected and zero normal scale factors match reference bits*")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistFireflyProcessorPoses")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistAlligatorProcessorPoses")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistAlligatorReferenceVertices")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistAlligatorGlowMaskReference")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistFireflyReferenceVertices")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.naturalistFlyingExpressions")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.worldTimingTraces")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.worldTimingDeltaClockControls")
        isFailOnNoMatchingTests = true
    }
    val required = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
    outputs.upToDateWhen { false }
    doFirst {
        for (name in required) {
            val value = providers.gradleProperty(name)
            require(value.isPresent) { "Supply -P$name=<pinned reference jar>." }
            systemProperty("gecko.$name", value.get())
        }
        systemProperty("gecko.fixtureAnimation", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/animations/fixture.animation.json").absolutePath)
        systemProperty("gecko.fixtureGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko/assets/acceptance/geo/fixture.geo.json").absolutePath)
    }
}

tasks.register<Test>("geckoOddZeroScaleReferenceTest") {
    group = "verification"
    description = "Checks native reflected and zero normal-scale factors against the pinned reference."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("*reflected and zero normal scale factors match reference bits*")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).get())
        }
    }
}

tasks.register<Test>("geckoNormalScaleRangeReferenceTest") {
    group = "verification"
    description = "Checks native normal-scale factor packing across pinned reference inputs."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("*positive determinant normal scale factors agree across broad finite inputs*")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")) {
            systemProperty("gecko.$name", providers.gradleProperty(name).get())
        }
        providers.gradleProperty("geckoNormalScaleRangeOutput").orNull?.let {
            systemProperty("gecko.repository", projectDir.absolutePath)
            systemProperty("gecko.normalScaleRangeOutput", it)
        }
    }
}

tasks.register<Test>("geckoRenderTest") {
    group = "verification"
    description = "Runs the isolated real-OpenGL Blockbench Gecko fixture."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoFixtureOpenGlTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoEyesShaderReferenceTest")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    systemProperty("gecko.renderEnabled", "true")
    systemProperty("gecko.repository", projectDir.absolutePath)
    providers.gradleProperty("geckoRenderOutput").orNull?.let { systemProperty("gecko.renderOutput", it) }
    providers.gradleProperty("geckoReferenceVertices").orNull?.let { systemProperty("gecko.referenceVertices", it) }
    providers.gradleProperty("geckoMinecraftJar").orNull?.let { systemProperty("gecko.minecraftJar", it) }
}

tasks.register<Test>("geckoEyesFogParityTest") {
    group = "verification"
    description = "Compare fogged eyes-layer GPU color against the pinned Minecraft fragment."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoFixtureOpenGlTest")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    systemProperty("gecko.renderEnabled", "true")
    systemProperty("gecko.requireEyesFogParity", "true")
    systemProperty("gecko.repository", projectDir.absolutePath)
    doFirst { systemProperty("gecko.minecraftJar", providers.gradleProperty("geckoMinecraftJar").get()) }
}

tasks.register<Test>("geckoCutoutFogParityTest") {
    group = "verification"
    description = "Compare skeletal cutout fog RGB against the pinned Minecraft fragment."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoFixtureOpenGlTest")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    systemProperty("gecko.renderEnabled", "true")
    systemProperty("gecko.requireCutoutFogParity", "true")
    doFirst { systemProperty("gecko.minecraftJar", providers.gradleProperty("geckoMinecraftJar").get()) }
}

tasks.register<Test>("geckoFogFrameStateTest") {
    group = "verification"
    description = "Checks retained fog-shape upload into Iris frame uniforms."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.shader.pipeline.IrisFrameStateTest.only declared standard frame uniforms upload")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
}

tasks.register<Test>("geckoFogShapeSelectionTest") {
    group = "verification"
    description = "Checks bounded automatic fog-shape selection and state invalidation."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.camera.fog.FogShapeSelectionTest")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
}

tasks.register<Test>("geckoFogColorReferenceTest") {
    group = "verification"
    description = "Compare the fog-color model to a retained rainy Minecraft reference."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.camera.fog.FogColorReferenceTest")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst { systemProperty("gecko.fogReferenceManifest", providers.gradleProperty("geckoFogReferenceManifest").get()) }
}

tasks.register<Test>("geckoFogUploadTest") {
    group = "verification"
    description = "Checks retained fog-shape routing to the selected native program."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.renderer.renderer.pipeline.RendererPipelineTest.retained fog synchronization*")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
}

tasks.register<Test>("geckoIrisNormalTest") {
    group = "verification"
    description = "Checks skeletal shader-pack bridges and flat-normal correction in OpenGL."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.shader.pipeline.IrisLegacyShaderTransformerTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.shader.pipeline.IrisBlockAtlasShaderTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.shader.pipeline.OpenGlIrisShadowParityTest.skeletal*")
        isFailOnNoMatchingTests = true
    }
    environment("MINOSOFT_OPENGL_IRIS_TARGETS_TEST", "true")
    outputs.upToDateWhen { false }
}

tasks.register<Test>("geckoScaleLadderReferenceCaptureTest") {
    group = "verification"
    description = "Captures the scale ladder with explicit non-finite normal diagnostics."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter { includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.scaleLadderReferenceVertices"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        for (name in listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar"))
            systemProperty("gecko.$name", providers.gradleProperty(name).get())
        systemProperty("gecko.candidateGeometry", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder").absolutePath)
        systemProperty("gecko.candidateVerticesOutput", providers.gradleProperty("geckoScaleReferenceOutput").get())
        providers.gradleProperty("geckoScaleCubeAuditOutput").orNull?.let {
            systemProperty("gecko.repository", projectDir.absolutePath)
            systemProperty("gecko.scaleCubeAuditOutput", it)
        }
        providers.gradleProperty("geckoScaleIntermediateOutput").orNull?.let {
            systemProperty("gecko.repository", projectDir.absolutePath)
            systemProperty("gecko.scaleIntermediateOutput", it)
        }
    }
}

tasks.register<Test>("geckoCandidateCaptureTest") {
    group = "verification"
    description = "Captures upstream renderer vertices for an exact Gecko candidate."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter { includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.candidateReferenceVertices"); isFailOnNoMatchingTests = true }
    val required = listOf("geckoReferenceJar", "geckoMinecraftJar", "geckoDfuJar", "geckoCommonsJar", "geckoAuthlibJar", "geckoJomlJar", "geckoGuavaJar", "geckoFastutilJar", "geckoLoggingJar")
    outputs.upToDateWhen { false }
    doFirst {
        for (name in required) systemProperty("gecko.$name", providers.gradleProperty(name).get())
        systemProperty("gecko.candidateGeometry", providers.gradleProperty("geckoCandidate").get())
        systemProperty("gecko.candidateVerticesOutput", providers.gradleProperty("geckoCandidateVertices").get())
    }
}

tasks.register<Test>("geckoScaleLadderPairedDiagnosticTest") {
    group = "verification"
    description = "Render safe scale-ladder reference frames beside native views; excludes unsafe normals."
    dependsOn(tasks.named("integrationTestClasses"), "geckoScaleLadderReferenceCaptureTest")
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.repository", projectDir.absolutePath)
        systemProperty("gecko.candidate", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder").absolutePath)
        systemProperty("gecko.candidateVertices", providers.gradleProperty("geckoScaleReferenceOutput").get())
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoScalePairedOutput").get())
        systemProperty("gecko.scaleSafeReference", "true")
    }
}

tasks.register<Test>("geckoScaleLadderGeometryDiagnosticTest") {
    group = "verification"
    description = "Render all scale-ladder poses in an unshaded geometry-only diagnostic."
    dependsOn(tasks.named("integrationTestClasses"), "geckoScaleLadderReferenceCaptureTest")
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.repository", projectDir.absolutePath)
        systemProperty("gecko.candidate", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder").absolutePath)
        systemProperty("gecko.candidateVertices", providers.gradleProperty("geckoScaleReferenceOutput").get())
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoScaleGeometryOutput").get())
        systemProperty("gecko.scaleSafeReference", "true")
        systemProperty("gecko.scaleGeometryOnly", "true")
        systemProperty("gecko.scaleMinecraftJar", providers.gradleProperty("geckoMinecraftJar").get())
        providers.gradleProperty("geckoScaleQuadInputs").orNull?.let { systemProperty("gecko.scaleQuadInputs", it) }
        providers.gradleProperty("geckoScaleViewportWidth").orNull?.let { systemProperty("gecko.scaleViewportWidth", it) }
        providers.gradleProperty("geckoScaleViewportHeight").orNull?.let { systemProperty("gecko.scaleViewportHeight", it) }
        if (providers.gradleProperty("geckoScaleExperimentalGameDepth").orNull == "true") {
            systemProperty("gecko.experimentalGameDepth", "true")
            systemProperty("gecko.experimentalViewportWidth", providers.gradleProperty("geckoScaleExperimentWidth").get())
            systemProperty("gecko.experimentalViewportHeight", providers.gradleProperty("geckoScaleExperimentHeight").get())
            systemProperty("gecko.experimentalGuiScale", providers.gradleProperty("geckoScaleExperimentGuiScale").get())
        }
    }
}

tasks.register<Test>("geckoScaleLadderRenderTest") {
    group = "verification"
    description = "Renders the retained scale ladder as native diagnostic views."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateSparseFrameTest")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    doFirst {
        systemProperty("gecko.repository", projectDir.absolutePath)
        systemProperty("gecko.candidate", projectDir.resolve("src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder").absolutePath)
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoScaleRenderOutput").get())
    }
}

tasks.register<Test>("geckoCandidateRenderTest") {
    providers.gradleProperty("geckoSheetFront").orNull?.let { systemProperty("gecko.sheetFront", it) }
    providers.gradleProperty("geckoSheetKeys").orNull?.let { systemProperty("gecko.sheetKeys", it) }
    group = "verification"
    description = "Captures neutral candidate views with the native skeletal shader."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateSparseFrameTest")
        isFailOnNoMatchingTests = true
    }
    outputs.upToDateWhen { false }
    mustRunAfter("geckoCandidateCaptureTest")
    providers.gradleProperty("geckoCandidateVertices").orNull?.let { systemProperty("gecko.candidateVertices", it) }
    providers.gradleProperty("geckoUnshadedControl").orNull?.let { systemProperty("gecko.unshadedControl", it) }
    providers.gradleProperty("geckoTriggerApiControl").orNull?.let { systemProperty("gecko.triggerApiControl", it) }
    providers.gradleProperty("geckoQuadIsolation").orNull?.let { systemProperty("gecko.quadIsolation", it) }
    providers.gradleProperty("geckoLadderCameraManifest").orNull?.let { systemProperty("gecko.ladderCameraManifest", it) }
    providers.gradleProperty("geckoExperimentalGameDepth").orNull?.let { systemProperty("gecko.experimentalGameDepth", it) }
    providers.gradleProperty("geckoExperimentalLocalPositions").orNull?.let { systemProperty("gecko.experimentalLocalPositions", it) }
    providers.gradleProperty("geckoPreviewReferenceCheck").orNull?.let { systemProperty("gecko.previewReferenceCheck", it) }
    providers.gradleProperty("geckoExperimentalViewportWidth").orNull?.let { systemProperty("gecko.experimentalViewportWidth", it) }
    providers.gradleProperty("geckoExperimentalViewportHeight").orNull?.let { systemProperty("gecko.experimentalViewportHeight", it) }
    providers.gradleProperty("geckoExperimentalWaveUvProbe").orNull?.let { systemProperty("gecko.experimentalWaveUvProbe", it) }
    providers.gradleProperty("geckoExperimentalGuiScale").orNull?.let { systemProperty("gecko.experimentalGuiScale", it) }
    providers.gradleProperty("geckoExperimentalGuiModelScale").orNull?.let { systemProperty("gecko.experimentalGuiModelScale", it) }
    providers.gradleProperty("geckoExperimentalGuiUlpBias").orNull?.let { systemProperty("gecko.experimentalGuiUlpBias", it) }
    systemProperty("gecko.repository", projectDir.absolutePath)
    doFirst {
        systemProperty("gecko.candidate", providers.gradleProperty("geckoCandidate").get())
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoCandidateRenderOutput").get())
    }
}

tasks.register<Test>("geckoCandidateVisualParityTest") {
    group = "verification"
    description = "Strictly compares paired candidate diagnostic images."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter { includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateVisualParityTest"); isFailOnNoMatchingTests = true }
    outputs.upToDateWhen { false }
    mustRunAfter("geckoCandidateRenderTest")
    doFirst {
        systemProperty("gecko.candidate", providers.gradleProperty("geckoCandidate").get())
        systemProperty("gecko.candidateRenderOutput", providers.gradleProperty("geckoCandidateRenderOutput").get())
    }
}

// Candidate preflight uses the same real content loader as integration tests.
tasks.register<Test>("geckoCandidateTest") {
    group = "verification"
    description = "Preflights a Content Forge Gecko export and writes a scoped evidence report."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.generation.GeckoCandidatePreflightTest")
        includeTestsMatching("de.bixilon.minosoft.assets.model.generation.GeckoCandidateFeatureAuditTest")
        isFailOnNoMatchingTests = true
    }
    val candidate = providers.gradleProperty("geckoCandidate")
    val report = providers.gradleProperty("geckoReport")
    // Inputs and destination are supplied at invocation time; always execute.
    outputs.upToDateWhen { false }
    doFirst {
        require(candidate.isPresent && report.isPresent) {
            "Supply -PgeckoCandidate=<export directory> and -PgeckoReport=<new report path>."
        }
        systemProperty("gecko.candidate", candidate.get())
        systemProperty("gecko.report", report.get())
        systemProperty("gecko.consumerRoot", projectDir.absolutePath)
    }
}

tasks.register<Test>("geckoCoreTest") {
    group = "verification"
    description = "Runs the existing Gecko parser, runtime and skeletal binding regression tests."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.*")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.SkeletalEntityRoutesTest")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.runtime.SkeletalAnimationRuntimeTest")
        includeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.expression.SkeletalExpressionTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.binding.SkeletalModelBinderTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.mesh.SkeletalMeshUtilTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.util.mesh.builder.quad.IndexUtilTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.instance.TransformInstancePivotTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.preview.SkeletalPreviewPlayerTest")
        includeTestsMatching("de.bixilon.minosoft.modding.loader.fabric.NaturalistCompatibilityAdapterTest")
        // These need pinned external jars and run in dedicated reference lanes.
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamController*Test")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamGeometryTest")
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest")
        // This consumes a freshly captured world manifest in its own lane.
        excludeTestsMatching("de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoWorldPoseParityTest")
        isFailOnNoMatchingTests = true
    }
}

tasks.register<Test>("geckoFixtureTest") {
    group = "verification"
    description = "Runs the generated Gecko fixture and candidate-audit integration checks."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoLiveClientBootstrapTest")
        includeTestsMatching("de.bixilon.minosoft.assets.model.generation.BlockbenchGeckoAcceptanceTest")
        includeTestsMatching("de.bixilon.minosoft.assets.model.generation.GeckoCandidateFeatureAuditTest")
        includeTestsMatching("de.bixilon.minosoft.assets.model.generation.ContentFidelityMultiVersionTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoaderTest.Gecko automatic glow textures*")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.models.loader.SkeletalLoaderTest.adapted Gecko route and render layer bake*")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.instance.GeckoLibAnimationManagerTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.skeletal.instance.NeutralAnimationManagerTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.entities.EntityRendererManagerTest")
        isFailOnNoMatchingTests = true
    }
}

tasks.register("geckoEvidence") {
    group = "verification"
    description = "Runs available Gecko evidence lanes; this does not claim full compatibility."
    dependsOn("geckoCoreTest", "geckoFixtureTest", "geckoReferenceTest", "geckoGeometryReferenceTest", "geckoAnimationReferenceTest", "geckoRenderTest", "geckoIrisNormalTest")
    val candidate = providers.gradleProperty("geckoCandidate")
    val report = providers.gradleProperty("geckoReport")
    if (candidate.isPresent || report.isPresent) dependsOn("geckoCandidateTest")
    doFirst {
        require(candidate.isPresent == report.isPresent) { "Supply both geckoCandidate and geckoReport, or neither." }
    }
}

val localTerrainUnitTest = tasks.register<Test>("localTerrainUnitTest") {
    group = "verification"
    description = "Runs deterministic unit tests for water, lighting, and distant terrain."
    dependsOn(tasks.named("testClasses"))
    testClassesDirs = standardUnitTest.get().testClassesDirs
    classpath = standardUnitTest.get().classpath
    useJUnitPlatform()
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.chunk.mesher.fluid.FluidTextureCoordinateTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.shader.pipeline.IrisComplementaryWaterTransformerTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.light.PlayerLightFalloffTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.sky.NightLightingTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.terrain.distant.DistantCoverageDrawSelectionTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.terrain.distant.DistantTerrainRegionArtifactBaselineTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.terrain.distant.DistantTerrainRegionArtifactTest")
        isFailOnNoMatchingTests = true
    }
}

val localTerrainIntegrationTest = tasks.register<Test>("localTerrainIntegrationTest") {
    group = "verification"
    description = "Runs deterministic meshing and generated-light integration tests for terrain."
    dependsOn(tasks.named("integrationTestClasses"))
    testClassesDirs = standardIntegrationTest.get().testClassesDirs
    classpath = standardIntegrationTest.get().classpath
    useTestNG {
        preserveOrder = true
    }
    filter {
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.light.terrain.SmoothTerrainLightingTest")
        includeTestsMatching("de.bixilon.minosoft.terrain.distant.DistantGeneratedLightingIntegrationTest")
        includeTestsMatching("de.bixilon.minosoft.gui.rendering.chunk.mesher.NearTerrainSemanticParityTest")
        isFailOnNoMatchingTests = true
    }
}

tasks.register("localTerrainTest") {
    group = "verification"
    description = "Runs the focused headless water, lighting, and far-terrain regression gate."
    dependsOn(localTerrainUnitTest, localTerrainIntegrationTest, ":render-contracts:localTerrainTest")
}

fun DependencyHandler.javafx(name: String) {
    if (javafxNatives == "") {
        logger.error("JavaFX does not have natives for windows. You must use a JRE that bundles these or disable eros.")
        compileOnly("org.openjfx:javafx-$name:$javafxVersion:win") {
            version { strictly(javafxVersion) }
        }
    } else {
        implementation("org.openjfx:javafx-$name:$javafxVersion:$javafxNatives") {
            version { strictly(javafxVersion) }
        }
    }
}

fun DependencyHandler.ikonli(name: String) {
    implementation("org.kordamp.ikonli:ikonli-$name:$ikonliVersion")
}

fun DependencyHandler.jacksonCore(name: String) {
    implementation("com.fasterxml.jackson.core:jackson-$name:$jacksonVersion")
}


fun DependencyHandler.jackson(group: String, name: String) {
    implementation("com.fasterxml.jackson.$group:jackson-$group-$name:$jacksonVersion")
}

fun JvmComponentDependencies.jacksonCore(name: String) {
    implementation("com.fasterxml.jackson.core:jackson-$name:$jacksonVersion")
}

fun JvmComponentDependencies.jackson(group: String, name: String) {
    implementation("com.fasterxml.jackson.$group:jackson-$group-$name:$jacksonVersion")
}

fun JvmComponentDependencies.netty(name: String) {
    implementation("io.netty:netty-$name:$nettyVersion")
}

fun DependencyHandler.netty(name: String) {
    implementation("io.netty:netty-$name:$nettyVersion")
}

fun DependencyHandler.lwjgl(name: String? = null, classpath: Boolean = true) {
    var artifactId = "lwjgl"
    if (name != null) {
        artifactId += "-$name"
    }
    if (classpath) {
        implementation("org.lwjgl:$artifactId:$lwjglVersion")
        runtimeOnly("org.lwjgl:$artifactId:$lwjglVersion:natives-$lwjglNatives")
    } else {
        compileOnly("org.lwjgl:$artifactId:$lwjglVersion")
    }
}

dependencies {
    implementation("org.ow2.asm:asm-commons:9.11.1")
    // The optional upstream Gecko reference is loaded reflectively in tests.
    testRuntimeOnly("com.google.code.gson:gson:2.10.1")
    implementation(project(":render-contracts"))
    implementation(project(":debug-core"))
    implementation("org.slf4j:slf4j-api:2.0.20")
    implementation("dnsjava:dnsjava:3.7.1")
    implementation("com.github.ajalt.clikt:clikt:5.2.1")
    implementation("org.jline:jline:4.7.1")
    implementation("org.l33tlabs.twl:pngdecoder:1.0")
    implementation("com.github.oshi:oshi-core:7.9.1")
    implementation("com.github.luben:zstd-jni:1.6.0-3:$zstdNatives")
    implementation("org.kamranzafar:jtar:2.3")
    implementation("it.unimi.dsi:fastutil-core:8.5.19")
    implementation("org.xeustechnologies:jcl-core:2.8")
    implementation("org.apache.maven:maven-artifact:3.10.3")
    implementation("net.fabricmc:fabric-loader:$fabricLoaderVersion") {
        isTransitive = false
    }

    compileOnly("org.jspecify:jspecify:1.0.1")


    // ikonli
    ikonli("fontawesome5-pack")
    ikonli("javafx")

    // jackson
    jacksonCore("core")
    jacksonCore("databind")
    jackson("module", "kotlin")
    jackson("datatype", "jsr310")
    jackson("dataformat", "toml")
    // Match the pinned reference loader parser for exact signed 64-bit TOML integers.
    implementation("com.electronwill.night-config:toml:3.6.4")


    // de.bixilon
    implementation("de.bixilon:kutil:$kutilVersion")
    implementation("de.bixilon:jiibles:1.2")
    implementation("de.bixilon:mbf-kotlin:1.0.3") { exclude("com.github.luben", "zstd-jni") }
    implementation("de.bixilon.javafx:javafx-svg:0.3.1") { exclude("org.openjfx", "javafx-controls") } // TODO: remove this, it is really large

    // netty
    netty("buffer")
    netty("handler")


    // lwjgl
    implementation(platform("org.lwjgl:lwjgl-bom:$lwjglVersion"))
    lwjgl()
    lwjgl("openal")
    lwjgl("stb")

    val glfw = Rendering.OPENGL in renderings
    lwjgl("glfw", classpath = glfw)

    lwjgl("opengl", classpath = Rendering.OPENGL in renderings)

    // kotlin
    implementation(kotlin("reflect", "2.4.21"))


    // platform specific
    if (os == OSTypes.LINUX) {
        val nettyNatives = when (architecture) {
            Architectures.AMD64, Architectures.X86 -> "x86_64"
            Architectures.ARM, Architectures.AARCH64 -> "aarch_64"
            else -> throw IllegalArgumentException("Can not determinate netty natives for $architecture")
        }
        implementation("io.netty:netty-transport-native-epoll:$nettyVersion:linux-$nettyNatives")
    } else {
        compileOnly("io.netty:netty-transport-native-epoll:$nettyVersion")
    }

    // javafx
    javafx("base")
    javafx("graphics")
    javafx("controls")
    javafx("fxml")
}

tasks.test {
    useJUnitPlatform()
}

fun getEnv(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

data class GitStatus(
    val commit: String,
    val branch: String,
    val clean: Boolean,
    val tag: String?,
)

fun loadGitFromEnv(): GitStatus? {
    val commit = getEnv("CI_COMMIT_SHA") ?: return null
    val branch = getEnv("CI_COMMIT_BRANCH") ?: return null
    val tag = getEnv("CI_COMMIT_TAG")
    return GitStatus(commit, branch, true, tag)
}

val hasGit by lazy { project.rootDir.resolve(".git").exists() }

fun executeGit(vararg args: String): String? {
    if (!hasGit) return null

    val process = ProcessBuilder()
        // A daemon that ran in a commit hook keeps an empty GIT_INDEX_FILE, and git then lists every file as untracked.
        .apply { environment().keys.removeIf { it.startsWith("GIT_") } }
        .command(*(arrayOf("git") + args))
        .directory(project.rootDir)
        .redirectOutput(ProcessBuilder.Redirect.PIPE)
        .start()
    // Read first: git blocks once its output fills the pipe.
    val output = process.inputStream.readAsString()
    if (process.waitFor() != 0) return null

    return output
        .trimWhitespaces()
        .trim { it == '\n' || it == '\r' }
        .removeMultipleWhitespaces()
        .takeIf { it.isNotBlank() }
}

fun loadGitFromGit(): GitStatus? {
    val commit = executeGit("rev-parse", "HEAD") ?: return null
    val branch = executeGit("branch", "--show-current") ?: return null
    val clean = executeGit("status", "--porcelain") == null
    val tag = executeGit("describe", "--exact-match", "--tags")

    return GitStatus(commit, branch, clean, tag)
}

val git by lazy { loadGitFromEnv() ?: ignoreAll { loadGitFromGit() } }
val GitStatus.commitShort get() = commit.substring(0, 10)


fun loadGit() {
    val git = git ?: return
    var nextVersion = if (git.tag != null) {
        stable = true
        git.tag
    } else {
        git.commitShort
    }
    if (!git.clean) {
        nextVersion += "-dirty"
    }
    if (project.version != nextVersion) {
        project.version = nextVersion
        logger.info("Version changed to ${project.version}")
    }
}
loadGit()

val configuredVersion = version.toString()
val versionJsonFile = layout.buildDirectory.file("resources/main/assets/minosoft/version.json")
val versionJsonTask = tasks.register("versionJson") {
    outputs.upToDateWhen { false }
    outputs.file(versionJsonFile)

    doFirst {
        fun generateGit(git: GitStatus): Map<String, Any> {
            return mapOf(
                "branch" to git.branch,
                "commit" to git.commit,
                "commit_short" to git.commitShort,
                "dirty" to !git.clean,
            )
        }

        val versionInfo: MutableMap<String, Any> = mutableMapOf(
            "general" to mutableMapOf(
                "name" to configuredVersion,
                "date" to Instant.now().toEpochMilli() / 1000,
                "stable" to stable,
                "updates" to updates,
            )
        )
        git?.let { versionInfo["git"] = generateGit(it) }
        val file = versionJsonFile.get().asFile
        file.writeText(groovy.json.JsonOutput.toJson(versionInfo))
    }
}

tasks.getByName("processResources") {
    finalizedBy(versionJsonTask)
    // ToDo: verify and minify jsons
}
tasks.named<Jar>("jar") {
    dependsOn(versionJsonTask)
}

kotlin {
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_4)
        freeCompilerArgs.add("-Xskip-prerelease-check")
        freeCompilerArgs.add("-Xallow-unstable-dependencies")
        freeCompilerArgs.add("-Xwarning-level=NOTHING_TO_INLINE:disabled")
    }
}

application {
    mainClass.set("de.bixilon.minosoft.Minosoft")
    applicationDefaultJvmArgs = listOf(
        "--enable-native-access=ALL-UNNAMED",
        "--sun-misc-unsafe-memory-access=allow",
    )
}

// The play supervisor stages hot-reload candidates away from the active
// distribution so the old JVM never observes a JAR being replaced in place.
providers.gradleProperty("minosoft.installDestination").orNull?.let { destination ->
    tasks.named<Sync>("installDist") {
        destinationDir = file(destination)
    }
}

// Development-only native mod fixture. Its source and manifest are tracked, but
// the play parent publishes each built JAR into the out-of-source artifact store.
val canaryMod = sourceSets.create("canaryMod") {
    resources.srcDir("dev/canary-mod/src/main/resources")
    compileClasspath += sourceSets.main.get().output + configurations.compileClasspath.get()
    runtimeClasspath += output + compileClasspath
}
kotlin.sourceSets.named(canaryMod.name) {
    kotlin.srcDir("dev/canary-mod/src/main/kotlin")
}
tasks.named(canaryMod.classesTaskName) {
    dependsOn(tasks.named(sourceSets.main.get().classesTaskName))
}
val canaryModJar = tasks.register<Jar>("canaryModJar") {
    group = "development"
    description = "Builds the native hot-reload canary mod for publication by play.sh."
    archiveFileName.set("hot-reload-canary.jar")
    destinationDirectory.set(layout.buildDirectory.dir("dev-mods"))
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    from(canaryMod.output)
}

tasks.test {
    dependsOn(canaryModJar, ":play-util:installDist")
}

var destination: File? = null

val fatJar = tasks.register("fatJar", fun Jar.() {
    dependsOn(versionJsonTask, configurations.runtimeClasspath)
    destination = destinationDirectory.get().asFile
    archiveBaseName.set("${project.name}-fat-${os.name.lowercase()}-${architecture.name.lowercase()}")
    manifest {
        attributes["Implementation-Title"] = project.name.replaceFirstChar { it.uppercaseChar() }
        attributes["Implementation-Version"] = project.version
        attributes["Main-Class"] = application.mainClass
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    exclude("META-INF/maven/**")
    // A dependency's signature does not match the combined jar, and Java refuses to start it.
    exclude("META-INF/*.SF", "META-INF/*.RSA", "META-INF/*.DSA", "META-INF/*.EC")


    exclude("com/sun/jna/*sparc*/**")
    exclude("com/sun/jna/*ppc*/**")
    exclude("com/sun/jna/*mips*/**")
    exclude("com/sun/jna/*riscv*/**")
    exclude("com/sun/jna/*s390x*/**")

    // By the platform that is packaged, not the one that builds: one machine packages for all.
    if (os != OSTypes.WINDOWS) {
        exclude("com/sun/jna/win32*/**")
        exclude("com/sun/jna/platform/win32/**")
        exclude("com/sun/jna/platform/wince/**")
        exclude("org/lwjgl/system/windows/**")
        exclude("oshi/software/os/windows/**")
        exclude("oshi/hardware/platform/windows/**")
        exclude("oshi/driver/windows/**")
    }
    if (os != OSTypes.MAC) {
        exclude("com/sun/jna/darwin*/**")
        exclude("com/sun/jna/platform/mac/**")
        exclude("org/lwjgl/system/macosx/**")
        exclude("oshi/software/os/mac/**")
        exclude("oshi/hardware/platform/mac/**")
        exclude("oshi/driver/mac/**")
    }
    if (os != OSTypes.UNIX) {
        exclude("com/sun/jna/aix*/**")
        exclude("com/sun/jna/sunos*/**")
        exclude("com/sun/jna/freebsd*/**")
        exclude("com/sun/jna/openbsd*/**")
        exclude("com/sun/jna/dragonflybsd*/**")
        exclude("com/sun/jna/platform/bsd/**")
        exclude("oshi/software/os/unix/**")
        exclude("oshi/hardware/platform/unix/**")
        exclude("oshi/driver/unix/**")
        exclude("org/lwjgl/system/freebsd/**")
    }
    if (os != OSTypes.MAC && os != OSTypes.UNIX) {
        exclude("com/sun/jna/platform/unix/**")
    }
    if (os != OSTypes.LINUX) {
        exclude("com/sun/jna/platform/linux/**")
        exclude("com/sun/jna/linux*/**")
        exclude("org/lwjgl/system/linux/**")
        exclude("oshi/software/os/linux/**")
        exclude("oshi/hardware/platform/linux/**")
        exclude("oshi/driver/linux/**")
    }

    exclude("com/sun/jna/*loongarch64/**")
    exclude("com/sun/jna/*armel/**")
    if (architecture != Architectures.AMD64) {
        exclude("com/sun/jna/*x86-64/**")
    }
    if (architecture != Architectures.X86) {
        exclude("com/sun/jna/*x86/**")
    }
    if (architecture != Architectures.ARM) {
        exclude("com/sun/jna/*arm/**")
    }
    if (architecture != Architectures.AARCH64) {
        exclude("com/sun/jna/*aarch64/**")
    }


    // exclude("it/unimi/dsi/fastutil/doubles/**")
    exclude("it/unimi/dsi/fastutil/longs/**")
    exclude("it/unimi/dsi/fastutil/io/**")
    exclude("it/unimi/dsi/fastutil/bytes/**")
    exclude("it/unimi/dsi/fastutil/booleans/**")
    exclude("it/unimi/dsi/fastutil/chars/**")
    exclude("it/unimi/dsi/fastutil/shorts/**")


    // TODO: This is bad! dnsjava is a multi release jar, and that a class is only present with java>18. See https://github.com/dnsjava/dnsjava/issues/329 and https://github.com/Bixilon/Minosoft/issues/33
    exclude("META-INF/services/java.net.spi.InetAddressResolverProvider")
    from(configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) })
    with(tasks["jar"] as CopySpec)
})


tasks.register("assetsProperties", fun JavaExec.() {
    dependsOn("processResources", "compileKotlin", "compileJava")
    classpath(project.configurations.runtimeClasspath.get(), tasks["jar"])
    standardOutput = System.out
    mainClass.set("de.bixilon.minosoft.assets.properties.version.generator.AssetsPropertiesGenerator")
})

tasks.register<JavaExec>("recordPackets") {
    group = "verification"
    description = "Records the packets between a client and a server: --args='LISTEN_PORT HOST:PORT OUTPUT_DIRECTORY [PACKETS_JSON]'"
    classpath(sourceSets.main.get().runtimeClasspath)
    mainClass.set("de.bixilon.minosoft.protocol.recorder.PacketRecorderCli")
}

tasks.register("upload") {
    dependsOn("fatJar")
    doLast {
        val base = (destination ?: File("build/libs"))
        val file = base.resolve("${project.name}-fat-${os.name.lowercase()}-${architecture.name.lowercase()}-${project.version}.jar")
        if (!file.exists()) throw FileNotFoundException("Release file to upload was not found???: $file, available: ${base.listFiles()}")
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(System.getenv("RELEASE_KEY").fromBase64()))

        val digest = MessageDigest.getInstance(HashUtil.SHA_512)
        val sign = Signature.getInstance("SHA512withRSA")
        sign.initSign(key)
        val stream = FileInputStream(file)
        stream.copy(digest = digest, signature = sign)

        val sha512 = digest.digest().toHex()
        val signature = sign.sign().toBase64()

        stream.close()

        val data = mapOf(
            "size" to file.length(),
            "sha512" to sha512,
            "signature" to signature,
            "os" to os.name.lowercase(),
            "architecture" to architecture.name.lowercase(),
        )
        val url = System.getenv("MINOSOFT_API") + "/api/v1/releases/upload/${project.version}?"
        val client = HttpClient.newHttpClient()
        val request = HttpRequest.newBuilder()
            .uri(URI.create(data.entries.stream().map { it.key + "=" + URLEncoder.encode(it.value.toString(), StandardCharsets.UTF_8) }.collect(Collectors.joining("&", url, ""))))
            .header("Authorization", "Bearer " + System.getenv("MINOSOFT_TOKEN"))
            .PUT(BodyPublishers.ofFile(file.toPath()))

        val response = client.send(request.build(), HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) throw IOException("Could not upload: $response")
    }
}

tasks.register<Exec>("nsight") {
    dependsOn("processResources", "compileKotlin", "compileJava")
    // thanks: https://hub.jmonkeyengine.org/t/gradle-nvidia-nsight-graphics/48130
    val run = tasks.named<JavaExec>("run").get()
    val home = run.javaLauncher.get().metadata.installationPath.asFile.absolutePath


    commandLine = listOf(
        System.getenv("NGFX"),
        "--activity=Frame Debugger",
        "--wait-hotkey",
        "--dir", ".",
        "--output-dir", ".",
        "--exe", "$home/bin/java",
        "--args",
        "-classpath " + sourceSets.main.get().runtimeClasspath.asPath + " " + application.mainClass.get() + " --no-cursor-catch --connect --address 127.0.0.1 --no-eros",
    )
}

// An acceptance run owns a fresh output directory, so its reports cannot be
// confused with XML left by a previous Gradle invocation.
providers.gradleProperty("geckoResultsDir").orNull?.let { destination ->
    val root = file(destination)
    tasks.withType<Test>().configureEach {
        reports.junitXml.outputLocation.set(root.resolve(name))
        outputs.upToDateWhen { false }
    }
}

tasks.named("geckoRenderTest") {
    mustRunAfter("geckoReferenceCaptureTest")
}

tasks.register<JavaExec>("geckoLiveAcceptanceClient") {
    group = "verification"
    description = "Launches the acceptance-only client bootstrap against a disposable fixture server."
    dependsOn(tasks.named("integrationTestClasses"))
    classpath = standardIntegrationTest.get().classpath
    mainClass.set("de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoLiveClientBootstrap")
    jvmArgs("--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow")
    doFirst {
        systemProperty("gecko.live.definitions", providers.gradleProperty("geckoLiveDefinitions").get())
        systemProperty("gecko.live.args", providers.gradleProperty("geckoLiveArgs").get())
        systemProperty("gecko.live.geckoJar", providers.gradleProperty("geckoLiveGeckoJar").get())
        systemProperty("gecko.live.commandArguments", providers.gradleProperty("geckoLiveCommandArguments").get())
    }
}

tasks.register<JavaExec>("sevenKettlesDojoClient") {
    group = "verification"
    description = "Runs Content Forge's opt-in Seven Kettles dojo in an isolated loopback client."
    dependsOn(tasks.named("integrationTestClasses"))
    classpath = standardIntegrationTest.get().classpath
    mainClass.set("de.bixilon.minosoft.gui.rendering.skeletal.gecko.SevenKettlesDojoBootstrap")
    jvmArgs("--enable-native-access=ALL-UNNAMED", "--sun-misc-unsafe-memory-access=allow")
    doFirst {
        systemProperty("sevenKettles.native.args", providers.gradleProperty("sevenKettlesNativeArgs").get())
        systemProperty("sevenKettles.native.jar", providers.gradleProperty("sevenKettlesNativeJar").get())
        systemProperty("sevenKettles.native.sha256", providers.gradleProperty("sevenKettlesNativeSha256").get())
    }
}
