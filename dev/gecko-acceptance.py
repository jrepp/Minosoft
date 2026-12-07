#!/usr/bin/env python3
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.
#
# This software is not affiliated with Mojang AB, the original developer of Minecraft.
"""Run the implemented Gecko evidence lanes and retain a fail-closed report."""

import argparse
import hashlib
import importlib.util
import itertools
import tempfile
import html
import json
import math
import os
import re
import struct
from pathlib import Path
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent.parent
MAX_JAR_BYTES = 256 * 1024 * 1024
MAX_XML_BYTES = 16 * 1024 * 1024
MAX_CANDIDATE_BYTES = 64 * 1024 * 1024
TEXTURE_NAME = re.compile(r"textures/texture-[0-9]{2}\.png\Z")
MINECRAFT_CUTOUT_CONTROL = "Pinned Minecraft 1.20.4 cutout fragment compared on GPU: alpha 0, 1, 25, 26, 128, 255"
MINECRAFT_TRANSLUCENT_CONTROL = "Pinned Minecraft 1.20.4 translucent fragment blended against native skeletal GPU: alpha 0, 1, 25, 26, 128, 255"
MINECRAFT_EYES_CONTROL = "Pinned Minecraft 1.20.4 eyes fragment compared on GPU: alpha 0, 1, 25, 26, 128, 255"
CUTOUT_FOG_CONTROL = "Cutout fog parity: seven distances with alpha preservation"
CUTOUT_CYLINDRICAL_FOG_CONTROL = "Cutout cylindrical fog parity: five interpolated pixels and spherical negative control"
CUTOUT_PERSPECTIVE_FOG_CONTROL = "Cutout perspective fog parity: five interpolated pixels with varying clip w"
MINECRAFT_EYES_COLOR_CONTROL = "Pinned Minecraft eyes color modulation matches native GPU with a white-tint negative control"
MINECRAFT_EYES_FOG_SHAPE_REFERENCE = "Pinned Minecraft eyes fog shape reference: spherical distance 5, cylindrical distance 4"
RETAINED_EYES_CONTROL = "Retained skeletal eyes uniform control: enabled, reset, enabled"
RETAINED_EYES_FOG_CONTROL = "Retained skeletal eyes fog uniform control: enabled, reset, enabled"
GLOW_DEPTH_CONTROL = "Gecko automatic glow native GPU control: split mask reconstructs color and writes depth"
NATURALIST_SHA512 = "de03e454b3f06769c62a981f800952bc2e13d9879532238f657de4b175ff19b46b3b8729ec9be1dd7551dbc8780740ebd089e771b67a030c6f5987c353ca7f9a"
LANES = {
    "geckoCoreTest": "Parser, controller and model regressions",
    "geckoFixtureTest": "Retained fixture and loader integration",
    "geckoReferenceTest": "Upstream easing and raw stages",
    "geckoGeometryReferenceTest": "Upstream geometry deserialization",
    "geckoNaturalistGeometryReferenceTest": "Naturalist firefly geometry against upstream",
    "geckoNaturalistAlligatorGeometryReferenceTest": "Naturalist alligator geometry against upstream",
    "geckoNaturalistAnimationReferenceTest": "Naturalist firefly animation structure and sampled poses against upstream",
    "geckoNaturalistAnimationCorpusTest": "Naturalist: 28 animation structures and numeric keyframes against GeckoLib",
    "geckoNaturalistExpressionsReferenceTest": "Naturalist: animation-time expressions against GeckoLib processor",
    "geckoNaturalistAlligatorAnimationReferenceTest": "Naturalist alligator animation structure and sampled poses against upstream",
    "geckoNaturalistAlligatorGlowReferenceTest": "Naturalist alligator upstream glow-mask processing",
    "geckoNaturalistAlligatorGlowRouteTest": "Naturalist alligator live model glow texture route",
    "geckoNaturalistFireflyRouteTest": "Naturalist firefly baked texture and tracked layer route",
    "geckoNaturalistAlligatorCaptureTest": "Naturalist alligator upstream vertex capture",
    "geckoNaturalistAlligatorRenderTest": "Naturalist alligator paired native shader views",
    "geckoNaturalistAlligatorVisualParityTest": "Naturalist alligator strict diagnostic pixels",
    "geckoNaturalistCaptureTest": "Naturalist firefly upstream vertex capture",
    "geckoNaturalistRenderTest": "Naturalist firefly paired native shader views",
    "geckoNaturalistVisualParityTest": "Naturalist firefly strict diagnostic pixels",
    "geckoAnimationReferenceTest": "Upstream animation keyframes",
    "geckoBakedGeometryReferenceTest": "Upstream baked geometry and transforms",
    "geckoScaleLadderReferenceCaptureTest": "Scale ladder upstream vertex and non-finite normal capture",
    "geckoScaleNormalHistoryGpuTest": "Scale ladder experimental GPU normal replay",
    "geckoScaleLadderPairedDiagnosticTest": "Scale ladder partial paired reference diagnostics",
    "geckoScaleLadderGeometryDiagnosticTest": "Scale ladder unshaded geometry diagnostics",
    "geckoScaleLadderRenderTest": "Scale ladder native GPU views",
    "geckoControllerReferenceTest": "Upstream controller, poses and events",
    "geckoNormalScaleRangeReferenceTest": "Broad normal-scale packed-byte parity",
    "geckoOddZeroScaleReferenceTest": "Reflected and zero normal-scale factor bits",
    "geckoWorldClockReferenceTest": "Retained world timing against GeckoLib controller",
    "geckoItemClockReferenceTest": "Retained GeoItem timing against Minosoft controller",
    "geckoItemFeatureParityTest": "Retained item and block clocks, block updates and renderer lifecycle",
    "geckoWorldDeltaClockControlTest": "Previous delta-clock negative control against retained world timing",
    "geckoReferenceCaptureTest": "Upstream diagnostic vertex capture",
    "geckoRenderTest": "Diagnostic and native OpenGL rendering",
    "geckoEyesFogParityTest": "Minecraft and Minosoft eyes-layer fog RGB",
    "geckoCutoutFogParityTest": "Minecraft and Minosoft cutout fog RGB",
    "geckoFogFrameStateTest": "Fog shape in Iris frame state",
    "geckoFogShapeSelectionTest": "Automatic fog shape selection and invalidation",
    "geckoFogUploadTest": "Fog shape retained native uniform routing",
    "geckoIrisNormalTest": "Shader-pack skeletal and shadow normal bridges",
    "geckoCandidateReferenceTest": "Candidate baked geometry against upstream",
    "geckoCandidateAnimationReferenceTest": "Candidate animation against upstream",
    "geckoCandidateCaptureTest": "Candidate upstream renderer vertex capture",
    "geckoCandidateRenderTest": "Candidate native shader views",
    "geckoCandidateVisualParityTest": "Candidate strict diagnostic pixel comparison",
    "geckoCandidateTest": "Candidate preflight",
}
CANDIDATE_LANES = {"geckoCandidateTest", "geckoCandidateReferenceTest", "geckoCandidateAnimationReferenceTest", "geckoCandidateCaptureTest", "geckoCandidateRenderTest", "geckoCandidateVisualParityTest"}
NATURALIST_LANES = {"geckoNaturalistGeometryReferenceTest", "geckoNaturalistAlligatorGeometryReferenceTest", "geckoNaturalistAnimationReferenceTest", "geckoNaturalistAlligatorAnimationReferenceTest", "geckoNaturalistAlligatorGlowReferenceTest", "geckoNaturalistAlligatorGlowRouteTest", "geckoNaturalistFireflyRouteTest", "geckoNaturalistAlligatorCaptureTest", "geckoNaturalistAlligatorRenderTest", "geckoNaturalistAlligatorVisualParityTest", "geckoNaturalistCaptureTest", "geckoNaturalistRenderTest", "geckoNaturalistVisualParityTest"}
NATURALIST_LANES.add("geckoNaturalistAnimationCorpusTest")
NATURALIST_LANES.add("geckoNaturalistExpressionsReferenceTest")
REFERENCES = {
    "geckoReferenceJar": "GeckoLib Fabric 4.4.4",
    "geckoMinecraftJar": "Minecraft 1.20.4 intermediary",
    "geckoDfuJar": "DataFixerUpper 6.0.8",
    "geckoCommonsJar": "Commons Lang 3.13.0",
    "geckoAuthlibJar": "Authlib 6.0.52",
    "geckoJomlJar": "JOML 1.10.5",
    "geckoGuavaJar": "Guava 32.1.2-jre",
    "geckoFastutilJar": "Fastutil 8.5.12",
    "geckoLoggingJar": "Mojang logging 1.1.1",
}
COVERAGE_LEDGER = ROOT / "doc/agents/acceptance/geckolib-coverage.md"
COVERAGE_STATES = {"partial", "unsupported", "failed", "untested", "supported"}
SOURCE_INPUTS = (
    "build.gradle.kts",
    "src/main/java/de/bixilon/minosoft/debug/ClientDebugChannel.kt",
    "src/main/java/de/bixilon/minosoft/debug/CameraCapture.kt",
    "src/main/java/de/bixilon/minosoft/debug/SceneReviewCapture.kt",
    "src/main/java/de/bixilon/minosoft/debug/BlockEntityDebugCapture.kt",
    "src/main/java/de/bixilon/minosoft/debug/BlockPositionDebugJson.kt",
    "util/play/Play.java",
    "util/play/ContentPreviewCapture.java",
    "src/main/java/de/bixilon/minosoft/data/entities/entities/player/PlayerEntity.kt",
    "dev/gecko-acceptance.py",
    "dev/gecko-naturalist-geometry-corpus.py",
    "src/test/resources/geckolib/world-loop-timing-traces.json",
    "src/test/resources/geckolib/item-clock-timing-trace.json",
    "src/test/resources/geckolib/block-clock-timing-trace.json",
    "src/test/resources/geckolib/block-world-lifecycle.json",
    "src/test/resources/geckolib/block-packet-trace.json",
    "src/test/resources/geckolib/block-placed.packet",
    "src/test/resources/geckolib/block-removed.packet",
    "src/main/java/de/bixilon/minosoft/assets/model/generation/ContentFidelityLoader.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/SkeletalContentParserRegistry.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/SkeletalModelTarget.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationContracts.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibAnimationBackend.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoLibParserRegistration.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/SkeletalContent.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/SkeletalEntityRoutes.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/system/base/texture/loader/file/GeckoGlowMask.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/chunk/entities/BlockEntityRenderer.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibControllerBindingRegistry.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLibAnimationManager.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/SkeletalAnimationRuntime.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/skeletal/SkeletalEntityEventConsumer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/skeletal/SkeletalEntityHostStateResolver.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/SkeletalContentParserRuntimeFactoryTest.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/camera/arm/HeldItemRenderer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/chunk/entities/renderer/skeletal/GeckoLibBlockEntityRenderer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/item/ItemFeature.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/EntitiesRenderer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/EntityRendererManager.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/renderer/RoutedSkeletalEntityRenderer.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/entities/EntityRendererManagerTest.kt",
    "src/main/java/de/bixilon/minosoft/modding/loader/fabric/FabricRemoteRegistrySync.kt",
    "src/main/java/de/bixilon/minosoft/modding/loader/fabric/FabricRemoteBlockStates.kt",
    "src/main/java/de/bixilon/minosoft/modding/loader/fabric/ContentFidelityCompatibilityAdapters.kt",
    "src/main/java/de/bixilon/minosoft/data/registries/registries/registry/AbstractRegistry.kt",
    "src/main/java/de/bixilon/minosoft/data/registries/blocks/types/properties/FullBlock.kt",
    "src/main/java/de/bixilon/minosoft/modding/loader/fabric/FabricSessionContent.kt",
    "src/main/java/de/bixilon/minosoft/modding/loader/fabric/FabricWorldContent.kt",
    "src/main/java/de/bixilon/minosoft/data/registries/blocks/registry/BlockStateRegistry.kt",
    "src/main/java/de/bixilon/minosoft/protocol/packets/s2c/play/block/BlockS2CP.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/chunk/mesh/cache/ChunkMeshCache.kt",
    "src/main/java/de/bixilon/minosoft/protocol/packets/s2c/play/entity/spawn/EntityObjectSpawnS2CP.kt",
    "src/main/java/de/bixilon/minosoft/protocol/packets/s2c/play/entity/spawn/EntityDestroyS2CP.kt",
    "src/main/java/de/bixilon/minosoft/data/world/entities/WorldEntities.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/skeletal/GeckoLibArmorFeature.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/models/loader/SkeletalLoader.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/models/loader/SkeletalAssetResources.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/baked/BakedSkeletalModel.kt",
    "src/main/java/de/bixilon/minosoft/modding/loader/fabric/NaturalistCompatibilityAdapter.kt",
    "src/main/java/de/bixilon/minosoft/modding/loader/fabric/NaturalistRenderLayers.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/models/loader/SkeletalLoaderTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/MinecraftEyesReference.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoNormalPrecisionProbe.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoSkeletalVertexShadeProbe.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoBlockLightReferenceTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoPackedLightProbe.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoWorldNormalCandidateProbe.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCapturedNormalLightProbe.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCapturedMatrixLightProbe.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoNormalMatrix.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoNormalTransforms.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLocalPositionDraw.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoScaleNormalHistoryGpuTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoFireflyEntityStreamProbe.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/system/dummy/buffer/DummyVertexBuffer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/system/base/texture/loader/file/GeckoGlowTextureLoader.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/system/base/texture/data/buffer/RGBA8Buffer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/system/base/texture/data/buffer/TextureBuffer.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoLibParser.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationEvaluator.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/expression/SkeletalExpression.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibControllerApi.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibControllerModel.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibAnimatableCache.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibRawAnimation.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/instance/GeckoLibAnimationManagerTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/instance/NeutralAnimationManagerTest.kt",
    "src/test/java/de/bixilon/minosoft/modding/loader/fabric/NaturalistCompatibilityAdapterTest.kt",
    "src/main/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationController.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/GeckoLibControllerApiTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/SkeletalEntityRoutesTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoWorldPoseParityTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoWorldFeatureParityTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoBlockPaletteAuditTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoItemFeatureParityTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoLiveClientBootstrap.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoLiveClientBootstrapTest.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/binding/SkeletalModelBinder.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/model/elements/SkeletalFace.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/model/elements/SkeletalElement.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/SkeletalQuadConsumer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/SkeletalMesh.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/SkeletalMeshUtil.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/skeletal/mesh/SkeletalMeshUtilTest.kt",
    "src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/shade.glsl",
    "src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisLegacyShaderTransformer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisParticleShaderSource.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisFrameState.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisContextFrameState.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/camera/fog/FogState.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/camera/fog/FogManager.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/camera/fog/FogOptions.kt",
    "src/main/java/de/bixilon/minosoft/data/world/weather/WorldWeather.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/camera/fog/FogShapeSelectionTest.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/camera/fog/FogColorReferenceTest.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisFrameStateTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/renderer/renderer/pipeline/RendererPipelineTest.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisShadowVertexInputs.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisLegacyShaderTransformerTest.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/IrisBlockAtlasShaderTest.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/shader/pipeline/OpenGlIrisShadowParityTest.kt",
    "src/main/resources/assets/minosoft/rendering/shader/skeletal/normal/normal.vsh",
    "src/main/resources/assets/minosoft/rendering/shader/skeletal/lightmap/lightmap.vsh",
    "src/main/resources/assets/minosoft/rendering/shader/skeletal/normal/normal.fsh",
    "src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/vertex.glsl",
    "src/main/resources/assets/minosoft/rendering/shader/includes/skeletal/buffer.glsl",
    "src/main/resources/assets/minosoft/rendering/shader/includes/tint.glsl",
    "src/main/resources/assets/minosoft/rendering/shader/includes/animation.glsl",
    "src/main/resources/assets/minosoft/rendering/shader/includes/color.glsl",
    "src/main/resources/assets/minosoft/rendering/shader/includes/texture.glsl",
    "src/main/resources/assets/minosoft/rendering/shader/includes/alpha.glsl",
    "src/main/resources/assets/minosoft/rendering/shader/includes/fog.glsl",
    "src/main/java/de/bixilon/minosoft/gui/rendering/util/mesh/builder/quad/IndexUtil.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/util/mesh/builder/quad/QuadMeshBuilder.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/util/mesh/builder/quad/IndexUtilTest.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/model/transforms/SkeletalTransform.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/baked/BakedSkeletalTransform.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/TransformInstance.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/NeutralAnimationManager.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/SkeletalInstance.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/SkeletalManager.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/shader/BaseSkeletalShader.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/shader/GeckoFaceNormalShader.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/shader/SkeletalShader.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/shader/LightmapSkeletalShader.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/skeletal/SkeletalFeature.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/skeletal/GeckoAutoGlowRenderState.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/skeletal/GeckoLibArmorFeature.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/entities/feature/item/ItemFeature.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/chunk/entities/renderer/skeletal/GeckoLibBlockEntityRenderer.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/camera/arm/HeldItemRenderer.kt",
    "src/main/resources/assets/minosoft/rendering/shader/skeletal/lightmap/lightmap.fsh",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/SkeletalRotationMath.kt",
    "src/main/java/de/bixilon/minosoft/gui/rendering/skeletal/preview/SkeletalPreview.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/skeletal/preview/SkeletalPreviewPlayerTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/assets/model/generation/BlockbenchGeckoAcceptanceTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/assets/model/generation/GeckoCandidatePreflightTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/assets/model/generation/GeckoCandidateTextureAudit.kt",
    "src/integration-test/resources/content_fidelity/blockbench-gecko-cutout/manifest.json",
    "src/integration-test/kotlin/de/bixilon/minosoft/assets/model/generation/GeckoCandidateFeatureAudit.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/assets/model/generation/GeckoCandidateFeatureAuditTest.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/skeletal/instance/TransformInstancePivotTest.kt",
    "src/test/java/de/bixilon/minosoft/gui/rendering/skeletal/binding/SkeletalModelBinderTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoBakedGeometryReferenceTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerTestBase.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerReferenceTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerAnimationTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerEventTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamControllerQueueTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamAnimationTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoUpstreamGeometryTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/GeckoLibParserTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/runtime/GeckoUpstreamEasingTest.kt",
    "src/test/java/de/bixilon/minosoft/assets/model/skeletal/runtime/SkeletalAnimationRuntimeTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoFixtureOpenGlTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoFixtureCutoutReference.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoEyesShaderReferenceTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateRenderTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureDiagnostics.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureReport.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureRenderSession.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateCaptureRenderState.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateSparseFrameTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoInheritedMirrorControl.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoVertexPrecisionProbe.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoRasterStateProbe.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoViewportControl.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoClipReplayTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoWaveCoverageReplayTest.kt",
    "src/integration-test/kotlin/de/bixilon/minosoft/gui/rendering/skeletal/gecko/GeckoCandidateVisualParityTest.kt",
    "src/integration-test/resources/content_fidelity/blockbench-gecko/manifest.json",
    "src/integration-test/resources/content_fidelity/blockbench-gecko-face-ladder/manifest.json",
    "doc/agents/acceptance/geckolib-coverage.md",
)

# These test fixtures are read from different resource layouts. Hash their
# actual bytes as well as their manifests, so a mid-run change cannot leave the
# selected-input stability flag green merely because a manifest was unchanged.
FIXTURE_ROOT = "src/integration-test/resources/content_fidelity"
for fixture in ("blockbench-gecko", "blockbench-gecko-face-ladder"):
    SOURCE_INPUTS += tuple(f"{FIXTURE_ROOT}/{fixture}/{name}" for name in (
        "source.bbmodel", "assets/acceptance/geo/fixture.geo.json",
        "assets/acceptance/animations/fixture.animation.json", "textures/texture-01.png",
    ))
for fixture in ("blockbench-gecko-cutout", "blockbench-gecko-scale-ladder", "blockbench-gecko-rotation-ladder", "blockbench-gecko-bone-rotation-ladder", "blockbench-gecko-per-face", "blockbench-gecko-inherited-mirror", "blockbench-gecko-explicit-mirror"):
    if fixture != "blockbench-gecko-cutout":
        SOURCE_INPUTS += (f"{FIXTURE_ROOT}/{fixture}/manifest.json",)
    SOURCE_INPUTS += tuple(f"{FIXTURE_ROOT}/{fixture}/{name}" for name in (
        "source.bbmodel", "fixture.geo.json", "fixture.animation.json", "textures/texture-01.png",
    ))

SOURCE_INPUTS += tuple("acceptance/geckolib-reference-client/" + name for name in (
    "capture.py", "candidate_capture.py", "scale_ladder_capture.py", "scale_magnified_capture.py", "scale_magnified_compare.py", "scale_cube_stage_audit.py", "scale_normal_history_audit.py", "scale_normal_matrix_audit.py", "scale_normal_range_audit.py", "world_capture.py", "network_probe.py", "fog_color_compare.py", "live_inputs.py", "live_client_evidence.py", "live_client_run.py", "entity_facing_ladder.py", "entity_facing_capture.py", "ladder_compare.py", "build.gradle.kts", "settings.gradle.kts", "src/main/resources/fabric.mod.json",
    "src/main/java/de/bixilon/geckoreference/ReferenceClient.java",
    "src/main/java/de/bixilon/geckoreference/ReferenceDrawObservation.java",
    "src/main/java/de/bixilon/geckoreference/mixin/ReferenceEntityDispatcherMixin.java",
    "src/main/java/de/bixilon/geckoreference/mixin/ReferenceGameRendererMixin.java",
    "src/main/java/de/bixilon/geckoreference/mixin/ReferenceRenderLayerMixin.java",
    "src/main/java/de/bixilon/geckoreference/mixin/ReferenceShaderProgramMixin.java",
    "src/main/java/de/bixilon/geckoreference/mixin/ReferenceBlockPacketMixin.java",
    "src/main/resources/gecko_reference.mixins.json",
    "src/main/java/de/bixilon/geckoreference/GameClipProbe.java",
    "src/main/java/de/bixilon/geckoreference/GameWaveUvProbe.java",
    "src/main/java/de/bixilon/geckoreference/WorldFixture.java",
    "src/main/java/de/bixilon/geckoreference/WorldProbe.java",
    "src/main/resources/assets/gecko_reference/textures/entity/layer-control.png",
))

SOURCE_INPUTS += tuple("src/main/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/" + name for name in (
    "GeckoLibAnimatableApi.kt", "GeckoLibEasingRegistry.kt", "GeckoLibEntityTextureRegistry.kt",
    "GeckoLibLoopTypeRegistry.kt", "GeckoLibRuntimeEffectRegistry.kt", "GeckoLibRuntimeEvents.kt",
    "QuiescentCallback.kt", "GeckoLibRenderClock.kt",
))
SOURCE_INPUTS += tuple("src/test/java/de/bixilon/minosoft/assets/model/skeletal/gecko/runtime/" + name for name in (
    "GeckoLibControllerBindingRegistryTest.kt", "GeckoLibEasingRegistryTest.kt",
    "GeckoLibLoopTypeRegistryTest.kt", "GeckoLibRuntimeEventsTest.kt",
))


def verify_minecraft_neutral_control(capture, game, manifest, view):
    """Recreate the neutral and shifted game crops and check their pixel gate."""
    control = manifest["unshadedControl"]
    matched = manifest["matchedView"]
    full = game / "minecraft-unshaded.png"
    repeat = game / "minecraft-unshaded-repeat.png"
    neutral = game / "minecraft-unshaded-matched-view.png"
    shifted = game / "minecraft-unshaded-shifted-control.png"
    native = game / "minosoft-unshaded-matched-view.png"
    if (control["image"] != full.name or control["repeatImage"] != repeat.name
        or capture.digest(full) != control["imageSha256"]
        or capture.digest(repeat) != control["repeatSha256"]
        or capture.digest(full) != capture.digest(repeat)
        or capture.digest(neutral) != matched["minecraftUnshadedCropSha256"]
        or capture.digest(native) != view["unshadedSha256"]
        or matched["nativeUnshadedSha256"] != view["unshadedSha256"]
        or matched["shiftedControl"]["offsetPixels"] != [1, 1]
        or capture.digest(shifted) != matched["shiftedControl"]["imageSha256"]):
        raise ValueError("Neutral or shifted framebuffer control fingerprint differs")
    with tempfile.TemporaryDirectory() as temp:
        rebuilt = Path(temp) / "crop.png"
        capture.crop_center(full, rebuilt)
        if capture.digest(rebuilt) != capture.digest(neutral):
            raise ValueError("Neutral framebuffer crop differs from source")
        capture.crop_center(full, rebuilt, offset=(1, 1))
        if capture.digest(rebuilt) != capture.digest(shifted):
            raise ValueError("Shifted framebuffer crop differs from source")
    comparison = capture.compare_renderers(neutral, native)
    negative = capture.compare_renderers(shifted, native)
    if comparison != matched["unshadedComparison"] or negative != matched["shiftedControl"]["comparison"]:
        raise ValueError("Neutral or shifted framebuffer comparison differs")
    capture.require_scoped_unshaded_parity(comparison, negative)


def verify_minecraft_shaded_control(capture, game, manifest, view):
    matched = manifest["matchedView"]
    full = game / "minecraft-explicit-mirror.png"
    crop = game / "minecraft-matched-view.png"
    native = game / "minosoft-matched-view.png"
    if (capture.digest(full) != manifest["explicitMirror"]["imageSha256"]
        or capture.digest(crop) != matched["minecraftCropSha256"]
        or capture.digest(native) != view["imageSha256"]
        or matched["nativeImageSha256"] != view["imageSha256"]):
        raise ValueError("Shaded framebuffer control fingerprint differs")
    with tempfile.TemporaryDirectory() as temp:
        rebuilt = Path(temp) / "crop.png"
        capture.crop_center(full, rebuilt)
        if capture.digest(rebuilt) != capture.digest(crop):
            raise ValueError("Shaded framebuffer crop differs from source")
    if capture.compare_renderers(crop, native) != matched["comparison"]:
        raise ValueError("Shaded framebuffer comparison differs")


def verify_minecraft_ladder_frames(capture, game, manifest):
    """Verify the retained reference-only ladder screenshots and their crops."""
    expected = {"rotation-ladder": "rotation", "bone-rotation-ladder": "bone-rotation", "per-face": "per-face"}
    frames = manifest["ladderFrames"]
    if set(frames) != set(expected):
        raise ValueError("Incomplete Minecraft geometry ladder")
    baseline = game / "minecraft-unshaded.png"
    with tempfile.TemporaryDirectory() as temp:
        for name, suffix in expected.items():
            record = frames[name]
            image = game / f"minecraft-ladder-{suffix}.png"
            repeat = game / f"minecraft-ladder-{suffix}-repeat.png"
            crop = game / f"minecraft-ladder-{suffix}-crop.png"
            if (record["image"] != image.name or record["displayImage"] != crop.name
                or capture.digest(image) != record["imageSha256"]
                or capture.digest(repeat) != record["repeatSha256"]
                or capture.digest(image) != capture.digest(repeat)
                or capture.digest(crop) != record["displaySha256"]):
                raise ValueError(f"Minecraft ladder image fingerprint differs: {name}")
            rebuilt = Path(temp) / "crop.png"
            capture.crop_center(image, rebuilt)
            if capture.digest(rebuilt) != capture.digest(crop):
                raise ValueError(f"Minecraft ladder crop differs from source: {name}")
            if capture.validate(image) != record["pixels"]:
                raise ValueError(f"Minecraft ladder image visibility differs: {name}")
            capture.validate(crop)
            difference = capture.image_difference(baseline, image)
            if difference != record["versusExplicit"] or not difference["differentPixels"]:
                raise ValueError(f"Minecraft ladder image did not distinguish its fixture: {name}")


