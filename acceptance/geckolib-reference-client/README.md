# Experimental GeckoLib reference client

This standalone, opt-in Fabric Loom project renders the retained Blockbench inherited-mirror fixture and its explicit-mirror re-export in Minecraft 1.20.4 with GeckoLib 4.4.4's `GeoObjectRenderer`. It captures both from the same client session and view, repeats the original, and samples two fixture animation clips at four controlled times each in an isolated GUI screen. It is an exploratory reference capture with an optional narrow unshaded pixel gate, **not a general compatibility gate**: camera and lighting do not yet match Minosoft, and no world, entity renderer, general animation lifecycle, or MoLang query behavior is exercised. The fixture's model deliberately overrides MoLang setup because there is no client world. The fixed framing is specific to this fixture and display scale.

The bounded runner creates a new output directory, verifies the pinned GeckoLib jar, extracts its embedded mclib, verifies that the two geometries differ only in the cube mirror flag, retains input hashes, and rejects blank, clipped or damaged PNGs. The control requires the mirror exports to differ in color while retaining their silhouette, and requires the original repeat to be pixel-identical. By default it does not compare the framebuffer with Minosoft:

```sh
python3 acceptance/geckolib-reference-client/capture.py \
  --gecko-jar "$GECKO_JAR" --gradle-java-home "$GRADLE_JAVA_HOME" \
  --client-java "$CLIENT_JAVA" --output "$NEW_OUTPUT_DIRECTORY" --verify-loopback
```

The consolidated run also includes the experimental scale-normal GPU audit.
It extracts and verifies the light include from the pinned Minecraft jar,
captures the generated 68-view ladder, and links a per-face report. Its GPU
check covers 552 faces with positive-determinant scale operations, including 12 faces reflected across two axes in one operation; the other 264 faces are unassessed for reconstruction. This diagnostic also exercises the corresponding Gecko block lighting path in the production vertex shader; it does not establish live-world lighting or framebuffer parity.

The consolidated acceptance runner can also run this fixed fixture and link
its framebuffer report alongside the other lanes. Supply the normal pinned
reference arguments to `dev/gecko-acceptance.py` (or Content Forge's
`npm run acceptance:gecko --`) and add:

```sh
--minecraftClientJava "$CLIENT_JAVA" --minecraftGradleJavaHome "$GRADLE_JAVA_HOME"
```

`--minecraftGradleJavaHome` may be omitted when `JAVA_HOME` is set. This is an
opt-in graphical lane using the retained explicit-mirror diagnostic fixture,
independent of any supplied `--candidate`. It captures fresh native and game
frames, checks the retained image fingerprints, repeats, sample times, motion,
neutral frame and shifted negative control, and recomputes the eight animation
pixel comparisons. A capture or integrity failure fails the combined report;
a pixel mismatch also exits 2 and remains visible in the linked report. The
other acceptance lanes and the coverage ledger still determine the broader
compatibility assessment. This lane needs a display and the pinned local game
and GeckoLib prerequisites described below.

The same option also runs an exploratory world probe. It creates a disposable
flat integrated world, spawns a diagnostic entity on the server and tracks it
on the client using GeckoLib's `GeoEntityRenderer`. It captures the world
before the entity appears, while it is rendered, and after server removal.
The probe also retains the actual entity texture-layer vertex shader, light
include, and both bound light directions. It verifies their fingerprints and
finite values independently of the placed-block capture. In the pinned local
fixture, entity and block used the same `rendertype_entity_cutout_no_cull`
shader and light directions. This observation does not establish that every
GeckoLib entity, render layer, lighting environment, or shader pack uses those
settings. The production Gecko entity feature now uses the local-position and
normal stream when its shader and mesh support it, with the prior path as a
fallback. A live fixture records both draw and fallback counts; this does not
establish general entity framebuffer or shader-pack parity.

