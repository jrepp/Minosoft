/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 */

import org.gradle.api.tasks.testing.Test

val farTerrainBasicUnitTest = tasks.register<Test>("farTerrainBasicUnitTest") {
    group = "verification"
    description = "Runs far-terrain contracts and actual OpenGL batching, depth and pinned Bliss controls."
    dependsOn(tasks.named("testClasses"))
    val source = tasks.named<Test>("test")
    testClassesDirs = source.get().testClassesDirs
    classpath = source.get().classpath
    useJUnitPlatform()
    environment("MINOSOFT_OPENGL_IRIS_TARGETS_TEST", "true")
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    outputs.upToDateWhen { false }
    filter {
        listOf(
            "*Distant*Test", "*Terrain*Test", "*FogShapeSelectionTest", "*NightLightingTest",
            "*OpenGlIrisRenderTargetsTest", "*OpenGlIrisShadowParityTest", "*IrisFrameStateTest",
            "*IrisProgramFallbacksTest", "*FluidTextureCoordinateTest", "*IrisComplementaryWaterTransformerTest",
            "*PlayerLightFalloffTest", "*IndexUtilTest",
        ).forEach(::includeTestsMatching)
        isFailOnNoMatchingTests = true
    }
    doFirst {
        val pack = providers.environmentVariable("MINOSOFT_BLISS_TEST_PACK").orNull
        require(!pack.isNullOrBlank() && file(pack).isFile) {
            "Set MINOSOFT_BLISS_TEST_PACK to the pinned Bliss archive; basic GPU acceptance must not skip it."
        }
        val pin = file("modpacks/distant-horizons-bliss/shaderpacks/bliss.pw.toml").readText()
        val expected = requireNotNull(Regex("(?m)^hash = \"([a-f0-9]+)\"$").find(pin)).groupValues[1]
        val digest = java.security.MessageDigest.getInstance("SHA-512")
        file(pack).inputStream().use { input ->
            val buffer = ByteArray(8192)
            var count = input.read(buffer)
            while (count >= 0) {
                digest.update(buffer, 0, count)
                count = input.read(buffer)
            }
        }
        require(java.util.HexFormat.of().formatHex(digest.digest()) == expected) {
            "MINOSOFT_BLISS_TEST_PACK differs from the checked-in Bliss artifact pin."
        }
    }
}

val farTerrainBasicIntegrationTest = tasks.register<Test>("farTerrainBasicIntegrationTest") {
    group = "verification"
    description = "Runs near/far meshing, world identity, environment fixture and graph/material integration."
    dependsOn(tasks.named("integrationTestClasses"))
    val source = tasks.named<Test>("integrationTest")
    testClassesDirs = source.get().testClassesDirs
    classpath = source.get().classpath
    useTestNG { preserveOrder = true }
    outputs.upToDateWhen { false }
    filter {
        listOf(
            "*SmoothTerrainLightingTest", "*DistantGeneratedLightingIntegrationTest",
            "*NearTerrainSemanticParityTest", "*DebugGeneratorTest", "*RendererPipelineTest",
            "*IrisTerrainMaterialTest", "*TerrainWorldEpochTest",
        ).forEach(::includeTestsMatching)
        isFailOnNoMatchingTests = true
    }
}

tasks.register("farTerrainBasicTest") {
    group = "verification"
    description = "Runs foundational far-terrain acceptance; live scenes and full environmental qualification remain separate."
    dependsOn(farTerrainBasicUnitTest, farTerrainBasicIntegrationTest,
        ":render-contracts:test", "geckoFogColorReferenceTest")
}