def minecraft_framebuffer_lane(output, references, java_home, client_java, native_java_home):
    """Run the isolated game capture and independently recheck the retained pixels."""
    lane = {"task": "minecraftFramebuffer", "label": "Minecraft GUI framebuffer: fixed diagnostic fixture",
            "status": "failed", "tests": 0, "failures": 1, "skipped": 0,
            "reason": "Fixed-clock, unshaded GUI control; no world, MoLang or production materials",
            "failureDetails": [], "cases": []}
    result = {"reportAvailable": False}
    try:
        native = output / "minecraft-framebuffer-native"
        command = [str(ROOT / "gradlew"), "--no-watch-fs", ":geckoCandidateCaptureTest", ":geckoCandidateRenderTest"]
        command += [f"-P{name}={path}" for name, path in references.items()]
        command += [f"-PgeckoCandidate={ROOT / FIXTURE_ROOT / 'blockbench-gecko-explicit-mirror'}",
                    f"-PgeckoCandidateVertices={output / 'minecraft-framebuffer-reference-vertices.json'}",
                    f"-PgeckoCandidateRenderOutput={native}", f"-PgeckoResultsDir={output / 'minecraft-framebuffer-junit'}",
                    "-PgeckoUnshadedControl=true", "-PgeckoQuadIsolation=true", "-PgeckoTriggerApiControl=true"]
        env = {**os.environ, "JAVA_HOME": str(native_java_home)}
        with (output / "minecraft-framebuffer-native.log").open("x") as log:
            native_run = subprocess.run(command, cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT, timeout=600, check=False)
        if native_run.returncode:
            raise ValueError(f"Native diagnostic capture failed (exit {native_run.returncode}); see minecraft-framebuffer-native.log")
        script = ROOT / "acceptance/geckolib-reference-client/capture.py"
        game = output / "minecraft-framebuffer"
        command = [sys.executable, str(script), "--gecko-jar", str(references["geckoReferenceJar"]),
                   "--gradle-java-home", str(java_home), "--client-java", str(client_java),
                   "--native-render", str(native), "--output", str(game)]
        with (output / "minecraft-framebuffer-runner.log").open("x") as log:
            run = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=600, check=False)
        result["reportAvailable"] = (game / "index.html").is_file()
        spec = importlib.util.spec_from_file_location("gecko_framebuffer_capture", script)
        capture = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(capture)
        manifest_path = game / "manifest.json"
        manifest = json.loads(manifest_path.read_text())
        matched = manifest["matchedView"]
        view = capture.read_native_view(native)
        if manifest["geckoSha512"] != capture.GECKO_SHA512 or manifest["inputsSha256"] != {str(p.relative_to(ROOT)): capture.digest(p) for p in capture.INPUTS}:
            raise ValueError("Minecraft capture input fingerprints differ")
        if matched["nativeManifestSha256"] != view["manifestSha256"]:
            raise ValueError("Native capture manifest fingerprint differs")
        verify_minecraft_neutral_control(capture, game, manifest, view)
        verify_minecraft_shaded_control(capture, game, manifest, view)
        verify_minecraft_ladder_frames(capture, game, manifest)
        with tempfile.TemporaryDirectory() as temp:
            for clip, samples, comparisons, views in (
                ("wave", manifest["waveSamples"], matched["waveComparisons"], view["waveViews"]),
                ("trigger", manifest["triggerClipSamples"], matched["triggerClipComparisons"], view["triggerViews"]),
            ):
                expected = {"wave": {"0": 0.0, "05": 0.5, "10": 1.0, "15": 1.5},
                            "trigger": {"0": 0.0, "025": 0.25, "05": 0.5, "075": 0.75}}[clip]
                if set(samples) != set(expected) or set(views) != set(expected) or set(comparisons) != set(expected):
                    raise ValueError(f"Incomplete {clip} samples")
                for suffix, native_sample in views.items():
                    sample = samples[suffix]
                    full = game / f"minecraft-{clip}-{suffix}.png"
                    repeat = game / f"minecraft-{clip}-{suffix}-repeat.png"
                    crop = game / f"minecraft-{clip}-{suffix}-crop.png"
                    copied = game / f"minosoft-{clip}-{suffix}.png"
                    rebuilt = Path(temp) / "crop.png"
                    capture.crop_center(full, rebuilt)
                    if (capture.digest(full) != sample["imageSha256"] or capture.digest(repeat) != sample["repeatSha256"]
                        or capture.digest(full) != capture.digest(repeat) or capture.digest(crop) != sample["cropSha256"]
                        or capture.digest(rebuilt) != capture.digest(crop) or capture.digest(copied) != native_sample["sha256"]):
                        raise ValueError(f"Invalid retained {clip} sample {suffix}")
                    comparison = capture.compare_renderers(crop, copied)
                    recorded = comparisons[suffix]
                    if (comparison != recorded["comparison"] or recorded["seconds"] != expected[suffix]
                        or native_sample["seconds"] != expected[suffix] or recorded["nativeSha256"] != native_sample["sha256"]):
                        raise ValueError(f"Incorrect recorded {clip} comparison {suffix}")
                    differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
                    name = f"{clip} at {native_sample['seconds']} seconds"
                    lane["cases"].append({"name": name, "status": "failed" if differences else "passed"})
                    if differences:
                        lane["failureDetails"].append({"test": name, "message": f"{differences} foreground pixel differences: {comparison}"})
        api_states = capture.parse_trigger_api_log((game / "client.log").read_text(errors="replace"))
        if manifest["triggerApiStates"] != api_states or set(manifest["triggerApiFrames"]) != set(api_states):
            raise ValueError("Trigger API state or frame inventory differs")
        api_views = {"wave": view["waveViews"]["05"], "running": view["triggerViews"]["0"],
                     "quarter": view["triggerViews"]["025"], "three-quarter": view["triggerViews"]["075"],
                     "resume": view["waveViews"]["0"]}
        if set(matched["triggerApiComparisons"]) != set(api_views):
            raise ValueError("Incomplete trigger API visual samples")
        with tempfile.TemporaryDirectory() as temp:
            for name in api_states:
                record = manifest["triggerApiFrames"][name]
                full = game / f"minecraft-trigger-api-{name}.png"
                repeat = game / f"minecraft-trigger-api-{name}-repeat.png"
                crop = game / f"minecraft-trigger-api-{name}-crop.png"
                rebuilt = Path(temp) / "crop.png"
                capture.crop_center(full, rebuilt)
                if (capture.digest(full) != record["imageSha256"] or capture.digest(repeat) != record["repeatSha256"]
                    or capture.digest(full) != capture.digest(repeat) or capture.digest(crop) != record["cropSha256"]
                    or capture.digest(rebuilt) != capture.digest(crop) or capture.validate(crop) != record["pixels"]):
                    raise ValueError(f"Invalid trigger API screenshot: {name}")
                if name not in api_views:
                    continue
                native_sample = api_views[name]
                native_image = game / f"minosoft-trigger-api-{name}.png"
                comparison = capture.compare_renderers(crop, native_image)
                recorded = matched["triggerApiComparisons"][name]
                if (capture.digest(native_image) != native_sample["sha256"] or recorded["nativeSha256"] != native_sample["sha256"]
                    or recorded["comparison"] != comparison):
                    raise ValueError(f"Invalid trigger API visual comparison: {name}")
                differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
                label = f"trigger API {name}"
                lane["cases"].append({"name": label, "status": "failed" if differences else "passed"})
                if differences:
                    lane["failureDetails"].append({"test": label, "message": f"{differences} foreground pixel differences: {comparison}"})
        layer = manifest["liveLayerControl"]
        if layer["callbacks"] != capture.parse_live_layer_log((game / "client.log").read_text(errors="replace")):
            raise ValueError("Normal renderer layer callback trace differs")
        full = game / "minecraft-live-layer-neutral.png"
        repeat = game / "minecraft-live-layer-neutral-repeat.png"
        crop = game / "minecraft-live-layer-neutral-crop.png"
        native_layer = game / "minosoft-live-layer-neutral.png"
        with tempfile.TemporaryDirectory() as temp:
            rebuilt = Path(temp) / "crop.png"
            capture.crop_center(full, rebuilt)
            if (capture.digest(full) != layer["imageSha256"] or capture.digest(repeat) != layer["repeatSha256"]
                or capture.digest(full) != capture.digest(repeat) or capture.digest(crop) != layer["cropSha256"]
                or capture.digest(rebuilt) != capture.digest(crop) or capture.validate(crop) != layer["pixels"]
                or capture.digest(native_layer) != view["unshadedSha256"]):
                raise ValueError("Normal renderer layer screenshot fingerprint differs")
        layer_difference = capture.image_difference(game / "minecraft-unshaded.png", full)
        if layer_difference != layer["versusUnshaded"] or layer_difference["differentPixels"]:
            raise ValueError("No-op layer changed the neutral game image")
        comparison = capture.compare_renderers(crop, native_layer)
        if comparison != matched["liveLayerComparison"]:
            raise ValueError("Normal renderer layer comparison differs")
        differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
        lane["cases"].append({"name": "normal renderer no-op layer", "status": "failed" if differences else "passed"})
        if differences:
            lane["failureDetails"].append({"test": "normal renderer no-op layer", "message": f"{differences} foreground pixel differences: {comparison}"})
        tint = manifest["liveTintControl"]
        tinted = game / "minecraft-live-layer-tinted.png"
        tint_repeat = game / "minecraft-live-layer-tinted-repeat.png"
        tint_crop = game / "minecraft-live-layer-tinted-crop.png"
        tint_native = game / "minosoft-live-layer-tinted.png"
        with tempfile.TemporaryDirectory() as temp:
            rebuilt = Path(temp) / "crop.png"
            capture.crop_center(tinted, rebuilt)
            if (capture.digest(tinted) != tint["imageSha256"] or capture.digest(tint_repeat) != tint["repeatSha256"]
                or capture.digest(tinted) != capture.digest(tint_repeat) or capture.digest(tint_crop) != tint["cropSha256"]
                or capture.digest(rebuilt) != capture.digest(tint_crop) or capture.validate(tint_crop) != tint["pixels"]
                or view["liveTintSha256"] is None or capture.digest(tint_native) != view["liveTintSha256"]):
                raise ValueError("Tinted layer screenshot fingerprint differs")
        tint_difference = capture.image_difference(full, tinted)
        if tint_difference != tint["versusNeutral"] or not tint_difference["differentPixels"] or tint_difference["silhouetteDifferentPixels"]:
            raise ValueError("Tinted layer did not preserve the silhouette and change color")
        comparison = capture.compare_renderers(tint_crop, tint_native)
        if comparison != matched["liveTintComparison"]:
            raise ValueError("Tinted layer comparison differs")
        differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
        lane["cases"].append({"name": "normal renderer opaque tinted layer", "status": "failed" if differences else "passed"})
        if differences:
            lane["failureDetails"].append({"test": "normal renderer opaque tinted layer", "message": f"{differences} foreground pixel differences: {comparison}"})
        translucent = manifest["liveTranslucentControl"]
        translucent_image = game / "minecraft-live-layer-translucent.png"
        translucent_repeat = game / "minecraft-live-layer-translucent-repeat.png"
        translucent_crop = game / "minecraft-live-layer-translucent-crop.png"
        translucent_native = game / "minosoft-live-layer-translucent.png"
        with tempfile.TemporaryDirectory() as temp:
            rebuilt = Path(temp) / "crop.png"
            capture.crop_center(translucent_image, rebuilt)
            if (capture.digest(translucent_image) != translucent["imageSha256"] or capture.digest(translucent_repeat) != translucent["repeatSha256"]
                or capture.digest(translucent_image) != capture.digest(translucent_repeat) or capture.digest(translucent_crop) != translucent["cropSha256"]
                or capture.digest(rebuilt) != capture.digest(translucent_crop) or capture.validate(translucent_crop) != translucent["pixels"]
                or view["liveTranslucentSha256"] is None or capture.digest(translucent_native) != view["liveTranslucentSha256"]):
                raise ValueError("Translucent layer screenshot fingerprint differs")
        for label, reference in (("versusNeutral", full), ("versusOpaque", tinted)):
            difference = capture.image_difference(reference, translucent_image)
            if difference != translucent[label] or not difference["differentPixels"] or difference["silhouetteDifferentPixels"]:
                raise ValueError(f"Translucent layer did not differ from {label} while preserving silhouette")
        comparison = capture.compare_renderers(translucent_crop, translucent_native)
        if comparison != matched["liveTranslucentComparison"]:
            raise ValueError("Translucent layer comparison differs")
        differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
        lane["cases"].append({"name": "normal renderer translucent layer", "status": "failed" if differences else "passed"})
        if differences:
            lane["failureDetails"].append({"test": "normal renderer translucent layer", "message": f"{differences} foreground pixel differences: {comparison}"})
        order_control = manifest["layerOrderControl"]
        if order_control["callbacks"] != capture.parse_layer_order_log((game / "client.log").read_text(errors="replace")):
            raise ValueError("Layer order callback trace differs")
        if view["layerOrderViews"] is None or set(order_control["frames"]) != {"green-red", "red-green"} or set(matched["layerOrderComparisons"]) != {"green-red", "red-green"}:
            raise ValueError("Incomplete layer order controls")
        for order in ("green-red", "red-green"):
            record = order_control["frames"][order]
            image = game / f"minecraft-live-layer-{order}.png"
            repeat = game / f"minecraft-live-layer-{order}-repeat.png"
            crop = game / f"minecraft-live-layer-{order}-crop.png"
            native_image = game / f"minosoft-live-layer-{order}.png"
            native_record = view["layerOrderViews"][order]
            with tempfile.TemporaryDirectory() as temp:
                rebuilt = Path(temp) / "crop.png"
                capture.crop_center(image, rebuilt)
                if (capture.digest(image) != record["imageSha256"] or capture.digest(repeat) != record["repeatSha256"]
                    or capture.digest(image) != capture.digest(repeat) or capture.digest(crop) != record["cropSha256"]
                    or capture.digest(rebuilt) != capture.digest(crop) or capture.validate(crop) != record["pixels"]
                    or capture.digest(native_image) != native_record["sha256"]):
                    raise ValueError(f"Layer order image fingerprint differs: {order}")
            comparison = capture.compare_renderers(crop, native_image)
            recorded = matched["layerOrderComparisons"][order]
            if recorded["nativeSha256"] != native_record["sha256"] or recorded["comparison"] != comparison:
                raise ValueError(f"Layer order comparison differs: {order}")
            differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
            label = f"normal renderer translucent layers {order}"
            lane["cases"].append({"name": label, "status": "failed" if differences else "passed"})
            if differences:
                lane["failureDetails"].append({"test": label, "message": f"{differences} foreground pixel differences: {comparison}"})
        order_difference = capture.image_difference(game / "minecraft-live-layer-green-red.png", game / "minecraft-live-layer-red-green.png")
        if order_difference != order_control["orderDifference"] or not order_difference["differentPixels"] or order_difference["silhouetteDifferentPixels"]:
            raise ValueError("Layer order reversal did not change color while preserving the silhouette")
        texture_layer = manifest["textureLayerControl"]
        if (texture_layer["callbacks"] != capture.parse_texture_layer_log((game / "client.log").read_text(errors="replace"))
            or texture_layer["textureSha256"] != capture.digest(capture.LAYER_TEXTURE)
            or texture_layer["alphaInventory"] != capture.layer_texture_inventory()):
            raise ValueError("Distinct texture layer inputs or callbacks differ")
        texture_image = game / "minecraft-live-layer-texture.png"
        texture_repeat = game / "minecraft-live-layer-texture-repeat.png"
        texture_crop = game / "minecraft-live-layer-texture-crop.png"
        texture_native = game / "minosoft-live-layer-texture.png"
        native_texture = view["layerTextureView"]
        with tempfile.TemporaryDirectory() as temp:
            rebuilt = Path(temp) / "crop.png"
            capture.crop_center(texture_image, rebuilt)
            if (capture.digest(texture_image) != texture_layer["imageSha256"] or capture.digest(texture_repeat) != texture_layer["repeatSha256"]
                or capture.digest(texture_image) != capture.digest(texture_repeat) or capture.digest(texture_crop) != texture_layer["cropSha256"]
                or capture.digest(rebuilt) != capture.digest(texture_crop) or capture.validate(texture_crop) != texture_layer["pixels"]
                or native_texture is None or capture.digest(texture_native) != native_texture["sha256"]):
                raise ValueError("Distinct texture layer screenshot fingerprint differs")
        texture_difference = capture.image_difference(full, texture_image)
        if texture_difference != texture_layer["versusNeutral"] or not texture_difference["differentPixels"] or texture_difference["silhouetteDifferentPixels"]:
            raise ValueError("Distinct texture layer did not change color while preserving silhouette")
        comparison = capture.compare_renderers(texture_crop, texture_native)
        if comparison != matched["textureLayerComparison"]:
            raise ValueError("Distinct texture layer comparison differs")
        differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
        lane["cases"].append({"name": "normal renderer distinct texture layer", "status": "failed" if differences else "passed"})
        if differences:
            lane["failureDetails"].append({"test": "normal renderer distinct texture layer", "message": f"{differences} foreground pixel differences: {comparison}"})
        eyes = manifest["eyesLayerControl"]
        if (eyes["callbacks"] != capture.parse_eyes_layer_log((game / "client.log").read_text(errors="replace"))
            or eyes["textureSha256"] != capture.digest(capture.LAYER_TEXTURE)):
            raise ValueError("Eyes layer inputs or callbacks differ")
        eyes_image = game / "minecraft-live-layer-eyes.png"
        eyes_repeat = game / "minecraft-live-layer-eyes-repeat.png"
        eyes_crop = game / "minecraft-live-layer-eyes-crop.png"
        with tempfile.TemporaryDirectory() as temp:
            rebuilt = Path(temp) / "crop.png"
            capture.crop_center(eyes_image, rebuilt)
            if (capture.digest(eyes_image) != eyes["imageSha256"] or capture.digest(eyes_repeat) != eyes["repeatSha256"]
                or capture.digest(eyes_image) != capture.digest(eyes_repeat) or capture.digest(eyes_crop) != eyes["cropSha256"]
                or capture.digest(rebuilt) != capture.digest(eyes_crop) or capture.validate(eyes_crop, minimum_colors=3) != eyes["pixels"]):
                raise ValueError("Eyes layer screenshot fingerprint differs")
        if view["eyesLayerViews"] is None or set(matched["eyesLayerComparisons"]) != {"feature", "manual"}:
            raise ValueError("Missing eyes layer native controls")
        retained_eyes_controls = {}
        for label in ("feature", "manual", "disabled", "reenabled", "closed"):
            sample = view["eyesLayerViews"][label]
            image = game / f"minosoft-live-layer-eyes-{label}.png"
            if capture.digest(image) != sample["sha256"]:
                raise ValueError(f"Eyes layer control fingerprint differs: {label}")
            retained_eyes_controls[label] = {"path": image, "sha256": sample["sha256"]}
        capture.verify_eyes_layer_controls(retained_eyes_controls)
        lane["cases"].append({"name": "registered eyes layer visibility and closure", "status": "passed"})
        for label in ("feature", "manual"):
            sample = view["eyesLayerViews"][label]
            image = game / f"minosoft-live-layer-eyes-{label}.png"
            recorded = matched["eyesLayerComparisons"][label]
            comparison = capture.compare_renderers(eyes_crop, image)
            if (capture.digest(image) != sample["sha256"] or recorded["nativeSha256"] != sample["sha256"]
                or recorded["comparison"] != comparison):
                raise ValueError(f"Invalid eyes layer comparison: {label}")
            differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
            name = f"registered eyes layer {label}" if label == "feature" else "eyes layer manual control"
            lane["cases"].append({"name": name, "status": "failed" if differences else "passed"})
            if differences:
                lane["failureDetails"].append({"test": name, "message": f"{differences} foreground pixel differences: {comparison}"})
        controller_views = view["triggerApiViews"]
        controller_comparisons = matched["nativeTriggerApiComparisons"]
        if controller_views is None or set(controller_views) != set(api_states) or set(controller_comparisons) != set(api_states):
            raise ValueError("Incomplete native trigger controller comparisons")
        for name, state in api_states.items():
            sample = controller_views[name]
            recorded = controller_comparisons[name]
            native_image = game / f"minosoft-controller-api-{name}.png"
            crop = game / f"minecraft-trigger-api-{name}-crop.png"
            comparison = capture.compare_renderers(crop, native_image)
            expected_clip = None if state["state"] == "STOPPED" else state["clip"]
            state_match = sample["state"] == {"tick": state["tick"], "triggered": state["triggered"], "clip": expected_clip}
            if (capture.digest(native_image) != sample["sha256"] or recorded["nativeSha256"] != sample["sha256"]
                or recorded["nativeState"] != sample["state"] or recorded["stateMatch"] != state_match
                or recorded["comparison"] != comparison):
                raise ValueError(f"Invalid native trigger controller comparison: {name}")
            differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
            label = f"trigger controller {name}"
            lane["cases"].append({"name": label, "status": "failed" if differences or not state_match else "passed"})
            if differences or not state_match:
                lane["failureDetails"].append({"test": label, "message": f"state matches: {state_match}; {differences} foreground pixel differences: {comparison}"})
        if (manifest["waveSamples"]["0"]["cropSha256"] == manifest["waveSamples"]["05"]["cropSha256"]
            or manifest["triggerClipSamples"]["0"]["cropSha256"] == manifest["triggerClipSamples"]["025"]["cropSha256"]):
            raise ValueError("Framebuffer animation samples did not move")
        lane["tests"] = len(lane["cases"])
        lane["failures"] = len(lane["failureDetails"])
        if run.returncode != (2 if lane["failures"] else 0):
            raise ValueError(f"Minecraft capture exit {run.returncode} disagrees with verified samples; see minecraft-framebuffer-runner.log")
        lane["status"] = "failed" if lane["failures"] else "passed"
        result["manifestSha256"] = sha256(manifest_path)
    except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError, subprocess.TimeoutExpired) as error:
        lane["failures"] = max(1, lane["failures"])
        lane["failureDetails"].append({"test": "Framebuffer capture integrity", "message": str(error)[:1000]})
    return lane, result


def unrun_minecraft_lanes():
    """Expose the optional game lanes when no client runtime was supplied."""
    return [{"task": task, "label": label, "status": "not_run", "tests": 0,
             "failures": 0, "skipped": 0, "reason": "No Minecraft client Java supplied",
             "failureDetails": [], "cases": []} for task, label in (
                 ("minecraftFramebuffer", "Minecraft GUI framebuffer"),
                 ("minecraftLadder", "Minecraft GUI fixture ladder"),
                 ("minecraftScaleLadder", "Minecraft GUI scale ladder"),
                 ("minecraftScaleMagnified", "Minecraft magnified scale diagnostic"),
                 ("minecraftWorld", "Minecraft world: server-spawned GeckoLib entity"),
                 ("minecraftRainFog", "Minecraft rainy fog color reference"))]


def verify_rain_fog_junit(directory):
    files = list(directory.glob("TEST-*.xml"))
    if len(files) != 1 or files[0].stat().st_size > MAX_XML_BYTES:
        raise ValueError("Rain fog comparison test result is missing or invalid")
    cases = list(ET.parse(files[0]).getroot().iter("testcase"))
    if (len(cases) != 1 or cases[0].get("classname") != "de.bixilon.minosoft.gui.rendering.camera.fog.FogColorReferenceTest"
        or cases[0].get("name") != "rainy fog color matches the retained Minecraft sample()"
        or any(cases[0].find(tag) is not None for tag in ("skipped", "failure", "error"))):
        raise ValueError("Rain fog comparison did not execute successfully")
    return sha256(files[0])


def minecraft_rain_fog_lane(output, references, java_home, client_java, native_java_home):
    lane = {"task": "minecraftRainFog", "label": "Minecraft rainy fog color reference", "status": "failed",
            "tests": 0, "failures": 1, "skipped": 0, "failureDetails": [], "cases": [],
            "reason": "Controlled rainy reference and Minosoft color model; not live framebuffer parity"}
    result = {"reportAvailable": False}
    try:
        project = ROOT / "acceptance/geckolib-reference-client"
        game = output / "minecraft-rain-fog"
        command = [sys.executable, str(project / "world_capture.py"), "--gecko-jar", str(references["geckoReferenceJar"]),
                   "--gradle-java-home", str(java_home), "--client-java", str(client_java), "--output", str(game),
                   "--verify-loopback", "--fixed-time", "6000", "--fixed-weather", "rain", "--render-distance", "10"]
        with (output / "minecraft-rain-fog-runner.log").open("x") as log:
            run = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=300, check=False)
        result["reportAvailable"] = (game / "index.html").is_file()
        if run.returncode:
            raise ValueError(f"Rain reference capture failed (exit {run.returncode}); see minecraft-rain-fog-runner.log")
        manifest = game / "manifest.json"
        before = sha256(manifest)
        command = [sys.executable, str(project / "fog_color_compare.py"), "--reference", str(game), "--gradle-java-home", str(native_java_home)]
        with (output / "minecraft-rain-fog-compare.log").open("x") as log:
            comparison = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=300, check=False)
        if comparison.returncode:
            raise ValueError(f"Rain fog model comparison failed (exit {comparison.returncode}); see minecraft-rain-fog-compare.log")
        if before != sha256(manifest):
            raise ValueError("Rain reference manifest changed during comparison")
        junit_directory = ROOT / "build/test-results/geckoFogColorReferenceTest"
        result["testResultSha256"] = verify_rain_fog_junit(junit_directory)
        junit_bytes = next(junit_directory.glob("TEST-*.xml")).read_bytes()
        if hashlib.sha256(junit_bytes).hexdigest() != result["testResultSha256"]:
            raise ValueError("Rain fog test result changed during retention")
        with (output / "minecraft-rain-fog-junit.xml").open("xb") as retained:
            retained.write(junit_bytes)
        lane.update(status="passed", tests=1, failures=0,
                    cases=[{"name": "Validated rainy Minecraft fog versus Minosoft color model", "status": "passed"}])
        result["manifestSha256"] = before
    except (OSError, ValueError, KeyError, TypeError, ET.ParseError, subprocess.TimeoutExpired) as error:
        lane["failureDetails"].append({"test": "Rain fog reference integrity", "message": str(error)[:1000]})
    return lane, result


def world_pose_failure_evidence(path, manifest_path, error_key="runtimeMatrixMaxAbsoluteError"):
    """Retain a failed comparison only when it identifies the captured manifest."""
    if not path.is_file() or path.stat().st_size > MAX_XML_BYTES:
        return None
    value = json.loads(path.read_text())
    if not isinstance(value, dict) or value.get("schema") != 1 or value.get("worldManifestSha256") != sha256(manifest_path):
        raise ValueError("World pose failure evidence is not bound to the captured manifest")
    if error_key not in {"runtimeMatrixMaxAbsoluteError", "featureMatrixMaxAbsoluteError"}:
        raise ValueError("Unknown world matrix error field")
    errors = value.get(error_key)
    if not isinstance(errors, dict) or set(errors) != {"root", "arm"} or any(
        isinstance(v, bool) or not isinstance(v, (int, float)) or not math.isfinite(v) or v < 0 for v in errors.values()
    ):
        raise ValueError("World pose failure evidence has invalid matrix errors")
    return errors


def verify_block_light_samples(light):
    """Check the retained GPU samples and controls against their stated inputs."""
    normals = [[1., 0., 0.], [-1., 0., 0.], [0., 1., 0.], [0., -1., 0.],
               [0., 0., 1.], [0., 0., -1.], [.57735026, .57735026, .57735026]]
    directions, samples = light.get("worldDirections"), light.get("samples")
    if not isinstance(directions, list) or len(directions) != 2 or not isinstance(samples, list) or len(samples) != len(normals):
        raise ValueError("Block lighting samples are incomplete")
    differences = reversed_count = 0
    maximum = 0.0
    def shade(normal, reversed_lights=False):
        total = 0.0
        for vector in directions:
            length = math.sqrt(sum(v * v for v in vector))
            dot = sum(a * b for a, b in zip(vector, normal)) / length
            total += max(0.0, -dot if reversed_lights else dot)
        return min(1.0, .4 + .6 * total)
    def native_shade(normal):
        def component(value, weight):
            value = abs(value)
            return 0.0 if value <= .003 else weight if value >= 1.0 else math.asin(value) / (math.pi / 2) * weight
        return component(normal[0], .6) + component(normal[1], .5 if normal[1] < 0 else 1.) + component(normal[2], .8)
    for sample, normal in zip(samples, normals):
        if (not isinstance(sample, dict) or set(sample) != {"normal", "minecraft", "minosoft", "reversedLights"}
            or not isinstance(sample["normal"], list) or len(sample["normal"]) != 3
            or any(type(a) not in (int, float) or not math.isfinite(a) or abs(a - b) > 1e-7 for a, b in zip(sample["normal"], normal))
            or any(type(sample[k]) not in (int, float) or not math.isfinite(sample[k]) for k in ("minecraft", "minosoft", "reversedLights"))):
            raise ValueError("Malformed block lighting sample")
        expected = (shade(normal), native_shade(normal), shade(normal, True))
        if any(abs(sample[k] - v) > .00001 for k, v in zip(("minecraft", "minosoft", "reversedLights"), expected)):
            raise ValueError("Block lighting sample does not match its inputs")
        difference = abs(sample["minecraft"] - sample["minosoft"])
        maximum = max(maximum, difference)
        differences += difference > .01
        reversed_count += abs(sample["minecraft"] - sample["reversedLights"]) > .01
    if (light.get("differentSamples") != differences or light.get("reversedLightControls") != reversed_count
        or abs(light.get("maxDifference", -1) - maximum) > .00001):
        raise ValueError("Block lighting sample totals differ")


def verify_block_light_captured_quads(light, manifest):
    """Bind each GPU normal probe to the actual placed-block vertex stream."""
    samples = light.get("capturedQuadSamples")
    captured = manifest.get("placedNormals", {})
    raw, packed = captured.get("normals"), captured.get("packedNormals")
    inverse = manifest.get("drawMatrices", {}).get("columnMajor", {}).get("IViewRotMat")
    directions = manifest.get("blockLightUniforms", {}).get("directions")
    if (not isinstance(samples, list) or len(samples) != 12 or not isinstance(raw, list) or len(raw) != 48
        or not isinstance(packed, list) or len(packed) != 48 or not isinstance(inverse, list) or len(inverse) != 9
        or not isinstance(directions, list) or len(directions) != 2):
        raise ValueError("Captured block normal probes are incomplete")
    control = light.get("syntheticClampControl")
    raw_control = [1.4, .2, -.8]
    packed_control = [1., 25. / 127., -101. / 127.]
    world_directions = light.get("worldDirections")
    if (not isinstance(control, dict) or set(control) != {"rawNormal", "packedNormal", "packedShade", "rawShade"}
        or not isinstance(world_directions, list) or len(world_directions) != 2
        or any(abs(a - b) > .00001 for a, b in zip(control.get("rawNormal", []), raw_control))
        or len(control.get("rawNormal", [])) != 3 or len(control.get("packedNormal", [])) != 3
        or any(abs(a - b) > .00001 for a, b in zip(control["packedNormal"], packed_control))):
        raise ValueError("Synthetic normal packing control differs")
    def world_light(normal):
        return min(1., .4 + .6 * sum(max(0., sum(a * b for a, b in zip(vector, normal)) / math.sqrt(sum(v * v for v in vector))) for vector in world_directions))
    if (any(type(control.get(key)) not in (int, float) or not math.isfinite(control[key]) for key in ("packedShade", "rawShade"))
        or abs(control["packedShade"] - world_light(packed_control)) > .00001
        or abs(control["rawShade"] - world_light(raw_control)) > .00001
        or abs(control["packedShade"] - control["rawShade"]) <= .01):
        raise ValueError("Synthetic normal packing shader control differs")
    non_unit = clipped = normalization_effect = packing_effect = 0
    for index, sample in enumerate(samples):
        if (not isinstance(sample, dict) or set(sample) != {"quad", "rawViewNormal", "packedNormal", "rawMagnitude", "minecraftShade", "normalizedWorldShadeProxy", "normalizedMinecraftShade", "rawMinecraftShade"}
            or sample.get("quad") != index or sample.get("rawViewNormal") != raw[index * 4]
            or sample.get("packedNormal") != packed[index * 4]
            or any(type(sample.get(k)) not in (int, float) or not math.isfinite(sample[k]) for k in ("rawMagnitude", "minecraftShade", "normalizedWorldShadeProxy", "normalizedMinecraftShade", "rawMinecraftShade"))):
            raise ValueError("Captured block normal probe differs from vertex stream")
        view = raw[index * 4]
        world = [sum(inverse[column * 3 + row] * view[column] for column in range(3)) for row in range(3)]
        magnitude = math.sqrt(sum(value * value for value in world))
        if magnitude <= 0 or abs(sample["rawMagnitude"] - magnitude) > .00001:
            raise ValueError("Captured block normal magnitude differs")
        unit = [value / magnitude for value in world]
        packed_view = [value / 127 for value in packed[index * 4]]
        def game_light(normal):
            contributions = [max(0., sum(a * b for a, b in zip(vector, normal)) / math.sqrt(sum(v * v for v in vector))) for vector in directions]
            return min(1., .4 + .6 * sum(contributions))
        game = game_light(packed_view)
        view_magnitude = math.sqrt(sum(v * v for v in view))
        normalized_game = game_light([v / view_magnitude for v in view])
        raw_game = game_light(view)
        def part(value, weight):
            value = abs(value)
            return 0. if value <= .003 else weight if value >= 1. else math.asin(value) / (math.pi / 2) * weight
        native = part(unit[0], .6) + part(unit[1], .5 if unit[1] < 0 else 1.) + part(unit[2], .8)
        if (abs(sample["minecraftShade"] - game) > .00001 or abs(sample["normalizedWorldShadeProxy"] - native) > .00001
            or abs(sample["normalizedMinecraftShade"] - normalized_game) > .00001 or abs(sample["rawMinecraftShade"] - raw_game) > .00001):
            raise ValueError("Captured block normal shader sample differs")
        non_unit += abs(magnitude - 1.) > .01
        clipped += any(abs(value) > 1. for value in view)
        normalization_effect += abs(sample["normalizedMinecraftShade"] - sample["rawMinecraftShade"]) > .01
        packing_effect += abs(sample["minecraftShade"] - sample["rawMinecraftShade"]) > .01
    if (light.get("nonUnitQuadCount") != non_unit or light.get("clippedQuadCount") != clipped
        or light.get("normalizationEffectQuadCount") != normalization_effect or light.get("packingEffectQuadCount") != packing_effect):
        raise ValueError("Captured block normal probe totals differ")


