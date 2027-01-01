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

tasks.register<Test>("sceneProbeGpuTest") {
    group = "verification"
    description = "Independent analytic visibility, cached GL raycasting, raster IDs/depth and failure controls."
    dependsOn(tasks.named("testClasses"))
    val source = tasks.named<Test>("test")
    testClassesDirs = source.get().testClassesDirs
    classpath = source.get().classpath
    useJUnitPlatform()
    environment("MINOSOFT_SCENE_PROBE_GPU_TEST", "true")
    if (System.getProperty("os.name").contains("mac", ignoreCase = true)) jvmArgs("-XstartOnFirstThread")
    outputs.upToDateWhen { false }
    filter { includeTestsMatching("*OpenGlSceneProbeEngineTest"); isFailOnNoMatchingTests = true }
}