The pinned Naturalist firefly acceptance additionally draws the actual native
feature using the tinted stream shader and its cutout and eyes layers. It
checks the expected opaque and translucent draw counts, requires zero stream
fallbacks, retains both lit and unlit images, and checks that their visible
pixels differ. This is a native feature and material test using a synthetic
render context, not a Minecraft screenshot comparison or proof for other mods.
The runner checks matching entity IDs and UUIDs, tracking and removal, renderer
calls, texture visibility and evidence hashes. The consolidated run also binds the
disposable integrated server to loopback and verifies a Minecraft Java 1.20.4
status handshake. The fixture verifies repeated spawn-packet construction for
the same entity. This status query does not log in a player or exercise Minosoft. It retains two wave screenshots
and checks that root rotation and arm rotation, translation and scale advance
in the actual rendered pose over multiple entity ticks. A separate Minosoft
test evaluates the exported wave clip at GeckoLib's recorded controller times,
compares those four pose channels, and requires a shifted-time negative control
to differ. It also compares both game-rendered bone matrices with Minosoft's
retained hierarchy after accounting for their pivot and standing-coordinate
conventions, and checks a wrong-basis negative control. The game capture uses
the integrated server's local connection and does not compare world pixels.
The trace records every entity draw, including its clock and loop reset. A
registered Minosoft `GeckoLibAnimationManager` replays those frame deltas and
its retained root and arm matrices are checked against the game matrices.
A second check captures the server-generated spawn packet and replays its exact
payload into a Minosoft test session after a synthesized Fabric registry sync.
The non-living entity selects the registered `RoutedSkeletalEntityRenderer` and its
production `SkeletalFeature`; the production content loader discovers and bakes the hash-checked fixture in a dummy render context. The test removes the
outer entity rotation for model-space comparison, and checks matrices, clip,
loop reset, and a closed-registration control. A synthesized destroy packet
checks removal. The test also replaces the retained content model mid-replay and
checks that controller state survives the deferred retirement boundary. This is packet replay, not a live Minosoft connection or a
Minosoft world-framebuffer comparison.
The same capture samples a registered diagnostic GeoItem's default clock through
GeckoLib's model and controller, recording startup, timing and pose channels in
the manifest. It does not draw the item. A retained trace is replayed against
the Minosoft controller by `:geckoItemClockReferenceTest`; live item rendering,
pause behavior and other non-entity routes remain separate acceptance work.
With `--item-render`, the capture also uses the actual `GeoItemRenderer` in GUI
mode and retains a checked background and item image. The consolidated world
lane enables this option. This is reference visibility evidence, not a paired
Minosoft screenshot or pixel comparison.
The capture separately records a GeoBlockEntity's default clock and bone
poses through GeckoLib's model and controller. The retained block trace is
replayed through Minosoft's block-entity renderer; the Minecraft probe does
not place or draw that block entity in the world.
With `--item-render`, it also calls GeckoLib's block renderer on an isolated
GUI framebuffer and retains checked images. This does not place the block or
establish pixel parity with Minosoft.
With `--placed-block`, the disposable integrated server also places a registered
Gecko block entity, waits for client tracking and world-renderer calls, captures
the full-bright fixture, then removes it and waits for renderer retirement. The
consolidated world lane enables this phase. The before/after images and lifecycle
trace are Minecraft reference evidence, not Minosoft world or pixel parity.
The client also retains reserialized placement and removal `BlockUpdateS2CPacket`
payloads. The acceptance replay applies a retained pair through Minosoft's block
handler using an explicit diagnostic state-ID mapping to the source-native
Gecko block-entity host installed by Minosoft's Fabric content bridge. This
does not test actual Fabric block-state synchronization or network framing.
It can also be run independently:

```sh
python3 acceptance/geckolib-reference-client/world_capture.py \
  --gecko-jar "$GECKO_JAR" --gradle-java-home "$GRADLE_JAVA_HOME" \
  --client-java "$CLIENT_JAVA" --output "$NEW_OUTPUT_DIRECTORY"
```

For a bounded external-client exploration, `--loopback-port PORT --offline-loopback
--hold-ticks TICKS` enables offline login only on the disposable loopback server
and keeps the fixture for 60–3000 ticks. The capture records the requested port,
authentication mode, and duration. This does not provision Minosoft's client
entity definitions or enable its asset adapter.

In a local Minosoft 1.20.4 attempt with an isolated standalone-content
trajectory, the client reached Fabric registry synchronization and rejected
`gecko_reference:fixture` plus eight GeckoLib example entity identifiers that
had no client-side definitions and disconnected before play. An acceptance-only
bootstrap then registered exactly the nine definitions observed from the
fixture server, mounted the generated fixture assets, and launched Minosoft
against the same offline loopback setup. The client entered the world and
reported the exact server entity UUID, routed skeletal model, texture and active
wave controller. The current live runner aligns the clients' player positions,
yaw and pitch and records a Minecraft reference frame plus two Minosoft frames.
A reference-client-only hook hides the overlapping observer avatar; its use is
counted and validated. Sampled field of view and viewport match, and the runner
selects a nearby animation phase; lighting and exact frame timing are not
matched. This is exploratory evidence, not framebuffer parity or support for the
eight example entities in production. The bootstrap is integration-test code,
not part of the production client distribution.

The exploratory live client review can be regenerated with one command when a
prepared standalone-content profile, Fabric pack view, and local asset cache are
available:

```sh
python3 acceptance/geckolib-reference-client/live_client_run.py \
  --gecko-jar "$GECKO_JAR" --gradle-java-home "$GRADLE_JAVA_HOME" \
  --client-java "$CLIENT_JAVA" --profiles-template "$STANDALONE_PROFILES" \
  --fabric-pack "$FABRIC_PACK_VIEW" --assets-dir "$LOCAL_ASSET_CACHE" \
  --output "$NEW_OUTPUT_DIRECTORY"
```

Add `--blocks-only` to run the independent live block-state
check. The acceptance-only bootstrap registers the pinned GeckoLib example
orders and diagnostic block, then checks that Minosoft observes the server's
placement and removal after Fabric configuration. Server-side barriers hold
each state until Minosoft captures its frame and samples the state and renderer.
The resulting `live-block-review.html` links the samples and both clients'
captures; it checks that diagnostic colors appear and disappear, but does not
establish exact pixel parity or cover arbitrary mods.