def verify_scale_normal_ladder(light, manifest):
    rows = manifest.get("scaleNormalLadder", {}).get("rows")
    samples = light.get("scaleLadderSamples")
    directions = manifest.get("blockLightUniforms", {}).get("directions")
    if (not isinstance(rows,list) or len(rows) != 14 or not isinstance(samples,list) or len(samples) != 42
        or not isinstance(directions,list) or len(directions) != 2):
        raise ValueError("Scale normal GPU ladder is incomplete")
    cosine, sine = math.cos(math.radians(37)), math.sin(math.radians(37))
    for index, sample in enumerate(samples):
        row, axis = rows[index // 3], index % 3
        if (not isinstance(sample,dict) or set(sample) != {"name", "axis", "packed", "nativeMatrix", "minecraftShade", "nativeShade"}
            or sample["name"] != row["name"] or sample["axis"] != axis or sample["packed"] != row["packed"][axis]
            or not isinstance(sample["nativeMatrix"],list) or len(sample["nativeMatrix"]) != 16
            or any(type(v) not in (int,float) or not math.isfinite(v) for v in sample["nativeMatrix"])
            or any(type(sample.get(k)) not in (int,float) or not math.isfinite(sample[k]) for k in ("minecraftShade","nativeShade"))):
            raise ValueError("Scale normal GPU input differs")
        x,y,z = row["scale"]
        matrix = [cosine*x,0,-sine*x,0, 0,y,0,0, sine*z,0,cosine*z,0, 0,0,0,1]
        normal = [v/127 for v in sample["packed"]]
        game = min(1., .4 + .6 * sum(max(0.,sum(a*b for a,b in zip(d,normal))/math.sqrt(sum(v*v for v in d))) for d in directions))
        # The ladder's Y rotation and axis-aligned scaling give orthogonal
        # columns. For each input axis, both the inverse-transpose and the
        # singular fallback therefore point along the corresponding column,
        # including the sign of its scale (or zero for a collapsed axis).
        column = [matrix[axis*4+i] for i in range(3)]
        magnitude = math.sqrt(sum(v*v for v in column))
        native_normal = [v/magnitude for v in column] if magnitude else [0.,0.,0.]
        def shade_part(value, weight):
            value = abs(value)
            return 0. if value <= .003 else weight if value >= 1. else math.asin(value)/(math.pi/2)*weight
        nx,ny,nz = native_normal
        native = shade_part(nx,.6) + shade_part(ny,.5 if ny < 0 else 1.) + shade_part(nz,.8)
        if (any(abs(a-b) > .00001 for a,b in zip(sample["nativeMatrix"],matrix))
            or abs(sample["minecraftShade"]-game) > .00001 or abs(sample["nativeShade"]-native) > .00002):
            raise ValueError("Scale normal GPU output differs")


def verify_candidate_scale_normals(light, manifest):
    """Bind candidate raw and packed GPU normals to captured game MatrixStack rows."""
    rows = manifest.get('scaleNormalLadder', {}).get('rows')
    samples = light.get('candidateScaleSamples')
    if not isinstance(rows, list) or not isinstance(samples, list):
        raise ValueError('Candidate normal matrix comparison missing')
    expected = [(row, axis) for row in rows if math.prod(row['scale']) > 0 for axis in range(3)]
    if len(expected) != 15 or len(samples) != len(expected):
        raise ValueError('Candidate normal matrix inventory differs')
    for sample, (row, axis) in zip(samples, expected):
        if not isinstance(sample, dict) or sample.get('name') != row['name'] or sample.get('axis') != axis:
            raise ValueError('Candidate normal matrix identity differs')
        reference = [float(value) for value in row['normals'][axis]]
        packed = row['packed'][axis]
        if sample.get('referenceRaw') != reference or sample.get('referencePacked') != packed:
            raise ValueError('Candidate normal matrix reference differs')
        raw, result_packed = sample.get('candidateRaw'), sample.get('candidatePacked')
        if (not isinstance(raw, list) or not isinstance(result_packed, list) or len(raw) != 3 or len(result_packed) != 3
            or any(type(v) not in (int, float) or not math.isfinite(v) for v in raw + result_packed)):
            raise ValueError('Candidate normal matrix output is invalid')
        raw_error = max(abs(a - b) for a, b in zip(raw, reference))
        packed_error = max(abs(a - b / 127.) for a, b in zip(result_packed, packed))
        if (raw_error > .00001 or packed_error > .000001
            or abs(sample.get('rawError', -1) - raw_error) > .000001
            or abs(sample.get('packedError', -1) - packed_error) > .000001):
            raise ValueError('Candidate normal matrix output differs')


def verify_candidate_camera_normals(light, manifest):
    rows = manifest.get('cameraNormalLadder', {}).get('rows')
    samples, directions = light.get('candidateCameraSamples'), light.get('worldDirections')
    if (not isinstance(rows, list) or len(rows) != 10 or not isinstance(samples, list) or len(samples) != 30
        or not isinstance(directions, list) or len(directions) != 2):
        raise ValueError('Candidate camera normal inventory differs')
    for index, sample in enumerate(samples):
        row, axis = rows[index // 3], index % 3
        if not isinstance(sample, dict) or any(sample.get('viewDegrees' + k) != row['viewDegrees' + k] for k in 'XYZ') or sample.get('axis') != axis:
            raise ValueError('Candidate camera normal identity differs')
        reference = [float(value) for value in row['normals'][axis]]
        packed = row['packed'][axis]
        if sample.get('referenceRaw') != reference or sample.get('referencePacked') != packed:
            raise ValueError('Candidate camera normal reference differs')
        raw, candidate_packed = sample.get('candidateRaw'), sample.get('candidatePacked')
        if (not isinstance(raw, list) or len(raw) != 3 or not isinstance(candidate_packed, list) or len(candidate_packed) != 3
            or any(type(v) not in (int, float) or not math.isfinite(v) for v in raw + candidate_packed)):
            raise ValueError('Candidate camera normal output invalid')
        raw_error = max(abs(a-b) for a,b in zip(raw, reference))
        packed_error = max(abs(a-b/127.) for a,b in zip(candidate_packed, packed))
        x, y, z = (math.radians(row['viewDegrees' + key]) for key in 'XYZ')
        cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
        ry = [[cy,0,sy],[0,1,0],[-sy,0,cy]]
        rx = [[1,0,0],[0,cx,-sx],[0,sx,cx]]
        rz = [[cz,-sz,0],[sz,cz,0],[0,0,1]]
        def multiply(a, b): return [[sum(a[i][k]*b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
        view = multiply(multiply(ry, rx), rz)
        lights = [[sum(view[i][j]*d[j] for j in range(3)) for i in range(3)] for d in directions]
        shade = min(1., .4 + .6 * sum(max(0., sum(a*b for a,b in zip(d,candidate_packed)) / math.sqrt(sum(v*v for v in d))) for d in lights))
        if (raw_error > .00001 or packed_error > .000001
            or abs(sample.get('rawError', -1) - raw_error) > .000001
            or abs(sample.get('packedError', -1) - packed_error) > .000001
            or abs(sample.get('candidateShade', -1) - shade) > .00001):
            raise ValueError('Candidate camera normal output differs')
        stream = sample.get('nativeHistoryPacked')
        expected_stream_shade = min(1., .4 + .6 * sum(max(0., sum(a*b/127. for a,b in zip(d,packed)) / math.sqrt(sum(v*v for v in d))) for d in lights))
        if (stream != packed or any(type(sample.get(key)) not in (int,float) or not math.isfinite(sample[key]) for key in ('nativeHistoryShade','referenceShade'))
            or abs(sample['nativeHistoryShade']-expected_stream_shade) > .00001 or abs(sample['referenceShade']-expected_stream_shade) > .00001):
            raise ValueError('Camera native normal stream differs')


def verify_reflected_packing_light(light, manifest):
    rows = manifest.get("reflectedNormalPacking", {}).get("rows")
    samples = light.get("reflectedPackingSamples")
    directions = manifest.get("blockLightUniforms", {}).get("directions")
    if not isinstance(rows, list) or len(rows) != 9 or not isinstance(samples, list) or len(samples) != 9 or not isinstance(directions, list) or len(directions) != 2:
        raise ValueError("Reflected packing lighting evidence is incomplete")
    for row, sample in zip(rows, samples):
        if (not isinstance(sample, dict) or set(sample) != {"stage", "axis", "packed", "minecraftShade"}
            or any(sample[k] != row[k] for k in ("stage", "axis", "packed"))
            or type(sample["minecraftShade"]) not in (int, float) or not math.isfinite(sample["minecraftShade"])):
            raise ValueError("Reflected packing light inputs differ")
        normal = [v / 127 for v in row["packed"]]
        expected = min(1., .4 + .6 * sum(max(0., sum(a*b for a,b in zip(vector, normal)) / math.sqrt(sum(v*v for v in vector))) for vector in directions))
        if abs(sample["minecraftShade"] - expected) > .00001:
            raise ValueError("Reflected packing light result differs")


def verify_reflected_gecko_light(light, manifest):
    packed = manifest.get("reflectedGeckoDraw", {}).get("packedNormals")
    samples = light.get("reflectedGeckoSamples")
    directions = manifest.get("blockLightUniforms", {}).get("directions")
    if not isinstance(packed, list) or len(packed) != 48 or not isinstance(samples, list) or len(samples) != 12 or not isinstance(directions, list) or len(directions) != 2:
        raise ValueError("Reflected Gecko light evidence is incomplete")
    for index, sample in enumerate(samples):
        if (not isinstance(sample, dict) or set(sample) != {"quad", "packed", "minecraftShade"}
            or sample["quad"] != index or sample["packed"] != packed[index * 4]
            or type(sample["minecraftShade"]) not in (int, float) or not math.isfinite(sample["minecraftShade"])):
            raise ValueError("Reflected Gecko light inputs differ")
        normal = [v / 127 for v in sample["packed"]]
        expected = min(1., .4 + .6 * sum(max(0., sum(a*b for a,b in zip(vector, normal)) / math.sqrt(sum(v*v for v in vector))) for vector in directions))
        if abs(sample["minecraftShade"] - expected) > .00001:
            raise ValueError("Reflected Gecko light result differs")


def verify_face_pair_geometry(pairs, manifest, reflected=False):
    """Recompute every face match from local mesh data and captured game vertices."""
    block = pairs.get("reflected", {}) if reflected else pairs
    rows, offset = block.get("pairs"), block.get("offset")
    captured = (manifest.get("reflectedGeckoDraw", {}) if reflected else manifest.get("placedVertices", {})).get("vertices")
    inverse = manifest.get("drawMatrices", {}).get("columnMajor", {}).get("IViewRotMat")
    def vector(value, size):
        return isinstance(value, list) and len(value) == size and all(type(v) in (int,float) and math.isfinite(v) for v in value)
    if (not isinstance(rows,list) or len(rows) != 12 or not vector(offset,3) or not vector(inverse,9)
        or not isinstance(captured,list) or len(captured) != 48 or not all(vector(row,5) for row in captured)
        or {row.get("referenceQuad") for row in rows} != set(range(12))
        or {row.get("nativeQuad") for row in rows} != set(range(12))):
        raise ValueError("Face pairing geometry is incomplete")
    native_all, reference_all, errors = [], [], []
    for pair in rows:
        matrix = pair.get("nativeInput", {}).get("matrix")
        vertices = pair.get("nativeInput", {}).get("vertices")
        if (not vector(matrix,16) or not isinstance(vertices,list) or len(vertices) != 4 or not all(vector(v,5) for v in vertices)
            or type(pair.get("maxError")) not in (int,float) or not math.isfinite(pair["maxError"])):
            raise ValueError("Face pairing native vertices are malformed")
        native = [[sum(matrix[c*4+r]*v[c] for c in range(3)) + matrix[12+r] for r in range(3)] + v[3:5] for v in vertices]
        ref_index = pair["referenceQuad"] * 4
        reference = [[sum(inverse[c*3+r]*v[c] for c in range(3)) for r in range(3)] + v[3:5] for v in captured[ref_index:ref_index+4]]
        native_all.extend(native); reference_all.extend(reference)
        def distance(a,b): return max(max(abs(a[i]+offset[i]-b[i]) for i in range(3)), max(abs(a[i]-b[i]) for i in (3,4)))
        error = min(max(distance(native[i], reference[j]) for i,j in enumerate(order)) for order in itertools.permutations(range(4)))
        if error >= .0001 or abs(error - pair["maxError"]) > .00001:
            raise ValueError("Face pairing geometry differs from captured vertices")
        errors.append(error)
    expected_offset = [sum(v[i] for v in reference_all)/48 - sum(v[i] for v in native_all)/48 for i in range(3)]
    if (any(abs(a-b) > .00001 for a,b in zip(offset,expected_offset))
        or type(block.get("maxError")) not in (int,float) or not math.isfinite(block["maxError"])
        or abs(block["maxError"] - max(errors)) > .00001):
        raise ValueError("Face pairing offset or error summary differs")


def verify_reflected_matched_normals(light, pairs):
    reflected = pairs.get("reflected", {})
    rows, samples, game = reflected.get("pairs"), light.get("reflectedMatchedSamples"), light.get("reflectedGeckoSamples")
    if (not isinstance(rows, list) or len(rows) != 12 or not isinstance(samples, list) or len(samples) != 12
        or not isinstance(game, list) or len(game) != 12 or type(reflected.get("maxError")) not in (float, int)
        or not 0 <= reflected["maxError"] < .0001 or type(reflected.get("wrongUvError")) not in (float, int)
        or not math.isfinite(reflected["wrongUvError"]) or reflected["wrongUvError"] <= .01
        or {row.get("referenceQuad") for row in rows} != set(range(12)) or {row.get("nativeQuad") for row in rows} != set(range(12))):
        raise ValueError("Reflected face pairing evidence is incomplete")
    remaining = {row["referenceQuad"]: row for row in rows}
    for sample in samples:
        index = sample.get("referenceQuad")
        if index not in remaining or sample.get("nativeQuad") != remaining[index]["nativeQuad"]:
            raise ValueError("Reflected face pairing differs")
        pair = remaining.pop(index); inp = pair.get("nativeInput", {})
        history = pair.get("nativeHistoryPackedNormal")
        if history != sample.get("nativeHistoryPackedNormal") or history != game[index].get("packed"):
            raise ValueError("Reflected native normal history differs from game packing")
        matrix, local, mask = inp.get("matrix"), inp.get("localNormal"), inp.get("normalMask")
        normal = sample.get("nativeNormal")
        if (not isinstance(matrix,list) or len(matrix) != 16 or not isinstance(local,list) or len(local) != 3
            or not isinstance(normal,list) or len(normal) != 3 or any(type(v) not in (int,float) or not math.isfinite(v) for v in matrix + local + normal)
            or type(mask) is not int or mask not in range(8) or type(pair.get("maxError")) not in (int,float) or not 0 <= pair["maxError"] < .0001
            or any(type(sample.get(k)) not in (int,float) or not math.isfinite(sample[k]) for k in ("nativeShade", "nativeHelperShade", "minecraftShade", "incorrectReconstructionShade"))):
            raise ValueError("Malformed reflected native sample")
        def cross(a,b): return [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]]
        x,y,z = matrix[:3],matrix[4:7],matrix[8:11]
        yz,zx,xy = cross(y,z),cross(z,x),cross(x,y)
        det = sum(a*b for a,b in zip(x,yz))
        if abs(det) < 1e-12: raise ValueError("Reflected native transform is singular")
        transformed = [(yz[i]*local[0]+zx[i]*local[1]+xy[i]*local[2])/det for i in range(3)]
        length = math.sqrt(sum(v*v for v in transformed))
        if length <= 0: raise ValueError("Reflected native normal is zero")
        expected = [abs(v/length) if mask & (1 << i) else v/length for i,v in enumerate(transformed)]
        def part(value,weight):
            value = abs(value)
            return 0. if value <= .003 else weight if value >= 1 else math.asin(value)/(math.pi/2)*weight
        shade = part(normal[0],.6) + part(normal[1],.5 if normal[1] < 0 else 1.) + part(normal[2],.8)
        if (any(abs(a-b) > .0001 for a,b in zip(normal,expected)) or abs(sample["nativeHelperShade"]-shade) > .00001
            or abs(sample["minecraftShade"]-game[index]["minecraftShade"]) > .00001):
            raise ValueError("Reflected matched normal shader differs")
    if remaining: raise ValueError("Reflected matched normal samples are duplicated")
    if not any(abs(sample['nativeShade'] - sample['incorrectReconstructionShade']) > .005 for sample in samples):
        raise ValueError("Reflected scale reconstruction negative control was not detected")


def verify_matched_block_normals(light, pairs, manifest, manifest_path):
    """Check the paired GPU samples against both retained streams."""
    rows = pairs.get("pairs")
    samples = light.get("matchedNativeSamples")
    if (pairs.get("schema") != 1 or pairs.get("worldManifestSha256") != sha256(manifest_path)
        or not isinstance(rows, list) or len(rows) != 12 or not isinstance(samples, list) or len(samples) != 12
        or type(pairs.get("maxError")) not in (int, float) or not 0 <= pairs["maxError"] < .0001
        or type(pairs.get("wrongUvError")) not in (int, float) or not math.isfinite(pairs["wrongUvError"]) or pairs["wrongUvError"] <= .01
        or {row.get("referenceQuad") for row in rows} != set(range(12))
        or {row.get("nativeQuad") for row in rows} != set(range(12))):
        raise ValueError("Matched block face evidence is incomplete")
    by_quad = {row["referenceQuad"]: row for row in rows}
    inverse = manifest["drawMatrices"]["columnMajor"]["IViewRotMat"]
    raw = manifest["placedNormals"]["normals"]
    captured = {row["quad"]: row for row in light["capturedQuadSamples"]}
    for sample in samples:
        index = sample.get("referenceQuad")
        if index not in by_quad or sample.get("nativeQuad") != by_quad[index]["nativeQuad"]:
            raise ValueError("Matched block normal pairing differs")
        pair = by_quad.pop(index)
        inp = pair.get("nativeInput", {})
        matrix, local, mask = inp.get("matrix"), inp.get("localNormal"), inp.get("normalMask")
        if (not isinstance(matrix, list) or len(matrix) != 16 or not isinstance(local, list) or len(local) != 3
            or any(type(v) not in (int, float) or not math.isfinite(v) for v in matrix + local)
            or type(mask) is not int or mask not in range(8) or type(pair.get("maxError")) not in (int, float)
            or not 0 <= pair["maxError"] < .0001):
            raise ValueError("Malformed matched block normal input")
        normal = sample.get("nativeNormal")
        if (not isinstance(normal, list) or len(normal) != 3 or any(type(v) not in (int, float) or not math.isfinite(v) for v in normal)
            or any(type(sample.get(k)) not in (int, float) or not math.isfinite(sample[k]) for k in ("nativeShade", "nativeHelperShade", "minecraftShade"))):
            raise ValueError("Malformed matched block normal output")
        def cross(a, b):
            return [a[1]*b[2] - a[2]*b[1], a[2]*b[0] - a[0]*b[2], a[0]*b[1] - a[1]*b[0]]
        x, y, z = matrix[0:3], matrix[4:7], matrix[8:11]
        yz, zx, xy = cross(y,z), cross(z,x), cross(x,y)
        determinant = sum(a*b for a,b in zip(x,yz))
        if abs(determinant) < 1e-12:
            raise ValueError("Matched native normal transform is singular")
        transformed = [(yz[i]*local[0] + zx[i]*local[1] + xy[i]*local[2]) / determinant for i in range(3)]
        transformed_length = math.sqrt(sum(v*v for v in transformed))
        if transformed_length <= 0:
            raise ValueError("Matched native normal is zero")
        expected_native = [abs(v / transformed_length) if mask & (1 << i) else v / transformed_length for i,v in enumerate(transformed)]
        if any(abs(a-b) > .0001 for a,b in zip(normal, expected_native)):
            raise ValueError("Matched GPU normal differs from native mesh inputs")
        view = raw[index * 4]
        world = [sum(inverse[column * 3 + row] * view[column] for column in range(3)) for row in range(3)]
        length = math.sqrt(sum(v*v for v in world))
        if length <= 0 or any(abs(a - b / length) > .0001 for a, b in zip(normal, world)):
            raise ValueError("Matched native and captured normal directions differ")
        def component(value, weight):
            value = abs(value)
            return 0. if value <= .003 else weight if value >= 1. else math.asin(value) / (math.pi / 2) * weight
        shade = component(normal[0], .6) + component(normal[1], .5 if normal[1] < 0 else 1.) + component(normal[2], .8)
        if abs(sample["nativeHelperShade"] - shade) > .00001 or abs(sample["minecraftShade"] - captured[index]["minecraftShade"]) > .00001:
            raise ValueError("Matched block normal lighting differs")
        candidate_raw, candidate_packed = sample.get("candidateRawNormal"), sample.get("candidatePackedNormal")
        if (determinant <= 0 or mask != 0 or not isinstance(candidate_raw, list) or len(candidate_raw) != 3
            or not isinstance(candidate_packed, list) or len(candidate_packed) != 3
            or any(type(v) not in (int, float) or not math.isfinite(v) for v in candidate_raw + candidate_packed)
            or any(type(sample.get(k)) not in (int, float) or not math.isfinite(sample[k]) for k in ("candidateRawShade", "candidatePackedShade"))):
            raise ValueError("Malformed experimental candidate normal")
        scaled_world = [v * determinant ** (1 / 3) for v in transformed]
        expected_view = [sum(inverse[axis * 3 + row] * scaled_world[row] for row in range(3)) for axis in range(3)]
        reference_packed = manifest["placedNormals"]["packedNormals"][index * 4]
        if pair.get("nativeHistoryPackedNormal") != sample.get("nativeHistoryPackedNormal") or sample.get("nativeHistoryPackedNormal") != reference_packed:
            raise ValueError("Matched native normal history differs from game packing")
        if (any(abs(a-b) > .00002 for a,b in zip(candidate_raw, expected_view))
            or any(abs(a-b) > .00002 for a,b in zip(candidate_raw, view))
            or any(abs(a-b/127) > 1.01/127 for a,b in zip(candidate_packed, reference_packed))
            or abs(sample["candidatePackedShade"] - sample["minecraftShade"]) > .01):
            raise ValueError("Experimental candidate normal differs from captured reference")
        directions = manifest["blockLightUniforms"]["directions"]
        def game_light(v):
            return min(1., .4 + .6 * sum(max(0., sum(a*b for a,b in zip(d,v)) / math.sqrt(sum(c*c for c in d))) for d in directions))
        if (abs(sample["nativeShade"] - sample["candidatePackedShade"]) > .00002
            or abs(sample["candidateRawShade"] - game_light(candidate_raw)) > .00001
            or abs(sample["candidatePackedShade"] - game_light(candidate_packed)) > .00001
            or any(abs(value - int(max(-1., min(1., raw_value)) * 127) / 127) > 1.01/127 for value, raw_value in zip(candidate_packed, candidate_raw))):
            raise ValueError("Experimental candidate packing or shader differs")
    if by_quad:
        raise ValueError("Matched block normal samples are duplicated")


BLOCK_LIGHT_PARITY_TOLERANCE = .005


def assess_block_light_parity(light):
    """Gate the two bounded, paired shader comparisons; never infer pixel parity."""
    results = []
    for name, key in (("Ordinary block face lighting", "matchedNativeSamples"),
                      ("Reflected block face lighting", "reflectedMatchedSamples")):
        samples = light.get(key)
        if not isinstance(samples, list) or len(samples) != 12:
            raise ValueError("Block lighting parity requires all twelve paired faces")
        differences = []
        for sample in samples:
            if (not isinstance(sample, dict) or any(type(sample.get(k)) not in (int,float) or not math.isfinite(sample[k]) for k in ("minecraftShade", "nativeShade"))):
                raise ValueError("Block lighting parity has invalid shader values")
            differences.append(abs(sample["minecraftShade"] - sample["nativeShade"]))
        results.append({"name": name, "status": "failed" if max(differences) > BLOCK_LIGHT_PARITY_TOLERANCE else "passed",
                        "comparedFaces": len(differences), "failingFaces": sum(d > BLOCK_LIGHT_PARITY_TOLERANCE for d in differences),
                        "maxDifference": max(differences), "tolerance": BLOCK_LIGHT_PARITY_TOLERANCE})
    return results


def render_block_light_review(light, pairs):
    """Render already-verified face samples as a static, honest diagnostic."""
    def section(title, key, pairing):
        samples = light[key]
        if len(samples) != 12 or len(pairing["pairs"]) != 12:
            raise ValueError("Block-light review requires twelve paired faces")
        rows = []
        for sample in samples:
            game, native = sample["minecraftShade"], sample["nativeShade"]
            if any(type(v) not in (float,int) or not math.isfinite(v) for v in (game,native)):
                raise ValueError("Block-light review contains a non-finite shade")
            def swatch(value):
                level = round(max(0., min(1., value)) * 255)
                return f'<span class="swatch" style="background:rgb({level},{level},{level})" aria-hidden="true"></span>'
            difference = native - game
            rows.append(f'<tr><th scope="row">{sample["referenceQuad"]}</th><td>{sample["nativeQuad"]}</td>'
                        f'<td>{swatch(game)} {game:.5f}</td><td>{swatch(native)} {native:.5f}</td><td>{difference:+.5f}</td></tr>')
        max_delta = max(abs(s["nativeShade"] - s["minecraftShade"]) for s in samples)
        failing = sum(abs(s["nativeShade"] - s["minecraftShade"]) > BLOCK_LIGHT_PARITY_TOLERANCE for s in samples)
        status = "FAIL" if failing else "PASS"
        return (f'<section><h2>{title}: {status}</h2><p>{failing} of 12 faces exceed the light-factor tolerance {BLOCK_LIGHT_PARITY_TOLERANCE:.3f}; '
                f'largest absolute difference {max_delta:.5f}; maximum position/UV pairing error {pairing["maxError"]:.8f}.</p>'
                '<table><thead><tr><th>Game face</th><th>Native face</th><th>Minecraft light</th><th>Minosoft shade</th><th>Native − game</th></tr></thead><tbody>'
                + ''.join(rows) + '</tbody></table></section>')
    reflected_samples = light.get('reflectedMatchedSamples', [])
    control = [abs(row['nativeShade']-row['incorrectReconstructionShade']) for row in reflected_samples] if all('incorrectReconstructionShade' in row for row in reflected_samples) else []
    control_html = '' if not control else f'<p>Negative control: forcing final-matrix reconstruction for reflected histories changes {sum(value > .005 for value in control)} of 12 face shades; largest change {max(control):.5f}.</p>'
    return '''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Gecko block lighting diagnostic</title><style>
body{font:16px system-ui;background:#171d25;color:#edf1f6;max-width:1100px;margin:2rem auto;padding:0 1rem}
a{color:#acd5ff}img{max-width:100%;height:auto;border:1px solid #697888}table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}th,td{text-align:left;padding:.5rem;border-bottom:1px solid #526070}.swatch{display:inline-block;width:2.4rem;height:1.1rem;border:1px solid #a8b3bf;vertical-align:middle}section{margin:2rem 0}p{line-height:1.45}</style>
<h1>Gecko block lighting diagnostic</h1>
<p>This is a controlled comparison of per-face shader light factors. The gray swatches visualize numeric factors only; they are not asset colors or framebuffer pixels. Minosoft values come from GPU replay of the baked fixture at the captured game pose, not a live Minosoft block draw. The reflected game draw is a separate non-displayed diagnostic. These measurements do not establish framebuffer parity or artistic approval.</p>
<h2>Reference world capture</h2><p>The ordinary placed block in the live Minecraft fixture; the reflected diagnostic is not shown in this image.</p><img src="minecraft-world-block.png" alt="Minecraft world fixture with placed diagnostic block">
<p><a href="scale-normal-ladder.html">Normal scale ladder</a> · <a href="manifest.json">World capture manifest</a> · <a href="native-face-pairs.json">Face pairs and inputs</a> · <a href="block-light-reference.json">GPU shader measurements</a> · <a href="index.html">World capture</a></p>
''' + section('Ordinary pose', 'matchedNativeSamples', pairs) + section('Reflected root and child', 'reflectedMatchedSamples', pairs['reflected']) + control_html + '</html>\n'


def render_camera_normal_review(light, manifest):
    verify_candidate_camera_normals(light, manifest)
    lines = []
    for sample in light['candidateCameraSamples']:
        vec = lambda value: ', '.join(f'{v:.6g}' for v in value)
        lines.append(f'<tr><td>{sample["viewDegreesX"]}, {sample["viewDegreesY"]}, {sample["viewDegreesZ"]}°</td><td>{"XYZ"[sample["axis"]]}</td>'
                     f'<td>{vec(sample["referenceRaw"])}</td><td>{vec(sample["candidateRaw"])}</td>'
                     f'<td>{vec(sample["referencePacked"])}</td><td>{sample["rawError"]:.2g}</td>'
                     f'<td>{sample["packedError"]:.2g}</td><td>{sample["candidateShade"]:.6f}</td><td>{vec(sample["nativeHistoryPacked"])}</td><td>{sample["nativeHistoryShade"]:.6f}</td></tr>')
    return ('''<!doctype html><html lang="en"><meta charset="utf-8"><title>Gecko camera normal ladder</title>
<style>body{font:15px system-ui;background:#171d25;color:#edf1f6;margin:2rem}a{color:#acd5ff}table{border-collapse:collapse}td,th{text-align:left;padding:.45rem;border-bottom:1px solid #526070}</style>
<h1>Camera normal ladder</h1><p>Ten synthetic Y-X-Z view rotations applied through Minecraft's MatrixStack, with three input normal axes and a positive nonuniform model scale. The candidate column is an experimental GPU reconstruction, not a production shader or live camera comparison. The native stream column evaluates the source normal history and runs the production stream shader under the same synthetic view and lights.</p>
<p><a href="scale-normal-ladder.html">Scale ladder</a> · <a href="manifest.json">Reference capture</a> · <a href="block-light-reference.json">GPU measurements</a></p>
<table><thead><tr><th>View XYZ</th><th>Axis</th><th>Reference raw</th><th>Candidate raw</th><th>Reference bytes</th><th>Raw error</th><th>Packed error</th><th>Candidate shade</th><th>Native stream bytes</th><th>Native stream shade</th></tr></thead><tbody>''' + ''.join(lines) + '</tbody></table></html>\n')


def render_scale_normal_review(light, manifest):
    """Show the game matrix/packing ladder and GPU shade samples."""
    verify_scale_normal_ladder(light, manifest)
    rows = manifest['scaleNormalLadder']['rows']
    candidate = light.get('candidateScaleSamples')
    if candidate is not None:
        verify_candidate_scale_normals(light, manifest)
    if light.get('candidateCameraSamples') is not None:
        verify_candidate_camera_normals(light, manifest)
    candidate_by_case = {(sample['name'], sample['axis']): sample for sample in candidate or []}
    body = []
    for index, sample in enumerate(light['scaleLadderSamples']):
        row = rows[index // 3]; axis = sample['axis']
        raw = ', '.join(html.escape(value) for value in row['normals'][axis])
        packed = ', '.join(str(value) for value in sample['packed'])
        scale = ', '.join(f'{value:g}' for value in row['scale'])
        candidate_sample = candidate_by_case.get((row['name'], axis))
        error = f'{candidate_sample["rawError"]:.2g}' if candidate_sample else 'not assessed'
        body.append(f'<tr><th scope="row">{html.escape(row["name"])}</th><td>{scale}</td><td>{"XYZ"[axis]}</td>'
                    f'<td>{raw}</td><td>{packed}</td><td>{sample["minecraftShade"]:.5f}</td><td>{sample["nativeShade"]:.5f}</td><td>{error}</td></tr>')
    return '''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Gecko normal scale ladder</title><style>body{font:15px system-ui;background:#171d25;color:#edf1f6;margin:2rem}a{color:#acd5ff}table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}td,th{text-align:left;padding:.45rem;border-bottom:1px solid #526070}p{max-width:90ch;line-height:1.45}.scroll{overflow:auto}</style>
<h1>Normal scale ladder</h1><p>Fourteen isolated game matrix-stack cases, each sampled along X, Y and Z after a 37° Y rotation. Minecraft normals and packed bytes come from the reference client. Both light factors are GPU replays: the game uses its captured light uniforms, while Minosoft uses its production skeletal vertex shader with the corresponding synthetic transform. The final column reports maximum raw-component error for an experimental positive-determinant reconstruction; it is not used by the production shader. Unassessed rows include singular or negative-determinant transforms. These are not rendered model images, matched world views, or a parity gate.</p>
<p><a href="block-light-review.html">Block lighting review</a> · <a href="manifest.json">Reference capture</a> · <a href="block-light-reference.json">GPU measurements</a></p>
<div class="scroll"><table><thead><tr><th>Case</th><th>Scale XYZ</th><th>Axis</th><th>Game raw normal XYZ</th><th>Game packed XYZ</th><th>Game light</th><th>Native shade</th><th>Candidate raw error</th></tr></thead><tbody>''' + ''.join(body) + '</tbody></table></div></html>\n'


def verify_scale_ladder_reference(path, fixture):
    """Validate tagged upstream vertices without admitting them to strict visual parity."""
    if not path.is_file() or path.stat().st_size > MAX_XML_BYTES:
        raise ValueError("Scale ladder reference capture missing or oversized")
    data = json.loads(path.read_text())
    if (not isinstance(data,dict) or data.get('schema') != 1 or data.get('kind') != 'geckolib-scale-ladder-reference'
        or data.get('candidateManifestSha256') != sha256(fixture/'manifest.json')
        or data.get('geometrySha256') != sha256(fixture/'fixture.geo.json')
        or data.get('animationSha256') != sha256(fixture/'fixture.animation.json')
        or data.get('geckoSha512') != '6b4a56e58019fd59e2b63cfd703525d837e21f82657a5c81e27f2900db5ef624f1938a33032ec4157e3e87083847f62c0f37e0dd21aec676953b577db0ac2568'
        or data.get('minecraftSha256') != '085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21'):
        raise ValueError('Scale ladder reference identity differs')
    clips = json.loads((fixture/'fixture.animation.json').read_text())['animations']
    if len(clips) != 16:
        raise ValueError('Scale ladder clip inventory differs')
    expected = {f'yaw-{yaw}.png': (None,0.,math.radians(yaw)) for yaw in (0,90,180,270)}
    for index, (name, clip) in enumerate(sorted(clips.items()),1):
        length = clip.get('animation_length')
        if type(length) not in (float,int) or not math.isfinite(length) or length <= 0:
            raise ValueError('Scale ladder clip duration invalid')
        for sample, fraction in enumerate((0.,.25,.5,.75),1):
            expected[f'clip-{index}-sample-{sample}.png'] = (name,length*fraction,0.)
    frames, info, packed = data.get('frames'), data.get('frameInfo'), data.get('packedNormals')
    if (not isinstance(frames,dict) or not isinstance(info,dict) or not isinstance(packed,dict)
        or set(frames) != set(expected) or set(info) != set(expected) or set(packed) != set(expected)):
        raise ValueError('Scale ladder frame inventory differs')
    unsafe = nonfinite_frames = extreme_frames = 0
    for name,(clip,seconds,yaw) in expected.items():
        vertices, entry = frames[name], info[name]
        if (not isinstance(vertices,list) or len(vertices) != 48 or not isinstance(entry,dict)
            or set(entry) != {'vertices','nonfiniteNormalComponents','extremeNormalComponents','safeForStandardReferenceRenderer','clip','seconds','yawRadians'}
            or entry['vertices'] != 48 or entry['clip'] != clip
            or type(entry['seconds']) not in (int,float) or not math.isfinite(entry['seconds']) or abs(entry['seconds']-seconds)>1e-6
            or type(entry['yawRadians']) not in (int,float) or not math.isfinite(entry['yawRadians']) or abs(entry['yawRadians']-yaw)>1e-6):
            raise ValueError('Scale ladder frame metadata differs')
        nonfinite = extreme = 0
        packed_rows = packed[name]
        if not isinstance(packed_rows,list) or len(packed_rows) != len(vertices):
            raise ValueError('Scale ladder packed normal inventory differs')
        for row, packed_row in zip(vertices, packed_rows):
            if (not isinstance(row,list) or len(row) != 8
                or any(type(v) not in (int,float) or not math.isfinite(v) for v in row[:5])):
                raise ValueError('Scale ladder position or UV is invalid')
            if not isinstance(packed_row,list) or len(packed_row) != 3:
                raise ValueError('Scale ladder packed normal invalid')
            for value, byte in zip(row[5:], packed_row):
                if isinstance(value,str) and value in ('NaN','Infinity','-Infinity'):
                    nonfinite += 1
                    expected_byte = {'NaN':0, 'Infinity':127, '-Infinity':-127}[value]
                elif type(value) in (int,float) and math.isfinite(value):
                    extreme += abs(value) > 1_000_000
                    # Minecraft clamps and multiplies Java floats before its truncating conversion.
                    f32 = struct.unpack('>f', struct.pack('>f', max(-1., min(1., value))))[0]
                    expected_byte = int(struct.unpack('>f', struct.pack('>f', f32 * 127.))[0])
                else:
                    raise ValueError('Scale ladder normal encoding is invalid')
                if type(byte) is not int or byte != expected_byte:
                    raise ValueError('Scale ladder packed normal differs from captured value')
        safe = nonfinite == 0 and extreme == 0
        if (type(entry['nonfiniteNormalComponents']) is not int or entry['nonfiniteNormalComponents'] != nonfinite
            or type(entry['extremeNormalComponents']) is not int or entry['extremeNormalComponents'] != extreme
            or type(entry['safeForStandardReferenceRenderer']) is not bool or entry['safeForStandardReferenceRenderer'] != safe):
            raise ValueError('Scale ladder normal classification differs')
        unsafe += not safe; nonfinite_frames += nonfinite > 0; extreme_frames += extreme > 0
    if not nonfinite_frames or not extreme_frames:
        raise ValueError('Scale ladder did not exercise non-finite and extreme normal controls')
    return {'sha256': sha256(path), 'frames': len(expected), 'unsafeFrames': unsafe,
            'nonfiniteFrames': nonfinite_frames, 'extremeFrames': extreme_frames}


def verify_gpu_uniform_readback(data, frame_count):
    """Require a bounded bit-exact GPU readback for each rendered pose."""
    readback = data.get('gpuUniformReadback')
    if (not isinstance(readback,dict) or set(readback) != {'frames','floatsPerFrame','bitExact','scope'}
        or type(readback['frames']) is not int or readback['frames'] != frame_count
        or type(readback['floatsPerFrame']) is not int or not 16 <= readback['floatsPerFrame'] <= 1024
        or readback['floatsPerFrame'] % 16 or readback['bitExact'] is not True
        or readback['scope'] != 'isolated OpenGL candidate buffer readback before drawing; not live GPU capture'):
        raise ValueError('GPU skeletal uniform readback evidence differs')
    return readback


def verify_scale_preview_vertices(data, views, field='scalePreviewVertexErrors'):
    expected = {v['image'] for v in views if v.get('yawDegrees') == 0}
    errors = data.get(field)
    if (not expected or not isinstance(errors,dict) or set(errors) != expected
        or any(type(v) not in (int,float) or not math.isfinite(v) or not 0 <= v <= 0.000001 for v in errors.values())):
        raise ValueError('Scale preview vertex evidence differs')
    return {'poses':len(errors), 'maxPositionError':max(errors.values()),
            'scope':'Preview local geometry and packed UV pairing against captured GeckoLib vertices; not GUI framebuffer parity'}


def verify_scale_ladder_paired(directory, fixture, reference_path, geometry_only=False):
    """Verify a diagnostic comparison without admitting it to the parity gate."""
    verify_scale_ladder_reference(reference_path, fixture)
    reference = json.loads(reference_path.read_text())
    path = directory / 'manifest.json'
    if not path.is_file() or path.stat().st_size > MAX_XML_BYTES:
        raise ValueError('Scale ladder paired manifest missing or oversized')
    data = json.loads(path.read_text())
    info = reference['frameInfo']
    safe = {name for name, entry in info.items() if entry['safeForStandardReferenceRenderer']}
    unsafe = set(info) - safe
    affected = data.get('experimentalScaleGeometryReplacedNormals' if geometry_only else 'experimentalPartialReferenceExcluded')
    expected_views = set(info) if geometry_only else safe
    views = data.get('views')
    if (data.get('schema') != 1 or data.get('candidateManifestSha256') != sha256(fixture/'manifest.json')
        or data.get('referenceVerticesSha256') != sha256(reference_path)
        or data.get('inputs') != json.loads((fixture/'manifest.json').read_text()).get('files')
        or not isinstance(affected,list) or len(affected) != len(unsafe) or set(affected) != unsafe
        or (data.get('experimentalScaleGeometryOnly') is not True if geometry_only else 'experimentalScaleGeometryOnly' in data)
        or (not (directory/'reference-vertices.json').is_file()) or sha256(directory/'reference-vertices.json') != sha256(reference_path)
        or not isinstance(views,list) or len(views) != len(expected_views)
        or {v.get('image') for v in views if isinstance(v,dict)} != expected_views
        or not isinstance(data.get('images'),dict) or set(data.get('differentPixels',{})) != expected_views
        or not (directory/'index.html').is_file()):
        raise ValueError('Scale ladder paired capture identity or inventory differs')
    readback = verify_gpu_uniform_readback(data,len(expected_views))
    models = json.loads((fixture/'fixture.geo.json').read_text())['minecraft:geometry']
    if len(models) != 1 or readback['floatsPerFrame'] != 16 * (1 + len(models[0]['bones'])):
        raise ValueError('Scale GPU skeletal uniform transform inventory differs')
    spec = importlib.util.spec_from_file_location('gecko_scale_paired_png', ROOT/'acceptance/geckolib-reference-client/capture.py')
    capture = importlib.util.module_from_spec(spec); spec.loader.exec_module(capture)
    def checked_image(image):
        if not isinstance(image,str) or not re.fullmatch(r'[a-zA-Z0-9._-]+\.png',image):
            raise ValueError('Scale ladder paired image name invalid')
        image_path = directory/image
        if not image_path.is_file() or image_path.is_symlink() or data['images'].get(image) != sha256(image_path):
            raise ValueError('Scale ladder paired image differs')
        width,height,channels,pixels = capture.pixels(image_path)
        if (width,height) != (256,256): raise ValueError('Scale ladder paired image dimensions differ')
        return channels,pixels
    def pixel_difference(a,b):
        if a[0] != b[0]: raise ValueError('Scale ladder paired image channels differ')
        channels = a[0]
        return sum(x[i:i+channels] != y[i:i+channels] for x,y in zip(a[1],b[1]) for i in range(0,len(x),channels))
    if geometry_only:
        entity_stream = checked_image('skeletal-automatic-local-entity.png')
        block_stream = checked_image('skeletal-automatic-local-block.png')
        direct_stream = checked_image('skeletal-instance-local-block.png')
        if pixel_difference(entity_stream, block_stream) or pixel_difference(entity_stream, direct_stream):
            raise ValueError('Tinted entity local stream draw differs from the block and direct controls')
        channels, pixels = entity_stream
        background = pixels[0][:channels]
        if not any(row[i:i+channels] != background for row in pixels for i in range(0, len(row), channels)):
            raise ValueError('Tinted entity local stream draw is empty')
        depth = data.get('scaleDepthControl')
        if (not isinstance(depth,dict) or depth.get('baselineFunction') not in (0x0201,0x0203)
            or type(depth.get('framebufferDepthBits')) is not int or depth['framebufferDepthBits'] <= 0
            or type(depth.get('framebufferDepthComponentType')) is not int
            or depth.get('floatDepthBits') != 32 or depth.get('floatDepthComponentType') != 0x1406):
            raise ValueError('Scale depth control state missing')
        viewport = data.get('scaleViewportControl')
        if viewport is not None and (not isinstance(viewport,dict)
            or type(viewport.get('width')) is not int or type(viewport.get('height')) is not int
            or not 256 <= viewport['width'] <= 4096 or not 256 <= viewport['height'] <= 4096
            or (viewport['width']-256) % 2 or (viewport['height']-256) % 2
            or viewport.get('cropSize') != 256 or viewport.get('depthBits') != 32
            or viewport.get('depthComponentType') != 0x1406 or viewport.get('depthFunction') != 0x0203):
            raise ValueError('Scale full-viewport control state invalid')
    for view in views:
        name = view['image']; ref = info[name]
        if (view.get('clip') != ref['clip'] or type(view.get('yawDegrees')) is not int
            or abs(math.radians(view['yawDegrees']) - ref['yawRadians']) > 1e-6
            or (ref['clip'] is not None and (type(view.get('seconds')) not in (int,float) or abs(view['seconds']-ref['seconds']) > 1e-6))):
            raise ValueError('Scale ladder paired frame metadata differs')
        native_image = checked_image(name)
        difference = pixel_difference(native_image, checked_image('upstream-'+name))
        if type(data['differentPixels'][name]) is not int or data['differentPixels'][name] != difference:
            raise ValueError('Scale ladder paired pixel difference differs')
        if geometry_only:
            less = checked_image('scale-depth-less-'+name); lequal = checked_image('scale-depth-lequal-'+name)
            checked_image('scale-depth-float-less-'+name); checked_image('scale-depth-float-lequal-'+name)
            checked_image('upstream-scale-depth-float-less-'+name); checked_image('upstream-scale-depth-float-lequal-'+name)
            if viewport is not None:
                checked_image('scale-full-viewport-'+name); checked_image('upstream-scale-full-viewport-'+name)
            expected = less if depth['baselineFunction'] == 0x0201 else lequal
            if pixel_difference(native_image,expected): raise ValueError('Scale depth baseline control differs')
    probe = data.get('isolatedProbeView'); faces = data.get('isolatedQuadDifferences')
    if probe not in safe or not isinstance(faces,list):
        raise ValueError('Scale ladder isolated face probe missing')
    seen = set()
    for face in faces:
        if not isinstance(face,dict): raise ValueError('Scale ladder isolated face invalid')
        index = face.get('nativeQuad')
        if type(index) is not int or index < 0 or index in seen: raise ValueError('Scale ladder isolated face invalid')
        seen.add(index)
        native = checked_image(f'isolated-native-{index}.png')
        upstream = checked_image(f'isolated-upstream-{index}.png')
        alternate = checked_image(f'isolated-alternate-diagonal-{index}.png')
        if (face.get('differentPixels') != pixel_difference(native,upstream)
            or face.get('alternateDiagonalDifferentPixels') != pixel_difference(alternate,upstream)):
            raise ValueError('Scale ladder isolated face pixel difference differs')
    result = {'manifestSha256': sha256(path), 'frames': len(expected_views), 'excludedFrames': 0 if geometry_only else len(unsafe),
            'replacedNormalFrames': len(unsafe) if geometry_only else 0,
            'differentFrames': sum(value != 0 for value in data['differentPixels'].values()), 'diagnosticOnly': True}
    if geometry_only and viewport is not None: result['fullViewport'] = {'width':viewport['width'],'height':viewport['height'],'diagnosticOnly':True}
    if geometry_only:
        result['lightProbe'] = verify_scale_light_samples(data, reference)
        result['previewVertices'] = {**verify_scale_preview_vertices(data, views), 'verticesPerPose':48}
    return result


def verify_scale_light_samples(data, reference):
    """Check every matched quad against packed reference bytes and both shader outputs."""
    info = reference['frameInfo']; packed = reference['packedNormals']
    samples, normals, orders = data.get('scaleLightSamples'), data.get('normalPrecisionSamples'), data.get('scaleFaceOrders')
    ambiguities = data.get('scaleFaceCorrespondenceAmbiguity')
    if (data.get('gpuProductionStreamDrawVerified') is not True or data.get('gpuProductionStreamBatchFaces') != 1025 or data.get('gpuRangedDrawVerified') is not True or data.get('scaleLightIncludeSha256') != 'de5cc7083938a7eb72b571df4b90ce947b1ac2d2eb37498406207f3548032d3d'
        or not isinstance(samples,list) or not isinstance(normals,list) or len(samples) != len(info)*12 or len(normals) != len(samples)
        or not isinstance(orders,dict) or set(orders) != set(info)
        or not isinstance(ambiguities,dict) or set(ambiguities) != set(info)
        or any(type(value) is not int or not 0 <= value <= 12 for value in ambiguities.values())
        or any(not isinstance(order,list) or len(order) != 12 or any(type(v) is not int for v in order) or set(order) != set(range(12)) for order in orders.values())):
        raise ValueError('Scale lighting probe inventory differs')
    production_draw = data.get('gpuProductionStreamDraw')
    if not isinstance(production_draw,dict) or production_draw.get('view') not in info:
        raise ValueError('Production stream draw evidence missing')
    draw_view = production_draw['view']; draw_normals = production_draw.get('packedNormals')
    if (not isinstance(draw_normals,list) or len(draw_normals)!=12 or
        any(value != packed[draw_view][orders[draw_view][index]*4] for index,value in enumerate(draw_normals))):
        raise ValueError('Production stream GPU readback differs from reference')
    local = {}
    for row in normals:
        if not isinstance(row,dict): raise ValueError('Scale lighting normal sample invalid')
        key = (row.get('view'),row.get('quad'))
        if key in local: raise ValueError('Scale lighting normal sample duplicated')
        local[key] = row
    seen = set(); refs = set(); max_difference = 0.; differing = 0; transform_checked = 0; ill_conditioned = 0; branch_agnostic = 0
    length = math.sqrt(1.53)
    lights = [[.2/length,1/length,-.7/length],[-.2/length,1/length,.7/length]]
    for sample in samples:
        if not isinstance(sample,dict): raise ValueError('Scale lighting sample invalid')
        name, quad, ref = sample.get('view'),sample.get('nativeQuad'),sample.get('referenceQuad')
        key = (name,quad); ref_key = (name,ref)
        if (name not in info or type(quad) is not int or not 0 <= quad < 12 or type(ref) is not int or not 0 <= ref < 12
            or key in seen or ref_key in refs or key not in local):
            raise ValueError('Scale lighting sample identity differs')
        seen.add(key); refs.add(ref_key)
        normal = local[key]; components = normal.get('localNormalAndShade')
        matrix, input_normal, mask = normal.get('inputTransform'), normal.get('inputNormal'), normal.get('flatMask')
        byte = sample.get('gamePackedNormal')
        if (normal.get('referenceQuad') != ref or orders[name][quad] != ref or not isinstance(components,list) or len(components) != 4
            or any(type(v) not in (int,float) or not math.isfinite(v) for v in components)
            or not isinstance(matrix,list) or len(matrix) != 16 or not isinstance(input_normal,list) or len(input_normal) != 3
            or any(type(v) not in (int,float) or not math.isfinite(v) for v in matrix+input_normal)
            or type(mask) is not int or mask not in range(8)
            or byte != packed[name][ref*4] or sample.get('nativeHistoryPackedNormal') != byte or any(packed[name][ref*4+i] != byte for i in range(4))
            or any(type(sample.get(k)) not in (int,float) or not math.isfinite(sample[k]) for k in ('gameShade','nativeShade'))):
            raise ValueError('Scale lighting inputs differ')
        expected_game = min(1., .4 + .6*sum(max(0.,sum(v*n/127. for v,n in zip(light,byte))) for light in lights))
        def component(value, weight):
            value = abs(value)
            return 0. if value <= .003 else weight if value >= 1. else math.asin(value)/(math.pi/2)*weight
        x,y,z = components[:3]
        def cross(a,b): return [a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]]
        columns = [matrix[:3],matrix[4:7],matrix[8:11]]
        cofactors = [cross(columns[1],columns[2]),cross(columns[2],columns[0]),cross(columns[0],columns[1])]
        determinant = sum(a*b for a,b in zip(columns[0],cofactors[0]))
        maximum = max(abs(v) for column in columns for v in column)
        if maximum == 0:
            if any(abs(value) > .0001 for value in components[:3]):
                raise ValueError('Scale lighting zero matrix normal differs')
            transform_checked += 1
        elif abs(determinant) <= 1e-6 * maximum**3:
            # Float32 singular and nearly singular transforms need separate
            # arithmetic-sensitive evidence. Check the observed direction
            # against both bounded shader branches and either sign, without
            # claiming to determine the actual branch or orientation.
            ill_conditioned += 1
            candidates = []
            for basis in (cofactors, columns):
                vector = [sum(basis[j][i]*input_normal[j] for j in range(3)) for i in range(3)]
                magnitude = math.sqrt(sum(value*value for value in vector))
                for sign in (-1.,1.):
                    candidate = [0.,0.,0.] if magnitude == 0 else [sign*value/magnitude for value in vector]
                    candidates.append([abs(value) if mask & (1 << i) else value for i,value in enumerate(candidate)])
            if all(any(abs(actual-expected) > .0001 for actual,expected in zip(components,candidate)) for candidate in candidates):
                raise ValueError('Scale lighting near-singular normal is outside candidate branches')
            branch_agnostic += 1
        else:
            transformed = [sum(cofactors[j][i]*input_normal[j] for j in range(3)) * (1 if determinant > 0 else -1) for i in range(3)]
            magnitude = math.sqrt(sum(value*value for value in transformed))
            expected_normal = [0.,0.,0.] if magnitude == 0 else [abs(value/magnitude) if mask & (1 << i) else value/magnitude for i,value in enumerate(transformed)]
            if any(abs(actual-expected) > .0001 for actual,expected in zip(components,expected_normal)):
                raise ValueError('Scale lighting native normal transform differs')
            transform_checked += 1
        expected_native = component(x,.6)+component(y,.5 if y < 0 else 1.)+component(z,.8)
        if abs(sample['gameShade']-expected_game) > .00002 or abs(sample['nativeShade']-components[3]) > .000001 or abs(sample['nativeShade']-expected_native) > .00002:
            raise ValueError('Scale lighting shader result differs')
        difference = abs(sample['gameShade']-sample['nativeShade'])
        max_difference = max(max_difference,difference); differing += difference > .005
    return {'samples':len(samples), 'differentSamplesOver005':differing, 'maxDifference':max_difference,
            'normalTransformsChecked':transform_checked, 'illConditionedTransformsNotChecked':ill_conditioned,
            'nearSingularDirectionBounded':branch_agnostic,
            'nonIdentityFaceOrderFrames':sum(order != list(range(12)) for order in orders.values()),
            'ambiguousFaceCorrespondenceFrames':sum(value > 0 for value in ambiguities.values()),
            'scope':'Controlled lights in standalone coordinates; not a live world draw or a parity pass'}


def render_scale_light_review(data, stats=None):
    """Provide inspectable per-face results for the controlled GPU shader probe."""
    grouped = {}
    for row in data['scaleLightSamples']:
        grouped.setdefault(row['view'], []).append(row)
    sections = []
    for name, rows in grouped.items():
        maximum = max(abs(row['gameShade']-row['nativeShade']) for row in rows)
        body = ''.join(f"<tr><td>{row['nativeQuad']}</td><td>{row['referenceQuad']}</td>"
                       f"<td>{html.escape(str(row['gamePackedNormal']))}</td>"
                       f"<td>{row['gameShade']:.6f}</td><td>{row['nativeShade']:.6f}</td>"
                       f"<td>{abs(row['gameShade']-row['nativeShade']):.6f}</td></tr>" for row in rows)
        sections.append(f'<details><summary>{html.escape(name)} · maximum difference {maximum:.6f}</summary>'
                        '<table><thead><tr><th>Native face</th><th>Reference face</th><th>Game packed normal</th>'
                        '<th>Game shade</th><th>Native shade</th><th>Difference</th></tr></thead><tbody>' + body + '</tbody></table></details>')
    normal_note = '' if stats is None else (f"<p>Independent normal-transform check: {stats['normalTransformsChecked']} faces checked. "
        f"For {stats['illConditionedTransformsNotChecked']} near-singular faces, direction is bounded against multiple branches, but the exact branch and sign remain unchecked.</p>")
    return '''<!doctype html><html lang="en"><meta charset="utf-8"><title>Scale ladder controlled light probe</title>
<style>body{font:16px system-ui;background:#171d25;color:#edf1f6;margin:2rem}a{color:#acd5ff}details{margin:.7rem 0}td,th{padding:.35rem;text-align:left}th{color:#acd5ff}</style>
<h1>Scale ladder: controlled lighting inputs</h1><p>Each row compares the pinned Minecraft light function fed its packed GeckoLib normal with Minosoft's production normal and shade functions for the matched face. The game function uses fixed light directions in the standalone capture coordinate system; Minosoft's shade function uses its own directional weighting. This is a GPU diagnostic, not a live world draw, framebuffer comparison or visual parity approval.</p>
<p><a href="index.html">Unshaded geometry views</a> · <a href="manifest.json">Capture manifest</a></p>''' + normal_note + ''.join(sections) + '</html>\n'


def verify_scale_ladder_native(directory, fixture, reference_path):
    """Bind every native image to the retained fixture and reference timeline."""
    metadata_path = directory / 'manifest.json'
    if not metadata_path.is_file() or metadata_path.stat().st_size > MAX_XML_BYTES:
        raise ValueError('Scale ladder native manifest missing or oversized')
    data = json.loads(metadata_path.read_text())
    reference = json.loads(reference_path.read_text())
    source = json.loads((fixture/'manifest.json').read_text())
    if (not isinstance(data,dict) or data.get('schema') != 1 or data.get('candidateManifestSha256') != sha256(fixture/'manifest.json')
        or data.get('inputs') != source.get('files') or not isinstance(data.get('views'),list) or len(data['views']) != 68
        or not isinstance(data.get('images'),dict) or len(data['images']) != 68 or not (directory/'index.html').is_file()):
        raise ValueError('Scale ladder native capture identity differs')
    if any(key in data for key in ('referenceVerticesSha256', 'experimentalLadderCamera', 'experimentalGameDepth', 'experimentalFullViewport')):
        raise ValueError('Scale ladder native capture uses unexpected reference or camera')
    info = reference['frameInfo']
    if {v.get('image') for v in data['views'] if isinstance(v,dict)} != set(info) or set(data['images']) != set(info):
        raise ValueError('Scale ladder native view inventory differs')
    collapsed, small = data.get('emptyCollapsedFrames'), data.get('smallProjectedFrames')
    if (not isinstance(collapsed,list) or not isinstance(small,list) or len(set(collapsed)) != len(collapsed)
        or len(set(small)) != len(small) or set(collapsed) & set(small) or not (set(collapsed) | set(small)) <= set(info)):
        raise ValueError('Scale ladder sparse frame inventory differs')
    spec = importlib.util.spec_from_file_location('gecko_scale_png', ROOT/'acceptance/geckolib-reference-client/capture.py')
    capture = importlib.util.module_from_spec(spec); spec.loader.exec_module(capture)
    for view in data['views']:
        name = view['image']; ref = info[name]
        if (not re.fullmatch(r'(?:yaw-[0-9]+|clip-[0-9]+-sample-[0-9]+)\.png', name)
            or view.get('clip') != ref['clip'] or type(view.get('yawDegrees')) is not int
            or abs(math.radians(view['yawDegrees']) - ref['yawRadians']) > 1e-6
            or (ref['clip'] is not None and (type(view.get('seconds')) not in (int,float) or abs(view['seconds']-ref['seconds']) > 1e-6))
            or view.get('emptyCollapsedGeometry') is not (name in collapsed)
            or view.get('smallProjectedGeometry') is not (name in small)):
            raise ValueError('Scale ladder native frame metadata differs')
        path = directory/name
        if not path.is_file() or path.is_symlink() or data['images'][name] != sha256(path):
            raise ValueError('Scale ladder native image differs')
        width,height,channels,pixels = capture.pixels(path)
        if (width,height) != (256,256): raise ValueError('Scale ladder native image dimensions differ')
        background = bytes(pixels[0][:channels])
        visible = sum(bytes(row[x:x+channels]) != background for row in pixels for x in range(0,len(row),channels))
        if ((name in collapsed and visible != 0) or (name in small and visible > 10)
            or (name not in collapsed and name not in small and visible <= 10)):
            raise ValueError('Scale ladder native image visibility differs')
    return {'manifestSha256': sha256(metadata_path), 'frames': len(data['views']),
            'emptyCollapsedFrames': len(collapsed), 'smallProjectedFrames': len(small)}


def render_scale_ladder_reference_review(reference, native):
    """Place native images beside the reference-normal availability labels."""
    cards = []
    for view in native['views']:
        name = view['image']; info = reference['frameInfo'][name]
        status = 'finite reference normals' if info['safeForStandardReferenceRenderer'] else 'reference normals need special handling'
        detail = f"{info['nonfiniteNormalComponents']} non-finite, {info['extremeNormalComponents']} extreme components"
        packed = reference['packedNormals'][name]
        zero = sum(row == [0,0,0] for row in packed)
        saturated = sum(abs(component) == 127 for row in packed for component in row)
        detail += f' · {zero} zero packed vectors, {saturated} saturated packed components'
        label = html.escape(view['label']); note = html.escape(status + ' · ' + detail)
        cards.append(f'<figure><img loading="lazy" src="scale-ladder-native/{name}" alt="Minosoft {label}">'
                     f'<figcaption>{label}<br><strong>{note}</strong></figcaption></figure>')
    return '''<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Gecko scale ladder reference status</title><style>body{font:16px system-ui;background:#171d25;color:#edf1f6;margin:2rem}a{color:#acd5ff}main{display:flex;flex-wrap:wrap}figure{margin:1rem;width:320px}img{width:320px;max-width:100%;image-rendering:pixelated;background:#26303b}figcaption{line-height:1.4}strong{color:#f0cf90}</style>
<h1>Scale ladder: native views and reference status</h1><p>These images are Minosoft native GPU captures. The label describes the matching GeckoLib vertex stream; no GeckoLib image is rendered here. Extreme or non-finite normals are retained in the reference JSON and excluded from the standard reference renderer. Packed values come from the pinned Minecraft byte packer applied to the captured normals in this diagnostic's coordinate system; they are not a captured world draw. No image parity, Minecraft framebuffer or artistic approval is implied.</p>
<p><a href="scale-ladder-native/index.html">Native image sheet</a> · <a href="scale-ladder-native/manifest.json">Native manifest</a> · <a href="scale-ladder-reference-vertices.json">Reference vertex data</a></p><main>''' + ''.join(cards) + '</main></html>\n'


def minecraft_scale_ladder_lane(output, references, java_home, client_java):
    """Capture and independently check the unshaded scale-ladder game views."""
    lane = {'task':'minecraftScaleLadder','label':'Minecraft GUI scale ladder', 'status':'failed', 'tests':0,
            'failures':1, 'skipped':0, 'failureDetails':[], 'cases':[],
            'reason':'Unshaded geometry diagnostic; no world, lighting or production materials'}
    result = {'reportAvailable':False}
    try:
        script = ROOT/'acceptance/geckolib-reference-client/scale_ladder_capture.py'
        game = output/'minecraft-scale-ladder'; native = output/'scale-ladder-geometry'; reference = output/'scale-ladder-reference-vertices.json'
        command = [sys.executable,str(script),'--gecko-jar',str(references['geckoReferenceJar']),
                   '--gradle-java-home',str(java_home),'--client-java',str(client_java),
                   '--native-render',str(native),'--reference-vertices',str(reference),'--output',str(game)]
        with (output/'minecraft-scale-ladder-runner.log').open('x') as log:
            run = subprocess.run(command,cwd=ROOT,stdout=log,stderr=subprocess.STDOUT,timeout=600,check=False)
        result['reportAvailable'] = (game/'index.html').is_file()
        if run.returncode: raise ValueError(f'Minecraft scale capture failed (exit {run.returncode}); see minecraft-scale-ladder-runner.log')
        sys.path.insert(0,str(script.parent))
        try:
            spec = importlib.util.spec_from_file_location('gecko_scale_game_capture',script)
            module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
        finally: sys.path.pop(0)
        verified = module.verify_capture(game,native,reference)
        result.update(verified)
        records = json.loads((game/'manifest.json').read_text())['frames']
        for record in records:
            comparison = record['comparison']
            if comparison is None:
                lane['cases'].append({'name':record['image'],'status':'skipped','reason':record['comparisonError']['reason']})
            else:
                difference = sum(comparison[key] for key in ('gameOnlyForeground','nativeOnlyForeground','overlapDifferentRgb'))
                lane['cases'].append({'name':record['image'],'status':'failed' if difference else 'passed',
                                      'message':f'{difference} differing foreground pixels'})
        lane['tests'] = verified['frames']; lane['failures'] = verified['different']; lane['skipped'] = verified['unassessed']
        if verified['different'] or verified['unassessed']:
            lane['failureDetails'].append({'test':'Scale ladder framebuffer comparison',
                'message':f"{verified['different']} differing and {verified['unassessed']} unassessed poses out of {verified['frames']}"})
        else: lane['status'] = 'passed'
    except (OSError,ValueError,KeyError,TypeError,json.JSONDecodeError,subprocess.TimeoutExpired) as error:
        lane['failureDetails'].append({'test':'Scale ladder capture integrity','message':str(error)[:1000]})
    return lane,result


def minecraft_magnified_scale_lane(output, references, java_home, client_java, native_java_home):
    """Run the magnified game/native diagnostic without changing the standard GUI gate."""
    lane = {'task': 'minecraftScaleMagnified', 'label': 'Minecraft magnified scale diagnostic', 'status': 'failed',
            'tests': 0, 'failures': 1, 'skipped': 0, 'cases': [], 'failureDetails': [],
            'reason': 'Unshaded local-geometry experiment; not production GUI or material parity'}
    result = {'reportAvailable': False}
    try:
        project = ROOT/'acceptance/geckolib-reference-client'
        baseline = output/'scale-ladder-geometry'
        reference = output/'scale-ladder-reference-vertices.json'
        game = output/'minecraft-scale-magnified'
        experiment_root = output/'scale-magnified-experiment'
        experiment_root.mkdir()
        experiment = experiment_root/'native'
        standard = json.loads((output/'minecraft-scale-ladder/manifest.json').read_text())
        viewport = standard['gameDepthState']['viewport']
        log = (output/'minecraft-scale-ladder/client.log').read_text(errors='replace')
        gui = re.findall(r'GECKO_SCALE_CAMERA .* guiScale=([^\s]+)', log)
        if (len(gui) != 1 or len(viewport) != 4 or viewport[:2] != [0, 0]
            or any(type(x) is not int or x < 256 for x in viewport[2:])
            or not math.isfinite(float(gui[0])) or float(gui[0]) <= 0):
            raise ValueError('Standard game viewport or GUI scale is invalid')
        game_command = [sys.executable, str(project/'scale_magnified_capture.py'), '--gecko-jar', str(references['geckoReferenceJar']),
                        '--gradle-java-home', str(java_home), '--client-java', str(client_java), '--native-render', str(baseline),
                        '--reference-vertices', str(reference), '--output', str(game)]
        with (output/'minecraft-scale-magnified-game.log').open('x') as log_file:
            run = subprocess.run(game_command, cwd=ROOT, stdout=log_file, stderr=subprocess.STDOUT, timeout=300, check=False)
        if run.returncode: raise ValueError('Magnified Minecraft capture failed; see minecraft-scale-magnified-game.log')
        intermediate = experiment_root/'quad.json'
        captured_reference = experiment_root/'reference.json'
        command = [str(ROOT/'gradlew'), '--no-watch-fs', 'geckoScaleLadderGeometryDiagnosticTest']
        command += [f'-P{name}={path}' for name, path in references.items()]
        command += [f'-PgeckoScaleReferenceOutput={captured_reference}', f'-PgeckoScaleIntermediateOutput={intermediate}',
                    f'-PgeckoScaleQuadInputs={intermediate}', f'-PgeckoScaleGeometryOutput={experiment}',
                    '-PgeckoScaleExperimentalGameDepth=true', f'-PgeckoScaleExperimentWidth={viewport[2]}',
                    f'-PgeckoScaleExperimentHeight={viewport[3]}', f'-PgeckoScaleExperimentGuiScale={gui[0]}']
        with (output/'minecraft-scale-magnified-native.log').open('x') as log_file:
            run = subprocess.run(command, cwd=ROOT, env={**os.environ, 'JAVA_HOME': str(native_java_home)}, stdout=log_file,
                                 stderr=subprocess.STDOUT, timeout=300, check=False)
        if run.returncode: raise ValueError('Magnified native diagnostic failed; see minecraft-scale-magnified-native.log')
        if sha256(captured_reference) != sha256(reference): raise ValueError('Magnified reference vertex capture differs')
        junit = ROOT/'build/test-results/geckoScaleLadderGeometryDiagnosticTest/TEST-de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest.xml'
        comparison = output/'minecraft-scale-magnified-review'
        command = [sys.executable, str(project/'scale_magnified_compare.py'), '--game', str(game), '--native-render', str(baseline),
                   '--reference-vertices', str(reference), '--experiment', str(experiment), '--junit', str(junit), '--output', str(comparison)]
        with (output/'minecraft-scale-magnified-compare.log').open('x') as log_file:
            run = subprocess.run(command, cwd=ROOT, stdout=log_file, stderr=subprocess.STDOUT, timeout=300, check=False)
        result['reportAvailable'] = (comparison/'index.html').is_file()
        if run.returncode: raise ValueError('Magnified comparison failed; see minecraft-scale-magnified-compare.log')
        sys.path.insert(0, str(project))
        try:
            spec = importlib.util.spec_from_file_location('gecko_magnified_compare', project/'scale_magnified_compare.py')
            module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
        finally:
            sys.path.pop(0)
        report = json.loads((comparison/'manifest.json').read_text())
        names = {'tiny': 'clip-8-sample-3.png', 'collapsed': 'clip-11-sample-3.png'}
        if (report.get('comparisonSourceSha256') != sha256(project/'scale_magnified_compare.py')
            or report.get('gameManifestSha256') != sha256(game/'manifest.json')
            or report.get('nativeManifestSha256') != sha256(experiment/'manifest.json')
            or report.get('referenceSha256') != sha256(reference)
            or report.get('junitSha256') != sha256(comparison/'native-junit.xml')
            or set(report.get('views', {})) != set(names)):
            raise ValueError('Magnified comparison provenance differs')
        for label, name in names.items():
            for prefix in ('game-', 'native-'):
                if report.get('images', {}).get(prefix+name) != sha256(comparison/(prefix+name)):
                    raise ValueError('Magnified comparison image differs')
            row = module.compare(comparison/('game-'+name), comparison/('native-'+name))
            if row != report['views'][label] or row['silhouetteDifferences'] or row['overlapDifferentRgba']:
                raise ValueError(f'Magnified {label} comparison differs')
            if (label == 'tiny' and min(row['gamePixels'], row['nativePixels']) < 10
                or label == 'collapsed' and (row['gamePixels'] or row['nativePixels'])):
                raise ValueError(f'Magnified {label} visibility differs')
            lane['cases'].append({'name': label, 'status': 'passed', 'message': str(row)})
        lane.update(status='passed', tests=2, failures=0)
        result.update(manifestSha256=sha256(comparison/'manifest.json'), views=report['views'], scope=report['scope'])
    except (OSError, ValueError, KeyError, TypeError, AttributeError, json.JSONDecodeError, ET.ParseError, subprocess.TimeoutExpired) as error:
        lane['failureDetails'].append({'test': 'Magnified scale integrity', 'message': str(error)[:1000]})
    return lane, result


def minecraft_candidate_lane(output, references, java_home, client_java):
    """Capture and independently check the supplied candidate in Minecraft."""
    lane = {'task': 'minecraftCandidate', 'label': 'Minecraft candidate GUI reference', 'status': 'failed',
            'tests': 0, 'failures': 1, 'skipped': 0,
            'reason': 'Single-texture, unshaded GUI and forced-loop samples; diagnostic comparisons, not compatibility approval',
            'failureDetails': [], 'cases': []}
    result = {'reportAvailable': False}
    try:
        project = ROOT/'acceptance/geckolib-reference-client'
        script = project/'candidate_capture.py'
        candidate, native, review = output/'candidate-export', output/'candidate-render', output/'minecraft-candidate'
        command = [sys.executable, str(script), '--candidate', str(candidate), '--native-render', str(native),
                   '--gecko-jar', str(references['geckoReferenceJar']), '--gradle-java-home', str(java_home),
                   '--client-java', str(client_java), '--output', str(review)]
        with (output/'minecraft-candidate.log').open('x') as log:
            process = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=600, check=False)
        if process.returncode:
            raise ValueError(f'Minecraft candidate capture failed (exit {process.returncode}); see minecraft-candidate.log')
        sys.path.insert(0, str(project))
        try:
            spec = importlib.util.spec_from_file_location('gecko_candidate_capture', script)
            module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
            evidence = module.verify_candidate_capture(review, candidate, native, references['geckoReferenceJar'])
        finally:
            sys.path.pop(0)
        if not (review/'index.html').is_file(): raise ValueError('Candidate review page is missing')
        result = {'reportAvailable': True, **evidence, 'reviewSha256': sha256(review/'index.html')}
        lane.update(status='passed', tests=evidence['frames'], failures=0,
                    cases=[{'name': 'Candidate reference frames and retained inputs', 'status': 'passed'}])
    except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError, zipfile.BadZipFile) as error:
        lane['failureDetails'].append({'test': 'Minecraft candidate evidence', 'message': str(error)[:1000]})
    return lane, result


def entity_facing_lane(output, runs):
    """Revalidate supplied live runs and retain a linked facing review."""
    lane = {'task': 'entityFacingLive', 'label': 'Live non-living entity facing', 'status': 'failed',
            'tests': 0, 'failures': 1, 'skipped': 0,
            'reason': 'Synthetic fixture and diagnostic color crop; not general renderer or pixel parity',
            'failureDetails': [], 'cases': []}
    result = {'reportAvailable': False}
    try:
        script = ROOT / 'acceptance/geckolib-reference-client/entity_facing_ladder.py'
        review = output / 'entity-facing'
        command = [sys.executable, str(script)]
        if len(runs) != 4:
            raise ValueError('Facing review requires four runs')
        for yaw, run in zip((0, 90, 180, 270), runs):
            command += [f'--yaw-{yaw}', str(run.resolve(strict=True))]
        command += ['--output', str(review)]
        with (output / 'entity-facing.log').open('x') as log:
            process = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=600, check=False)
        if process.returncode:
            raise ValueError(f'Facing evidence verification failed (exit {process.returncode}); see entity-facing.log')
        manifest_path = review / 'entity-facing-ladder.json'
        manifest = json.loads(manifest_path.read_text())
        views = manifest.get('views')
        if (manifest.get('status') != 'passed' or manifest.get('verifierSha256') != sha256(script)
            or not isinstance(views, list) or any(not isinstance(view, dict) for view in views)
            or [view.get('yawDegrees') for view in views] != [0, 90, 180, 270]
            or not (review / 'index.html').is_file()):
            raise ValueError('Facing review evidence is incomplete')
        result = {'reportAvailable': True, 'manifestSha256': sha256(manifest_path),
                  'reviewSha256': sha256(review / 'index.html')}
        lane.update(status='passed', tests=4, failures=0,
                    cases=[{'name': f"yaw {view['yawDegrees']} degrees", 'status': 'passed'} for view in views])
    except (OSError, ValueError, KeyError, TypeError, subprocess.SubprocessError) as error:
        lane['failureDetails'].append({'test': 'Facing live evidence', 'message': str(error)[:1000]})
    return lane, result


def validate_world_loopback_configuration(configuration, port):
    expected = {"port": port, "offline": False, "holdTicks": 60, "postRemovalTicks": 10,
                "blockHoldTicks": 20, "blockBarrier": False, "alignRemote": False,
                "renderDistance": None, "fixedTime": None, "fixedWeather": "clear",
                "spawnTick": 60, "entityYaw": 180}
    if configuration != expected:
        raise ValueError("Unexpected Minecraft loopback fixture configuration")


def minecraft_world_lane(output, references, java_home, client_java, native_java_home):
    """Run the bounded world probe and independently verify its retained evidence."""
    lane = {"task": "minecraftWorld", "label": "Minecraft world: server-spawned GeckoLib entity",
            "status": "failed", "tests": 0, "failures": 1, "skipped": 0,
            "reason": "Exploratory local-server entity tracking and world render; no Minosoft world comparison",
            "failureDetails": [], "cases": []}
    result = {"reportAvailable": False}
    try:
        script = ROOT / "acceptance/geckolib-reference-client/world_capture.py"
        game = output / "minecraft-world"
        command = [sys.executable, str(script), "--gecko-jar", str(references["geckoReferenceJar"]),
                   "--gradle-java-home", str(java_home), "--client-java", str(client_java), "--output", str(game), "--verify-loopback", "--item-render", "--placed-block"]
        with (output / "minecraft-world-runner.log").open("x") as log:
            run = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=300, check=False)
        result["reportAvailable"] = (game / "index.html").is_file()
        if run.returncode:
            raise ValueError(f"Minecraft world probe failed (exit {run.returncode}); see minecraft-world-runner.log")
        sys.path.insert(0, str(script.parent))
        try:
            spec = importlib.util.spec_from_file_location("gecko_world_capture", script)
            world = importlib.util.module_from_spec(spec)
            spec.loader.exec_module(world)
        finally:
            sys.path.pop(0)
        manifest_path = game / "manifest.json"
        manifest = json.loads(manifest_path.read_text())
        capture = world.capture
        inputs = capture.INPUTS + [script, script.with_name("network_probe.py")]
        if (manifest.get("status") != "exploratory" or manifest.get("geckoSha512") != capture.GECKO_SHA512
            or manifest.get("inputsSha256") != {str(p.relative_to(ROOT)): capture.digest(p) for p in inputs}
            or manifest.get("lifecycle") != world.validate_log((game / "client.log").read_text(errors="replace"))
            or manifest.get("frameRecords") != world.validate_world_frames((game / "client.log").read_text(errors="replace"), manifest["lifecycle"])
            or manifest.get("itemClock") != world.parse_item_clock((game / "client.log").read_text(errors="replace"), manifest["lifecycle"]["draws"])
            or manifest.get("blockClock") != world.parse_block_clock((game / "client.log").read_text(errors="replace"), manifest["lifecycle"]["draws"])
            or manifest.get("itemRender") != world.validate_item_render((game / "client.log").read_text(errors="replace"), game / "minecraft-item-background.png", game / "minecraft-item-render.png")
            or manifest.get("blockRender") != world.validate_block_render((game / "client.log").read_text(errors="replace"), game / "minecraft-block-background.png", game / "minecraft-block-render.png")
            or manifest.get("placedBlock") != world.validate_placed_block((game / "client.log").read_text(errors="replace"), game / "minecraft-world-block.png", game / "minecraft-world-block-removed.png")
            or manifest.get("placedGeometry") != world.validate_placed_geometry((game / "client.log").read_text(errors="replace"))
            or manifest.get("entityLightUniforms") != world.validate_entity_light_uniforms((game / "client.log").read_text(errors="replace"), game)
            or manifest.get("blockLightUniforms") != world.validate_block_light_uniforms((game / "client.log").read_text(errors="replace"), game)
            or manifest.get("placedPose") != world.validate_placed_pose((game / "client.log").read_text(errors="replace"))
            or manifest.get("placedNormals") != world.validate_placed_normals((game / "client.log").read_text(errors="replace"), manifest["placedPose"])
            or manifest.get("reflectedNormalPacking") != world.validate_reflected_normal_packing((game / "client.log").read_text(errors="replace"))
            or manifest.get("scaleNormalLadder") != world.validate_scale_normal_ladder((game / "client.log").read_text(errors="replace"))
            or manifest.get("cameraNormalLadder") != world.validate_camera_normal_ladder((game / "client.log").read_text(errors="replace"))
            or manifest.get("reflectedGeckoDraw") != world.validate_reflected_gecko_draw((game / "client.log").read_text(errors="replace"))
            or manifest.get("placedVertices") != world.validate_placed_vertices((game / "client.log").read_text(errors="replace"), manifest["placedPose"])
            or manifest.get("blockFacingMatrices") != world.validate_block_facing_matrices((game / "client.log").read_text(errors="replace"))
            or manifest.get("blockPackets") != world.validate_block_packets((game / "client.log").read_text(errors="replace"), game, manifest["placedBlock"]["position"])
            or manifest.get("blockPalette") != world.validate_block_palette(game / "minecraft-block-palette.json", (game / "client.log").read_text(errors="replace"), manifest["blockPackets"])
            or manifest.get("facingPackets") != world.validate_facing_packets((game / "client.log").read_text(errors="replace"), game)
            or manifest.get("fabricDirect") != world.validate_fabric_direct((game / "client.log").read_text(errors="replace"), game)
            or manifest.get("entityDefinitions") != world.validate_entity_definitions((game / "minecraft-world-entity-types.json").read_bytes(), (game / "client.log").read_text(errors="replace"))
            or manifest.get("commandArguments") != world.validate_command_arguments((game / "minecraft-command-arguments.json").read_bytes(), (game / "client.log").read_text(errors="replace"))
            or manifest.get("fogObservation") != world.parse_fog_observation((game / "client.log").read_text(errors="replace"))
            or manifest.get("fogUniform") != world.parse_fog_uniform((game / "client.log").read_text(errors="replace"), manifest["fogObservation"])
            or manifest.get("fogColor") != world.parse_fog_color((game / "client.log").read_text(errors="replace"))
            or manifest.get("worldEnvironment") != world.parse_world_environment((game / "client.log").read_text(errors="replace"), manifest.get("loopbackConfiguration", {}).get("fixedTime"), manifest.get("loopbackConfiguration", {}).get("fixedWeather", "clear"))
            or manifest.get("worldBiome") != world.parse_world_biome((game / "client.log").read_text(errors="replace"))
            or manifest.get("fogInputs") != world.parse_fog_inputs((game / "client.log").read_text(errors="replace"))
            or manifest.get("noonFogBlend") != world.verify_noon_fog_blend(manifest["fogInputs"], manifest["fogColor"], manifest["fogObservation"], manifest.get("loopbackConfiguration", {}).get("renderDistance"), manifest.get("loopbackConfiguration", {}).get("fixedTime"), manifest.get("loopbackConfiguration", {}).get("fixedWeather", "clear"))
            or manifest.get("drawMatrices") != world.parse_draw_matrices((game / "client.log").read_text(errors="replace"))
            or manifest.get("fogEffects") != world.parse_fog_effects((game / "client.log").read_text(errors="replace"))
            or manifest.get("fogDistances") != world.parse_fog_distances((game / "client.log").read_text(errors="replace"))):
            raise ValueError("World probe source fingerprints or lifecycle differ")
        loopback = manifest.get("loopbackStatus")
        if (not isinstance(loopback, dict) or loopback.get("protocol") != 765
            or type(loopback.get("port")) is not int or not 1 <= loopback["port"] <= 65535
            or not isinstance(loopback.get("version"), str) or not isinstance(loopback.get("responseSha256"), str)
            or re.fullmatch(r"[0-9a-f]{64}", loopback["responseSha256"]) is None
            or not isinstance(loopback.get("response"), str)
            or hashlib.sha256(loopback["response"].encode("utf-8")).hexdigest() != loopback["responseSha256"]
            or f"GECKO_WORLD_LOOPBACK_READY port={loopback['port']}" not in (game / "client.log").read_text(errors="replace")):
            raise ValueError("Minecraft loopback status evidence is missing or invalid")
        validate_world_loopback_configuration(manifest.get("loopbackConfiguration"), loopback["port"])
        response = json.loads(loopback["response"])
        if (not isinstance(response, dict) or not isinstance(response.get("version"), dict)
            or response["version"].get("protocol") != 765 or response["version"].get("name") != loopback["version"]):
            raise ValueError("Minecraft loopback status response does not match its summary")
        lane["cases"].append({"name": "Minecraft loopback status handshake", "status": "passed"})
        spawn_packet = game / "minecraft-world-spawn.packet"
        packet_info = manifest["lifecycle"]["spawnPacket"]
        if spawn_packet.stat().st_size != packet_info["bytes"] or capture.digest(spawn_packet) != packet_info["sha256"]:
            raise ValueError("World entity spawn packet fingerprint differs")
        images = {name: game / f"minecraft-world-{name}.png" for name in ("empty", "wave-early", "wave-late", "entity", "removed")}
        if manifest.get("images") != {name: capture.digest(path) for name, path in images.items()}:
            raise ValueError("World probe screenshot fingerprints differ")
        if manifest.get("visibility") != world.image_changes(images["entity"], images["removed"]):
            raise ValueError("World probe visibility evidence differs")
        lane["cases"].append({"name": "world entity tracking, animation, and removal", "status": "passed"})
        lane["cases"].append({"name": "Minecraft GeckoLib GUI item renderer visibility", "status": "passed"})
        lane["cases"].append({"name": "Minecraft GeckoLib block renderer visibility", "status": "passed"})
        lane["cases"].append({"name": "Minecraft server-placed GeckoLib block lifecycle and visibility", "status": "passed"})
        lane["cases"].append({"name": "Minecraft received block update payloads", "status": "passed"})
        lane["cases"].append({"name": "Minecraft observed block and state palette", "status": "passed"})
        lane["tests"] = len(lane["cases"])
        pose_result = game / "pose-parity.json"
        feature_result = game / "feature-parity.json"
        palette_result = game / "local-palette-audit.json"
        facing_result = game / "block-facing-parity.json"
        light_result = game / "block-light-reference.json"
        vertex_result = game / "native-face-pairs.json"
        command = [str(ROOT / "gradlew"), "--no-watch-fs", "--continue", ":geckoWorldPoseParityTest", ":geckoWorldFeatureParityTest", ":geckoBlockPaletteAuditTest", ":geckoBlockFacingParityTest", ":geckoPlacedWorldVertexTest", ":geckoBlockLightReferenceTest",
                   f"-PgeckoWorldTrace={manifest_path}", f"-PgeckoWorldPoseOutput={pose_result}",
                   f"-PgeckoWorldFeatureOutput={feature_result}", f"-PgeckoPaletteAuditOutput={palette_result}", f"-PgeckoBlockFacingOutput={facing_result}", f"-PgeckoBlockLightOutput={light_result}", f"-PgeckoPlacedVertexOutput={vertex_result}",
                   f"-PgeckoReferenceJar={references['geckoReferenceJar']}"]
        with (output / "minecraft-world-parity.log").open("x") as log:
            parity_run = subprocess.run(command, cwd=ROOT, env={**os.environ, "JAVA_HOME": str(native_java_home)},
                                        stdout=log, stderr=subprocess.STDOUT, timeout=600, check=False)
        if parity_run.returncode:
            errors = world_pose_failure_evidence(pose_result, manifest_path)
            if errors is not None:
                result["poseParityAvailable"] = True
                result["poseParitySha256"] = sha256(pose_result)
                if any(value > 0.0001 for value in errors.values()):
                    lane["failureDetails"].append({"test": "World retained animation matrices", "message": f"Maximum absolute errors: {errors}; tolerance 0.0001"})
            feature_errors = world_pose_failure_evidence(feature_result, manifest_path, "featureMatrixMaxAbsoluteError")
            if feature_errors is not None:
                result["featureParityAvailable"] = True
                result["featureParitySha256"] = sha256(feature_result)
                if any(value > 0.0001 for value in feature_errors.values()):
                    lane["failureDetails"].append({"test": "World routed feature matrices", "message": f"Maximum absolute errors: {feature_errors}; tolerance 0.0001"})
            raise ValueError(f"World pose, feature, block facing, lighting reference or palette audit failed (exit {parity_run.returncode}); see minecraft-world-parity.log")
        facing = json.loads(facing_result.read_text())
        if (facing.get("schema") != 1 or facing.get("worldManifestSha256") != sha256(manifest_path)
            or facing.get("comparisons") != 17 or type(facing.get("maxMatrixError")) not in (int, float)
            or not math.isfinite(facing["maxMatrixError"]) or not 0 <= facing["maxMatrixError"] < 0.00001
            or type(facing.get("normalBasisMaxError")) not in (int, float)
            or not math.isfinite(facing["normalBasisMaxError"]) or not 0 <= facing["normalBasisMaxError"] < 0.00001
            or type(facing.get("wrongDirectionError")) not in (int, float)
            or not math.isfinite(facing["wrongDirectionError"]) or facing["wrongDirectionError"] <= 1):
            raise ValueError("Block facing parity evidence differs or is incomplete")
        lane["cases"].append({"name": "Gecko block facing transforms versus Minecraft", "status": "passed"})
        light = json.loads(light_result.read_text())
        base = math.sqrt(1.53)
        world_directions = light.get("worldDirections")
        expected_world = [[.2 / base, 1 / base, -.7 / base], [-.2 / base, 1 / base, .7 / base]]
        if (light.get("schema") != 1 or light.get("worldManifestSha256") != sha256(manifest_path)
            or light.get("includeSha256") != manifest["blockLightUniforms"]["includeSha256"]
            or light.get("directions") != manifest["blockLightUniforms"]["directions"]
            or not isinstance(world_directions, list) or len(world_directions) != 2
            or any(not isinstance(row, list) or len(row) != 3 or any(type(value) not in (int, float) or not math.isfinite(value)
                      or abs(value - expected) >= .00001 for value, expected in zip(row, expected_row))
                   for row, expected_row in zip(world_directions, expected_world))
            or type(light.get("differentSamples")) is not int or light["differentSamples"] < 0
            or type(light.get("reversedLightControls")) is not int or light["reversedLightControls"] < 3
            or type(light.get("maxDifference")) not in (int, float) or not math.isfinite(light["maxDifference"]) or light["maxDifference"] < 0
            or not isinstance(light.get("samples"), list) or len(light["samples"]) != 7):
            raise ValueError("Block lighting reference evidence differs or is incomplete")
        verify_block_light_samples(light)
        verify_block_light_captured_quads(light, manifest)
        verify_scale_normal_ladder(light, manifest)
        verify_candidate_scale_normals(light, manifest)
        verify_candidate_camera_normals(light, manifest)
        verify_reflected_packing_light(light, manifest)
        verify_reflected_gecko_light(light, manifest)
        verify_matched_block_normals(light, json.loads(vertex_result.read_text()), manifest, manifest_path)
        verify_reflected_matched_normals(light, json.loads(vertex_result.read_text()))
        verify_face_pair_geometry(json.loads(vertex_result.read_text()), manifest)
        verify_face_pair_geometry(json.loads(vertex_result.read_text()), manifest, reflected=True)
        scale_review = game / "scale-normal-ladder.html"
        scale_review.write_text(render_scale_normal_review(light, manifest), encoding="utf-8")
        result["scaleNormalReviewSha256"] = sha256(scale_review)
        result["scaleNormalReviewAvailable"] = True
        camera_review = game / "camera-normal-ladder.html"
        camera_review.write_text(render_camera_normal_review(light, manifest), encoding="utf-8")
        result["cameraNormalReviewSha256"] = sha256(camera_review)
        result["cameraNormalReviewAvailable"] = True
        review_path = game / "block-light-review.html"
        review_path.write_text(render_block_light_review(light, json.loads(vertex_result.read_text())), encoding="utf-8")
        result["blockLightReviewSha256"] = sha256(review_path)
        result["blockLightReviewAvailable"] = True
        parity = assess_block_light_parity(light)
        result["blockLightParity"] = parity
        for case in parity:
            lane["cases"].append({"name": case["name"], "status": case["status"]})
            if case["status"] == "failed":
                lane["failureDetails"].append({"test": case["name"], "message":
                    f"{case['failingFaces']} of {case['comparedFaces']} faces exceed light-factor tolerance {case['tolerance']}; maximum difference {case['maxDifference']:.6f}"})
        result["nativeFacePairsSha256"] = sha256(vertex_result)
        lane["cases"].append({"name": "Minecraft block world-light shader diagnostic", "status": "passed"})
        result["blockLightReferenceSha256"] = sha256(light_result)
        result["blockLightReferenceAvailable"] = True
        result["blockFacingParitySha256"] = sha256(facing_result)
        result["blockFacingParityAvailable"] = True
        palette_audit = json.loads(palette_result.read_text())
        counts = palette_audit.get("counts", {})
        categories = ("missingBlockStates", "unparseableStates", "missingStates", "matchingStateIds", "differentStateIds")
        if (palette_audit.get("worldManifestSha256") != sha256(manifest_path)
            or palette_audit.get("paletteSha256") != manifest["blockPalette"]["sha256"]
            or palette_audit.get("geckoJarSha512") != manifest["geckoSha512"]
            or not isinstance(palette_audit.get("assetPropertyOrderDifferences"), list)
            or palette_audit.get("comparedAssetBlocks") != 2 or len(palette_audit["assetPropertyOrderDifferences"]) != 2
            or palette_audit.get("capturedPalettePacketReplay", {}).get("states") != 12
            or palette_audit.get("capturedPalettePacketReplay", {}).get("wrongMappingControl") is not True
            or palette_audit.get("capturedPalettePacketReplay", {}).get("installedStates") != manifest["blockPalette"]["states"]
            or palette_audit.get("capturedPalettePacketReplay", {}).get("configurationMapped") is not True
            or palette_audit.get("capturedPalettePacketReplay", {}).get("incompleteRegistrationControl") is not True
            or palette_audit.get("fabricDirectDecode", {}).get("registries") != manifest["fabricDirect"]["registryCount"]
            or palette_audit.get("fabricDirectDecode", {}).get("packetSha256") != manifest["fabricDirect"]["sha256"]
            or palette_audit.get("fabricDirectDecode", {}).get("truncatedControl") is not True
            or palette_audit.get("fabricDirectDecode", {}).get("fragments") != 3
            or type(palette_audit.get("fabricDirectDecode", {}).get("entityTypesApplied")) is not int
            or palette_audit["fabricDirectDecode"]["entityTypesApplied"] < 1
            or type(palette_audit["fabricDirectDecode"].get("observedEntityDefinitions")) is not int
            or not 0 < palette_audit["fabricDirectDecode"]["observedEntityDefinitions"] <= palette_audit["fabricDirectDecode"]["entityTypesApplied"]
            or palette_audit["fabricDirectDecode"].get("entityDefinitionsSha256") != manifest["entityDefinitions"]["sha256"]
            or palette_audit["fabricDirectDecode"].get("blockRegistryIdsObserved") != manifest["blockPalette"]["blocks"]
            or any(type(counts.get(key)) is not int or counts[key] < 0 for key in (*categories, "blocks", "missingBlocks", "states", "shiftedIdControls"))
            or counts["blocks"] != manifest["blockPalette"]["blocks"] or counts["states"] != manifest["blockPalette"]["states"]
            or sum(counts[key] for key in categories) != counts["states"] or not 0 < counts["shiftedIdControls"] <= counts["states"]):
            raise ValueError("Local block palette audit evidence differs or is incomplete")
        result["paletteAuditAvailable"] = True
        result["paletteAuditSha256"] = sha256(palette_result)
        result["paletteAuditCounts"] = counts
        lane["cases"].append({"name": "Local block registry audit executed (coverage in evidence)", "status": "passed"})
        lane["cases"].append({"name": "Fabric-generated direct registry payload decoded by Minosoft", "status": "passed"})
        lane["cases"].append({"name": "Fabric configuration handler replay with observed entity definitions", "status": "passed"})
        lane["cases"].append({"name": "Modded block packet replay with explicit captured state mapping", "status": "passed"})
        parity = json.loads(pose_result.read_text())
        running = sum(sample["state"] == "RUNNING" for sample in manifest["lifecycle"]["animation"]["poseSamples"])
        matrices = parity.get("matrixMaxAbsoluteError")
        runtime_matrices = parity.get("runtimeMatrixMaxAbsoluteError")
        if (parity.get("schema") != 1 or parity.get("worldManifestSha256") != sha256(manifest_path)
            or parity.get("samples") != running or running < 10
            or parity.get("tolerance") != 0.0001 or not isinstance(parity.get("maxAbsoluteError"), (int, float))
            or not math.isfinite(parity["maxAbsoluteError"]) or not 0 <= parity["maxAbsoluteError"] <= parity["tolerance"]
            or parity.get("shiftedTimeSeconds") != 0.1 or not isinstance(parity.get("shiftedMismatchSamples"), int)
            or parity["shiftedMismatchSamples"] < 10 or parity["shiftedMismatchSamples"] > running
            or parity.get("matrixTolerance") != 0.0001 or not isinstance(matrices, dict) or set(matrices) != {"root", "arm"}
            or any(not isinstance(value, (int, float)) or not math.isfinite(value) or not 0 <= value <= 0.0001 for value in matrices.values())
            or not isinstance(runtime_matrices, dict) or set(runtime_matrices) != {"root", "arm"}
            or any(not isinstance(value, (int, float)) or not math.isfinite(value) or not 0 <= value <= 0.0001 for value in runtime_matrices.values())
            or type(parity.get("observedLoopResets")) is not int or parity["observedLoopResets"] < 1
            or parity.get("runtimeControllerMismatches") != 0
            or not isinstance(parity.get("wrongBasisMaxAbsoluteError"), (int, float))
            or not math.isfinite(parity["wrongBasisMaxAbsoluteError"]) or parity["wrongBasisMaxAbsoluteError"] <= 0.1):
            raise ValueError("World pose parity evidence differs or is incomplete")
        lane["cases"].append({"name": "Minecraft world poses versus Minosoft retained animation manager and hierarchy", "status": "passed"})
        lane["tests"] = len(lane["cases"])
        feature = json.loads(feature_result.read_text())
        feature_matrices = feature.get("featureMatrixMaxAbsoluteError")
        if (feature.get("schema") != 1 or feature.get("worldManifestSha256") != sha256(manifest_path)
            or feature.get("samples") != running or feature.get("tolerance") != 0.0001
            or feature.get("spawnPacketSha256") != packet_info["sha256"] or feature.get("rawType") != packet_info["rawType"]
            or feature.get("entityId") != manifest["lifecycle"]["entityId"] or feature.get("entityUuid") != manifest["lifecycle"]["uuid"]
            or feature.get("syntheticDestroyApplied") is not True or feature.get("routedRendererSelected") is not True
            or feature.get("productionContentLoaderUsed") is not True
            or feature.get("mismatchedModelRejected") is not True
            or feature.get("reloadStatePreserved") is not True
            or not isinstance(feature_matrices, dict) or set(feature_matrices) != {"root", "arm"}
            or any(not isinstance(value, (int, float)) or not math.isfinite(value) or not 0 <= value <= 0.0001 for value in feature_matrices.values())
            or type(feature.get("observedLoopResets")) is not int or feature["observedLoopResets"] < 1
            or feature.get("controllerMismatches") != 0
            or not isinstance(feature.get("closedRegistrationMaxError"), (int, float))
            or not math.isfinite(feature["closedRegistrationMaxError"]) or feature["closedRegistrationMaxError"] <= 0.1):
            raise ValueError("World skeletal feature parity evidence differs or is incomplete")
        lane["cases"].append({"name": "Minecraft spawn payload and world poses versus Minosoft routed nonliving renderer", "status": "passed"})
        lane.update(status="failed" if lane["failureDetails"] else "passed", tests=len(lane["cases"]), failures=len(lane["failureDetails"]))
        result["manifestSha256"] = sha256(manifest_path)
        result["poseParitySha256"] = sha256(pose_result)
        result["poseParityAvailable"] = True
        result["featureParitySha256"] = sha256(feature_result)
        result["featureParityAvailable"] = True
    except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError, subprocess.TimeoutExpired) as error:
        lane["failureDetails"].append({"test": "World capture integrity", "message": str(error)[:1000]})
    return lane, result


