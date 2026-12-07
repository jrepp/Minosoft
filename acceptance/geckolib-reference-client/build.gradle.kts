plugins { id("fabric-loom") version "1.17.17" }

group = "de.bixilon.minosoft"
version = "0.1.0"
repositories { mavenCentral(); maven("https://maven.fabricmc.net/") }

dependencies {
    minecraft("com.mojang:minecraft:1.20.4")
    mappings("net.fabricmc:yarn:1.20.4+build.3:v2")
    modImplementation("net.fabricmc:fabric-loader:0.15.11")
    modImplementation("net.fabricmc.fabric-api:fabric-api:0.97.3+1.20.4")
    modImplementation(files(providers.gradleProperty("geckoReferenceJar").get()))
    runtimeOnly(files(providers.gradleProperty("geckoReferenceMclibJar").get()))
}

val fixtures = file("../../src/integration-test/resources/content_fidelity/blockbench-gecko-inherited-mirror")
tasks.processResources {
    providers.gradleProperty("geckoReferenceCandidateDir").orNull?.let { candidate ->
        from(file("$candidate/fixture.geo.json")) {
            into("assets/gecko_reference/geo")
            rename { "candidate.geo.json" }
        }
        from(file("$candidate/fixture.animation.json")) {
            into("assets/gecko_reference/animations")
            rename { "candidate.animation.json" }
        }
        from(file("$candidate/candidate.png")) {
            into("assets/gecko_reference/textures/entity")
        }
    }
    from(file("../../src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder/fixture.geo.json")) {
        into("assets/gecko_reference/geo")
        rename { "fixture-scale-ladder.geo.json" }
    }
    from(file("../../src/integration-test/resources/content_fidelity/blockbench-gecko-scale-ladder/fixture.animation.json")) {
        into("assets/gecko_reference/animations")
        rename { "fixture-scale-ladder.animation.json" }
    }
    for (name in listOf("rotation-ladder", "bone-rotation-ladder", "per-face")) {
        from(file("../../src/integration-test/resources/content_fidelity/blockbench-gecko-$name/fixture.geo.json")) {
            into("assets/gecko_reference/geo")
            rename { "fixture-$name.geo.json" }
        }
    }
    from(file("../../src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror/fixture.geo.json")) {
        into("assets/gecko_reference/geo")
        rename { "fixture-explicit.geo.json" }
    }
    from(fixtures.resolve("fixture.geo.json")) { into("assets/gecko_reference/geo") }
    from(fixtures.resolve("fixture.geo.json")) {
        into("assets/gecko_reference/geo")
        rename { "fixture-block-clock.geo.json" }
    }
    // Keep a distinct resource identity for the placed renderer while using
    // the exact geometry that the live Minosoft fixture loads.
    from(file("../../src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror/fixture.geo.json")) {
        into("assets/gecko_reference/geo")
        rename { "fixture-placed-block.geo.json" }
    }
    from(fixtures.resolve("fixture.animation.json")) { into("assets/gecko_reference/animations") }
    from(fixtures.resolve("textures/texture-01.png")) {
        into("assets/gecko_reference/textures/entity")
        rename { "fixture.png" }
    }
}

loom {
    runs {
        named("client") {
            runDir(providers.gradleProperty("geckoReferenceRunDir").get())
            property("gecko.reference.output", providers.gradleProperty("geckoReferenceOutput").get())
            property("gecko.reference.world", providers.gradleProperty("geckoReferenceWorld").orElse("false").get())
            property("gecko.reference.itemRender", providers.gradleProperty("geckoReferenceItemRender").orElse("false").get())
            property("gecko.reference.placedBlock", providers.gradleProperty("geckoReferencePlacedBlock").orElse("false").get())
            property("gecko.reference.blockHoldTicks", providers.gradleProperty("geckoReferenceBlockHoldTicks").orElse("20").get())
            property("gecko.reference.blockBarrier", providers.gradleProperty("geckoReferenceBlockBarrier").orElse("").get())
            property("gecko.reference.loopbackPort", providers.gradleProperty("geckoReferenceLoopbackPort").orElse("0").get())
            property("gecko.reference.holdTicks", providers.gradleProperty("geckoReferenceHoldTicks").orElse("60").get())
            property("gecko.reference.postRemovalTicks", providers.gradleProperty("geckoReferencePostRemovalTicks").orElse("10").get())
            property("gecko.reference.offlineLoopback", providers.gradleProperty("geckoReferenceOfflineLoopback").orElse("false").get())
            property("gecko.reference.alignRemote", providers.gradleProperty("geckoReferenceAlignRemote").orElse("false").get())
            property("gecko.reference.fixedTime", providers.gradleProperty("geckoReferenceFixedTime").orElse("-1").get())
            property("gecko.reference.fixedWeather", providers.gradleProperty("geckoReferenceFixedWeather").orElse("clear").get())
            property("gecko.reference.spawnTick", providers.gradleProperty("geckoReferenceSpawnTick").orElse("60").get())
            property("gecko.reference.entityYaw", providers.gradleProperty("geckoReferenceEntityYaw").orElse("180").get())
            property("gecko.reference.match", providers.gradleProperty("geckoReferenceMatch").orElse("false").get())
            property("gecko.reference.scaleLadder", providers.gradleProperty("geckoReferenceScaleLadder").orElse("false").get())
            property("gecko.reference.candidate", providers.gradleProperty("geckoReferenceCandidate").orElse("false").get())
            property("gecko.reference.candidatePlan", providers.gradleProperty("geckoReferenceCandidatePlan").orElse("").get())
            property("gecko.reference.centerX", providers.gradleProperty("geckoReferenceCenterX").orElse("0").get())
            property("gecko.reference.centerY", providers.gradleProperty("geckoReferenceCenterY").orElse("0").get())
            property("gecko.reference.projectionScale", providers.gradleProperty("geckoReferenceProjectionScale").orElse("1").get())
            property("gecko.reference.depthScaleDivisor", providers.gradleProperty("geckoReferenceDepthScaleDivisor").orElse("1").get())
        }
    }
}

tasks.withType<JavaCompile>().configureEach { options.release.set(17) }
tasks.named<JavaExec>("runClient") {
    setExecutable(providers.gradleProperty("geckoReferenceJava").get())
}