The placed frames are selected within 0.04 seconds of the same fixture animation
phase. The report shows both frames and diagnostic color-mask overlap; lighting,
capture timing, and exact pixels are not matched.

The placed-block world capture also records the six facing matrices from the
pinned GeckoLib renderer. The consolidated world lane compares those matrices
with Minosoft's routed block renderer, including native and Fabric-facing state
representations. The live block review additionally changes an elevated fixture
through all six states and retains camera-aligned, phase-matched views from both
clients. Its color-mask measurements are observations, not exact pixel parity.
The consolidated world report also links a GPU lighting diagnostic using the
actual Minecraft block-layer light uniforms and hash-checked shader sources.
It reports the current shade difference on controlled normals; it is not a
world framebuffer parity test.

Revalidate a retained block-only run against the current selected source files
and its raw capture evidence with:

```sh
python3 acceptance/geckolib-reference-client/live_client_evidence.py \
  --blocks-only "$BLOCK_RUN_DIRECTORY"
```

The command rejects stale source fingerprints and changed results or evidence;
it does not rerun either client.

The command creates a temporary client profile and fixture pack, observes entity
definitions from the disposable server, launches the integration-test-only
bootstrap, aligns the player poses, captures two frames, then waits for the server to remove the fixture and captures
a third frame before shutdown. It checks that Minosoft removed the same entity
and that the diagnostic-colored pixels largely disappear at the same camera pose.
It also verifies identity, model route, controller and image fingerprints. It
refuses to start if another Minosoft client is active. `--hold-ticks` adjusts the
bounded server lifetime for slower machines. The output includes
`minosoft-live-review.html` and explicit scope; its frames do not establish
matched depth projection, lighting, animation-time or pixel parity. The standard
consolidated report does not automatically run this longer live-client command.
Add `--weather thunder` to wait for a settled storm before spawning the fixture;
the live verifier requires both clients to report full rain and thunder and
checks their sampled fog shape, distances and color.

For a rainy reference created with `world_capture.py --fixed-time 6000
--fixed-weather rain --render-distance 10`, validate the retained source hashes
and client log, then compare the observed fog color against Minosoft's actual
color function:

```sh
python3 acceptance/geckolib-reference-client/fog_color_compare.py \
  --reference "$RAIN_WORLD_CAPTURE" --gradle-java-home "$GRADLE_JAVA_HOME"
```

This is a controlled model comparison using Minecraft's sampled sky color, not
a live Minosoft rainy-world framebuffer comparison. The consolidated report
also regenerates and runs this lane when Minecraft client Java is supplied.
The report records the reference world's most recent render camera and the
Minosoft camera sampled during the screenshot callback: eye position, viewport,
and row-major projection matrix. It computes observed vertical field of view
and eye displacement; these samples are not synchronized frame timestamps.
The reference sample also retains the fixture's most recently rendered bone
channels and controller clock, checked against the logged draw. Minosoft's
controller state is sampled in the screenshot callback. The report compares
estimated loop phases. The runner searches at most 32 frames for a visible
fixture whose sampled loop phase is within 0.15 seconds of the reference;
otherwise the run fails. These observations do not establish exact framebuffer
poses or synchronize the two clients' clocks. The report also compares sampled
root and arm channels after converting Minosoft's local part conventions to the
reference conventions; it retains the original sampled values in the evidence.
The verifier checks the exact diagnostic wave keyframes and compares the four
observed channel differences against the differences predicted by their sampled
loop phases. The reported residual limits allow capture sampling jitter; this is
a fixture-specific channel check, not a general animation or pixel-parity claim.
The live run then targets the retained Minosoft frame from the Minecraft side:
the probe captures a completed world frame within 0.012 seconds of its recorded
animation phase. The verifier binds that frame to the native image and metadata
hashes, checks the recorded entity yaw, camera, renderer route, and bone-channel
residuals, and reports diagnostic color-mask overlap. The clients still render
asynchronously, with different backgrounds and lighting; the mask measurement
is visual review evidence rather than a pixel-parity gate. The optional
`--entity-yaw` argument selects 0, 90, 180, or 270 degrees for non-living fixture
experiments; it does not establish behavior for living entities or custom
renderers.

Four completed live runs can be assembled into a cardinal-facing review:

```sh
python3 acceptance/geckolib-reference-client/entity_facing_ladder.py \
  --yaw-0 "$RUN_0" --yaw-90 "$RUN_90" --yaw-180 "$RUN_180" \
  --yaw-270 "$RUN_270" --output "$NEW_LADDER_DIRECTORY"
```