def minecraft_ladder_lane(output, references, java_home):
    lane = {"task": "minecraftLadder", "label": "Minecraft geometry ladder: neutral and animation GUI comparisons",
            "status": "failed", "tests": 0, "failures": 1, "skipped": 0,
            "reason": "Three unshaded fixtures and two fixed-clock clips, shared diagnostic camera; no world or production materials",
            "failureDetails": [], "cases": []}
    result = {"reportAvailable": False}
    try:
        game = output / "minecraft-framebuffer"
        camera = game / "native-manifest.json"
        if not camera.is_file() or not (game / "manifest.json").is_file():
            raise ValueError("Minecraft framebuffer capture did not produce ladder inputs")
        native_root = output / "minecraft-ladder-native"
        native_root.mkdir()
        env = {**os.environ, "JAVA_HOME": str(java_home)}
        for name in ("rotation-ladder", "bone-rotation-ladder", "per-face"):
            command = [str(ROOT / "gradlew"), "--no-watch-fs", ":geckoCandidateCaptureTest", ":geckoCandidateRenderTest"]
            command += [f"-P{key}={path}" for key, path in references.items()]
            command += [f"-PgeckoCandidate={ROOT / FIXTURE_ROOT / ('blockbench-gecko-' + name)}",
                        f"-PgeckoCandidateVertices={native_root / (name + '-vertices.json')}",
                        f"-PgeckoCandidateRenderOutput={native_root / name}",
                        f"-PgeckoResultsDir={native_root / (name + '-junit')}",
                        "-PgeckoUnshadedControl=true", "-PgeckoPreviewReferenceCheck=true", f"-PgeckoLadderCameraManifest={camera}"]
            with (native_root / (name + ".log")).open("x") as log:
                run = subprocess.run(command, cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT, timeout=600, check=False)
            if run.returncode:
                raise ValueError(f"Native ladder capture failed: {name} (exit {run.returncode})")
        script = ROOT / "acceptance/geckolib-reference-client/ladder_compare.py"
        destination = output / "minecraft-ladder"
        command = [sys.executable, str(script), "--game-report", str(game), "--native-ladders", str(native_root), "--output", str(destination)]
        with (output / "minecraft-ladder-runner.log").open("x") as log:
            run = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=300, check=False)
        result["reportAvailable"] = (destination / "index.html").is_file()
        manifest_path = destination / "manifest.json"
        manifest = json.loads(manifest_path.read_text())
        capture_spec = importlib.util.spec_from_file_location("gecko_ladder_capture", ROOT / "acceptance/geckolib-reference-client/capture.py")
        capture = importlib.util.module_from_spec(capture_spec)
        capture_spec.loader.exec_module(capture)
        if manifest["gameManifestSha256"] != sha256(game / "manifest.json") or manifest["cameraManifestSha256"] != sha256(camera):
            raise ValueError("Ladder report input fingerprint differs")
        if set(manifest["fixtures"]) != {"rotation-ladder", "bone-rotation-ladder", "per-face"}:
            raise ValueError("Ladder comparison set is incomplete")
        for name, entry in manifest["fixtures"].items():
            native_data = json.loads((native_root / name / 'manifest.json').read_text())
            preview = verify_scale_preview_vertices(native_data, native_data['views'], field='previewVertexErrors')
            if preview['poses'] != 9:
                raise ValueError(f'Incomplete preview pose inventory: {name}')
            lane['cases'].append({'name': f'{name} preview vertices', 'status':'passed', 'evidence':preview})
            game_image = destination / f"{name}-minecraft.png"
            native_image = destination / f"{name}-minosoft.png"
            if (sha256(game_image) != entry["gameSha256"] or sha256(native_image) != entry["nativeSha256"]
                or sha256(native_root / name / "manifest.json") != entry["nativeManifestSha256"]):
                raise ValueError(f"Ladder comparison image fingerprint differs: {name}")
            actual = capture.compare_renderers(game_image, native_image)
            if actual != entry["comparison"]:
                raise ValueError(f"Ladder comparison metrics differ: {name}")
            differences = sum(actual[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
            status = "failed" if differences else "passed"
            if entry["status"] != status:
                raise ValueError(f"Ladder comparison status differs: {name}")
            lane["cases"].append({"name": name, "status": status})
            if differences:
                lane["failureDetails"].append({"test": name, "message": f"{differences} foreground pixel differences: {actual}"})
            samples = entry["animation"]
            expected = {"0": 0.0, "05": 0.5, "10": 1.0, "15": 1.5}
            if set(samples) != set(expected):
                raise ValueError(f"Incomplete ladder animation comparisons: {name}")
            suffix_name = {"rotation-ladder": "rotation", "bone-rotation-ladder": "bone-rotation", "per-face": "per-face"}[name]
            for index, (suffix, seconds) in enumerate(expected.items(), 1):
                sample = samples[suffix]
                game_image = destination / f"{name}-wave-{suffix}-minecraft.png"
                native_image = destination / f"{name}-wave-{suffix}-minosoft.png"
                game_original = game / f"minecraft-ladder-{suffix_name}-wave-{suffix}-crop.png"
                native_original = native_root / name / f"unshaded-clip-2-sample-{index}.png"
                if (sample["seconds"] != seconds or sha256(game_image) != sample["gameSha256"]
                    or sha256(native_image) != sample["nativeSha256"]
                    or sha256(game_image) != sha256(game_original) or sha256(native_image) != sha256(native_original)):
                    raise ValueError(f"Ladder animation image fingerprint differs: {name}/{suffix}")
                comparison = capture.compare_renderers(game_image, native_image)
                if comparison != sample["comparison"]:
                    raise ValueError(f"Ladder animation metrics differ: {name}/{suffix}")
                differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
                status = "failed" if differences else "passed"
                if sample["status"] != status:
                    raise ValueError(f"Ladder animation status differs: {name}/{suffix}")
                label = f"{name} wave {seconds} seconds"
                lane["cases"].append({"name": label, "status": status})
                if differences:
                    lane["failureDetails"].append({"test": label, "message": f"{differences} foreground pixel differences: {comparison}"})
            samples = entry["triggerAnimation"]
            expected = {"0": 0.0, "025": 0.25, "05": 0.5, "075": 0.75}
            if set(samples) != set(expected):
                raise ValueError(f"Incomplete ladder animation comparisons: {name}")
            suffix_name = {"rotation-ladder": "rotation", "bone-rotation-ladder": "bone-rotation", "per-face": "per-face"}[name]
            for index, (suffix, seconds) in enumerate(expected.items(), 1):
                sample = samples[suffix]
                game_image = destination / f"{name}-trigger-{suffix}-minecraft.png"
                native_image = destination / f"{name}-trigger-{suffix}-minosoft.png"
                game_original = game / f"minecraft-ladder-{suffix_name}-trigger-{suffix}-crop.png"
                native_original = native_root / name / f"unshaded-clip-1-sample-{index}.png"
                if (sample["seconds"] != seconds or sha256(game_image) != sample["gameSha256"]
                    or sha256(native_image) != sample["nativeSha256"]
                    or sha256(game_image) != sha256(game_original) or sha256(native_image) != sha256(native_original)):
                    raise ValueError(f"Ladder animation image fingerprint differs: {name}/{suffix}")
                comparison = capture.compare_renderers(game_image, native_image)
                if comparison != sample["comparison"]:
                    raise ValueError(f"Ladder animation metrics differ: {name}/{suffix}")
                differences = sum(comparison[key] for key in ("gameOnlyForeground", "nativeOnlyForeground", "overlapDifferentRgb"))
                status = "failed" if differences else "passed"
                if sample["status"] != status:
                    raise ValueError(f"Ladder animation status differs: {name}/{suffix}")
                label = f"{name} trigger clip {seconds} seconds"
                lane["cases"].append({"name": label, "status": status})
                if differences:
                    lane["failureDetails"].append({"test": label, "message": f"{differences} foreground pixel differences: {comparison}"})
        lane["tests"] = len(lane["cases"])
        lane["failures"] = len(lane["failureDetails"])
        if run.returncode != (2 if lane["failures"] else 0):
            raise ValueError(f"Ladder runner exit {run.returncode} disagrees with comparisons")
        lane["status"] = "failed" if lane["failures"] else "passed"
        result["manifestSha256"] = sha256(manifest_path)
    except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError, subprocess.TimeoutExpired) as error:
        lane["failures"] = max(1, lane["failures"])
        lane["failureDetails"].append({"test": "Ladder capture integrity", "message": str(error)[:1000]})
    return lane, result



def read_coverage(path):
    if not path.is_file() or not 0 < path.stat().st_size <= 1024 * 1024:
        raise ValueError("Missing or oversized acceptance coverage ledger")
    rows = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.startswith("| "):
            continue
        cells = [cell.strip() for cell in line.strip("|").split("|")]
        if len(cells) != 4:
            raise ValueError("Malformed acceptance coverage row")
        if cells[0] == "Area" or cells[0].startswith("---"):
            continue
        if cells[1].lower() not in COVERAGE_STATES:
            raise ValueError(f"Unknown acceptance coverage status: {cells[1]}")
        rows.append({"area": cells[0], "status": cells[1].lower(), "remaining": cells[3]})
    if not rows or len(rows) > 128 or len({row["area"] for row in rows}) != len(rows):
        raise ValueError("Invalid acceptance coverage rows")
    return rows


def sha256(path):
    if not path.is_file() or not 0 < path.stat().st_size <= MAX_JAR_BYTES:
        raise ValueError(f"Missing, empty or oversized reference artifact: {path}")
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()


def selected_source_hashes():
    return {name: sha256(ROOT / name) for name in SOURCE_INPUTS}


def extract_scale_normal_light(minecraft_jar, output):
    """Retain the exact pinned shader include for the experimental GPU probe."""
    with zipfile.ZipFile(minecraft_jar) as archive:
        entry = archive.getinfo('assets/minecraft/shaders/include/light.glsl')
        if not 0 < entry.file_size <= 65536:
            raise ValueError('Invalid Minecraft light include size')
        data = archive.read(entry)
    if hashlib.sha256(data).hexdigest() != 'de5cc7083938a7eb72b571df4b90ce947b1ac2d2eb37498406207f3548032d3d':
        raise ValueError('Minecraft light include does not match the pinned reference')
    output.write_bytes(data)


def candidate_snapshot(root):
    def bounded(path):
        if path.is_symlink() or (path.parent != root and path.parent.is_symlink()):
            raise ValueError(f"Candidate file uses a symbolic link: {path.name}")
        if not path.is_file() or not 0 < path.stat().st_size <= MAX_XML_BYTES:
            raise ValueError(f"Invalid candidate file: {path.name}")
        with path.open("rb") as stream:
            data = stream.read(MAX_XML_BYTES + 1)
        if not 0 < len(data) <= MAX_XML_BYTES:
            raise ValueError(f"Candidate file changed size: {path.name}")
        return data

    manifest_bytes = bounded(root / "manifest.json")
    try:
        manifest = json.loads(manifest_bytes)
        if not isinstance(manifest, dict) or manifest.get("schema") != 1 or not isinstance(manifest.get("files"), dict):
            raise ValueError("Invalid candidate manifest")
        textures = manifest.get("textures", [])
        if not isinstance(textures, list) or len(textures) > 32:
            raise ValueError("Invalid candidate textures")
        names = ["source.bbmodel", "fixture.geo.json", "fixture.animation.json"]
        for texture in textures:
            name = texture.get("path") if isinstance(texture, dict) else None
            if not isinstance(name, str) or not TEXTURE_NAME.fullmatch(name) or name in names:
                raise ValueError("Invalid candidate texture path")
            names.append(name)
        result = {"manifest.json": manifest_bytes}
        total = len(manifest_bytes)
        for name in names:
            data = bounded(root / name)
            if manifest["files"].get(name) != hashlib.sha256(data).hexdigest():
                raise ValueError(f"Candidate hash mismatch: {name}")
            total += len(data)
            if total > MAX_CANDIDATE_BYTES:
                raise ValueError("Candidate exceeds total byte limit")
            result[name] = data
        return result
    except (UnicodeError, json.JSONDecodeError) as error:
        raise ValueError("Invalid candidate manifest JSON") from error


def read_lane(directory, task, requested=True):
    result = {"task": task, "label": LANES[task], "status": "not_run", "tests": 0,
              "failures": 0, "skipped": 0, "failureDetails": [], "cases": []}
    if not requested:
        result["reason"] = "No candidate supplied"
        return result
    files = sorted(directory.glob("TEST-*.xml")) if directory.is_dir() else []
    if not files:
        result["reason"] = "No fresh JUnit XML was produced"
        return result
    try:
        reference_control = False
        translucent_control = False
        eyes_control = False
        eyes_color_control = False
        eyes_fog_shape_reference = False
        retained_eyes_control = False
        retained_eyes_fog_control = False
        glow_control = False
        cutout_fog_control = False
        cutout_cylindrical_fog_control = False
        cutout_perspective_fog_control = False
        for path in files:
            if not path.is_file() or path.stat().st_size > MAX_XML_BYTES:
                raise ValueError("Invalid JUnit XML size")
            suite = ET.parse(path).getroot()
            if task == "geckoCutoutFogParityTest":
                cutout_fog_control |= any(CUTOUT_FOG_CONTROL in (node.text or "") for node in suite.iter("system-out"))
                cutout_cylindrical_fog_control |= any(CUTOUT_CYLINDRICAL_FOG_CONTROL in (node.text or "") for node in suite.iter("system-out"))
                cutout_perspective_fog_control |= any(CUTOUT_PERSPECTIVE_FOG_CONTROL in (node.text or "") for node in suite.iter("system-out"))
            if task == "geckoRenderTest":
                reference_control |= any(MINECRAFT_CUTOUT_CONTROL in (node.text or "") for node in suite.iter("system-out"))
                translucent_control |= any(MINECRAFT_TRANSLUCENT_CONTROL in (node.text or "") for node in suite.iter("system-out"))
                eyes_control |= any(MINECRAFT_EYES_CONTROL in (node.text or "") for node in suite.iter("system-out"))
                eyes_color_control |= any(MINECRAFT_EYES_COLOR_CONTROL in (node.text or "") for node in suite.iter("system-out"))
                eyes_fog_shape_reference |= any(MINECRAFT_EYES_FOG_SHAPE_REFERENCE in (node.text or "") for node in suite.iter("system-out"))
                retained_eyes_control |= any(RETAINED_EYES_CONTROL in (node.text or "") for node in suite.iter("system-out"))
                retained_eyes_fog_control |= any(RETAINED_EYES_FOG_CONTROL in (node.text or "") for node in suite.iter("system-out"))
                glow_control |= any(GLOW_DEPTH_CONTROL in (node.text or "") for node in suite.iter("system-out"))
            for case in suite.iter("testcase"):
                result["tests"] += 1
                if result["tests"] > 10000:
                    raise ValueError("Too many JUnit test cases")
                skip_element = case.find("skipped")
                skipped = skip_element is not None
                if skipped:
                    result["skipped"] += 1
                problem = case.find("failure")
                if problem is None:
                    problem = case.find("error")
                case_result = {
                    "name": case.get("name", "")[:512],
                    "status": "failed" if problem is not None else "skipped" if skipped else "passed",
                }
                if skipped and skip_element is not None:
                    case_result["reason"] = (skip_element.get("message") or skip_element.text or "Not assessed")[:1000]
                result["cases"].append(case_result)
                if problem is not None:
                    result["failures"] += 1
                    if len(result["failureDetails"]) < 100:
                        result["failureDetails"].append({
                            "test": case.get("name", "")[:512],
                            "message": problem.get("message", "")[:4000],
                        })
    except (OSError, ET.ParseError, ValueError) as error:
        result["status"] = "invalid"
        result["reason"] = str(error)[:1000]
        return result
    if result["failures"]:
        result["status"] = "failed"
    elif not result["tests"] or result["skipped"] == result["tests"]:
        result["reason"] = "No tests executed"
    elif result["skipped"]:
        result["status"] = "partial"
        result["reason"] = "Some tests were skipped; see the XML"
    else:
        result["status"] = "passed"
    if task == "geckoRenderTest" and result["status"] == "passed" and not (reference_control and translucent_control and eyes_control and eyes_color_control and eyes_fog_shape_reference and retained_eyes_control and retained_eyes_fog_control and glow_control):
        result["status"] = "invalid"
        result["reason"] = "Pinned Minecraft alpha/color controls or the native automatic glow depth control did not produce execution evidence"
    if task == "geckoCutoutFogParityTest" and result["status"] == "passed" and not (cutout_fog_control and cutout_cylindrical_fog_control and cutout_perspective_fog_control):
        result["status"] = "invalid"
        result["reason"] = "Cutout fog GPU comparison did not produce execution evidence"
    return result


def build_report(results_root, requested_candidate, returncode, coverage, requested_naturalist=False):
    lanes = [read_lane(results_root / name, name, (name not in CANDIDATE_LANES or requested_candidate) and (name not in NATURALIST_LANES or requested_naturalist))
             for name in LANES]
    if not requested_naturalist:
        for lane in lanes:
            if lane["task"] in NATURALIST_LANES:
                lane["reason"] = "No Naturalist jar supplied"
    failed = any(lane["status"] in ("failed", "invalid") for lane in lanes)
    missing = any(lane["status"] == "not_run" for lane in lanes)
    return {
        "schema": 1,
        "status": "failed" if failed or returncode != 0 else "incomplete",
        "gradleExitCode": returncode,
        "missingLanes": missing,
        "compatibilityAssessment": "incomplete",
        "lanes": lanes,
        "unassessedAreas": [row for row in coverage if row["status"] != "supported"],
    }


def verify_normal_precision_samples(data, count, view, order):
    """Require one bounded, paired GPU normal diagnostic for every matched quad."""
    samples = data.get("normalPrecisionSamples")
    if not isinstance(samples, list) or len(samples) != count:
        raise ValueError("Invalid normal precision sample inventory")
    seen = set()
    fields = {"view", "quad", "referenceQuad", "transform", "localNormalAndShade", "upstreamNormalAndShade", "inputNormal", "inputTransform", "inputUpstreamNormal", "flatMask"}
    for sample in samples:
        if not isinstance(sample, dict) or set(sample) != fields:
            raise ValueError("Invalid normal precision sample")
        quad = sample["quad"]
        if sample["view"] != view or type(quad) is not int or not 0 <= quad < count or quad in seen or type(sample["referenceQuad"]) is not int or sample["referenceQuad"] != order[quad] or type(sample["transform"]) is not int or not 0 <= sample["transform"] < 384 or type(sample["flatMask"]) is not int or not 0 <= sample["flatMask"] <= 7:
            raise ValueError("Invalid normal precision sample identity")
        seen.add(quad)
        for key, length in (("localNormalAndShade", 4), ("upstreamNormalAndShade", 4), ("inputNormal", 3), ("inputTransform", 16), ("inputUpstreamNormal", 3)):
            values = sample[key]
            if not isinstance(values, list) or len(values) != length or any(type(value) not in (int, float) or not math.isfinite(value) or abs(value) > 1_000_000 for value in values):
                raise ValueError("Invalid normal precision sample values")


def verify_mirror_control(output, directory, data, images, names):
    geometry_path = output / "candidate-export" / "fixture.geo.json"
    if not geometry_path.is_file() or not 0 < geometry_path.stat().st_size <= MAX_XML_BYTES:
        raise ValueError("Candidate geometry missing for mirror control")
    geometry = json.loads(geometry_path.read_text(encoding="utf-8"))
    models = geometry.get("minecraft:geometry") if isinstance(geometry, dict) else None
    if not isinstance(models, list):
        raise ValueError("Candidate geometry invalid for mirror control")
    changed_paths = []
    for model_index, model in enumerate(models):
        bones = model.get("bones", []) if isinstance(model, dict) else None
        if not isinstance(bones, list):
            raise ValueError("Candidate bones invalid for mirror control")
        for bone_index, bone in enumerate(bones):
            if not isinstance(bone, dict):
                raise ValueError("Candidate bone invalid for mirror control")
            if bone.get("mirror") is not True:
                continue
            cubes = bone.get("cubes", [])
            if not isinstance(cubes, list):
                raise ValueError("Candidate cubes invalid for mirror control")
            for cube_index, cube in enumerate(cubes):
                if not isinstance(cube, dict):
                    raise ValueError("Candidate cube invalid for mirror control")
                if "mirror" not in cube:
                    if len(changed_paths) >= 4096:
                        raise ValueError("Mirror control exceeds cube limit")
                    cube["mirror"] = True
                    changed_paths.append(f"geometry.models[{model_index}].bones[{bone_index}].cubes[{cube_index}].mirror")
    control = data.get("mirrorControl")
    if changed_paths:
        derived = directory / "mirror-control.geo.json"
        if not derived.is_file() or not 0 < derived.stat().st_size <= MAX_XML_BYTES:
            raise ValueError("Candidate mirror control geometry missing or oversized")
        if not isinstance(control, dict) or set(control) != {"geometrySha256", "changedPaths", "differentPixels"} or control["geometrySha256"] != sha256(derived) or control["changedPaths"] != changed_paths or json.loads(derived.read_text(encoding="utf-8")) != geometry:
            raise ValueError("Candidate mirror control derivation invalid")
        differences = control["differentPixels"]
        if not isinstance(differences, dict) or set(differences) != names:
            raise ValueError("Candidate mirror control inventory invalid")
        for name in names:
            image = "mirror-control-" + name
            if type(differences[name]) is not int or not 0 <= differences[name] <= 256 * 256 or images.get(image) != sha256(directory / image):
                raise ValueError("Candidate mirror control evidence invalid")
    elif control is not None:
        raise ValueError("Unexpected candidate mirror control")


def verify_naturalist_entity_stream(directory):
    """Verify retained native feature-pass counts and independently compare images."""
    data = json.loads((directory/'manifest.json').read_text())
    counts = data.get('naturalistEntityStream')
    if not isinstance(counts, dict) or set(counts) != {'lit', 'unlit'}:
        raise ValueError('Naturalist entity stream pass evidence missing')
    for state in ('lit', 'unlit'):
        row = counts[state]
        if (not isinstance(row, dict) or set(row) != {'opaqueDraws', 'totalDraws', 'fallbacks'}
            or any(type(row[k]) is not int for k in row) or row['fallbacks'] != 0
            or (state == 'lit' and (row['opaqueDraws'] < 1 or row['totalDraws'] <= row['opaqueDraws']))
            or (state == 'unlit' and (row['opaqueDraws'] < 2 or row['totalDraws'] != row['opaqueDraws']))):
            raise ValueError(f'Naturalist entity stream {state} pass evidence differs')
    spec = importlib.util.spec_from_file_location('gecko_firefly_stream_png', ROOT/'acceptance/geckolib-reference-client/capture.py')
    capture = importlib.util.module_from_spec(spec); spec.loader.exec_module(capture)
    pictures = []
    for state in ('lit', 'unlit'):
        name = f'naturalist-entity-stream-{state}.png'; path = directory/name
        if path.is_symlink() or not path.is_file() or data.get('images', {}).get(name) != sha256(path):
            raise ValueError('Naturalist entity stream image differs')
        width, height, channels, pixels = capture.pixels(path)
        if (width, height) != (256, 256): raise ValueError('Naturalist entity stream image size differs')
        background = pixels[0][:channels]
        visible = sum(row[i:i+channels] != background for row in pixels for i in range(0, len(row), channels))
        if visible < 10: raise ValueError('Naturalist entity stream image is empty')
        pictures.append((channels, pixels, visible))
    if pictures[0][0] != pictures[1][0]: raise ValueError('Naturalist entity stream channels differ')
    channels = pictures[0][0]
    changed = sum(a[i:i+channels] != b[i:i+channels] for a,b in zip(pictures[0][1],pictures[1][1]) for i in range(0,len(a),channels))
    if changed < 1: raise ValueError('Naturalist entity stream layer is not visible')
    return {'views': 2, 'counts': counts, 'visiblePixels': {'lit': pictures[0][2], 'unlit': pictures[1][2]},
            'differentPixels': changed, 'scope': 'Native Naturalist feature and material passes; not Minecraft framebuffer parity'}


def verify_candidate_reference(output, source_name="candidate-reference-vertices.json", directory_name="candidate-render", require_cpu_local=False, require_glow=False, require_candidate_normals=False):
    """Verify the paired render retained the exact upstream capture and its images."""
    if require_candidate_normals and not require_cpu_local:
        raise ValueError("Candidate normal diagnostics require CPU-local evidence")
    source = output / source_name
    directory = output / directory_name
    copied = directory / "reference-vertices.json"
    metadata = directory / "manifest.json"
    if not metadata.is_file() or not 0 < metadata.stat().st_size <= MAX_XML_BYTES:
        raise ValueError("Candidate paired-render manifest missing or oversized")
    reference_hash = sha256(source)
    if sha256(copied) != reference_hash:
        raise ValueError("Candidate upstream vertex capture was not retained exactly")
    data = json.loads(metadata.read_text(encoding="utf-8"))
    if isinstance(data, dict) and "experimentalPartialReferenceExcluded" in data:
        raise ValueError("Partial reference capture cannot serve as candidate visual parity evidence")
    if isinstance(data, dict) and "experimentalScaleGeometryOnly" in data:
        raise ValueError("Unshaded geometry diagnostic cannot serve as candidate visual parity evidence")
    if isinstance(data, dict) and "experimentalLadderCamera" in data:
        raise ValueError("Borrowed fixture camera cannot serve as candidate visual parity evidence")
    if isinstance(data, dict) and "experimentalGameDepth" in data:
        raise ValueError("Experimental game-depth shader cannot serve as native visual parity evidence")
    if isinstance(data, dict) and "experimentalFullViewport" in data:
        raise ValueError("Experimental full viewport cannot serve as native visual parity evidence")
    if isinstance(data, dict) and "experimentalWaveUvProbe" in data:
        raise ValueError("Experimental wave UV probe cannot serve as native visual parity evidence")
    if not isinstance(data, dict) or data.get("referenceVerticesSha256") != reference_hash:
        raise ValueError("Candidate paired-render manifest does not identify the reference capture")
    images = data.get("images")
    views = data.get("views")
    if not isinstance(images, dict) or not isinstance(views, list) or not 1 <= len(views) <= 68:
        raise ValueError("Candidate paired-render views are invalid")
    verify_gpu_uniform_readback(data,len(views))
    for view in views:
        name = view.get("image") if isinstance(view, dict) else None
        if not isinstance(name, str) or not re.fullmatch(r"(?:yaw-[0-9]+|clip-[0-9]+-sample-[0-9]+)\.png", name):
            raise ValueError("Candidate paired-render view name is invalid")
        image_names = (name, "upstream-" + name, "cpu-local-" + name) if require_cpu_local else (name, "upstream-" + name)
        for image in image_names:
            if images.get(image) != sha256(directory / image):
                raise ValueError(f"Candidate paired-render image missing or changed: {image}")
        if require_cpu_local:
            diagnostic = data.get("cpuLocalDiagnostics", {}).get(name)
            if not isinstance(diagnostic, dict) or set(diagnostic) != {"nativePixels", "upstreamPixels", "maximumMatchedUvDifference", "matchedQuadCount", "oppositeDiagonalQuadCount"} or any(type(diagnostic[key]) is not int or not 0 <= diagnostic[key] <= 256 * 256 for key in ("nativePixels", "upstreamPixels")) or type(diagnostic["matchedQuadCount"]) is not int or not 1 <= diagnostic["matchedQuadCount"] <= 384 or type(diagnostic["oppositeDiagonalQuadCount"]) is not int or not 0 <= diagnostic["oppositeDiagonalQuadCount"] <= diagnostic["matchedQuadCount"] or type(diagnostic["maximumMatchedUvDifference"]) not in (int, float) or not math.isfinite(diagnostic["maximumMatchedUvDifference"]) or not 0 <= diagnostic["maximumMatchedUvDifference"] <= 0.000001:
                raise ValueError(f"Invalid CPU-local diagnostics: {name}")
    if require_glow:
        if data.get("glowReferenceManifestSha256") != sha256(output / "naturalist-alligator-glow" / "manifest.json"):
            raise ValueError("Glow comparison reference manifest changed")
        if data.get("inputs", {}).get("glowmask.png") != sha256(output / "naturalist-alligator" / "glowmask.png"):
            raise ValueError("Glow comparison mask changed")
        names = {view["image"] for view in views}
        visible = data.get("glowVisiblePixels")
        differences = data.get("glowDifferentPixels")
        if any(not isinstance(item, dict) or set(item) != names for item in (visible, differences)):
            raise ValueError("Glow comparison view inventory is invalid")
        for name in names:
            if any(type(item[name]) is not int or not 0 <= item[name] <= 256 * 256 for item in (visible, differences)):
                raise ValueError("Glow comparison pixel counts are invalid")
            for image in ("glow-native-" + name, "glow-upstream-" + name, "glow-base-only-" + name):
                if images.get(image) != sha256(directory / image):
                    raise ValueError(f"Glow comparison image missing or changed: {image}")
        if sum(visible.values()) == 0:
            raise ValueError("Glow comparison has no visible glow pixels")
    if require_cpu_local:
        if data.get("isolatedProbeView") not in {view.get("image") for view in views}:
            raise ValueError("Invalid isolated probe view")
        for key in ("referenceNativeOrderVsNativePixels", "referenceNativeOrderVsUpstreamPixels"):
            if type(data.get(key)) is not int or not 0 <= data[key] <= 256 * 256:
                raise ValueError("Invalid reference ordering diagnostic")
        order = data.get("nativeToReferenceQuadOrder")
        count = data["cpuLocalDiagnostics"][data["isolatedProbeView"]]["matchedQuadCount"]
        if not isinstance(order, list) or len(order) != count or any(type(item) is not int for item in order) or sorted(order) != list(range(count)):
            raise ValueError("Invalid reference quad ordering")
        if require_glow:
            verify_normal_precision_samples(data, count, data["isolatedProbeView"], order)
            if not (directory / "normal-probes.html").is_file():
                raise ValueError("Normal precision report missing")
        elif require_candidate_normals:
            samples = data.get("normalPrecisionSamples")
            if not isinstance(samples, list) or not {"yaw-180.png", "yaw-270.png"}.issubset(data["cpuLocalDiagnostics"]):
                raise ValueError("Candidate normal precision samples missing")
            control_counts = data.get("facingControlDifferentPixels")
            names = {view["image"] for view in views}
            if not isinstance(control_counts, dict) or set(control_counts) != names:
                raise ValueError("Candidate facing control inventory invalid")
            for name in names:
                image = "facing-control-" + name
                if type(control_counts[name]) is not int or not 0 <= control_counts[name] <= 256 * 256 or images.get(image) != sha256(directory / image):
                    raise ValueError("Candidate facing control evidence invalid")
            verify_mirror_control(output, directory, data, images, names)
            for view in ("yaw-180.png", "yaw-270.png"):
                selected = [sample for sample in samples if isinstance(sample, dict) and sample.get("view") == view]
                view_count = data["cpuLocalDiagnostics"][view]["matchedQuadCount"]
                if len(selected) != view_count:
                    raise ValueError("Candidate normal precision sample inventory invalid")
                if view == data["isolatedProbeView"]:
                    view_order = order
                else:
                    view_order = [None] * view_count
                    for sample in selected:
                        quad = sample.get("quad")
                        if type(quad) is not int or not 0 <= quad < view_count or view_order[quad] is not None:
                            raise ValueError("Candidate normal precision sample identity invalid")
                        view_order[quad] = sample.get("referenceQuad")
                    if any(type(item) is not int for item in view_order) or sorted(view_order) != list(range(view_count)):
                        raise ValueError("Candidate normal precision sample pairing invalid")
                verify_normal_precision_samples({"normalPrecisionSamples": selected}, view_count, view, view_order)
            if len(samples) != sum(data["cpuLocalDiagnostics"][view]["matchedQuadCount"] for view in ("yaw-180.png", "yaw-270.png")) or not (directory / "normal-probes.html").is_file():
                raise ValueError("Candidate normal precision report invalid")
        if images.get("reference-native-order.png") != sha256(directory / "reference-native-order.png"):
            raise ValueError("Reference ordering image missing or changed")
        isolated = data.get("isolatedQuadDifferences")
        if not isinstance(isolated, list) or len(isolated) > 384:
            raise ValueError("Invalid isolated quad diagnostics")
        seen = set()
        for entry in isolated:
            if not isinstance(entry, dict) or set(entry) != {"nativeQuad", "upstreamQuad", "transformId", "transformPath", "differentPixels", "alternateDiagonalDifferentPixels"}:
                raise ValueError("Invalid isolated quad diagnostic entry")
            local = entry["nativeQuad"]
            if type(local) is not int or not 0 <= local < 384 or local in seen or any(type(entry[key]) is not int or not 0 <= entry[key] < 384 for key in ("upstreamQuad", "transformId")) or type(entry["differentPixels"]) is not int or not 1 <= entry["differentPixels"] <= 8192 or type(entry["alternateDiagonalDifferentPixels"]) is not int or not 0 <= entry["alternateDiagonalDifferentPixels"] <= 256 * 256 or not isinstance(entry["transformPath"], str) or len(entry["transformPath"]) > 1024:
                raise ValueError("Invalid isolated quad diagnostic values")
            seen.add(local)
            for image in (f"isolated-native-{local}.png", f"isolated-upstream-{local}.png", f"isolated-alternate-diagonal-{local}.png"):
                if images.get(image) != sha256(directory / image):
                    raise ValueError(f"Isolated quad image missing or changed: {image}")
        probes = data.get("isolatedSampleProbes")
        if not isinstance(probes, list) or len(probes) != sum(min(entry["differentPixels"], 64) for entry in isolated) or len(probes) > 384 * 64:
            raise ValueError("Invalid isolated sample probes")
        for key in ("probeTextureArrayWidth", "probeTextureArrayHeight"):
            if type(data.get(key)) is not int or not 1 <= data[key] <= 65536:
                raise ValueError("Invalid probe texture dimensions")
        counts = {entry["nativeQuad"]: 0 for entry in isolated}
        pixels = set()
        for probe in probes:
            if not isinstance(probe, dict) or set(probe) != {"nativeQuad", "x", "y", "native", "upstream"}:
                raise ValueError("Invalid isolated sample probe")
            quad = probe["nativeQuad"]
            if type(quad) is not int or quad not in counts or any(type(probe[key]) is not int or not 0 <= probe[key] < 256 for key in ("x", "y")):
                raise ValueError("Invalid isolated sample location")
            location = (quad, probe["x"], probe["y"])
            if location in pixels:
                raise ValueError("Duplicate isolated sample location")
            pixels.add(location); counts[quad] += 1
            for key in ("native", "upstream"):
                values = probe[key]
                if not isinstance(values, list) or len(values) != 4 or any(type(value) not in (int, float) or not math.isfinite(value) or abs(value) > 1_000_000 for value in values) or values[3] not in (0, 1) or not 0 <= values[2] <= 1:
                    raise ValueError("Invalid isolated sample values")
        if any(counts[entry["nativeQuad"]] != min(entry["differentPixels"], 64) for entry in isolated):
            raise ValueError("Isolated sample counts do not match images")
        vertices = data.get("isolatedVertexProbes")
        if not isinstance(vertices, list) or len(vertices) != 4 * len(isolated):
            raise ValueError("Invalid isolated vertex probes")
        vertex_ids = set()
        for vertex in vertices:
            if not isinstance(vertex, dict) or set(vertex) != {"nativeQuad", "vertex", "upstreamVertex", "cpuPosition", "upstreamPosition", "gpuWorldAndClip"} or type(vertex["nativeQuad"]) is not int or vertex["nativeQuad"] not in counts or any(type(vertex[key]) is not int or not 0 <= vertex[key] < 4 for key in ("vertex", "upstreamVertex")):
                raise ValueError("Invalid isolated vertex probe identity")
            identifier = (vertex["nativeQuad"], vertex["vertex"])
            if identifier in vertex_ids:
                raise ValueError("Duplicate isolated vertex probe")
            vertex_ids.add(identifier)
            for key, length in (("cpuPosition", 3), ("upstreamPosition", 3), ("gpuWorldAndClip", 8)):
                values = vertex[key]
                if not isinstance(values, list) or len(values) != length or any(type(value) not in (int, float) or not math.isfinite(value) or abs(value) > 1_000_000 for value in values):
                    raise ValueError("Invalid isolated vertex probe values")
    return reference_hash


def verify_cutout_comparison(output):
    directory = output / "render" / "cutout"
    manifest = directory / "manifest.json"
    if not manifest.is_file() or not 0 < manifest.stat().st_size <= MAX_XML_BYTES:
        raise ValueError("Cutout comparison manifest missing or oversized")
    data = json.loads(manifest.read_text(encoding="utf-8"))
    if not isinstance(data, dict) or data.get("schema") != 1 or data.get("kind") != "gecko-cutout-alpha-gpu-control" or data.get("minecraftJarSha256") != "085909506d7903c53a4dd8e92c20777b43caffbb2cd1009bdcf2e035669e8e21":
        raise ValueError("Invalid cutout comparison provenance")
    frames = data.get("frames")
    expected = {f"{renderer}-alpha-{alpha}.png" for renderer in ("minecraft", "minosoft", "translucent-minecraft", "translucent-minosoft", "eyes-minecraft", "eyes-minosoft") for alpha in (0, 1, 25, 26, 128, 255)}
    expected |= {f"eyes-color-{name}.png" for name in ("minecraft", "minosoft", "white-control")}
    if not isinstance(frames, dict) or set(frames) != expected:
        raise ValueError("Invalid cutout comparison frames")
    for name, digest in frames.items():
        if not isinstance(digest, str) or sha256(directory / name) != digest:
            raise ValueError(f"Cutout comparison frame hash mismatch: {name}")
    if frames["eyes-color-white-control.png"] == frames["eyes-color-minosoft.png"]:
        raise ValueError("Eyes color negative control does not differ")
    if not (directory / "index.html").is_file():
        raise ValueError("Cutout comparison page missing")
    return sha256(manifest)


def verify_glow_control(output):
    directory = output / "render" / "automatic-glow"
    manifest = directory / "manifest.json"
    if not manifest.is_file() or not 0 < manifest.stat().st_size <= MAX_XML_BYTES:
        raise ValueError("Automatic glow control manifest missing or oversized")
    data = json.loads(manifest.read_text(encoding="utf-8"))
    expected = {"unsplit-reference.png", "split-glow.png", "equal-depth-control.png"}
    if not isinstance(data, dict) or data.get("schema") != 1 or data.get("kind") != "gecko-auto-glow-native-depth-control" or not isinstance(data.get("images"), dict) or set(data["images"]) != expected:
        raise ValueError("Invalid automatic glow control manifest")
    for name in expected:
        if data["images"][name] != sha256(directory / name):
            raise ValueError(f"Automatic glow control image missing or changed: {name}")
    if not (directory / "index.html").is_file():
        raise ValueError("Automatic glow control page missing")
    return sha256(manifest)


def verify_glow_reference(output, candidate_files):
    directory = output / "naturalist-alligator-glow"
    manifest = directory / "manifest.json"
    if not manifest.is_file() or not 0 < manifest.stat().st_size <= MAX_XML_BYTES:
        raise ValueError("Glow reference manifest missing or oversized")
    data = json.loads(manifest.read_text(encoding="utf-8"))
    if not isinstance(data, dict) or data.get("schema") != 1:
        raise ValueError("Invalid glow reference manifest")
    width, height, selected = (data.get(key) for key in ("width", "height", "selectedPixels"))
    if any(type(value) is not int for value in (width, height, selected)) or not 1 <= width <= 2048 or not 1 <= height <= 2048 or not 1 <= selected < width * height:
        raise ValueError("Invalid glow reference dimensions or pixel count")
    for key, name in (("baseSha256", "textures/texture-01.png"), ("maskSha256", "glowmask.png")):
        if data.get(key) != hashlib.sha256(candidate_files[name]).hexdigest():
            raise ValueError(f"Glow reference input mismatch: {name}")
    for key, name in (("upstreamBaseSha256", "upstream-base.png"), ("upstreamGlowSha256", "upstream-glow.png"), ("minosoftBaseSha256", "minosoft-base.png"), ("minosoftGlowSha256", "minosoft-glow.png")):
        path = directory / name
        if data.get(key) != sha256(path):
            raise ValueError(f"Glow reference image missing or changed: {name}")
        with path.open("rb") as stream:
            header = stream.read(24)
        if len(header) != 24 or header[:8] != b"\x89PNG\r\n\x1a\n" or int.from_bytes(header[16:20], "big") != width or int.from_bytes(header[20:24], "big") != height:
            raise ValueError(f"Invalid glow reference image dimensions: {name}")
    if not (directory / "index.html").is_file():
        raise ValueError("Glow reference page missing")
    return sha256(manifest)


def audit_naturalist(path, output):
    """Disassemble pinned real-mod renderer choices; this is evidence, not mod execution."""
    if not path.is_file() or not 0 < path.stat().st_size <= MAX_JAR_BYTES:
        raise ValueError("Invalid Naturalist reference jar")
    digest = hashlib.sha512(path.read_bytes()).hexdigest()
    if digest != NATURALIST_SHA512:
        raise ValueError("Naturalist reference hash does not match 5.0.0-pre.4 Fabric 1.20.4")
    prefix = "com.starfish_studios.naturalist.client.renderer."
    classes = ["AlligatorRenderer", "BearRenderer", "HippoRenderer", "VultureRenderer", "FireflyRenderer", "layers.FireflyGlowLayer", "entity.Firefly"]
    javap = str(Path(os.environ["JAVA_HOME"]) / "bin" / "javap") if os.environ.get("JAVA_HOME") else "javap"
    disassemblies = {}
    for name in classes:
        qualified = "com.starfish_studios.naturalist.common." + name if name.startswith("entity.") else prefix + name
        result = subprocess.run([javap, "-c", "-p", "-classpath", str(path), qualified], capture_output=True, text=True, timeout=30, check=False)
        if result.returncode != 0 or not result.stdout or len(result.stdout) > 512_000:
            raise ValueError(f"Unable to disassemble {name}")
        disassemblies[name] = result.stdout
    checks = {
        "AlligatorRenderer": ("getRenderType(", "class_1921.method_23578", "AutoGlowingGeoLayer"),
        "BearRenderer": ("renderRecursively(", "// String snout", "class_1921.method_23580"),
        "HippoRenderer": ("getRenderType(", "class_1921.method_23578", "renderRecursively(", "// String botjaw", "class_1921.method_23580"),
        "VultureRenderer": ("getRenderType(", "class_1921.method_23578", "renderRecursively(", "// String held_item", "class_1921.method_23580"),
        "FireflyRenderer": ("getRenderType(", "class_1921.method_23578", "FireflyGlowLayer"),
        "layers.FireflyGlowLayer": ("Firefly.isGlowing:()Z", "textures/entity/firefly/glow.png", "class_1921.method_23026", "class_1921.method_23578"),
        "entity.Firefly": ("public boolean isGlowing();", "GLOW_TICKS_REMAINING", "Integer.intValue:()I", "ifle"),
    }
    for name, needles in checks.items():
        if any(needle not in disassemblies[name] for needle in needles):
            raise ValueError(f"Pinned Naturalist renderer evidence changed: {name}")
    evidence = "\n\n".join(f"===== {name} =====\n{disassemblies[name]}" for name in classes)
    (output / "naturalist-renderer-bytecode.txt").write_text(evidence, encoding="utf-8")
    return {"status": "partial", "jarSha512": digest, "bytecodeSha256": hashlib.sha256(evidence.encode()).hexdigest(),
            "findings": ["Alligator explicitly selects entity cutout without culling and registers GeckoLib's automatic glowing layer.",
                         "Bear snout, hippo botjaw and vulture held_item branches request translucent buffers during recursive rendering.",
                         "The firefly base uses cutout without culling and adds glow.png as an extra pass, selecting eyes when its tracked GLOW_TICKS_REMAINING is positive and cutout otherwise. Minosoft registers corresponding passes; live render and Minecraft framebuffer parity remain unverified.",
                         "These are bytecode observations; runtime predicates, attachments, layer sorting and pixel parity remain unverified."]}


def naturalist_geometry_snapshot(path, model="firefly"):
    if model not in {"firefly", "alligator"}:
        raise ValueError("Unsupported Naturalist reference model")
    if not path.is_file() or not 0 < path.stat().st_size <= MAX_JAR_BYTES or hashlib.sha512(path.read_bytes()).hexdigest() != NATURALIST_SHA512:
        raise ValueError("Naturalist reference hash does not match 5.0.0-pre.4 Fabric 1.20.4")
    with zipfile.ZipFile(path) as archive:
        contents = {}
        sources = {"fixture.geo.json": f"assets/naturalist/geo/entity/{model}.geo.json", "fixture.animation.json": f"assets/naturalist/animations/{model}.rp_anim.json", "textures/texture-01.png": f"assets/naturalist/textures/entity/{model}/{model}.png"}
        if model == "alligator":
            sources["glowmask.png"] = "assets/naturalist/textures/entity/alligator/alligator_glowmask.png"
        else:
            sources["glow.png"] = "assets/naturalist/textures/entity/firefly/glow.png"
        for name, source in sources.items():
            entry = archive.getinfo(source)
            if not 0 < entry.file_size <= 16 * 1024 * 1024:
                raise ValueError(f"Invalid Naturalist {model} asset size: {source}")
            contents[name] = archive.read(entry)
    hashes = {name: hashlib.sha256(data).hexdigest() for name, data in contents.items()}
    png = contents["textures/texture-01.png"]
    if len(png) < 24 or png[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("Invalid Naturalist firefly PNG")
    width, height = int.from_bytes(png[16:20], "big"), int.from_bytes(png[20:24], "big")
    if not (1 <= width <= 2048 and 1 <= height <= 2048):
        raise ValueError("Invalid Naturalist firefly PNG dimensions")
    manifest = (json.dumps({"schema": 1, "sourceKind": f"pinned-naturalist-{model}", "source": "Naturalist 5.0.0-pre.4 Fabric 1.20.4", "sourceJarSha512": NATURALIST_SHA512,
                            "sourcePaths": sources, "files": hashes, "textures": [{"path": "textures/texture-01.png", "width": width, "height": height}]}, indent=2) + "\n").encode()
    return {**contents, "manifest.json": manifest}


def candidate_summary(candidate):
    """Validate and retain bounded preflight findings without upgrading compatibility."""
    if not isinstance(candidate, dict) or candidate.get("schema") != 1:
        raise ValueError("Invalid candidate preflight schema")
    status = candidate.get("status")
    if status not in ("preflight-incomplete", "preflight-needs-review") or candidate.get("compatibilityAssessment") != "incomplete":
        raise ValueError("Invalid candidate preflight status")
    digest = candidate.get("manifestSha256")
    if not isinstance(digest, str) or not re.fullmatch(r"[0-9a-f]{64}", digest):
        raise ValueError("Invalid candidate manifest hash")
    features = candidate.get("features")
    findings = candidate.get("featureFindings")
    alpha = candidate.get("textureAlpha")
    if not isinstance(features, list) or len(features) > 1024 or any(not isinstance(value, str) or len(value) > 512 for value in features):
        raise ValueError("Invalid candidate feature inventory")
    if not isinstance(findings, list) or len(findings) > 1024 or any(not isinstance(item, dict) or not isinstance(item.get("path"), str) or len(item["path"]) > 1024 or not isinstance(item.get("reason"), str) or len(item["reason"]) > 2048 for item in findings):
        raise ValueError("Invalid candidate findings")
    if not isinstance(alpha, dict) or len(alpha) > 32:
        raise ValueError("Invalid candidate alpha inventory")
    for name, counts in alpha.items():
        if not isinstance(name, str) or not TEXTURE_NAME.fullmatch(name) or not isinstance(counts, dict) or set(counts) != {"opaque", "transparent", "partial"}:
            raise ValueError("Invalid candidate alpha entry")
        if any(type(value) is not int or value < 0 or value > 2048 * 2048 for value in counts.values()) or not 0 < sum(counts.values()) <= 2048 * 2048:
            raise ValueError("Invalid candidate alpha counts")
    if status == "preflight-incomplete" and (findings or any(counts["transparent"] or counts["partial"] for counts in alpha.values())):
        raise ValueError("Candidate preflight status hides review findings")
    return {"status": status, "compatibilityAssessment": "incomplete", "manifestSha256": digest,
            "features": features, "featureFindings": findings, "textureAlpha": alpha}


def verify_candidate_preflight(path, candidate_files):
    """Bind the generated preflight to the exact retained candidate snapshot."""
    if path.is_symlink() or not path.is_file() or not 0 < path.stat().st_size <= MAX_XML_BYTES:
        raise ValueError("Candidate preflight report missing or oversized")
    with path.open("rb") as stream:
        data = stream.read(MAX_XML_BYTES + 1)
    if not 0 < len(data) <= MAX_XML_BYTES:
        raise ValueError("Candidate preflight report changed size")
    summary = candidate_summary(json.loads(data))
    if summary["manifestSha256"] != hashlib.sha256(candidate_files["manifest.json"]).hexdigest():
        raise ValueError("Candidate preflight manifest hash differs from retained snapshot")
    if set(summary["textureAlpha"]) != {name for name in candidate_files if TEXTURE_NAME.fullmatch(name)}:
        raise ValueError("Candidate preflight texture inventory differs from retained snapshot")
    return summary


def verify_world_clock_cases(lane):
    cases = lane.get("cases")
    if (not isinstance(cases, list) or len(cases) != 2
        or {case.get("name") for case in cases} != {"native-reset-early", "native-reset-late"}
        or any(case.get("status") != "passed" for case in cases)):
        raise ValueError("Both retained world clock traces must pass")


def verify_item_clock_case(lane):
    if lane.get("cases") != [{"name": "itemClockTrace()", "status": "passed"}]:
        raise ValueError("The retained GeoItem clock replay must pass")


def verify_item_feature_case(lane):
    if lane.get("cases") != [{"name": "itemFeatureMatchesCapturedClock", "status": "passed"}]:
        raise ValueError("The routed GeoItem feature replay must pass")


def verify_naturalist_flying_expressions(directory, jar):
    if hashlib.sha512(jar.read_bytes()).hexdigest() != NATURALIST_SHA512:
        raise ValueError("Naturalist expression jar differs from the pinned artifact")
    names = set()
    with zipfile.ZipFile(jar) as archive:
        prefix = "assets/naturalist/animations/"
        entries = [entry for entry in archive.infolist() if entry.filename.startswith(prefix)
                   and entry.filename.endswith(".rp_anim.json") and "/" not in entry.filename[len(prefix):]]
        if len(entries) != 28 or len({entry.filename for entry in entries}) != 28:
            raise ValueError("Naturalist animation inventory differs")
        other_variables = re.compile(r"\b(?:v\.|variable\.|(?:query|q)\.(?!anim_time\b))", re.IGNORECASE)
        animation_time = re.compile(r"\b(?:query|q)\.anim_time\b")
        state_query = re.compile(r"\b(?:q\.target_y_rotation|query\.(?:vertical_speed|life_time))\b")
        for entry in entries:
            if not 1 <= entry.file_size <= MAX_XML_BYTES:
                raise ValueError("Naturalist expression source is oversized")
            stack = [json.loads(archive.read(entry))]; visited = 0
            while stack:
                value = stack.pop(); visited += 1
                if visited > 200000:
                    raise ValueError("Naturalist expression source exceeds traversal budget")
                if isinstance(value, str) and (animation_time.search(value) and not other_variables.search(value) or state_query.search(value)):
                    names.add(value)
                elif isinstance(value, dict):
                    stack.extend(value.values())
                elif isinstance(value, list):
                    stack.extend(value)
    if len(names) != 354:
        raise ValueError("Naturalist animation-time expression inventory differs")
    default_this = {f"unset this: {name}" for name in names if re.search(r"\bthis\b", name)}
    if len(default_this) != 2:
        raise ValueError("Naturalist default-this expression inventory differs")
    names.update(default_this)
    files = list(directory.glob("TEST-*.xml"))
    if len(files) != 1 or not 0 < files[0].stat().st_size <= MAX_XML_BYTES:
        raise ValueError("Naturalist expression test results are missing or oversized")
    cases = ET.fromstring(files[0].read_bytes()).findall("testcase")
    if (len(cases) != 356 or {case.get("name") for case in cases} != names
        or any(case.get("classname") != "de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest" for case in cases)
        or any(any(case.find(tag) is not None for tag in ("failure", "error", "skipped")) for case in cases)):
        raise ValueError("Naturalist expression tests are incomplete or failed")
    return sha256(files[0])


def verify_naturalist_animation_corpus(directory, jar):
    if hashlib.sha512(jar.read_bytes()).hexdigest() != NATURALIST_SHA512:
        raise ValueError("Naturalist animation jar differs from the pinned artifact")
    with zipfile.ZipFile(jar) as archive:
        prefix = "assets/naturalist/animations/"
        entries = [entry for entry in archive.infolist() if entry.filename.startswith(prefix)
                   and entry.filename.endswith(".rp_anim.json") and "/" not in entry.filename[len(prefix):]]
        names = [entry.filename[len(prefix):] for entry in entries]
        if len(names) != 28 or len(set(names)) != 28 or any(not 1 <= entry.file_size <= MAX_XML_BYTES for entry in entries):
            raise ValueError("Naturalist animation corpus inventory differs")
    files = list(directory.glob("TEST-*.xml"))
    if len(files) != 1 or not 0 < files[0].stat().st_size <= MAX_XML_BYTES:
        raise ValueError("Naturalist animation corpus test results are missing or oversized")
    cases = ET.fromstring(files[0].read_bytes()).findall("testcase")
    if (len(cases) != 28 or {case.get("name") for case in cases} != set(names)
        or any(case.get("classname") != "de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamAnimationTest" for case in cases)
        or any(any(case.find(tag) is not None for tag in ("failure", "error", "skipped")) for case in cases)):
        raise ValueError("Naturalist animation corpus tests are incomplete or failed")
    return sha256(files[0])


def verify_naturalist_corpus(directory, jar):
    if hashlib.sha512(jar.read_bytes()).hexdigest() != NATURALIST_SHA512:
        raise ValueError("Naturalist corpus jar differs from the pinned artifact")
    data = json.loads((directory / "report.json").read_text())
    if (data.get("schema") != 1 or data.get("naturalistSha512") != NATURALIST_SHA512
        or data.get("selectedSourcesStable") is not True or data.get("selectedSourceHashes") != selected_source_hashes()
        or data.get("corpusScriptSha256") != sha256(ROOT / "dev/gecko-naturalist-geometry-corpus.py")):
        raise ValueError("Naturalist corpus provenance differs or changed")
    expected_cases = {name + "()" for name in (
        "candidateRenderedCubePositions", "candidateRenderedCubeUvs", "candidateRenderedCubeNormals", "candidateRenderedCubeWinding",
        "candidateHierarchyNeutralPositions", "candidateHierarchyNeutralUvs", "candidateHierarchyNeutralNormals", "candidateHierarchyNeutralOrder",
        "candidateBakedPositions", "candidateFacingPositions", "candidateFacingUvs")}
    rows = data.get("models")
    if not isinstance(rows, list) or len(rows) != 29:
        raise ValueError("Naturalist corpus must include 29 entity models")
    index = directory / "index.html"
    if data.get("indexSha256") != sha256(index):
        raise ValueError("Naturalist corpus index changed")
    with zipfile.ZipFile(jar) as archive:
        entries = {item.filename: item for item in archive.infolist() if item.filename.startswith("assets/naturalist/geo/entity/") and item.filename.endswith(".geo.json")}
        if len(entries) != 29 or {row.get("entry") for row in rows if isinstance(row, dict)} != set(entries):
            raise ValueError("Naturalist corpus inventory differs from the pinned jar")
        for row in rows:
            entry = row["entry"]
            name = Path(entry).name.removesuffix(".geo.json")
            if re.fullmatch(r"[a-z0-9_]+", name) is None or row.get("name") != name:
                raise ValueError("Invalid Naturalist corpus model name")
            if not 1 <= entries[entry].file_size <= MAX_XML_BYTES:
                raise ValueError(f"Invalid Naturalist geometry size: {name}")
            original = archive.read(entries[entry])
            model = directory / name
            if (row.get("status") != "passed" or row.get("exitCode") != 0 or row.get("tests") != 11
                or row.get("sha256") != hashlib.sha256(original).hexdigest() or (model / "fixture.geo.json").read_bytes() != original):
                raise ValueError(f"Naturalist corpus model failed or changed: {name}")
            junit = model / "junit.xml"
            if row.get("junitSha256") != sha256(junit) or junit.stat().st_size > MAX_XML_BYTES:
                raise ValueError(f"Naturalist corpus test result changed: {name}")
            cases = ET.fromstring(junit.read_bytes()).findall("testcase")
            if (len(cases) != 11 or {case.get("name") for case in cases} != expected_cases
                or any(case.get("classname") != "de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoBakedGeometryReferenceTest" for case in cases)
                or any(any(case.find(tag) is not None for tag in ("failure", "error", "skipped")) for case in cases)):
                raise ValueError(f"Naturalist corpus tests are incomplete: {name}")
    return rows


def naturalist_corpus_lane(output, jar, references):
    lane = {"task": "naturalistGeometryCorpus", "label": "Naturalist: 29 entity geometry models against GeckoLib",
            "status": "failed", "tests": 0, "failures": 1, "skipped": 0, "failureDetails": [], "cases": []}
    directory = output / "naturalist-corpus"
    try:
        command = [sys.executable, str(ROOT / "dev/gecko-naturalist-geometry-corpus.py"), "--naturalist-jar", str(jar), "--output", str(directory), "--"]
        command += [f"-P{name}={path}" for name, path in references.items()]
        with (output / "naturalist-corpus.log").open("x") as log:
            run = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, timeout=1800, check=False)
        if run.returncode:
            raise ValueError(f"Naturalist corpus failed (exit {run.returncode}); see naturalist-corpus.log")
        rows = verify_naturalist_corpus(directory, jar)
        lane.update(status="passed", tests=319, failures=0,
                    cases=[{"name": row["name"], "status": "passed"} for row in rows])
    except (OSError, ValueError, TypeError, KeyError, ET.ParseError, zipfile.BadZipFile, subprocess.TimeoutExpired) as error:
        lane["failureDetails"].append({"test": "Naturalist corpus integrity", "message": str(error)[:1000]})
    return lane


def scale_normal_stream_lane(normal_report):
    """Gate the production packing and shader stream against captured normals."""
    packed = normal_report['gpu']['packedLight']
    stream = packed['nativeStreamComparison']
    expected = {'positive scale': 540, 'zero scale': 144, 'reflected scale': 132}
    histories = stream.get('histories')
    if (stream.get('tolerance') != .00001 or packed.get('faces') != 816 or packed.get('nativeStreamShaderFaces') != 816
        or not isinstance(histories, dict) or set(histories) != set(expected)):
        raise ValueError('Normal stream inventory differs')
    for name, count in expected.items():
        item = histories[name]
        if (type(item.get('faces')) is not int or item['faces'] != count or type(item.get('maxDifference')) not in (int, float)
            or not math.isfinite(item['maxDifference']) or not 0 <= item['maxDifference'] <= .00001):
            raise ValueError(f'Normal stream {name} evidence differs')
    return {'task': 'geckoScaleNormalStream', 'label': 'Gecko normal stream: synthetic scale histories',
            'status': 'passed', 'tests': 816, 'failures': 0, 'skipped': 0,
            'reason': 'Production packing and shader stream under synthetic light; not a live draw or framebuffer parity',
            'failureDetails': [], 'cases': [{'name': name, 'status': 'passed', 'message': str(histories[name])} for name in expected]}


def scale_production_shading_lane(normal_report):
    """Gate production shade for the verified positive-determinant histories."""
    comparison = normal_report['gpu']['packedLight']['productionComparison']
    positive = comparison['eligible']
    if (comparison.get('tolerance') != .005 or type(positive.get('faces')) is not int or positive['faces'] != 552
        or type(positive.get('outsideTolerance')) is not int or not 0 <= positive['outsideTolerance'] <= positive['faces']):
        raise ValueError('Reconstructable production shading inventory differs')
    failures = positive['outsideTolerance']
    message = f"{failures} of {positive['faces']} face samples exceed 0.005; see scale-normal-review/index.html"
    return {'task':'geckoScaleProductionShadeComparison', 'label':'Production skeletal shade: positive-determinant synthetic comparison',
            'status':'failed' if failures else 'passed', 'tests':positive['faces'], 'failures':failures, 'skipped':0,
            'reason':'Synthetic common basis; not live-world or framebuffer parity; zero and odd-determinant scale operations are diagnostic only',
            'failureDetails':[{'test':'Production shade differs from reference','message':message}] if failures else [], 'cases':[]}


def render_report(report, has_render, has_candidate, has_candidate_render=False):
    esc = lambda value: html.escape(str(value), quote=True)
    rows = []
    details = []
    for lane in report["lanes"]:
        rows.append("<tr>" + "".join(f"<td>{esc(value)}</td>" for value in (
            lane["label"], lane["status"], lane["tests"], lane["failures"], lane["skipped"],
            lane.get("reason", ""))) + "</tr>")
        for failure in lane["failureDetails"]:
            details.append(f"<li><strong>{esc(lane['label'])}: {esc(failure['test'])}</strong><pre>{esc(failure['message'])}</pre></li>")
    areas = "".join(f"<li><strong>{esc(area['area'])} ({esc(area['status'])})</strong>: {esc(area['remaining'])}</li>" for area in report["unassessedAreas"])
    candidate_cases = "".join(
        f"<li>{esc(lane['label'])} — {esc(case['name'])}: {esc(case['status'])} {esc(case.get('reason', ''))}</li>"
        for lane in report["lanes"] if lane["task"] in CANDIDATE_LANES for case in lane["cases"]
    )
    candidate = report.get("candidateAssessment", {})
    candidate_findings = "".join(f"<li><strong>{esc(item['path'])}</strong>: {esc(item['reason'])}</li>" for item in candidate.get("featureFindings", []))
    candidate_alpha = "".join(f"<li>{esc(name)}: {esc(counts['opaque'])} opaque, {esc(counts['transparent'])} transparent, {esc(counts['partial'])} partial-alpha pixels</li>" for name, counts in candidate.get("textureAlpha", {}).items())
    links = ['<a href="report.json">Machine report</a>', '<a href="gradle.log">Gradle log</a>']
    if has_render:
        links.append('<a href="render/face-ladder/index.html">Synthetic fixture comparison</a>')
    if report.get("automaticGlowControlSha256"):
        links.append('<a href="render/automatic-glow/index.html">Automatic glow depth control</a>')
    if report.get("cutoutComparisonManifestSha256"):
        links.append('<a href="render/cutout/index.html">Cutout alpha GPU comparison</a>')
    if report.get("naturalistAudit", {}).get("status") == "partial":
        links.append('<a href="naturalist-renderer-bytecode.txt">Naturalist renderer bytecode</a>')
        links.append('<a href="naturalist-firefly/glow.png">Naturalist firefly glow texture</a>')
    if report.get("naturalistCorpusAvailable"):
        links.append('<a href="naturalist-corpus/index.html">Naturalist geometry corpus evidence</a>')
    if report.get("naturalistReferenceVerticesSha256"):
        links.append('<a href="naturalist-render/index.html">Naturalist firefly paired views</a>')
    if report.get("naturalistAlligatorReferenceVerticesSha256"):
        links.append('<a href="naturalist-alligator-render/index.html">Naturalist alligator paired views</a>')
    if report.get("naturalistAlligatorGlowReferenceSha256"):
        links.append('<a href="naturalist-alligator-glow/index.html">Naturalist alligator upstream glow-mask textures</a>')
    if has_candidate_render:
        links.append('<a href="candidate-render/index.html">Candidate native shader views</a>')
    if has_candidate:
        candidate = report.get("candidateAssessment", {})
        label = esc(candidate.get("status", "unavailable"))
        links.append(f'<a href="candidate.json">Candidate preflight: {label}</a>')
        links.append('<a href="candidate-export/manifest.json">Candidate snapshot</a>')
    if report.get("scaleLadderNative"):
        links.append('<a href="scale-ladder-review.html">Scale ladder native views and reference status</a>')
    if report.get("scaleLadderPaired"):
        links.append('<a href="scale-ladder-paired/index.html">Scale ladder partial paired diagnostic</a>')
    if report.get("scaleLadderGeometry"):
        links.append('<a href="scale-ladder-geometry/index.html">Scale ladder all-pose unshaded geometry diagnostic</a>')
        links.append('<a href="scale-ladder-geometry/light-review.html">Scale ladder controlled lighting results</a>')
    if report.get("scaleLadderReference"):
        links.append('<a href="scale-ladder-reference-vertices.json">Scale ladder GeckoLib vertex capture</a>')
    if report.get("scaleNormalHistory"):
        links.append('<a href="scale-normal-review/index.html">Experimental scale normal GPU audit</a>')
    if report.get("normalScaleRange"):
        links.append('<a href="normal-scale-range-review/index.html">Normal scale packed-byte range</a>')
    if report.get("minecraftFramebuffer", {}).get("reportAvailable"):
        links.append('<a href="minecraft-framebuffer/index.html">Minecraft GUI framebuffer comparisons</a>')
    if report.get("minecraftLadder", {}).get("reportAvailable"):
        links.append('<a href="minecraft-ladder/index.html">Minecraft geometry ladder comparisons</a>')
    if report.get("minecraftScaleLadder", {}).get("reportAvailable"):
        links.append('<a href="minecraft-scale-ladder/index.html">Minecraft scale ladder comparisons</a>')
    if report.get("minecraftScaleMagnified", {}).get("reportAvailable"):
        links.append('<a href="minecraft-scale-magnified-review/index.html">Magnified scale diagnostic</a>')
    if report.get("minecraftWorld", {}).get("reportAvailable"):
        links.append('<a href="minecraft-world/index.html">Minecraft world entity probe</a>')
    if report.get("minecraftWorld", {}).get("poseParityAvailable"):
        links.append('<a href="minecraft-world/pose-parity.json">Minecraft world pose parity evidence</a>')
    if report.get("minecraftWorld", {}).get("featureParityAvailable"):
        links.append('<a href="minecraft-world/feature-parity.json">Minecraft world entity feature evidence</a>')
    if report.get("minecraftWorld", {}).get("paletteAuditAvailable"):
        links.append('<a href="minecraft-world/local-palette-audit.json">Local block palette coverage audit</a>')
    if report.get("minecraftWorld", {}).get("blockFacingParityAvailable"):
        links.append('<a href="minecraft-world/block-facing-parity.json">Minecraft block facing comparison</a>')
    if report.get("minecraftWorld", {}).get("blockLightReviewAvailable"):
        links.append('<a href="minecraft-world/block-light-review.html">Minecraft and Minosoft block lighting review</a>')
    if report.get("minecraftWorld", {}).get("blockLightReferenceAvailable"):
        links.append('<a href="minecraft-world/block-light-reference.json">Minecraft block lighting diagnostic</a>')
    if report.get("minecraftRainFog", {}).get("reportAvailable"):
        links.append('<a href="minecraft-rain-fog/index.html">Minecraft rainy fog reference</a>')
    if report.get("entityFacing", {}).get("reportAvailable"):
        links.append('<a href="entity-facing/index.html">Live entity facing review</a>')
    if report.get("minecraftCandidate", {}).get("reportAvailable"):
        links.append('<a href="minecraft-candidate/index.html">Minecraft candidate reference review</a>')
    return f'''<!doctype html><html lang="en"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>Gecko acceptance</title>
<style>body{{font:16px system-ui;background:#1b2028;color:#f2f2f2;margin:2rem}}a{{color:#a8d4ff}}table{{border-collapse:collapse;width:100%}}td,th{{text-align:left;border-bottom:1px solid #65707f;padding:.5rem}}pre{{white-space:pre-wrap;overflow-wrap:anywhere;background:#292f39;padding:.75rem}}li{{margin:.4rem 0}}</style>
<h1>Gecko acceptance: {esc(report['status'])}</h1>
<p>Compatibility assessment: {esc(report['compatibilityAssessment'])}. A green lane covers only its stated checks.</p>
<p>{' · '.join(links)}</p>
<table><thead><tr><th>Lane</th><th>Status</th><th>Tests</th><th>Failed</th><th>Skipped</th><th>Note</th></tr></thead><tbody>{''.join(rows)}</tbody></table>
<h2>Candidate material inventory</h2><ul>{candidate_alpha or '<li>No candidate texture inventory recorded.</li>'}</ul>
<h2>Candidate findings</h2><ul>{candidate_findings or '<li>No candidate findings recorded.</li>'}</ul>
<h2>Real-mod renderer audit</h2><ul>{''.join(f'<li>{esc(item)}</li>' for item in report.get('naturalistAudit', {}).get('findings', [])) or '<li>Naturalist jar not supplied; real-mod renderer audit not assessed.</li>'}</ul>
<h2>Candidate lanes and their regression checks</h2><ul>{candidate_cases or '<li>No candidate checks recorded.</li>'}</ul>
<h2>Observed failures</h2><ul>{''.join(details) or '<li>None recorded in fresh reports.</li>'}</ul>
<h2>Acceptance areas still open</h2><ul>{areas}</ul></html>'''


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True, help="New report directory")
    parser.add_argument("--candidate", type=Path, help="Optional Content Forge export directory")
    parser.add_argument("--geckoNaturalistJar", type=Path, help="Optional pinned Naturalist 5.0.0-pre.4 Fabric jar for renderer audit")
    parser.add_argument("--entityFacingRuns", type=Path, nargs=4, metavar=("YAW_0", "YAW_90", "YAW_180", "YAW_270"), help="Revalidate four retained live entity-facing runs")
    for name, label in REFERENCES.items():
        parser.add_argument("--" + name, type=Path, required=True, help=label)
    parser.add_argument("--minecraftClientJava", type=Path, help="Enable the isolated Minecraft GUI framebuffer lane using this Java executable")
    parser.add_argument("--minecraftGradleJavaHome", type=Path, help="Java home for the Minecraft reference build; Minosoft builds use JAVA_HOME")
    args = parser.parse_args(argv)
    output = args.output.resolve()
    references = {name: getattr(args, name).resolve() for name in REFERENCES}
    try:
        if args.minecraftClientJava:
            client_java = args.minecraftClientJava.resolve(strict=True)
            java_home = (args.minecraftGradleJavaHome or Path(os.environ.get("JAVA_HOME", ""))).resolve(strict=True)
            native_java_home = Path(os.environ.get("JAVA_HOME") or str(java_home)).resolve(strict=True)
            if not client_java.is_file() or not os.access(client_java, os.X_OK) or not (java_home / "bin/java").is_file():
                raise ValueError("Minecraft framebuffer lane requires executable client Java and a Gradle Java home")
            if not (native_java_home / "bin/java").is_file():
                raise ValueError("Minosoft build requires JAVA_HOME to identify a Java home")
        elif args.minecraftGradleJavaHome:
            raise ValueError("--minecraftGradleJavaHome requires --minecraftClientJava")
        ref_info = {name: {"name": path.name, "sha256": sha256(path)} for name, path in references.items()}
        coverage = read_coverage(COVERAGE_LEDGER)
        source_before = selected_source_hashes()
        candidate_files = candidate_snapshot(args.candidate.resolve()) if args.candidate else None
        naturalist_files = naturalist_geometry_snapshot(args.geckoNaturalistJar.resolve()) if args.geckoNaturalistJar else None
        alligator_files = naturalist_geometry_snapshot(args.geckoNaturalistJar.resolve(), "alligator") if args.geckoNaturalistJar else None
        output.mkdir(parents=False, exist_ok=False)
        extract_scale_normal_light(references['geckoMinecraftJar'], output / 'scale-normal-light.glsl')
        if naturalist_files is not None:
            destination = output / "naturalist-firefly"
            destination.mkdir()
            for name, data in naturalist_files.items():
                (destination / name).parent.mkdir(parents=True, exist_ok=True)
                (destination / name).write_bytes(data)
        if alligator_files is not None:
            destination = output / "naturalist-alligator"
            destination.mkdir()
            for name, data in alligator_files.items():
                (destination / name).parent.mkdir(parents=True, exist_ok=True)
                (destination / name).write_bytes(data)
        if candidate_files is not None:
            for name, data in candidate_files.items():
                destination = output / "candidate-export" / name
                destination.parent.mkdir(parents=True, exist_ok=True)
                with destination.open("xb") as stream:
                    stream.write(data)
    except (OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
        parser.error(str(error))
    results = output / "junit"
    vertices = output / "reference-vertices.json"
    render = output / "render"
    candidate_report = output / "candidate.json"
    candidate_vertices = output / "candidate-reference-vertices.json"
    command = [str(ROOT / "gradlew"), "--no-watch-fs", "--continue"]
    command += [":" + name for name in LANES if (name not in CANDIDATE_LANES or args.candidate) and (name not in NATURALIST_LANES or args.geckoNaturalistJar)]
    command += [f"-P{name}={path}" for name, path in references.items()]
    command += [f"-PgeckoResultsDir={results}", f"-PgeckoReferenceOutput={vertices}",
                f"-PgeckoReferenceVertices={vertices}", f"-PgeckoRenderOutput={render}",
                f"-PgeckoScaleReferenceOutput={output / 'scale-ladder-reference-vertices.json'}",
                f"-PgeckoScaleCubeAuditOutput={output / 'scale-cube-stages.json'}",
                f"-PgeckoScaleNormalReference={output / 'scale-ladder-reference-vertices.json'}",
                f"-PgeckoScaleNormalStages={output / 'scale-cube-stages.json'}",
                f"-PgeckoScaleNormalLight={output / 'scale-normal-light.glsl'}",
                f"-PgeckoScaleNormalOutput={output / 'scale-normal-gpu.json'}",
                f"-PgeckoNormalScaleRangeOutput={output / 'normal-scale-range.json'}",
                f"-PgeckoNormalScaleRange={output / 'normal-scale-range.json'}",
                f"-PgeckoScaleRenderOutput={output / 'scale-ladder-native'}",
                f"-PgeckoScalePairedOutput={output / 'scale-ladder-paired'}"]
    command.append(f"-PgeckoScaleGeometryOutput={output / 'scale-ladder-geometry'}")
    if naturalist_files is not None:
        command += [f"-PgeckoNaturalistJar={args.geckoNaturalistJar.resolve()}"]
        command += [f"-PgeckoNaturalistGeometry={output / 'naturalist-firefly'}"]
        command += [f"-PgeckoNaturalistAlligatorGeometry={output / 'naturalist-alligator'}"]
        command += [f"-PgeckoNaturalistAlligatorVertices={output / 'naturalist-alligator-reference-vertices.json'}", f"-PgeckoNaturalistAlligatorRenderOutput={output / 'naturalist-alligator-render'}"]
        command += [f"-PgeckoNaturalistAlligatorGlowOutput={output / 'naturalist-alligator-glow'}"]
        command += [f"-PgeckoNaturalistVertices={output / 'naturalist-reference-vertices.json'}", f"-PgeckoNaturalistRenderOutput={output / 'naturalist-render'}"]
    if args.candidate:
        command += [f"-PgeckoCandidate={output / 'candidate-export'}", f"-PgeckoReport={candidate_report}", f"-PgeckoCandidateRenderOutput={output / 'candidate-render'}", f"-PgeckoCandidateVertices={candidate_vertices}"]
    try:
        with (output / "gradle.log").open("x", encoding="utf-8") as log:
            returncode = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT, check=False).returncode
    except OSError as error:
        returncode = 127
        (output / "gradle-error.txt").write_text(str(error) + "\n", encoding="utf-8")
    report = build_report(results, args.candidate is not None, returncode, coverage, naturalist_files is not None)
    for task in ("geckoWorldClockReferenceTest", "geckoWorldDeltaClockControlTest"):
        clock_lane = next(lane for lane in report["lanes"] if lane["task"] == task)
        if clock_lane["status"] == "passed":
            try:
                verify_world_clock_cases(clock_lane)
            except (ValueError, TypeError, AttributeError) as error:
                clock_lane.update(status="failed", failures=1)
                clock_lane["failureDetails"].append({"test": "World clock inventory", "message": str(error)[:1000]})
                report["status"] = "failed"
    scale_lane = next(lane for lane in report["lanes"] if lane["task"] == "geckoScaleLadderReferenceCaptureTest")
    if scale_lane["status"] == "passed":
        try:
            report["scaleLadderReference"] = verify_scale_ladder_reference(output / "scale-ladder-reference-vertices.json", ROOT / FIXTURE_ROOT / "blockbench-gecko-scale-ladder")
        except (OSError, ValueError, TypeError, KeyError, json.JSONDecodeError) as error:
            scale_lane.update(status="failed", failures=1)
            scale_lane["failureDetails"].append({"test": "Scale ladder reference integrity", "message": str(error)[:1000]})
            report["status"] = "failed"
    scale_normal = next(lane for lane in report["lanes"] if lane["task"] == "geckoScaleNormalHistoryGpuTest")
    scale_normal['reason'] = 'Experimental positive-determinant scale GPU diagnostic; zero and odd-determinant scale operations are unassessed'
    if scale_normal['status'] == 'passed':
        try:
            if scale_lane['status'] != 'passed': raise ValueError('Scale ladder reference capture was not verified')
            script = ROOT / 'acceptance/geckolib-reference-client/scale_normal_history_audit.py'
            sys.path.insert(0, str(script.parent))
            try:
                spec = importlib.util.spec_from_file_location('gecko_scale_normal_history_audit', script)
                module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
            finally:
                sys.path.pop(0)
            capture_xml = results / 'geckoScaleLadderReferenceCaptureTest/TEST-de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.xml'
            gpu_xml = results / 'geckoScaleNormalHistoryGpuTest/TEST-de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoScaleNormalHistoryGpuTest.xml'
            normal_report = module.audit(output / 'scale-cube-stages.json', output / 'scale-ladder-reference-vertices.json', capture_xml,
                                         output / 'scale-normal-gpu.json', gpu_xml, output / 'scale-normal-light.glsl',
                                         output / 'scale-ladder-geometry/manifest.json', results / 'geckoScaleLadderGeometryDiagnosticTest/TEST-de.bixilon.minosoft.gui.rendering.skeletal.gecko.GeckoCandidateRenderTest.xml')
            review = output / 'scale-normal-review'; review.mkdir()
            (review / 'manifest.json').write_text(json.dumps(normal_report, indent=2) + '\n', encoding='utf-8')
            (review / 'index.html').write_text(module.page(normal_report), encoding='utf-8')
            report['scaleNormalHistory'] = {'gpu': normal_report['gpu'], 'reviewSha256': sha256(review / 'index.html'),
                                            'manifestSha256': sha256(review / 'manifest.json'), 'scope': normal_report['scope']}
            production_lane = scale_production_shading_lane(normal_report)
            report['lanes'].append(production_lane)
            if production_lane['status'] == 'failed': report['status'] = 'failed'
            report['lanes'].append(scale_normal_stream_lane(normal_report))
        except (OSError, ValueError, TypeError, KeyError, AttributeError, json.JSONDecodeError, ET.ParseError) as error:
            scale_normal.update(status='failed', failures=1)
            scale_normal['failureDetails'].append({'test':'Scale normal GPU audit integrity','message':str(error)[:1000]})
            report['status'] = 'failed'
    range_lane = next(lane for lane in report["lanes"] if lane["task"] == "geckoNormalScaleRangeReferenceTest")
    if range_lane['status'] in ('passed','failed'):
        try:
            script = ROOT / 'acceptance/geckolib-reference-client/scale_normal_range_audit.py'
            spec = importlib.util.spec_from_file_location('gecko_scale_normal_range_audit', script)
            module = importlib.util.module_from_spec(spec); spec.loader.exec_module(module)
            junit = results / 'geckoNormalScaleRangeReferenceTest/TEST-de.bixilon.minosoft.assets.model.skeletal.gecko.GeckoUpstreamControllerTest.xml'
            range_report = module.audit(output / 'normal-scale-range.json', junit)
            if range_report['status'] != range_lane['status']: raise ValueError('Normal scale range lane verdict differs')
            if scale_normal['status']=='passed':
                range_report['productionGpu'] = module.verify_gpu(range_report, output / 'normal-scale-range.json', output / 'scale-normal-gpu.json')
            review = output / 'normal-scale-range-review'; review.mkdir()
            (review / 'manifest.json').write_text(json.dumps(range_report, indent=2) + '\n', encoding='utf-8')
            (review / 'index.html').write_text(module.page(range_report), encoding='utf-8')
            report['normalScaleRange'] = {'status':range_report['status'],'inputs':range_report['inputs'],
                'packedDifferences':range_report['packedDifferences'],'maxRelativeError':range_report['maxRelativeError'],
                'productionGpu':range_report.get('productionGpu'),
                'reviewSha256':sha256(review / 'index.html'),'manifestSha256':sha256(review / 'manifest.json')}
        except (OSError, ValueError, TypeError, KeyError, AttributeError, json.JSONDecodeError, ET.ParseError) as error:
            range_lane.update(status='failed', failures=max(1,range_lane.get('failures',0)))
            range_lane['failureDetails'].append({'test':'Normal scale range integrity','message':str(error)[:1000]})
            report['status']='failed'
    scale_render = next(lane for lane in report["lanes"] if lane["task"] == "geckoScaleLadderRenderTest")
    scale_paired = next(lane for lane in report["lanes"] if lane["task"] == "geckoScaleLadderPairedDiagnosticTest")
    scale_geometry = next(lane for lane in report["lanes"] if lane["task"] == "geckoScaleLadderGeometryDiagnosticTest")
    if scale_geometry["status"] == "passed":
        try:
            if scale_lane["status"] != "passed": raise ValueError("Scale ladder reference capture was not verified")
            report["scaleLadderGeometry"] = verify_scale_ladder_paired(output / "scale-ladder-geometry", ROOT / FIXTURE_ROOT / "blockbench-gecko-scale-ladder", output / "scale-ladder-reference-vertices.json", geometry_only=True)
            light_review = output / "scale-ladder-geometry/light-review.html"
            light_review.write_text(render_scale_light_review(json.loads((output / "scale-ladder-geometry/manifest.json").read_text()), report["scaleLadderGeometry"]["lightProbe"]), encoding="utf-8")
            report["scaleLadderGeometry"]["lightReviewSha256"] = sha256(light_review)
        except (OSError, ValueError, TypeError, KeyError, json.JSONDecodeError) as error:
            scale_geometry.update(status="failed", failures=1)
            scale_geometry["failureDetails"].append({"test": "Scale ladder geometry diagnostic integrity", "message": str(error)[:1000]})
            report["status"] = "failed"
    if scale_paired["status"] == "passed":
        try:
            if scale_lane["status"] != "passed": raise ValueError("Scale ladder reference capture was not verified")
            report["scaleLadderPaired"] = verify_scale_ladder_paired(output / "scale-ladder-paired", ROOT / FIXTURE_ROOT / "blockbench-gecko-scale-ladder", output / "scale-ladder-reference-vertices.json")
        except (OSError, ValueError, TypeError, KeyError, json.JSONDecodeError) as error:
            scale_paired.update(status="failed", failures=1)
            scale_paired["failureDetails"].append({"test": "Scale ladder paired diagnostic integrity", "message": str(error)[:1000]})
            report["status"] = "failed"
    if scale_render["status"] == "passed":
        try:
            if scale_lane["status"] != "passed": raise ValueError("Scale ladder reference capture was not verified")
            report["scaleLadderNative"] = verify_scale_ladder_native(output / "scale-ladder-native", ROOT / FIXTURE_ROOT / "blockbench-gecko-scale-ladder", output / "scale-ladder-reference-vertices.json")
            scale_review = output / "scale-ladder-review.html"
            scale_review.write_text(render_scale_ladder_reference_review(json.loads((output / "scale-ladder-reference-vertices.json").read_text()), json.loads((output / "scale-ladder-native/manifest.json").read_text())), encoding="utf-8")
            report["scaleLadderNative"]["reviewSha256"] = sha256(scale_review)
        except (OSError, ValueError, TypeError, KeyError, json.JSONDecodeError) as error:
            scale_render.update(status="failed", failures=1)
            scale_render["failureDetails"].append({"test": "Scale ladder native capture integrity", "message": str(error)[:1000]})
            report["status"] = "failed"
    item_lane = next(lane for lane in report["lanes"] if lane["task"] == "geckoItemClockReferenceTest")
    if item_lane["status"] == "passed":
        try:
            verify_item_clock_case(item_lane)
        except (ValueError, TypeError, AttributeError) as error:
            item_lane.update(status="failed", failures=1)
            item_lane["failureDetails"].append({"test": "Item clock inventory", "message": str(error)[:1000]})
            report["status"] = "failed"
    feature_lane = next(lane for lane in report["lanes"] if lane["task"] == "geckoItemFeatureParityTest")
    if feature_lane["status"] == "passed":
        try:
            verify_item_feature_case(feature_lane)
        except (ValueError, TypeError, AttributeError) as error:
            feature_lane.update(status="failed", failures=1)
            feature_lane["failureDetails"].append({"test": "Item feature inventory", "message": str(error)[:1000]})
            report["status"] = "failed"
    if naturalist_files is not None:
        flying = next(lane for lane in report["lanes"] if lane["task"] == "geckoNaturalistExpressionsReferenceTest")
        if flying["status"] == "passed":
            try:
                report["naturalistFlyingExpressionsJUnitSha256"] = verify_naturalist_flying_expressions(results / "geckoNaturalistExpressionsReferenceTest", args.geckoNaturalistJar.resolve())
            except (OSError, ValueError, TypeError, KeyError, ET.ParseError, zipfile.BadZipFile) as error:
                flying.update(status="failed", failures=1)
                flying["failureDetails"].append({"test": "Naturalist expression inventory", "message": str(error)[:1000]})
                report["status"] = "failed"
        corpus_animation = next(lane for lane in report["lanes"] if lane["task"] == "geckoNaturalistAnimationCorpusTest")
        if corpus_animation["status"] == "passed":
            try:
                report["naturalistAnimationCorpusJUnitSha256"] = verify_naturalist_animation_corpus(results / "geckoNaturalistAnimationCorpusTest", args.geckoNaturalistJar.resolve())
            except (OSError, ValueError, TypeError, ET.ParseError, zipfile.BadZipFile) as error:
                corpus_animation.update(status="failed", failures=1)
                corpus_animation["failureDetails"].append({"test": "Animation corpus integrity", "message": str(error)[:1000]})
                report["status"] = "failed"
        report["naturalistGeometrySnapshotHashes"] = {name: hashlib.sha256(data).hexdigest() for name, data in naturalist_files.items()}
        try:
            stable = all((output / "naturalist-firefly" / name).read_bytes() == data for name, data in naturalist_files.items())
        except OSError:
            stable = False
        report["naturalistGeometrySnapshotStable"] = stable
        if not stable:
            report["status"] = "failed"
        report["naturalistAlligatorSnapshotHashes"] = {name: hashlib.sha256(data).hexdigest() for name, data in alligator_files.items()}
        try:
            alligator_stable = all((output / "naturalist-alligator" / name).read_bytes() == data for name, data in alligator_files.items())
        except OSError:
            alligator_stable = False
        report["naturalistAlligatorSnapshotStable"] = alligator_stable
        if not alligator_stable:
            report["status"] = "failed"
        glow_lane = next(lane for lane in report["lanes"] if lane["task"] == "geckoNaturalistAlligatorGlowReferenceTest")
        if glow_lane["status"] == "passed":
            try:
                report["naturalistAlligatorGlowReferenceSha256"] = verify_glow_reference(output, alligator_files)
            except (OSError, ValueError, TypeError, KeyError, json.JSONDecodeError) as error:
                report["status"] = "failed"
                report["naturalistAlligatorGlowReferenceIntegrityError"] = str(error)[:1000]
        alligator_capture = next(lane for lane in report["lanes"] if lane["task"] == "geckoNaturalistAlligatorCaptureTest")
        alligator_render = next(lane for lane in report["lanes"] if lane["task"] == "geckoNaturalistAlligatorRenderTest")
        if alligator_capture["status"] == "passed" and alligator_render["status"] == "passed":
            try:
                report["naturalistAlligatorReferenceVerticesSha256"] = verify_candidate_reference(output, "naturalist-alligator-reference-vertices.json", "naturalist-alligator-render", require_cpu_local=True, require_glow=True)
            except (OSError, ValueError, TypeError, json.JSONDecodeError) as error:
                report["status"] = "failed"
                report["naturalistAlligatorReferenceIntegrityError"] = str(error)[:1000]
        naturalist_capture = next(lane for lane in report["lanes"] if lane["task"] == "geckoNaturalistCaptureTest")
        naturalist_render = next(lane for lane in report["lanes"] if lane["task"] == "geckoNaturalistRenderTest")
        if naturalist_capture["status"] == "passed" and naturalist_render["status"] == "passed":
            try:
                report["naturalistReferenceVerticesSha256"] = verify_candidate_reference(output, "naturalist-reference-vertices.json", "naturalist-render", require_cpu_local=True)
                report["naturalistEntityStream"] = verify_naturalist_entity_stream(output/"naturalist-render")
            except (OSError, ValueError, TypeError, json.JSONDecodeError) as error:
                report["status"] = "failed"
                report["naturalistReferenceIntegrityError"] = str(error)[:1000]
    if args.geckoNaturalistJar:
        try:
            report["naturalistAudit"] = audit_naturalist(args.geckoNaturalistJar.resolve(), output)
        except (OSError, ValueError, subprocess.TimeoutExpired) as error:
            report["status"] = "failed"
            report["naturalistAudit"] = {"status": "failed", "findings": [str(error)[:1000]]}
        corpus_lane = naturalist_corpus_lane(output, args.geckoNaturalistJar.resolve(), references)
        report["lanes"].append(corpus_lane)
        report["naturalistCorpusAvailable"] = (output / "naturalist-corpus/index.html").is_file()
        if corpus_lane["status"] != "passed":
            report["status"] = "failed"
    else:
        report["lanes"].append({"task": "naturalistGeometryCorpus", "label": "Naturalist: 29 entity geometry models against GeckoLib",
                                "status": "not_run", "tests": 0, "failures": 0, "skipped": 0,
                                "reason": "No pinned Naturalist jar supplied", "failureDetails": [], "cases": []})
    render_lane = next(lane for lane in report["lanes"] if lane["task"] == "geckoRenderTest")
    if render_lane["status"] == "passed":
        try:
            report["cutoutComparisonManifestSha256"] = verify_cutout_comparison(output)
            report["automaticGlowControlSha256"] = verify_glow_control(output)
        except (OSError, ValueError, TypeError, json.JSONDecodeError) as error:
            report["status"] = "failed"
            report["cutoutComparisonIntegrityError"] = str(error)[:1000]
    candidate_capture = next(lane for lane in report["lanes"] if lane["task"] == "geckoCandidateCaptureTest")
    candidate_render = next(lane for lane in report["lanes"] if lane["task"] == "geckoCandidateRenderTest")
    if candidate_capture["status"] == "passed" and candidate_render["status"] == "passed":
        try:
            report["candidateReferenceVerticesSha256"] = verify_candidate_reference(output, require_cpu_local=True, require_candidate_normals=True)
        except (OSError, ValueError, TypeError, json.JSONDecodeError) as error:
            report["status"] = "failed"
            report["candidateReferenceIntegrityError"] = str(error)[:1000]
    if candidate_files is not None:
        report["candidateSnapshotHashes"] = {name: hashlib.sha256(data).hexdigest() for name, data in candidate_files.items()}
        try:
            report["candidateInputsStable"] = candidate_snapshot(output / "candidate-export") == candidate_files
        except (OSError, ValueError):
            report["candidateInputsStable"] = False
        if not report["candidateInputsStable"]:
            report["status"] = "failed"
            report["candidateChangeReason"] = "Retained candidate inputs changed during the run"
    if args.minecraftClientJava:
        if candidate_files is not None:
            candidate_textures = json.loads(candidate_files['manifest.json']).get('textures', [])
            if len(candidate_textures) == 1 and report.get('candidateReferenceVerticesSha256'):
                candidate_lane, report['minecraftCandidate'] = minecraft_candidate_lane(output, references, java_home, client_java)
                report['lanes'].append(candidate_lane)
                if candidate_lane['status'] == 'failed':
                    report['status'] = 'failed'
            else:
                report['lanes'].append({'task':'minecraftCandidate', 'label':'Minecraft candidate GUI reference',
                    'status':'not_run', 'tests':0, 'failures':0, 'skipped':0,
                    'reason':'Requires one texture and a verified native candidate capture', 'failureDetails':[], 'cases':[]})
        lane, report["minecraftFramebuffer"] = minecraft_framebuffer_lane(output, references, java_home, client_java, native_java_home)
        report["lanes"].append(lane)
        if lane["status"] == "failed":
            report["status"] = "failed"
        ladder_lane, report["minecraftLadder"] = minecraft_ladder_lane(output, references, native_java_home)
        report["lanes"].append(ladder_lane)
        if ladder_lane["status"] == "failed":
            report["status"] = "failed"
        scale_game_lane, report["minecraftScaleLadder"] = minecraft_scale_ladder_lane(output, references, java_home, client_java)
        report["lanes"].append(scale_game_lane)
        if scale_game_lane["status"] == "failed":
            report["status"] = "failed"
        magnified_lane, report["minecraftScaleMagnified"] = minecraft_magnified_scale_lane(output, references, java_home, client_java, native_java_home)
        report["lanes"].append(magnified_lane)
        if magnified_lane["status"] == "failed":
            report["status"] = "failed"
        world_lane, report["minecraftWorld"] = minecraft_world_lane(output, references, java_home, client_java, native_java_home)
        report["lanes"].append(world_lane)
        if world_lane["status"] == "failed":
            report["status"] = "failed"
        rain_lane, report["minecraftRainFog"] = minecraft_rain_fog_lane(output, references, java_home, client_java, native_java_home)
        report["lanes"].append(rain_lane)
        if rain_lane["status"] == "failed":
            report["status"] = "failed"
    else:
        report["lanes"].extend(unrun_minecraft_lanes())
    if args.entityFacingRuns:
        facing_lane, report['entityFacing'] = entity_facing_lane(output, args.entityFacingRuns)
        report['lanes'].append(facing_lane)
        if facing_lane['status'] == 'failed':
            report['status'] = 'failed'
    report["referenceArtifacts"] = ref_info
    report["selectedSourceHashes"] = source_before
    try:
        source_after = selected_source_hashes()
        report["selectedSourcesStable"] = source_before == source_after
    except (OSError, ValueError):
        report["selectedSourcesStable"] = False
    if not report["selectedSourcesStable"]:
        report["status"] = "failed"
        report["sourceChangeReason"] = "Selected test, fixture or configuration inputs changed during the run"
    report["coverageLedgerSha256"] = source_before["doc/agents/acceptance/geckolib-coverage.md"]
    revision = subprocess.run(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True, capture_output=True, check=False)
    dirty = subprocess.run(["git", "status", "--porcelain"], cwd=ROOT, text=True, capture_output=True, check=False)
    report["consumerRevision"] = revision.stdout.strip() if revision.returncode == 0 else None
    report["consumerWorktreeDirty"] = bool(dirty.stdout) if dirty.returncode == 0 else None
    if candidate_files is not None:
        try:
            report["candidateAssessment"] = verify_candidate_preflight(candidate_report, candidate_files)
        except (OSError, ValueError, UnicodeError, KeyError) as error:
            report["candidateAssessment"] = {"status": "invalid", "compatibilityAssessment": "unknown"}
            report["candidatePreflightIntegrityError"] = str(error)[:1000]
            report["status"] = "failed"
    report["limitations"] = ["Selected hashes do not pin all consumer source", "No full Minecraft framebuffer comparison", "No complete candidate compatibility assessment", "No artistic approval"]
    (output / "report.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    (output / "index.html").write_text(render_report(report, (render / "face-ladder/index.html").is_file(), candidate_report.is_file(), (output / "candidate-render/index.html").is_file()), encoding="utf-8")
    print(f"Gecko acceptance: {report['status']} — {output / 'index.html'}")
    return 2 if report["status"] == "failed" else 3


if __name__ == "__main__":
    sys.exit(main())