For a generated, single-texture candidate with an existing native candidate
render, `candidate_capture.py --candidate EXPORT --native-render RENDER` plus
the reference Java, Gecko jar and new output arguments captures four static
unshaded Minecraft GUI views and the native capture's fixed-time animation
samples, then compares them with the retained native images.
It binds the exact export and native image hashes, verifies repeated game
screenshots, and records source hashes. Its comparisons are diagnostic: the
native capture may have different shading or source freshness. Sampled clips are
forced to loop; controller lifecycle, events, world rendering, multiple textures
and artistic approval are not assessed.

To capture all four views and assemble the review in one invocation, use the
same local inputs as the live runner:

```sh
python3 acceptance/geckolib-reference-client/entity_facing_capture.py \
  --gecko-jar "$GECKO_JAR" --gradle-java-home "$GRADLE_JAVA_HOME" \
  --client-java "$CLIENT_JAVA" --profiles-template "$STANDALONE_PROFILES" \
  --fabric-pack "$FABRIC_PACK_VIEW" --assets-dir "$LOCAL_ASSET_CACHE" \
  --output "$NEW_OUTPUT_DIRECTORY"
```

The ladder independently revalidates each run against current source hashes,
then requires at least 300 diagnostic pixels per image and a 0.5 same-hue
intersection-over-union in the central entity crop. This is a fixture-specific
visual regression check, calibrated against an observed wrong-facing capture;
it is not a general image-parity or artistic-approval criterion. Its HTML links
each complete live report, and its JSON retains the image and verifier hashes.
To include these existing captures in a new consolidated acceptance report,
append `--entityFacingRuns "$RUN_0" "$RUN_90" "$RUN_180" "$RUN_270"` to
`dev/gecko-acceptance.py`. The optional lane revalidates all four runs and links
its review; it fails if any run is stale or invalid. It does not launch the
clients or make the consolidated report's other failures pass.
The live check sizes the reference window to the Minosoft default and requires
identical framebuffer dimensions, sampled eye positions within 0.02 blocks,
and angular projection terms within 0.0001. It does not require identical
depth-projection terms, synchronized animation, or matching world lighting.

For an experimental cross-renderer view, first generate a native control from
the retained fixture and the pinned upstream vertex capture produced by the
consolidated acceptance runner:

```sh
./gradlew :geckoCandidateRenderTest \
  -PgeckoCandidate=src/integration-test/resources/content_fidelity/blockbench-gecko-explicit-mirror \
  -PgeckoCandidateVertices="$REFERENCE_VERTICES_JSON" \
  -PgeckoCandidateRenderOutput="$NEW_NATIVE_DIRECTORY" \
  -PgeckoUnshadedControl=true -PgeckoQuadIsolation=true
```

Then append `--native-render "$NEW_NATIVE_DIRECTORY"` to the client command. The runner checks the native image and fixture hashes, derives its
orthographic framing from the recorded bounds, and compares a centered
256-pixel game crop to the native image. For the pinned fixture on the current
rendering environment, the runner requires an exact silhouette and foreground
RGB match in the neutral pose, at 0, 0.5, 1.0 and 1.5 seconds of the wave
clip, and at 0, 0.25, 0.5 and 0.75 seconds of the second clip, and checks that a deliberately one-pixel-shifted crop fails
that comparison. Each game sample is repeated; the runner requires actual
motion between samples. The reference animation uses GeckoLib's real controller
and processor, with a test-injected clock and a rerender call that skips layer
callbacks. It is not a real-time, networked, or layer-lifecycle test. The ordinary
shaded view remains diagnostic; shader, lighting and other render conditions
are not matched. This narrow pixel gate does not establish general renderer
parity. The comparison includes
an opaque-fixture unshaded control: Minecraft uses its eyes shader with opaque,
depth-writing test state and Minosoft disables directional shading. Both game
captures are repeated to check stability. This control is not the production
material path and does not establish behavior for translucent textures. The
clip named `animation.fixture.trigger` is played as a forced loop for sampled
within-clip poses; it does not exercise GeckoLib's trigger API. A separate
same-tick instance-switch observation uses two renderer/model objects and a
shared baked geometry; it is not a live entity lifecycle check. The runner
retains a report and exits 2 when a sampled renderer comparison differs. The
0.25-second mismatch also has quad-isolation, reversed-order, depth-function,
and attachment-format controls. These use test-only render state and do not
change the production renderer.

A separate native experiment can approximate Minecraft GUI depth with a
`GL_DEPTH_COMPONENT32F` framebuffer and a modified test shader by adding
`-PgeckoExperimentalGameDepth=true -PgeckoExperimentalGuiScale=4
-PgeckoExperimentalGuiModelScale=38.258324` to the native capture command. Those
numbers describe the recorded local client, not a universal profile. Compare an
experimental capture with a retained real-client report using:

```sh
python3 acceptance/geckolib-reference-client/depth_experiment.py \
  --game-report "$RETAINED_GAME_REPORT" --experimental-native "$EXPERIMENT_DIRECTORY" \
  --output "$NEW_DEPTH_REPORT"
```

The experiment is deliberately rejected by the normal visual-parity and
real-client acceptance checks; it is never production-shader evidence. The
depth report also compares game-emitted GUI vertices and clip-space values
from the compiled game vertex shader re-linked in a separate transform-feedback
program against a test-only native GPU probe. The game probe does not capture
the original draw program's vertex outputs. An optional experimental
`-PgeckoExperimentalGuiUlpBias=-1` perturbs positive GUI Z by one float ULP;
compare it to an otherwise identical zero-bias capture by passing
`--control-native "$UNBIASED_EXPERIMENT_DIRECTORY"` to `depth_experiment.py`.
Neither control is production parity evidence.

To replay the retained game and experimental native clip coordinates in a
separate solid-color, float-depth framebuffer, use the two manifests from a
real-client report and an experimental native capture:

```sh
./gradlew :geckoClipReplayTest -PgeckoClipGame="$GAME_REPORT/manifest.json" \
  -PgeckoClipNative="$EXPERIMENT_DIRECTORY/manifest.json" -PgeckoClipOutput="$NEW_REPLAY_JSON"
python3 acceptance/geckolib-reference-client/clip_replay_report.py \
  --replay "$NEW_REPLAY_JSON" --game-report "$GAME_REPORT" \
  --native-report "$EXPERIMENT_DIRECTORY" --output "$NEW_REPLAY_REPORT"
```

The replay uses triangle fans and flat identifying colors; its negative controls
check draw order and an offscreen shift. The report checks input and source
hashes and compares isolated depth readbacks with the earlier captures. It is a
diagnostic control, not the original draw program or a production parity gate.
Hybrid variants swap the two probes' clip Z values while retaining each probe's
X/Y coordinates and viewport; matching clip W is required. X/Y and viewport
therefore vary together when comparing the two hybrid variants.
Two additional controls rescale the game clip X/Y into the 256×256 viewport;
the rescaling uses float arithmetic and is not an exact original-draw replay.
The inverse controls map native X/Y to the full game-sized viewport. For a
full-model experiment, pass `-PgeckoExperimentalViewportWidth=1708` and
`-PgeckoExperimentalViewportHeight=960` to the native capture, once with and
once without the experimental game-depth shader. Compare both with
`full_viewport_report.py --game-report "$GAME_REPORT" --native "$NATIVE_CONTROL"
--game-depth-native "$DEPTH_CONTROL" --output "$NEW_REPORT"`. The dimensions
must match the retained game framebuffer. These captures are explicitly rejected
by production parity gates. The report traces up to 32 differing foreground
pixels per sample against the captured reference vertices and notes neighboring
texture colors where available; this CPU approximation does not attribute GPU
fragments or establish their interpolated UVs.

The matched game capture also records the isolated wave face using Minecraft's
compiled vertex shader re-linked with a diagnostic UV fragment shader, after
the normal screenshot is saved. The optional `-PgeckoExperimentalWaveUvProbe=true` native capture requires the
full-viewport control and samples the wave fixture's disputed isolated face at
the target pixel and its neighbors using a floating-point UV fragment shader.
`wave_uv_report.py --game-report "$GAME_REPORT" --native-probe "$PROBE" --output
"$NEW_REPORT"` verifies the images, fixture, source hashes and sampled texels.
The upstream-vertex sample uses the native probe shader; the game UV is from a
separate isolated-face probe, and neither proves original fragment ownership.
This output is rejected by production parity gates.

For a further rasterization control, run `:geckoWaveCoverageReplayTest` with
`-PgeckoWaveGame="$GAME_REPORT/manifest.json"`,
`-PgeckoWaveNative="$PROBE/manifest.json"`, and
`-PgeckoWaveOutput="$REPLAY_JSON"`. Pass `--coverage-replay "$REPLAY_JSON"`
to `wave_uv_report.py` to include the result. This replays captured clip-space
vertices as isolated solid-color triangle fans in a matching full-size viewport;
it is a separate draw, not a replay of the original shaders or a parity result.
On the recorded Apple M5 Max run, the game and native replays reproduced their
respective isolated-probe coverage at the disputed pixel and both neighbors.

The report also retains repeated, unshaded game screenshots of the generated
cube-rotation, bone-rotation and per-face UV fixtures. The runner checks their
source and texture hashes, visibility, repeat pixels, and that each differs
from the explicit-mirror baseline. The consolidated opt-in lane also renders
each fixture with Minosoft, using the same camera borrowed from the mirror
fixture, and compares foreground RGB and silhouettes with a shifted-crop
negative control. It compares a neutral pose and four fixed-clock samples of
each of the wave and trigger-named clips per fixture. The trigger-named clip
is forced to loop for pose sampling; it does not test the trigger API. The game
test injects ticks and uses GeckoLib's rerender path;
normal layer callbacks and real-time scheduling are not exercised. The
borrowed-camera captures are marked diagnostic and rejected by the normal
candidate parity gate. These are not production lighting, live-world tests,
or artistic approval. The framing
is not independently fitted for each ladder model.

The same client also calls GeckoLib's `tryTriggerAnimation` on a controller
that normally loops the wave clip. It retains repeated frames and checks the
observed transition, triggered playback, completion, and wave resumption. The
visual report compares five game frames with native within-clip samples. It
also registers a Minosoft controller binding and drives a retained skeletal
instance's GeckoLibAnimationManager through a host event and the same tick
sequence. Its production pose binder renders eight native frames for state and
pixel comparison. This is an injected-clock controller and isolated
render test; it does not exercise real-time scheduling, network delivery,
entity lifecycle, or layer callbacks. The separately executed controller reference
suite compares bounded Minosoft and GeckoLib trigger behavior without the
Minecraft framebuffer.

The client additionally renders the neutral fixture through the ordinary
GeckoLib object-renderer path with a no-op layer. It checks pre-render, both
per-bone callbacks, and the layer render callback on every observed frame,
requires a stable screenshot, and compares the frame with the native unshaded
control. This layer does not draw, so this checks callback execution but not
layer textures, pass ordering, blending, or animated layer behavior. A second
control has the layer redraw the model with an opaque green tint; both sides
use an unshaded, depth-writing LEQUAL diagnostic and compare pixels. It checks
that the layer visibly changes color while preserving the silhouette. This is
not a production material test. A separate green alpha 128/255 pass checks
straight-alpha blending with depth testing and depth writes disabled; it must
differ from both the neutral and opaque controls. This single unshaded setup
does not establish general layer sorting or production material behavior.
A further control registers separate green and red translucent layers in both
orders, checks callback order and stable captures, and requires the reversal to
change colors without changing the silhouette. It compares both orders with
native unshaded passes; it does not cover different textures, automatic sorting,
or production render-layer selection.
Another control uses a separate synthetic 16×16 layer texture with transparent,
half-alpha and opaque regions; the game and native comparison verifies its
fingerprint and alpha inventory. The texture is a test fixture, not a production
asset. This remains an explicitly configured unshaded blend test.

Minecraft's `ScreenshotRecorder` captures the actual framebuffer. The screen,
scene, injected animation clock and automated capture sequence belong to this
test-only Fabric mod. It uses a disposable client profile and does not open a
saved world.

The PNGs, side-by-side HTML report and manifest are written inside the output directory. Its image dimensions, foreground bounds and pixel count are recorded; this is a sanity check, not proof of the correct pose. The runner uses a disposable profile and skips the first-run accessibility screen. It requires a graphical display and may download public game assets. The renderer and GPU, actual Minecraft jar bytes, window dimensions and client configuration are not fully pinned yet.

For direct Gradle development, run only with a disposable empty run directory and a fresh output filename. The Loom project must run under the Java version required by the repository's Gradle; the client needs a Java version compatible with Fabric 0.15.11 (Java 18 worked locally; Java 25 did not). The mclib jar should be extracted from the same GeckoLib jar, rather than obtained separately:

```sh
unzip -p "$GECKO_JAR" META-INF/jars/mclib-20.jar > "$MCLIB_JAR"
JAVA_HOME="$GRADLE_JAVA_HOME" ./gradlew -p acceptance/geckolib-reference-client runClient \
  -PgeckoReferenceJar="$GECKO_JAR" -PgeckoReferenceMclibJar="$MCLIB_JAR" \
  -PgeckoReferenceJava="$CLIENT_JAVA" -PgeckoReferenceRunDir="$ISOLATED_RUN_DIR" \
  -PgeckoReferenceOutput="$CAPTURE_PNG"
```

`CLIENT_JAVA` is the path to the executable. This launches a graphical client and can download the game's public assets and libraries; it does not require a signed-in account or a saved world. Direct Gradle runs do not verify hashes or retain provenance. Direct Gradle runs do not perform the scoped Minosoft comparison or retain its controls.

The scale-normal GPU audit also replays all 816 captured game-packed face normals through the pinned Minecraft lighting function with synthetic light directions. This reference-side control checks 540 positive-scale, 144 zero-scale, and 132 reflected-scale faces; it does not validate Minosoft normal generation or production world lighting. The experimental reconstruction assesses 12 of the reflected faces and leaves 264 zero-scale or odd-determinant-operation faces unassessed.

The optional scale-depth diagnostic accepts `-PgeckoScaleIntermediateOutput=PATH`
and `-PgeckoScaleQuadInputs=PATH` on `geckoScaleLadderGeometryDiagnosticTest`;
use the same fresh path for both so the dependent reference capture supplies its
quad inputs. In the selected zero-scale pose, it also computes cube matrices
from the evaluated native tree and native cube definitions, requires numerical
equality with the captured matrices, and compares their GPU replay images. The
replay also matches retained, unrotated native face vertices and UVs to those
reference inputs, then renders the native vertices with native tree and cube
matrices. The replay uses reference face order and experimental GUI depth; it
does not establish production position or framebuffer parity.
The same experimental capture also replays all 68 ladder poses with native
face order, diagonals, UVs, local vertices and evaluated matrices. Its HTML
shows those frames beside the reference-vertex replay and its manifest records
pixel differences. Collapsed or subpixel views do not by themselves assess a
visible shape, and this test does not use the production position draw path.

The same diagnostic also runs Minosoft’s actual skeletal vertex include with the model-derived cube matrices and compares its shade with the captured packed-normal lighting replay, face by face. These use a shared synthetic basis; they expose production shader differences but do not prove live-world or framebuffer parity. The GPU execution passing means measurements were collected successfully, not that the production comparison passed.

The two scale-ladder midpoint poses that are invisible at ordinary framing can
also be captured in Minecraft with 1000× X/Y magnification while retaining the
original depth scale. First run the usual scale-ladder geometry reference and
the experimental full-viewport diagnostic above with the same viewport and GUI
scale as Minecraft. Then run:

```sh
python3 acceptance/geckolib-reference-client/scale_magnified_capture.py \
  --gecko-jar "$GECKO_JAR" --gradle-java-home "$GRADLE_JAVA_HOME" \
  --client-java "$CLIENT_JAVA" --native-render "$SCALE_GEOMETRY_DIR" \
  --reference-vertices "$SCALE_REFERENCE_JSON" --output "$NEW_GAME_DIR"
python3 acceptance/geckolib-reference-client/scale_magnified_compare.py \
  --game "$NEW_GAME_DIR" --native-render "$SCALE_GEOMETRY_DIR" \
  --reference-vertices "$SCALE_REFERENCE_JSON" --experiment "$DEPTH_EXPERIMENT_DIR" \
  --junit "$DEPTH_EXPERIMENT_JUNIT" --output "$NEW_COMPARISON_DIR"
```

The capture validates the game timing, bone scales, camera, depth state,
repeat screenshots and crop; the comparison checks the experimental native
capture's source, fixture, viewport, depth settings and pixel fingerprints. In
the local pinned run, the tiny-positive pose has 49 foreground pixels in each
image with no silhouette or color differences, while both zero-scale images
are empty. The native image uses an experimental GUI-depth reconstruction;
this is not a production GUI, material or lighting comparison. The consolidated
run includes this as a separate diagnostic lane; its ordinary-frame scale gate
continues to report invisible poses as unassessed.

The consolidated acceptance report gates 552 production shade comparisons at 0.005: 540 positive-scale faces and 12 with two axes reflected in one operation. Zero-scale and odd-determinant-operation comparisons remain diagnostic.

The consolidated report also has a separate normal-stream lane covering all
816 scale-ladder faces: 540 positive-scale, 144 zero-scale, and 132 reflected.
It compares the native ordered normal replay and the same signed-byte packing
used by the production draw code through the production shader's stream input
against the captured GeckoLib normals under synthetic lighting. The audit
checks the packing source and rejects missing histories or differences above
0.00001. This does not replace the final-matrix gate, execute a full production
draw for each face, or establish live-world or framebuffer parity.

The production Gecko block renderer uses a Minecraft-style two-light shader when every scale operation on the bone and its ancestors has a positive determinant, with normals packed in the view basis. Zero and odd-determinant operations retain the previous path and are not covered by that gate. Other Gecko render routes are not yet switched to this path.

The scale capture also retains the upstream normal matrix before and after each cube operation. The normal-matrix audit replays all 816 fixture faces, including non-finite reference values, and checks the emitted normals and packed bytes. The static review lists the captured cube matrices; this is reference evidence for implementing operation-history parity, not a production shader result.

The same capture records parent, isolated-local, and resulting normal matrices for each bone. The verifier checks parent-to-child and bone-to-cube continuity, and the GPU probe replays every captured cube matrix through packing and the pinned reference light function, including non-finite components. These tests use reference matrices and do not claim the production renderer computes them.

Bone reference evidence now separates Z, Y, and X rotations and the normal scale operation. A reusable Minosoft `GeckoNormalMatrix` accumulator replays those captured operations for all 136 bones, including non-finite cases; an independent verifier checks the same stages. The inputs are still captured reference rotations and scale factors. The runtime does not yet derive those factors or route this accumulator into production rendering.

The ordered normal-matrix replay now derives all 408 rotation axes and 113 of 136 normal-scale operations from the native evaluated bone state. All 136 captured bone operations now use native-derived scale factors. These helpers are validated within the ladder tolerance but are not yet wired into production normal-history rendering.

The operation replay derives the initial standing-facing normal matrix from the native yaw and carries each computed parent into its child. It no longer substitutes the reference parent matrix at each bone, and all captured bone scales now use native-derived factors; the path is not yet used by the production renderer.

A separate strict normal-scale range gate checks 16,036 finite positive-determinant input triples, including two-axis reflections, byte-boundary neighbors and deterministic varied scales. It requires exact packed-axis bytes as well as a numerical tolerance. The current fitted helper passes this bounded set. A separate reflected-and-zero lane checks odd determinants, signed zero, and selected extreme finite cases.

The scale-range review also replays each helper packing discrepancy through the production block-light vertex shader and the pinned reference light function. This bounded GPU control tests lighting impact at the sampled axes; it does not turn the helper packing failure into a pass or establish framebuffer parity.

The native factor helper now covers finite reflected and zero scale inputs. The isolated reference gate checks 16,716 inputs, including signed zeros and selected extreme finite values, at raw float-bit precision. The normal-history replay uses native-derived factors for all 136 captured bones. These are bounded reference comparisons; the accumulator is not yet connected to the production renderer.

The evaluated native transform tree can now generate reference-basis normal matrices for the ladder, including reflected and zero-scale histories. The acceptance capture compares all 136 native tree matrices with the pinned renderer. This method is diagnostic and is not connected to production rendering.

The scale ladder now captures an isolated reference cube rotation and compares float32 reassociation of that rotation with the native-derived bone normal tree against the reference packed face normals. In the current fixture, 744 of 816 faces match; 70 zero-scale and two reflected-history faces differ (including a double reflection whose final determinant is positive). This is a reference-basis diagnostic, not a measurement of actual native mesh normals or a production shader test. It shows that applying the bone matrix after pre-rotating a normal requires further investigation before using that approach for production parity.

The normal review also replays the 816 actual baked mesh face normals retained by the unshaded native geometry capture through the native-derived bone normal tree in reference coordinates. All 552 positive-history samples match the reference packed bytes; 70 of 144 zero-history and two of 120 reflected-history samples differ. Face correspondence is unambiguous in this fixture. This CPU operation-order probe does not execute the production shader and does not establish world lighting or framebuffer parity.

The reflected block-light GPU replay enables the same Gecko lighting flag and disables reconstruction for reflected ancestor histories, matching the current production branch selection. Forcing reconstruction is retained as a negative control: it changes six of twelve face shades in the current world fixture. The control verifies branch sensitivity; it does not fix the remaining reflected lighting mismatch.

The scale-ladder capture now derives cube normal matrices from the evaluated native bone tree and each bound native cube rotation. All 136 matrices match their reference stages within the audit tolerance, and all 816 packed face normals match. The GPU matrix replay now consumes the native-derived cube matrices instead of captured reference matrices. This is a controlled fixture probe; the matrix path is not yet wired into production rendering and does not establish world or framebuffer parity.

Gecko base-mesh baking now retains the bone ID, first vertex, original reference-basis face normal, cube rotation, and flat-normal mask for each emitted face. The scale ladder checks these against actual baked vertices and the reference face mapping across 68 views; an excluded-material control checks that omitted faces are not retained. The retained data belongs to the base mesh only, is not yet passed to the shader, and does not establish reflected lighting parity.

Independently baked Gecko texture variants and render layers now retain normal sources alongside their own meshes; the loader fixture checks mesh identity, vertex offsets, material exclusion, texture variants, and a glow layer. An evaluated native pose can use these sources to generate a per-face reference-basis normal stream. In the scale ladder, all 816 packed normals from the actual baked metadata and evaluated instances match the reference capture. This CPU stream is not yet uploaded to production rendering; world lighting and framebuffer parity remain separate gates.

A bounded OpenGL draw-range operation now supports chunked skeletal draws. The scale geometry fixture verifies that two ranges reproduce a full GPU draw and that a partial-range negative control changes pixels. An opt-in shader branch accepts a buffer of native-derived packed face normals; a GPU probe checks all 816 scale-ladder faces plus a nonzero chunk-base and changed-normal control. The branch is not enabled for production draws and does not establish world or framebuffer parity.

The block lightmap draw now uploads native evaluated face-normal history in bounded 1,024-face batches when matching Gecko source metadata and a compatible shader are available. The actual SkeletalInstance draw test reads back the reflected-pose GPU buffer against reference packed normals and exercises a 1,025-face second batch. The controlled world shader replay matches all 12 ordinary and 12 reflected faces for the captured fixture; flat and mirrored neutral hierarchy reference checks also pass. These are bounded fixture results, not complete world framebuffer or universal compatibility evidence. Unsupported mesh or shader inputs retain the earlier rendering path.

The production normal stream is now compared against the pinned camera ladder at ten synthetic view orientations and three axes; all 30 packed normals and light factors match for the sampled positive nonuniform scale. A separate pinned matrix-stack test checks 432 combinations of four camera views, two nested scales (positive, reflected and zero), mixed bone and cube rotations, and three axes; all packed normals match. The block-facing fixture additionally checks the stream initial basis for 17 state encodings across all six directions. These are bounded controls, not live world framebuffer or universal compatibility claims.

The evaluated native transform tree now exposes a sequential Gecko position calculation, retaining translation separately so parent operations are not collapsed prematurely. A matching cube helper applies pivot translations in the observed float order. Across the 68-view scale ladder, all 136 native-tree bone matrices and 136 cube matrices match the captured reference numerically, with no reference matrices supplied as inputs. Branch, copy, translation, and pivot unit checks pass. This controlled calculation is not yet used for production vertex positions and does not establish framebuffer parity.
