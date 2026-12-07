<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.
-->

# GeckoLib acceptance coverage — FORGE-4 / FORGE-12

This ledger describes the current acceptance scope, not a full compatibility
claim. The directly executed upstream reference is GeckoLib Fabric 4.4.4 for
Minecraft 1.20.4, with the exact artifact hashes enforced in the reference tests.
Other versions and drivers need their own evidence. A green `:geckoEvidence`
means its listed checks passed, not that the rows below are closed. The
[fixture instructions](../../../src/integration-test/resources/content_fidelity/blockbench-gecko/README.md)
identify the exact commands and artifact boundaries. The one-command `dev/gecko-acceptance.py` report runs the implemented lanes including the known failures and reads this ledger; its compatibility assessment remains incomplete.

| Area | Status | Existing evidence | Remaining acceptance work |
| --- | --- | --- | --- |
| Editor export and retention | Partial | The Blockbench-generated two-bone source, geometry, animation and PNG are hash-bound and can be regenerated; unchanged exports reproduced. | More independent generated and real-mod fixtures; verify source-to-export coverage rather than only counts and names. |
| Geometry, hierarchy, box UVs | Partial | The pinned reference ladder compares raw and standing-facing cube positions, UVs, normals, winding and recursive hierarchy transforms, including off-center geometry, inflation, mirrors, fractional dimensions, per-face UV and nested cube/bone rotations. | GeckoLib standing-facing depth, cube pivots and rotations, and Z–Y–X bone rotation order now match the tested positions and UVs. Flat-cube normals apply GeckoLib’s per-axis correction after the model transform. The pinned ladder checks all three zero axes and an inflated plane at five yaw angles; a native OpenGL test verifies the packed correction after rotation with a negative control. Generated shader-pack entity and block bridges carry the same correction, and an OpenGL transform-feedback check verifies it in skeletal, lightmapped and player shadow inputs. Full shader-pack scenes, game framebuffer, culling and mod integration remain unverified. |
| Animation transforms and linear sampling | Partial | The pinned recursive renderer is compared with the same local pose for parent/child X/Y/Z translations, single and combined rotations, nonuniform scales, mixed rest and animation rotations, and noncentral pivots; candidate clips are compared at four sampled times. | Normal directions also match for tested positive, reflected, and very small nonuniform scales after normalizing the upstream output; raw normal magnitudes differ and reflected transforms can produce extremely large finite upstream normals. Native and shader-pack bridge shaders use an inverse-transpose and stable normalization, with GPU checks. Zero-scale cases, additional scale combinations, live game rendering and other versions remain unverified. |
| Easing, interpolation and Molang | Partial | `GeckoUpstreamEasingTest` compares registered 4.4.4 easing transformers; `SkeletalExpressionTest` and `SkeletalAnimationRuntimeTest` cover bounded local behavior. | Eight synthetic keyframe placement probes now verify that GeckoLib easing comes from the destination keyframe; constant candidate segments cover linear, ease-in/out quad and back, ease-in-out sine and step, with tested 2/3/4 arguments for step and back; sampled internal boundaries also expose and verify GeckoLib exact-keyframe behavior. Seven additional tests drive the actual upstream animation processor through the same boundary for rotation, translation, and scale with linear, step, quad, and back easing and selected arguments. GeckoLib 4.4.4 ignores tested `lerp_mode` values: actual processor probes cover linear, step and Catmull-Rom at multiple keyframe positions. Minosoft retains the metadata but uses GeckoLib linear sampling with destination easing; candidate checks include these modes and the audit flags the authored-curve implication. Seven upstream processor probes now cover pre-only, post-only, nested and combined pre/post values, including the 0.0000001-second discontinuity and vector precedence; candidate constant sampling supports this bounded syntax. The candidate audit flags out-of-order keyframes. Local controller accumulation and snapshots now preserve double-precision time, and the seven probes run through that controller with snapshot restoration; The separately tested controller lane covers selected startup and stage-boundary cases; expression-based timing and other queue combinations remain unverified. Nine processor probes now compare numeric strings, arithmetic, supplied query values, sine, clamp and supplied animation-time values over all rotation, position and scale axes. Those inputs are explicitly supplied to both runtimes. Separate live-controller probes now verify `query.anim_time` at normal and double speed across a loop, and show that GeckoLib does not automatically populate `q.anim_time`; Minosoft uses per-controller playback time and the Gecko preview follows the same rule. Four lifetime probes use the pinned GeoModel time conversion and a synthetic model context to compare `query.life_time` and `q.life_time` at both speeds across a loop; Minosoft now supplies entity age and its preview advances lifetime separately from clip time. Other live query population, partial-tick behavior and general expression support remain unverified and candidate expressions stay flagged. Compare additional easing/arguments, other versions, expression-based boundaries, query context and unsupported-language diagnostics. |
| Controller behavior and state | Partial | The pinned GeckoLib 4.4.4 processor is compared across startup timestamps, zero/five-tick transitions, trigger and predicate behavior, sampled poses, event delivery, speed changes, two-stage queues and wait stages at multiple cadences. Transition and paused-wait snapshots are restored during direct reference comparisons. | These bounded fixture comparisons pass, including sparse updates and double speed. Broader custom loop types, dynamic speed patterns, queue combinations, real mod state, additional GeckoLib versions, and live game behavior still require coverage. |
| Sound, particles and instructions | Partial | The pinned controller lane checks sound, particle and instruction identities and timing across loops, startup, skipped frames, speed rewinds and snapshot restoration; dispatch order matches for tested tracks. | Additional event payloads and scripts, queue combinations, remote delivery and live game reload behavior remain unverified. |
| Textures and materials | Partial | Blockbench-generated opaque and cutout fixtures retain editable source and exact PNG hashes. Candidate preflight inventories alpha without inferring render mode. Pinned Minecraft 1.20.4 cutout and translucent fragment sources execute on the GPU with controlled texels and identity fog/lighting. Native skeletal output matches their discard and controlled RGB blending at alpha 0, 1, 25, 26, 128 and 255 using an explicit 0.1 cutoff. Reports require execution evidence and retain hash-checked center crops. Native GPU controls check defaults, overrides and registered layer cutoff. Candidate preflight flags source pixels with alpha 1–25. | Discover and route actual mod-selected base and layer render types, verify full production lifecycle and shader-pack behavior, and compare full Minecraft framebuffer pixels. The fragment controls substitute identity fog and do not run the Minecraft client. Filtering can produce below-threshold samples even when source pixels do not. Verify real layer sorting and blending, additive/emissive layers, companion maps, animated textures and other profiles. |
| Native pixels and animation | Partial | `GeckoFixtureOpenGlTest` checks two poses and native shader pixels in an isolated OpenGL context on Apple M5 Max; its manifest hashes inputs and frames. A separate optional diagnostic renders actual GeckoLib recursive-renderer vertices beside Minosoft using the same camera and shader, across four yaw angles and five controlled translation, rotation and scale poses. | Full game entity scene and texture manager, checked remote state, additional platforms/drivers, shader packs, reference-client images and motion comparisons. |
| Entity, block entity, item, GUI and armor routes | Partial | Existing source-native adapter and route tests are indexed in [asset support](../../Assets.md#geckolib). | Real fixture rendering and reference comparisons for every target, including GUI items, held items and exact armor parent-bone fitting. |
| Multi-instance, lifecycle and failures | Partial | Existing controller ownership, content generation and reload tests cover bounded cases. | Repeated visible multi-entity runs, rejected reload/recovery with checked pixels, resource lifecycle, and remote networking. |
| Unmodified GeckoLib/Minecraft mod binaries | Unsupported | Minosoft uses source-native adapters; its APIs do not provide general GeckoLib/Mojang binary linkage. | Define and implement the intended loader/runtime bridge and version scope, then test unchanged third-party mods in matched environments. |
| Candidate-specific assessment | Partial | `:geckoCandidateTest` validates exact bytes, loader/binder/initial poses and PNG decode. `:geckoCandidateReferenceTest` checks candidate baked and facing geometry, rendered cube positions, UVs, normals and indexed quad winding, and the full neutral hierarchy including CPU-transformed normals, including cube rotation, inflation and parent/child transforms. A bounded shared-local-pose check compares the candidate hierarchy at four samples per supported clip. A separate candidate check drives the actual upstream animation processor after aligning its startup epoch and compares all bone position, rotation and scale components with the local evaluator. For bounded single-texture candidates, a paired visual sheet also rasterizes actual upstream vertices and normals with the same Minosoft native shader, camera and texture. A separate strict pixel gate verifies exact candidate and image hashes and fails on any paired pixel difference; missing upstream capture is a skip. Skeletal meshes retain full-precision local normals alongside the packed legacy field, and the native and generated shader-pack skeletal paths consume them. The retained diagnostic candidate now matches its paired upstream images pixel for pixel at the sampled yaw angles and animation poses; a GPU control distinguishes normals with identical packed values. Neither check establishes controller startup, transitions, events or game-framebuffer parity. `:geckoCandidateAnimationReferenceTest` checks clip structure and supported constant keyframes with linear or selected verified easing and three samples per segment. The runner retains a hash-checked snapshot and captures four neutral views and four samples per clip through the native shader for candidates with one static texture and material, using one camera fitted across all sampled bounds. | Compare unsupported interpolation, expressions, controllers, events and materials per candidate; compare animation poses to the reference and run material-specific rendering, preserve full provenance, attach reports and images to the review queue, and invalidate stale results. |

The nested transform ladder additionally compares position, UV and normalized normal direction for three mixed-rotation parent/child poses: nonuniform positive scales, a single reflected child axis, and two reflected child axes. These are CPU geometry comparisons to the pinned GeckoLib renderer, not framebuffer tests or an exhaustive scale guarantee.

The `dev/gecko-naturalist-geometry-corpus.py` runner extracts all 29 entity geometries from the SHA-512-pinned Naturalist jar and runs the 11 existing pinned GeckoLib baked, facing and neutral-hierarchy comparisons on each. A local run passed all 319 checks and retained per-model geometry hashes, test XML and logs, with a source inventory stable during execution. The consolidated report runs and independently verifies this corpus when the pinned Naturalist jar is supplied; a linked index presents the model results and their evidence. For a standalone run, supply `--naturalist-jar` and a new `--output`, followed by `--` and the nine pinned `-Pgecko...` reference jar properties used by `:geckoNaturalistGeometryReferenceTest`. This corpus does not cover animations, textures, actual mod linkage, game framebuffers or other versions.

The separate `:geckoNaturalistAnimationCorpusTest` compares all 28 current top-level animation files in the same pinned Naturalist jar with the pinned GeckoLib animation loader. It checks clip and bone/channel inventories, clip lengths, keyframe counts, segment durations and numeric keyframe components, including numeric axes in vectors that also contain expressions. Every file must exercise at least one numeric component; all 28 passed locally. Historical `0_old` files are excluded explicitly. The consolidated runner checks the exact unskipped test inventory against the jar. Expression evaluation, sampled animation poses, controller behavior and visuals remain unverified by this corpus.

The separate `:geckoNaturalistExpressionsReferenceTest` extracts 348 distinct `query.anim_time` or `q.anim_time` expressions that do not reference other game-state variables from the 28 current pinned Naturalist animation files and injects each into a controlled three-channel fixture. At nine selected ticks it compares rotation, position and scale axes against the actual GeckoLib animation processor, supplying the same full-name animation-time query to both; all 348 pass. The 27 shorthand expressions exercise the observed default in which the pinned runtime does not automatically populate `q.anim_time`, rather than asserting that the shorthand aliases the full name. One expression originally exposed a leading-decimal difference. Pinned-processor controls show that standalone `.3` and `-.3` evaluate numerically, while the tested leading-decimal tokens inside arithmetic and function expressions contribute zero. GeckoLib-parsed clips now apply that observed rule, and a non-Gecko control retains its prior behavior. The consolidated runner verifies a passing, unskipped expression inventory against the pinned jar. These are controlled evaluator comparisons, not playback of complete mod animations, live entities or a general Molang compatibility claim; other leading-decimal syntax remains unverified.

The same controlled lane also includes the six distinct Naturalist expressions using `query.life_time`, `query.vertical_speed` or `q.target_y_rotation`, including the two that reference `this`. Both runtimes receive explicit lifetime, vertical-speed, target-yaw and `this` inputs, varied across the sampled ticks. The two `this` expressions are additionally tested without supplying `this` to either runtime. All 354 expressions and the two unset-value variants pass together. This establishes evaluation for the tested inputs; it does not establish how a live mod or Minosoft populates any of those inputs, or what `this` should represent in a real animation.

Separate pinned-processor controls verify that unset `this`, `query.vertical_speed`, `q.target_y_rotation`, and selected unknown `query.` and `q.` names evaluate to zero in the tested controller setup, including when the unknown values occur in arithmetic. Minosoft's Gecko animation context defaults unset query names to zero, while explicitly supplied values take precedence; other variable namespaces remain strict. These bounded checks do not establish that every unknown query has this behavior in other GeckoLib versions, or whether a real mod or game should supply nonzero values.

Candidate preflight inventories query-looking names in exported animation expressions and records each name at its animation path for route-specific input review. This lexical inventory is a conservative aid to review, not a complete MoLang parser, proof that the value is populated, or a compatibility pass; expressions remain unassessed even when a query is listed.

A further pinned-processor control sets a bone's position to seven immediately before sampling an animation whose position expression is unset `this`; the sampled result is zero in that controlled setup. This does not establish `this` behavior under all blending, model, or mod callbacks. The current Naturalist adapter does not register the fennec fox route containing the `this` and vertical-speed expressions; elephant and hippo geometry routes exist, but live target-yaw query population has not been established.

Candidate preflight uses the same compatibility rule to flag compound leading-decimal expressions for author review and suggests a leading zero when the fraction is intended. Standalone numeric strings and explicit-zero decimals do not receive that specific warning; expression and live query context still require assessment.

The pinned controller comparison also delivers sound, particle and custom instruction events at the same timestamp. For the tested instruction arrays, GeckoLib 4.4.4 passes a bracketed list representation (`[instruction.one, instruction.two]`) to the handler; Minosoft retains that observed payload instead of joining entries with semicolons. Empty, single and multiple entries, punctuation and Unicode are compared. The comparison checks order and payload on every update, requires all three events to be observed, and restores a local snapshot after delivery to check that events are not replayed. Other payload structures, script execution and other versions remain unverified.

A real Minecraft world capture exposed a retained-manager loop-boundary failure in the original delta-driven path. The captured game tick reaches approximately 42.000000834 with an epoch of 2.000000954 (just below a two-second loop), and resets at the next sampled tick, 42.340000838. The old manager diverged from that reset onward: its maximum bone-matrix difference was 0.04132, while direct evaluator matrices remained within 0.000001. Changing only the loop comparison from float to double did not resolve the captured trace and was reverted.

The retained trace records the game elapsed time and the manager's precise and unscaled clocks near loop boundaries. With the old delta path, at game elapsed `1.9999999940395354` seconds the manager had already reset both clocks to zero; one sample later the game reset and the manager was approximately `0.017` seconds into the next loop. The game-side value comes from the observed absolute tick and epoch; the old manager was driven by per-frame `Duration` values converted to float seconds. Comparing at double precision alone did not fix the capture.

A second retained world capture exhibits the opposite boundary error. The game resets at tick `41.16000437736511` from epoch `1.160003662109375`, while the manager's accumulated clock is `1.9999999050050974` seconds and has not reset. The next sample arrives 0.041 seconds later; the manager then resets and stays behind the game, yielding an arm-matrix error up to `0.102277`. A direct pinned-controller test confirms that GeckoLib resets at this just-above-boundary timestamp. Both captures must be considered in a clock fix: shifting the boundary consistently earlier or later cannot satisfy both traces.

The timing-only sample sequences from both captures are retained in `src/test/resources/geckolib/world-loop-timing-traces.json`. The `:geckoWorldClockReferenceTest` lane replays each sequence through the pinned GeckoLib processor and Minosoft controller, checks the captured reference epoch and the entity age plus partial-tick clock, and compares rotation, translation and scale at running samples. Both pass with the entity clock. The separate `:geckoWorldDeltaClockControlTest` requires the old delta path to reproduce both errors. The consolidated report requires both named cases and treats a missing or skipped trace as incomplete. The traces contain timing and controller-state values, not model assets or screenshots.

The controller accepts an optional absolute animation tick and preserves its epoch across compatible snapshots. The skeletal entity feature supplies entity age plus its rendered partial tick. Both retained captures now pass through the actual retained manager and routed entity feature, including reload; maximum matrix errors are below `0.000001`. Reference comparisons also cover selected speed changes, paused playback, queued waits, transitions, events and restore points. Backward clock samples are held at the last observed value to avoid rewinding during a transient entity-tick race. Block-entity, item and armor routes now supply a shared monotonic 20 Hz clock: GeckoLib 4.4.4's default `GeoItem` and `GeoBlockEntity` clocks use client monotonic time, unlike its entity-age clock. Their actual game-rendered timing, start offset, live pause/visibility behavior, large clock resets and multi-instance lifecycle require further verification. These replays are not world framebuffer comparisons.

A registered diagnostic `GeoItem` now samples its default clock through the pinned Minecraft `GeoModel` and animation controller on each observed entity draw. The capture validates and retains tick, partial tick, first-tick epoch, animation tick, controller state and four bone channels. A 332-frame trace spanning more than three seconds is retained with reference and input hashes; `:geckoItemClockReferenceTest` replays its clock through the Minosoft controller and compares all four channels, including after snapshot restore. Static bind rotations are accounted for separately. GeckoLib's first animation tick is negative by the first partial tick, but this trace's subsequent sampled poses agree. This probe calls the model pipeline directly; it does not draw an item or establish live item, armor or block-entity route parity, pause behavior, custom `getTick` overrides, or multi-instance behavior.

The world capture additionally invokes the real pinned `GeoItemRenderer` in GUI mode after the entity lifecycle capture, using the registered item and the existing animation manager. It retains a separate background and rendered image, verifies a running controller, checks visible textured pixels, and records both image hashes. This is a Minecraft renderer visibility control; no Minosoft item screenshot or paired pixel comparison is implied.

`:geckoItemFeatureParityTest` also feeds the retained item timing trace to Minosoft's actual `ItemFeature`, with a registered item route, fixture content discovery and baking, and an injected clock. It compares four transform channels over the trace, verifies compatible reload state and requires a shifted-sample negative control to differ. The same trace drives the actual first-person held-item draw path for each hand in a dummy render context. It checks the resulting pose channels, verifies that the selected matrix comes from the first-person transform with an identity display transform, and confirms that the translucent pass does not advance animation. The fixture inputs must match the recorded capture hashes. This is not a Minecraft first-person transform comparison, actual GPU item pixels, GUI inventory rendering or live networking.

A separate 176-frame trace samples a real GeckoLib `GeoBlockEntity` default clock through the pinned Minecraft model and controller; the probe does not draw a Minecraft block entity. The same acceptance task replays that trace through Minosoft's routed `GeckoLibBlockEntityRenderer` in the dummy render context, checks four pose channels and a shifted-time negative control, and verifies that its translucent pass leaves animation unchanged. Block-entity game rendering, placement, reload and pixel parity remain unassessed.

The reference capture also calls the actual GeckoLib `GeoBlockRenderer` into an isolated GUI framebuffer, checks a uniform background and visible multicolored geometry, and retains both images and hashes. This exercises the renderer and the fixture's facing state, but it is not a placed world block or a comparison with Minosoft's pixels.

The optional `--placed-block` world phase registers a diagnostic Gecko block entity and its real `GeoBlockRenderer`, places it on the integrated server, verifies client tracking and world renderer calls, captures it at explicit full brightness, and then removes it. The capture waits for ten quiet ticks after the last renderer call and records any calls observed after client removal; a bounded timeout prevents a stale renderer from passing. Paired world images must show diagnostic colors only while the block is present. The consolidated world lane enables and independently verifies this phase. These are Minecraft reference images and lifecycle observations, not a Minosoft block-world replay or pixel parity.

The Minecraft client now retains reserialized `BlockUpdateS2CPacket` payloads received for diagnostic block placement and removal. The capture independently checks their hashes, ordering, coordinates and numeric state IDs. For content installed while a Gecko block-entity route is registered, the Fabric content bridge now creates a source-native block-entity host for that identifier; ordinary blocks remain ordinary. A retained packet pair is decoded and applied by Minosoft's actual block-update handler, with a test-only mapping from the captured state ID to that custom block. The test verifies custom block-entity creation, Gecko chunk-cache route selection, removal and renderer retirement, as well as cache reuse, replacement and route unregistration. Registering a route after the content block has already been installed does not upgrade it. This does not test Fabric block-state registry synchronization, network transport framing, a live Minosoft connection or paired world pixels.

When the placed-block probe runs, the Minecraft client also snapshots the actual block registry raw IDs and every state's raw ID and property values. The capture checks uniqueness, contiguous state IDs, its log count and the observed placement/removal packet identities; the acceptance report revalidates the snapshot and its digest. One standalone run observed 1,061 blocks and 26,657 states, with fixture state 26644; a previous separately configured run observed fixture state 26656. These are run-specific observations, not a Fabric registry-sync algorithm or a portable ID mapping. The snapshot supplies a reference for future state-ordering and synchronization tests.

The snapshot now also records each Minecraft property definition's ordered value list. For a further 1.20.4 capture, an independent check reconstructed all 26,657 state IDs by traversing blocks in numeric registry order, sorting property names and taking the Cartesian product of the recorded value lists; 431 blocks had multiple properties. Negative controls change the value order and state ID. This observation does not establish that Minosoft has the same complete definitions or that Fabric sends them, and it does not enable remote block-state sync.

The world lane also audits the actual Minosoft 1.20.4 test-session registry against that captured palette. It parses the reference properties using property objects on the local block states, looks up the complete state and compares the state's numeric ID, with a shifted-ID negative control. It installs content inferred from the hash-checked GeckoLib jar's blockstate assets and checks its property definitions against Minecraft. In one run all 26,644 vanilla states matched, 12 GeckoLib states existed at different synthetic IDs, and the fixture's one state was absent. Both GeckoLib blocks contain the same six facing values as Minecraft but the asset reader sorts them differently from the game's property definition. Thus the inferred ordering is not safe for deriving wire IDs. Counts, ordering differences, samples, and input hashes are retained in `minecraft-world/local-palette-audit.json`. The lane checks that this audit executed and its accounting is consistent; it does not treat missing or differently numbered states as passing synchronization. No remote registry remapping or live modded block delivery is exercised by this audit.

The Minecraft integrated server now changes an isolated block through all 12 GeckoLib example states, retaining each block-update object received by its client as a reserialized packet payload. The capture checks their order, positions, IDs against the observed palette and hashes. The Minosoft test supplies the captured state ordering to its complete-palette installer, then decodes and applies each retained payload through its actual packet and world handlers. This does not exercise transport framing, a live Minosoft connection or automatic Fabric block-state synchronization.

The same capture asks the pinned Fabric Registry Sync implementation to serialize its active registry map with its direct packet handler. It retains the combined payload and the source registry map; the Minecraft block-registry IDs are checked against the observed block palette. Minosoft's direct codec decodes the retained bytes and compares every entry with Fabric's map, with a truncated-payload negative control. A local run covered five registries, including 1,061 block entries. This is an invocation of Fabric's serializer, not an observed network handshake; it does not apply a block-state mapping or establish modded state synchronization.

The world lane additionally delivers that Fabric-generated payload in three fragments to Minosoft's real configuration handler and checks that no completion response is sent early. On termination it checks the completion payload and all 135 entity IDs in the captured map. The nine missing mod entity types are registered using dimensions and living/nonliving kinds independently recorded from the Minecraft fixture; their instantiated Minosoft types are checked against those observations. The test confirms that a GeckoLib block-state ID remains unresolved by this configuration path. It is an in-process handler replay, not a live network handshake or evidence for the behavior of those entity types beyond dimensions and kind.

The configuration handler retains the observed block registry's identifier-to-raw-ID map in session-scoped synchronization state, without treating block IDs as state IDs. The replay verifies all 1,061 captured block IDs, and a separate malformed-payload integration test verifies that duplicate block raw IDs are rejected before any completion response.

`FabricRemoteBlockStates` can build and atomically install a dense network state palette from authoritative ordered state definitions. Its configuration integration uses the loaded local vanilla state order and owner-registered mod state orders; it validates the full palette before applying it and acknowledges only after installation. The GeckoLib adapter offers an opt-in registration for the two example blocks of the exact SHA-512-pinned 4.4.4 jar; it rejects artifacts with different bytes. The acceptance lane invokes that adapter and separately registers the diagnostic block's captured order, feeds Fabric-generated registry bytes through the configuration handler, checks all 26,657 state identities and replays the 12 captured GeckoLib block updates. Incomplete, duplicate and sparse inputs are rejected without changing the installed palette. Fabric's direct registry payload does not contain mod state order; this registration is not automatically activated and does not supply orders for arbitrary mods. The configuration replay is in-process and does not establish a live network handshake or general modded state synchronization.

The opt-in `live_client_run.py --blocks-only` fixture now also launches Minosoft against the disposable Minecraft loopback server with the pinned example orders and an acceptance-only diagnostic block definition. In one run the real Fabric configuration reported `blockStatesMapped=true`; bounded client-world samples at the server's position observed the diagnostic block after placement and air after removal. The generated review links those samples and the Minecraft reference captures. This establishes the sampled live state lifecycle, not block-entity rendering or visual parity. That run also logged a separate `CommandsS2CP` warning for unknown command argument ID 50; it did not prevent the observed block lifecycle. The GeckoLib order registration is still opt-in and does not cover arbitrary mods.

The fixture now records its Minecraft command argument registry before the remote client connects. Its acceptance-only bootstrap installs the two observed development-only constant serializers at IDs 50 and 51 after checking their exact identifiers and serializer class. A later live block run passed the same placement, removal, Fabric mapping and reference-image checks without the command-tree exception. The reference fixture also makes remote alignment idempotent and disables spawning and clears nearby mobs before the block images, preventing unrelated mobs from contaminating the removal control. These fixture measures do not establish generic custom command argument support.

The live block lane now also captures Minosoft frames and samples its actual block-entity renderer while the server holds placement and removal behind separate barriers. A run observed the GeckoLib renderer submitting 27 draws, with 2,431 diagnostic-colored pixels present and none remaining after removal. This exposed and fixed a missing fallback texture-layer draw in the block renderer. The diagnostic definition explicitly supplies its reference block's non-opaque, luminous properties and its renderer's full-bright setting; these are fixture-specific registrations, not inferred support for arbitrary mod materials. The review links both clients' images and verifies image and state evidence, but does not establish cross-client pixel parity.

A subsequent combined live entity-and-block run passed its existing evidence checks with both block barriers enabled. It found a visible entity frame within 0.061 seconds of the sampled Minecraft animation phase, observed entity removal, and recorded 32 block-renderer draws with 1,477 diagnostic pixels present and none remaining after block removal. The runner now prepares each phase-search image independently because a focus change can reopen Minosoft's pause overlay, and waits for a complete playing-state player sample during camera alignment. These are asynchronous, fixture-specific observations, not synchronized world-pixel parity or general mod compatibility.

The block-only report can now be revalidated independently with `live_client_evidence.py --blocks-only`: it checks current selected-source and Minecraft fixture fingerprints, reference lifecycle and registry evidence, capture barriers, actual images, and the retained result. A fresh live run and separate recheck passed; changing a byte in a copy of its Minosoft frame was rejected, and a report from older source was rejected as stale. The fixture now realigns the remote camera immediately before block placement after a run captured only grass despite a valid renderer lifecycle. The successful run observed 18 renderer draws and 1,126 diagnostic-colored pixels, with none remaining at their positions after removal. These checks do not compare the two clients' pixels.

The placed-block Minecraft renderer previously loaded the inherited-mirror geometry while the Minosoft route loaded the explicit-mirror geometry; those earlier live frames therefore did not use identical model bytes. The placed renderer now uses a separately named copy of the explicit fixture, leaving the inherited-mirror clock and mirror controls intact. On its first actual draw it hashes the loaded resource; both the world and live verifiers require that hash and size to match the Minosoft fixture source. A fresh live run matched the 822-byte geometry hash on both sides, observed 55 Minosoft renderer draws and 2,437 diagnostic-colored pixels disappearing after removal. Animation phases and pixels are not synchronized or compared by this check.

The render-thread scene snapshot now includes each retained bone's transform ID and the column-major matrix packed for drawing, including hidden-bone handling. The live block verifier requires finite affine matrices and distinct bounded IDs for the root and arm, retains them with the paired frame evidence, and rejects malformed samples. A fresh live block capture retained these matrices for the placed pose and all six facing views. This provides live native transform inputs for further lighting comparisons; it does not capture GPU normal outputs or establish lighting or pixel parity.

The routed block-renderer integration replay now also compares both snapshot matrices component by component with the shared skeletal upload staging buffer after each draw in the retained block clock trace. It requires the expected two named bones and an untruncated snapshot. The replay uses the dummy render system: it verifies the snapshot against the CPU buffer supplied for upload, not the contents of a live GPU buffer or shader output.

The isolated OpenGL candidate renderer now reads back the actual skeletal uniform buffer after each pose upload and requires every float's bits to equal the staging buffer before drawing. The manifest records the checked pose and float counts, and strict candidate visual parity requires this record; a bundle with it removed is rejected. A cutout fixture passed all 12 views and the unshaded scale diagnostic passed all 68 views, including nonpositive scales. This verifies the production OpenGL buffer upload in the candidate harness, not a GPU readback from the live world draw or lighting parity.

The consolidated report verifier also requires the complete readback record for both candidate and scale bundles. For the pinned scale fixture it derives the expected matrix count from the exported bone inventory. Negative controls reject missing, malformed, truncated, or falsely marked readback records; the verifier does not independently repeat the OpenGL readback.

An additional static replay uses the placed frame's live matrices with the fixture's independently paired baked face inputs and the captured Minecraft packed normals and light directions. In one run the animation phases differed by 0.00716 seconds and the largest origin-aligned vertex/UV difference was 0.00455; all twelve reconstructed face shades differed by more than 0.005, with maximum absolute difference 0.26145. `acceptance/geckolib-reference-client/live_block_normal_review.py` revalidates the saved live evidence and face pairing and regenerates this comparison. This is a CPU calculation from asynchronous poses, not a live GPU normal capture, shader-output comparison, or production parity gate.

The later same-frame Minecraft block capture was also replayed using the retained Minosoft draw matrices and the production skeletal shader. The GPU and CPU native-shade calculations agree within 0.00000016 across twelve faces, and all unshaded controls pass. Against Minecraft's captured packed normals and light directions, all twelve faces differ by more than 0.005, with a maximum shade difference of 0.25779. The client poses differ by 0.03589 seconds and the largest origin-aligned vertex/UV difference is 0.02238, so this remains a diagnostic of asynchronous inputs, not a pixel parity verdict. The [replay report](../../../../content-forge/work/reviews/gecko-live-same-frame-light-20261207/report/index.html) and its adjacent JSON and JUnit artifacts retain the evidence; the standalone block result was reconstructed from the full run after checking the original source fingerprints and independently revalidated.

Reproduce this diagnostic with `python3 acceptance/geckolib-reference-client/live_block_replay.py --live <saved-live-run> --output <new-output-directory>`. The command verifies the capture and current source fingerprints, reconstructs the block result from a verified combined run when needed, runs the native pairing and GPU probes, and saves their results and JUnit records alongside the report. Retain the original live capture as well: its images, logs and manifest remain inputs to independent verification. This command measures the existing shader and does not make a compatibility gate pass.

The [extended live replay](../../../../content-forge/work/reviews/gecko-live-candidate-20261207/phase-report/index.html) additionally runs the experimental positive-determinant normal reconstruction on those retained native matrices. Its largest shade difference from the captured game values is 0.06408, with four of twelve faces differing by more than 0.005; the largest packed-normal component difference is 0.07087. The game and Minosoft poses remain 0.03589 seconds apart. On the same fixture evaluated instead at the game pose, the candidate shade matches all twelve captured game shade values in this run; the maximum change between the two native-pose candidate samples is 0.06408. The report independently verifies the paired geometry, same-pose normals and captured light controls before comparing these outputs. This separates the observed phase effect for this fixture from the same-pose calculation; it is not a general proof of the candidate. The candidate does not cover singular transforms, arbitrary reflection histories or flat-normal correction and is not used by production. Earlier GPU replay reports remain historical artifacts and their test-source fingerprints predate this extended probe.

The twelve local face normals and their corresponding retained live matrices have now been replayed through Minosoft's actual skeletal vertex include using GPU transform feedback. Every GPU shade agrees with the independently reconstructed CPU shade within 0.00000015, and each unshaded control returns 1. The static review binds the GPU test result, shader and probe sources, input hashes and individual face values. These are replayed draw inputs rather than a capture of the live draw's GPU output; the Minecraft and Minosoft frames remain asynchronous, and no framebuffer or parity pass is implied.

The placed-block capture now records the real Minecraft block renderer's controller tick, offset and four bone channels at its last rendered pose, and the Minosoft screenshot scene records its block renderer's controller and local bone pose in the capture frame. The live verifier checks the fixture's two-second linear wave, computes each sampled phase, and compares root Y rotation, arm X rotation, arm Y translation and arm X scale after correcting for the phase difference. In one live run the phases differed by approximately 0.583 seconds and all four residuals were below 0.000001; a modified arm translation is rejected by a negative control. The consolidated world verifier also checks the reference pose record. These are asynchronous pose observations corrected for this fixture's known wave, not synchronized images, a pixel-parity result, or a general clock guarantee.

After adding an explicit wave-definition precondition to the block-only verifier, a fresh source-matched live run also passed; its phases differed by approximately 0.736 seconds and the largest phase-corrected channel residual was below 0.0000002.

The live block barrier now sends the captured Minosoft controller phase to Minecraft and waits for a reference frame within 0.04 seconds; the verifier independently checks that bound and binds the phase to screenshot metadata. It reports overlap of diagnostic color masks as an exploratory image measurement. The first phase-matched run exposed zero mask overlap and geometry on opposite sides of the block center. The shared mesh uses GeckoLib's standing-entity basis, so the block renderer now undoes that basis for the reference's default north-facing block; an integration test checks the resulting matrix. In a subsequent live run, phase difference was 0.00036 seconds, mask intersection over union was 0.879, and 983 pixels had the same diagnostic hue. The standalone verifier rechecked that report. The images are asynchronous and have different world shading; this is not exact framebuffer parity or a general visual threshold.

The world reference now records all six matrices by invoking GeckoLib 4.4.4's actual block-facing transform with a bottom-center block origin. Minosoft's block renderer reads native direction or Fabric string facing values, applies the six reference orientations, and rotates about that bottom center. The consolidated world lane requires a separate renderer comparison across 17 cases: all six directions in native six-way and Fabric string states, four native horizontal states, and the no-facing default. A fresh consolidated world run passed all 14 lane checks; the maximum facing-matrix difference was 0.000000175 and an opposite-facing negative control differed by approximately 2. This matrix ladder is not a six-facing world framebuffer comparison and does not establish custom renderer overrides or arbitrary mod state semantics.

The diagnostic block now has six actual `facing` states. A live run first exposed an incorrect acceptance-only state order: Minecraft's north update decoded as down. The bootstrap now registers the observed north, east, south, west, up, down order, and the palette verifier checks both the order and the placed north state. The live lane then places a second, elevated block and changes it through all six states over the network. For each state it verifies Minosoft's block and renderer facing, captures both clients within 0.04 seconds of the same animation phase, checks their camera poses and phase-corrected bone channels, and retains a side-by-side image pair. A fresh run and its independent saved-report recheck passed; all six phase differences were below 0.039 seconds, and the largest bone-channel residual was below 0.000001. Diagnostic color-mask intersection-over-union ranged from 0.381 to 0.925; these thresholds are affected by the clients' different shading and are reported as observations, not a visual parity gate. A delayed packet replay exposed a completed-barrier timeout and then a same-section update coalescing issue; the fixture now accepts already-completed barriers and waits ten ticks before the separate single-packet probe. These are controlled fixture results, not arbitrary mod state-order inference or exact world-pixel parity.

The Minecraft placed-block texture-layer bind now retains its actual `Light0_Direction` and `Light1_Direction` uniforms and hash-checked 1.20.4 vertex and light-include shader sources. A GPU diagnostic converts those captured vectors to world space using the observed inverse-view matrix, checks them against the pinned overworld basis, and runs the actual Minecraft light function and Minosoft's skeletal shade function on the same seven normals. Six differ: for example, an X-facing normal produces approximately 0.497 in Minecraft and 0.600 in Minosoft; the largest difference in these samples is approximately 0.103. Reversed-light controls differ on three samples. The consolidated world lane verifies the input hashes, sampled values and control counts. These results identify a shading-path difference but do not establish a production fix: raw normal magnitudes, other camera poses and dimension effects, render layers and full framebuffer behavior still require reference checks.

The reference block renderer also records the 48 actual transformed vertex normals and the signed bytes produced by Minecraft's normal-packing function. The GPU diagnostic replays one normal per quad through the captured game shader inputs and compares raw, normalized and packed versions; the report independently binds the samples to the captured stream. In one frame, six of twelve quads had non-unit normals, four had a component clipped by packing, and normalization changed the game light by more than 0.01 for three quads. Packing did not change the final shade by more than 0.01 in that frame; a separate synthetic clipping control did, changing it from approximately 0.904 to 0.863. The Minosoft comparison currently uses normalized reference normals as a proxy, not a capture of Minosoft's own vertex normals, and does not establish a production lighting fix or framebuffer parity.

The placed-block draw also retains the 48 positions and UV pairs forwarded to the game buffer, with the same draw identifier as its pose and normal stream. The world and live evidence verifiers reject incomplete, non-finite, degenerate or mismatched records. The consolidated world lane evaluates the captured phase through Minosoft's fixture model and pairs all twelve baked faces with the game vertices using position and UV, after converting the captured view and aligning the overall origin. In a fresh run the maximum paired error was below 0.0000005; a changed UV control differed by 0.125. A GPU probe then runs Minosoft's production normal and shade functions on each matched native local normal and evaluated matrix, while Minecraft's actual packed normals and light uniforms feed its shader. The independently checked normal directions agree after normalization, but all twelve shade values differed by over 0.01, with a maximum difference of approximately 0.259. This is a phase-matched fixture replay using a separately evaluated native pose, not a capture of a live Minosoft draw or full framebuffer parity.

An experimental GPU control now reconstructs unnormalized normals from each paired native local normal and transform using the positive determinant's cube root, rotates them into the captured game view, applies signed-byte packing and runs the pinned Minecraft light function. In a fresh captured phase all twelve raw normal components were within 0.0000003 of the reference, packed normals matched at byte precision and sampled light values matched. The independent report verifier reconstructs the calculation and checks the captured bytes and shader results; its mutation control rejects changed inputs. The experiment is limited to this positive-scale, non-flat fixture and Overworld view. Negative or singular scales, separate normal-transform histories, alternate camera and dimension behavior, and live native shader integration are not established; this test-only formula is not a production change.

A separate pinned-renderer hierarchy ladder compares this experimental raw-normal reconstruction with GeckoLib's actual recursive vertices for five additional poses: uniform and nonuniform root scales, nested positive scales, large nested rotations, and scales down to 0.0001. All five match at the geometry test's normal tolerance. A reflected-root control is rejected by the reconstruction's positive-determinant precondition. A separate pinned-renderer counterexample reflects both the root and child: the child's final determinant is positive, but all 24 child vertices disagree with the collapsed-matrix reconstruction and the reference emits non-finite child normals. The final determinant alone therefore does not preserve the scale history needed for this case. This diagnostic does not establish how the live game packs or shades those non-finite normals. The ladder runs as part of the baked-geometry reference suite rather than changing production shading.

The reference client also runs an isolated Minecraft matrix-stack probe for identity, one nonuniform reflection and two consecutive nonuniform reflections, then calls the game's actual normal-byte packing function. In this axis-aligned control, the second reflection produced one positive infinity and two NaNs per input axis; the game packed infinity to 127 and NaN to 0. The nine resulting packed vectors are replayed through the captured game light function on the GPU, and the report verifier checks each input and output. This is an isolated game matrix-and-buffer control, not a live reflected GeckoLib block or a general result for rotated normals.

The reference client now also issues a separate actual GeckoLib block-renderer draw with nonuniform reflected root and child bone scales. Its diagnostic consumer captures all 48 normals and game-packed bytes without drawing them, then restores the prior bone scales. In the captured fixture, the 24 child vertices each emitted three NaNs and packed to (0, 0, 0). Replaying the six child quad normals through the captured Minecraft light function on the GPU produced 0.4 for each; the verifier binds the shader inputs to the captured vertex stream. This checks the real GeckoLib renderer and game packing but does not compare a reflected Minosoft draw, a displayed game framebuffer, or every possible reflection hierarchy.

The reflected renderer probe also records its animation clock, bone channels, positions and UVs. The world lane evaluates the same phase with the reflected scale overrides in Minosoft, pairs all twelve native and game quads using positions and UVs, and runs the matched native normals through Minosoft's production normal and shading functions on the GPU. In the fresh control, maximum position/UV pairing error was below 0.000001; all twelve sampled face-light values differed by more than 0.01 and the largest difference was approximately 0.548. The independent verifier checks the pairing, normal transforms and shader values. The native side is an evaluated fixture replay, not a live block capture or a full framebuffer comparison.

Face-pair evidence now retains the native local positions and UVs as well as the bone matrices. The report verifier independently transforms these vertices, converts the captured game positions to the same basis, recomputes the shared origin alignment, and checks a one-to-one four-vertex match for each ordinary and reflected quad. Mutation tests reject changed positions, face assignments and offsets. This strengthens evidence for the sampled fixture; it does not independently capture the live Minosoft mesh or prove framebuffer parity.

The world lane now generates a linked static block-light review with the ordinary Minecraft world capture and per-face tables for both ordinary and reflected poses. The tables show the two GPU light factors, their signed differences, and grayscale swatches of those factors. The swatches are not texture colors or framebuffer captures, and the page states that the native comparison is an evaluated replay rather than a live draw. The report retains the review's hash alongside its source evidence.

The world lane now treats the ordinary and reflected paired-face shader comparisons as explicit acceptance gates. Each of the twelve light factors must be within 0.005; the retained review and diagnostics remain available when either gate fails. This is a bounded shader-factor tolerance, not an image-pixel or full material parity claim. The earlier requirement that the current lighting mismatch remain large has been removed so a future fix can pass instead of invalidating the diagnostic.

The paired light-factor gates now execute Minosoft's actual `run_skeletal` vertex include with the retained native normals, transform buffer and draw-state uniform, using OpenGL transform feedback to capture its tint. A separate normal-helper probe retains its own value, and an unshaded control must return 1.0. The two agree on the current fixture, but the parity gate uses the production vertex output so a later change to the draw path is measured. This remains an isolated GPU replay: lighting and texture multiplication after `run_skeletal`, the live renderer, and framebuffer pixels are not covered by this particular test.

A rotated normal-scale ladder now queries the actual Minecraft matrix stack and byte packer for 14 isolated scale cases, sampling all three axes: identity, uniform positive and negative, nonuniform positive, each reflected axis, paired and triple reflections, tiny positive scales, and each zero axis plus full collapse. The GPU diagnostic replays all 42 packed game normals and the corresponding synthetic native transforms through the respective shader paths; a hash-bound static table retains the raw values and results. In the pinned run, uniform negative and odd-axis nonuniform reflections produced extreme finite game normals, while zero-scale cases produced non-finite components. These are isolated matrix and shader controls; the two paths are not matched world views, and this is not a rendered cube or parity gate.

The [layered scale normal audit](../../../../content-forge/work/reviews/gecko-scale-normal-history-20261207/report-v2/index.html)
now checks a fresh pinned recursive-renderer capture across all 68 views and
816 cube faces. A CPU final-matrix candidate compared against 540 positive-scale
faces has maximum raw-component error below 0.0000013 and identical packed
bytes; 12 reflected faces also qualify and match within 0.0000006. Another 264
faces have zero scale, nonpositive or near-zero determinant, or non-finite
reference normals and are explicitly not evaluated by this candidate. The
audit verifies the capture test, current source and fixture fingerprints,
neutral face basis, per-face vertex agreement and sample inventory. It uses
captured reference matrices, not Minosoft's normal buffer, a production shader,
camera-space world lighting or framebuffer pixels; it does not close either
world-lighting gate. `acceptance/geckolib-reference-client/scale_normal_history_audit.py`
regenerates and verifies the static table.

The [extended table](../../../../content-forge/work/reviews/gecko-scale-normal-history-20261207/native-report/index.html)
also evaluates the candidate using model-derived Minosoft bone and diagnostic
cube matrices. For the same 540 positive-scale faces, the maximum raw-component
error is below 0.0000014 and packed bytes match; the 12 comparable reflected
faces also match their packed bytes. The other 264 remain unevaluated. This is
a CPU replay of model-derived matrices, not a native GPU capture or a production
lighting fix. The earlier table predates this audit-script change.

The [GPU scale-normal replay](../../../../content-forge/work/reviews/gecko-scale-normal-history-20261207/gpu-report/index.html)
now runs the experimental candidate on the model-derived matrices for all 540
positive-scale faces. The maximum raw-component difference from the captured
reference was below 0.0000017; packed values matched within 0.0000001, and 45
reversed-normal controls changed the result. The GPU verifier checks every
sample, inventory, input and source fingerprint, and the passing test result;
mutation tests reject altered and missing samples. The other 276 faces,
including all reflected and zero-scale cases, are not evaluated by this GPU
test. It uses the experimental candidate and synthetic identity view, not the
production shader or a framebuffer. The reusable Gradle task is
`:geckoScaleNormalHistoryGpuTest`; it accepts `geckoScaleNormalReference`,
`geckoScaleNormalStages`, `geckoScaleNormalLight`, and `geckoScaleNormalOutput`
properties. The added Gradle task changes the build fingerprint, so older live
and consolidated reports require regeneration for current-source status.

A pinned Minecraft matrix-stack test now constructs three numerically identical final position matrices: identity, two cancelling positive nonuniform scales, and two cancelling reflected nonuniform scales. The positive history retains the identity normal matrix within 0.00001, whereas the reflected history produces non-finite normal-matrix entries. The reflected position matrix also contains signed-zero differences, which the comparison treats as numerically equal. This directly tests why a normal calculation based only on the final numeric position matrix cannot reproduce both histories; it does not implement a replacement normal buffer or establish rendered parity. The complete pinned reference lane passed 302 tests without skips; the [retained results](../../../../content-forge/work/reviews/gecko-scale-history-20261207/html-report/index.html) include a source and reference fingerprint manifest.

The independent verifier now recomputes the native shade for every one of those 42 samples as well as the Minecraft shade. For this ladder's orthogonal rotated-axis matrices it derives the transformed axis from the corresponding matrix column, including reflected and collapsed scales. It rejects a modified native shade; this checks the reported native shader output against the ladder inputs and does not make the two shading models match.

Content Forge now generates a retained Blockbench scale ladder with two nested, rotated cubes and 14 named scale cases, alongside the original two clips. Two isolated generations produced identical geometry, animation and texture exports, and reopening the retained editable source reproduced them. Minosoft's integration fixture verifies hashes, hierarchy and sampled scale values at five times per case. Its pinned GeckoLib candidate geometry, hierarchy, processor and animation checks passed 19 tests without skips after raising their bounded clip limit to 16. Candidate preflight correctly reports negative and zero scale for review; this fixture does not establish rendered shading parity.

The retained scale fixture also has an isolated native GPU review with four neutral views and four samples for each of its 16 clips. Its shared camera exposes very small and collapsed cases: one sampled pose had no pixels with all triangles reduced to zero area, and three projected to at most a few pixels. The capture records and labels those cases. Empty normal-sized geometry is still rejected, and a separate classification test checks collapsed, subpixel, low-pixel, unexpectedly empty, unsupported-camera and non-finite controls. These are Minosoft-only images, not a GeckoLib reference or framebuffer parity result; the upstream visual capture still excludes non-finite normals.

The consolidated acceptance runner includes dedicated scale-ladder upstream-vertex, native-render, and partial paired-diagnostic lanes. The reference capture retains all 68 named views with exact clip times and normal values, encoding non-finite components explicitly and marking frames unsafe for the standard reference renderer. In the pinned run, 22 frames were unsafe: 13 included non-finite normals and 10 included extreme finite normals, with overlap. The independent verifier checks every vertex, classification, frame name, time and fixture hash. A static review pairs each native image with the corresponding reference-normal status. A separate diagnostic renders the other 46 reference poses and native poses with the same Minosoft shader, camera and texture; two pairs differ by one pixel each in the pinned run. These are not Minecraft framebuffer images. The partial capture is explicitly rejected by strict parity verification, and the excluded normals and world-lighting discrepancies remain unresolved.

The scale capture also calls the pinned Minecraft buffer's actual normal-byte packer for every captured component, including non-finite and extreme values. The verifier independently reproduces the float clamp, multiplication and truncation and rejects altered bytes. The review labels zero packed vectors and saturated components per pose; in the pinned run some unsafe poses have 48 zero packed vectors and others have saturated values. These bytes use the standalone reference capture's coordinate system, not the camera transform of a live world draw. They provide a full scale-history test input, not a production lighting fix or additional visual-parity result.

The paired scale diagnostic isolates the faces of `clip-13-sample-2.png`, one of the two one-pixel differences in the pinned run. Two adjacent child faces differ at the same pixel; substituting CPU-transformed native positions into the reference quads matches the reference image, and changing the triangle diagonal does not remove either isolated difference. The captured fragment inputs agree at the sampled coordinate, while matched world positions differ in their last float digits. This evidence points toward a coverage or transform-precision boundary but does not prove the exact rasterization cause. The acceptance verifier checks the isolated images and their pixel counts as well as the paired images.

An additional unshaded geometry diagnostic now renders all 68 native and GeckoLib vertex views, including the 22 poses whose reference normals cannot enter the standard shaded diagnostic. For those 22 poses it replaces reference normals with zero and identifies each replacement in the manifest and on the sheet; shading is disabled for both sides for every pose. The pinned run produced identical paired pixels at this diagnostic's fitted camera, including one collapsed and three very small projections. It is not a normal, lighting or Minecraft-framebuffer comparison, and the strict candidate visual-parity gate explicitly rejects its manifest. The consolidated runner verifies the fixture and capture hashes, affected-frame inventory, paired images and isolated-face evidence.

The optional Minecraft client lane also renders this same generated scale ladder through GeckoLib in an isolated unshaded GUI and compares all 68 views against the fitted Minosoft geometry diagnostic. It captures and checks a repeat of every frame, binds clip, tick, yaw and fitted-camera markers to the reference timeline, checks the actual root and arm scale channels against the fixture keyframes at each sampled clip time, and independently rechecks image hashes, crops and pixel comparisons. In the pinned run, 55 pairs matched, 11 differed, and two had no foreground in either image and were explicitly unassessed. The differing frames cluster at zero-scale poses; this is a failing diagnostic gate, not a blanket scale-parity claim. The native reference-normal substitutions and unshaded game render do not assess lighting, world rendering or production materials.

The scale GUI probe now retains the actual game depth state and native test-only `LESS` and `LEQUAL` controls for all 68 views. In the pinned run, the game used `LEQUAL` with a 32-bit floating depth attachment; the native diagnostic used `LESS` with a 32-bit normalized depth attachment. All 11 baseline disagreements had identical foreground silhouettes and differed in overlapping face color. Forcing native `LEQUAL` reduced pixel differences in four poses, increased them in two, and left all 11 poses differing. The state control does not change production rendering or explain the combined depth-format, projection and degenerate-face effects.

The native scale diagnostic additionally renders each pose into a separate 32-bit floating-point depth framebuffer under both `LESS` and `LEQUAL`. The verifier checks the actual attachment type, every control image, and every game comparison. In the pinned run, floating depth plus `LEQUAL` reduced differences in two poses but still left all 11 differing. For example, `clip-14-sample-3` changed from 272 differing pixels to 237, while `clip-1-sample-2` changed from 100 to 103. Matching those two depth-state properties alone is therefore insufficient; the float-depth captures remain test-only and do not replace the strict baseline.

For the scale fixture the position-and-UV face correspondence is now retained for all poses, including an ambiguity count, and the game-emitted reference vertices are replayed through the same native float-depth controls. In the pinned run every face correspondence was unambiguous and preserved the same order. Native and reference vertices produced different float-depth images in two views, by one pixel each; all 11 game comparisons still differed when using the reference vertices. This rules out a simple face-order mismatch for this fixture and shows that substituting the captured vertices does not close the GUI gap, but it does not isolate the remaining projection, viewport or depth arithmetic.

An opt-in `geckoScaleViewportWidth`/`geckoScaleViewportHeight` control renders native and reference vertices into a full-size floating-depth framebuffer and compares its centered crop only when both the captured Minecraft framebuffer and the actual game OpenGL viewport match those dimensions and origin. In a 1708×960 pinned run, the control improved three poses but all 11 baseline-differing poses remained different. The native and reference full-viewport controls differed in five views; for `clip-12-sample-3`, the game comparison differed by 132 pixels with native vertices and 83 with reference vertices. This is evidence that vertex arithmetic can affect the result in that control, not a production framebuffer or a general fix. The ordinary 256×256 baseline images were unchanged across all 68 poses.

An additional opt-in experiment combines that viewport with a 32-bit floating-depth framebuffer, `LEQUAL`, and the test-only reconstructed Minecraft GUI depth calculation. Against the retained game captures, native positions match 65 visible poses and differ on one; captured GeckoLib vertices match all 66 visible poses. Two empty poses remain unassessed. In the zero-X-scale midpoint, native and CPU-transformed native positions produce identical images that differ from the game by 34 pixels, while the captured reference vertices match the game. All 12 isolated native and reference face images match in this experiment, so the remaining discrepancy appears when faces are combined; its cause is not established. `acceptance/geckolib-reference-client/scale_depth_experiment.py` generates and verifies a static report, including image hashes and isolated faces. This experiment changes the test shader and framebuffer and is rejected by the strict production parity gate; it does not replace the baseline or establish production parity.

For each of the 34 differing pixels, the experiment also retains depth and color from all 12 isolated faces. Selecting the closest depth, with later faces winning equal-depth ties under `LEQUAL`, reconstructs both composite colors at all 34 pixels. Native and reference select different faces at each pixel (native face 8 versus reference 9 at 22 pixels, 6 versus 9 at 10, and 8 versus 11 at two). The observed depths are extremely close. This identifies differing depth winners in this particular experimental capture; it does not prove which preceding floating-point operation caused them or establish production behavior.

The same experiment has been regenerated against the source-matched game and scale captures after adding bit-exact GPU uniform readback. Its verifier now requires all 68 readback records and the fixture's 48 uploaded floats per pose. The result remains 65 matching native poses, one differing native pose and two unassessed empty poses; the captured reference vertices match all 66 visible poses. All 12 isolated face images match and the same 34 composite pixels select different depth winners. This rules out a mismatch between the uploaded OpenGL uniform buffer and its staging data in this experiment; it does not isolate vertex arithmetic or reproduce the production framebuffer.

For that midpoint, thirteen hybrid controls retain reference face order, UVs and normals while replacing CPU-local positions with captured reference positions for individual faces and one selected pair. Replacing reference face 6 alone reduces the 34-pixel difference to 24; replacing face 8 alone reduces it to 10. Replacing both makes the hybrid image identical to the reference image. The verifier rechecks all retained images and pixel counts. This localizes the experimental composite discrepancy to position differences in those two faces for this pose; it does not identify which upstream or native arithmetic operation introduced them, or imply a production fix.

The pinned reference capture can now observe the matrix and untransformed vertices passed to GeckoLib's public quad-emission method; the experimental native capture retains corresponding pre-transformed cube positions and bone matrices. A separate, hash-bound `scale_quad_stage_review.py` checks all 48 vertex correspondences and fits an affine cube transform for each cube. For the child cube containing faces 6 and 8, the fitted cube positions have a maximum residual of approximately 7.1e-9; composing that fit with Minosoft's bone matrix differs from GeckoLib's combined matrix by at most 1.38e-7. This is an approximate fit to captured data, not a reconstruction of float operation order, and it does not prove the cause of the depth ordering or establish parity.

The same reference capture now records the pose-stack matrix immediately before each cube is rendered. After adjusting for the standing basis already baked into the native mesh, the root bone matrices match in the sampled zero-X pose, while the child matrices differ by up to 1.0e-7 before the cube rotation is applied. This bounds the source of disagreement to include child hierarchy composition; it does not identify a particular operation or exclude additional cube-transform rounding.

The capture now separately exercises the pinned reference's public bone-preparation function on the parent stack and on an identity stack before multiplying parent by local. For the sampled child, the sequential reference calculation reproduces the observed matrix exactly; parent-times-local differs by up to 1.0e-7 and closely tracks the current native matrix. A test-only native calculation applying the same sampled child operations directly to the captured parent also reproduces the observed reference matrix exactly after basis conversion. However, replacing only the native child matrix in the experimental GPU render leaves its image unchanged and still 34 pixels different from the reference. The reference quad positions plus combined matrices do match. This one pose therefore shows that changing bone operation order alone does not resolve the composite discrepancy; cube position baking or its interaction with depth must also be assessed. No production change or broad parity claim follows from this control.

An opt-in GPU control now feeds those observed reference quad positions and combined matrices into the same experimental shader, retaining reference UVs and face order. At the zero-X midpoint its image matches the captured-reference-vertex replay exactly and differs from the CPU-local pre-baked path at 34 pixels. The report verifies the observed reference inputs, source and test hashes, and image differences. This demonstrates a viable alternative transform arrangement in this one unshaded experimental pose; it does not implement that arrangement in production or establish broader parity.

For that same pose, captured intermediate matrices first diverge at the final
translation away from the child cube pivot. A test-only model-derived control
that reassociates the float additions for this translation reproduces both
captured cube matrices and eliminates the 34-pixel difference. The static
experiment report independently checks the arithmetic and retained images.
This is one sample using a captured parent matrix, reference quad positions,
and reconstructed GUI depth; it does not establish a general arithmetic rule
or change production rendering. The remaining poses and actual rendering path
still require comparison before a compatibility claim.

The reference observer can also retain the final cube-translation stages for
all 68 scale-ladder views via `gecko.scaleCubeAuditOutput` (with
`gecko.repository` set to the Minosoft checkout). The standalone
`acceptance/geckolib-reference-client/scale_cube_stage_audit.py` checks capture
and fixture hashes, completeness, and float32 arithmetic. In one pinned run,
reassociated arithmetic reproduced the reference translation for all 136 cube
samples; the ordinary association matched 16. These comparisons start from
the reference's pre-translation matrices, so they neither establish native
bone and cube matrices for those views nor verify production framebuffer parity.
The same capture now separately computes cube-stage controls from Minosoft's
bound model, evaluated animation and hierarchy matrices for all 136 samples.
Before the cube operations, 57 matrices match the reference exactly; the
largest element difference is approximately 1.2e-7. After the experimental
reassociated cube translation, 14 match exactly, with a largest element
difference of approximately 1.8e-7. The audit checks the selected native
source and fixture fingerprints as well as the two complete sample sets. This
is a CPU matrix diagnostic using production bone transforms and test-only
cube composition; it does not capture the native GPU path. These results show
that cube addition order alone cannot make the whole ladder bit-identical.
A separate test-only control now composes each bone's evaluated local operations
directly onto its model-derived parent, without supplying a captured reference
matrix. For the 68 child samples, 59 matrices match the reference exactly,
compared with one using the production parent-times-local composition; the
largest remaining element difference is approximately 6.0e-8. The same control
matches 59 of 68 root matrices. This supports testing sequential composition
further, but does not establish framebuffer parity or justify a production
change by itself. `acceptance/geckolib-reference-client/scale_cube_stage_capture.py`
accepts the nine pinned reference jars, Java home and a new output directory,
runs the capture, checks its JUnit result and writes the audited comparison.
Extending that control through both cube-pivot translations, using reassociated
float additions for each, produces exact reference cube matrices for both cubes
in 59 of 68 views. The same nine views differ for both cubes, with maximum
element difference approximately 6.0e-8; they sample negative and tiny
positive scale animations. The audit independently checks both translation
calculations and identifies the differing views. This is still a test-only CPU
control using model-derived poses and geometry, not a production renderer or
framebuffer comparison; the remaining shared pose differences need tracing.
The nine remaining views were traced to sampled root scale values: the pinned
reference interpolates the authored decimal constants before rounding the pose
to float. Gecko numeric keyframes now retain their parsed double values for
interpolation.
A fresh pinned ladder capture matches all 136 reference scale vectors exactly.
The test-only sequential bone and reassociated cube controls also match all
136 captured cube matrices, while the current production bone composition and
pre-baked cube rendering remain different paths. A parser regression checks
both sides of the negative-scale midpoint. Other keyframe types, easing
precision and production framebuffer parity still require independent checks.
An additional exact pinned-controller regression samples numeric linear scale
keyframes at decimal times on both sides of a keyframe. It exposed early float
rounding of the interpolation fraction; the numeric linear path now retains the
double fraction until the final pose conversion. The full pinned controller
lane passed all 146 tests without skips, and a fresh scale-stage capture still
matches all 136 scale vectors and test-only sequential cube matrices. This
does not establish exact precision for non-linear easing or arbitrary expressions.
Two further pinned processor cases cover numeric strings and mixed numeric and
arithmetic-expression scale keyframes at 13 times, including decimal samples
on both sides of the keyframe. The evaluator now retains Gecko expression
results through interpolation before converting to float. Both cases match the
reference exactly in those samples, and the full pinned controller lane passes
148 tests without skips. Other expression forms, query timing and non-linear
easing still need exact precision comparisons.
Four additional pinned processor cases sample quadratic, sine, back and step
easing at 13 times each. The first three exposed float rounding in the easing
fraction; built-in Gecko easing now retains double precision through
interpolation, while the public float easing interface and custom resolver
remain float-based. Those four cases match the sampled reference floats exactly
and the full controller lane passes 152 tests without skips. This does not
establish exact precision for all easing functions, easing arguments, custom
resolvers or arbitrary expressions.
The exact processor comparison now also covers exponential, circular, elastic
and bounce easing and selected decimal back, elastic and bounce arguments.
These exposed three further differences: decimal argument precision, easing at
the start of a keyframe segment, and intermediate clock rounding. Gecko
keyframes now retain numeric argument precision, exact boundaries start the next
segment, and sampled Gecko interpolation uses tick-space arithmetic; positive
loop times also avoid an unnecessary rounding operation. The pinned controller
lane passes 160 tests without skips. The covered arguments and sample times do
not establish the full easing catalog or arbitrary custom resolver behavior.
The pinned processor ladder now exercises all 30 in/out/in-out combinations
across the ten built-in easing families, plus step and Catmull-Rom, at 13 times
on three-axis scale and position channels. It also retains the four selected argument
cases. All sampled output floats match, and the full controller lane passes
220 tests without skips before the separate rotation checks below. This covers the listed default easings and selected
arguments for one fixture; other arguments, exact-boundary layouts,
versions and custom easing registrations remain outside that claim.
Five further pinned processor checks compare all three rotation axes at the
same 13 times using linear, quadratic, sine, back and exponential easing. They
use Minosoft's actual float degree-to-radian conversion and a 1e-6 radian
tolerance; the largest observed difference is approximately 1.2e-7 radians.
Exact values differ in some samples. The complete controller lane now passes
225 tests without skips; this rotation tolerance is not a framebuffer or
bit-identical rotation claim.
For those five rotation cases, two test-only controls retain double precision
until the final float radian value: one interpolates degrees before conversion,
and the other interpolates radian endpoints. Each matches all 195 sampled
axis values exactly. The control is calculated from the fixture's authored
endpoints and does not pass through the production pose, transition, layer or
transform paths.
The production Gecko pose now also retains sampled double-precision degrees
alongside its float representation. Unmodified full-weight replacement layers
retain them through the controller, and the transform converts them to radians
only at application; partial and additive layer blends fall back to float angles.
The pinned reference checks actual transform-applied angles for the five cases
and all 195 sampled axis values match exactly. Separate tests check the
full-weight, partial, additive and pose-blending retention rules; the full
controller lane passes 225 tests without skips. This does not establish exact
transition or multilayer parity, matrix parity or production framebuffer parity.
A five-tick startup transition now compares all three transform-applied rotation
axes at 13 timestamps against the pinned processor. The pose blend retains
double-precision rotations when both endpoints are known, including a zero
endpoint; unknown nonzero endpoints retain the float fallback. With the
reference absolute clock, all 39 sampled axis values match exactly. With float
delta updates, 33 match exactly and all are within approximately 6.0e-8 radians.
A test-only control supplied the reference tick fraction also matches all 39.
That run covered one zero-to-constant transition; other source poses,
interruption, weighted layers and production framebuffer behavior require
separate comparisons.
Two pinned absolute-clock trigger cases now use a nonzero source rotation and
either let it settle or interrupt its startup transition, then restore a
controller snapshot partway through the triggered transition. The settled
case matches 45 of 57 sampled axis values exactly (largest difference about
6.0e-8 radians); the interrupted case matches 44 of 48 (largest difference
about 3.0e-8 radians). Both pass the 1e-6 radian gate, and the full controller
lane passes 229 tests without skips. A subsequent endpoint trace showed that
the pinned processor transitions from its already-rounded source radians to
the incoming precise angle. Minosoft now retains a radian-space transition
value and applies that endpoint order when both rotations are known. The same
settled and interrupted cases now match all 57 and 48 axis values exactly;
the zero-to-constant absolute-clock case still matches all 39. These bounded
checks do not establish exact arbitrary-transition, weighted-layer or
framebuffer parity.
The same settled and interrupted trigger probes now also use an incoming
rotation that changes after the transition. Initially two sampled axes in each
case differed because the absolute controller clock was converted back to a
float delta before pose sampling. The absolute-clock path now passes the
double-precision elapsed delta into the controller; the existing event-time
rounding and delta-driven path remain unchanged. Both animated-target cases
and both constant-target controls match all sampled angles exactly, including
after snapshot restoration. The pinned controller lane passes 231 tests without
skips, and local controller and event tests pass. The transition ladder now
also checks half and double playback speed for settled and interrupted cases
with constant and animated targets. All sampled axis values match exactly
across these 12 combinations; the pinned controller lane passes 239 tests
without skips. A separate local test verifies that an animated absolute-clock
pose holds through a stale timestamp and that a later pose matches a snapshot
replay. The stale-clock test does not compare against GeckoLib; other speed
changes, clock discontinuities, live rendering and weighted layers require
additional evidence.
A newly added changing-speed trigger transition currently fails the pinned
controller lane in both delta and absolute clock modes. After a triggered
transition begins, changing speed from 1 to 0 causes the reference to report
no current clip while the trigger remains active, then clear the trigger on
the next paused update and resume the base predicate. Minosoft retains the
triggered clip. The tested schedule subsequently reaches a maximum rotation
difference of about 1.27 radians. Separate diagnostic traces cover settled
and interrupted sources and pausing immediately or after one transition
sample. A simple hold-last-pose change was rejected because it also broke an
existing queued-animation reference case and did not match repeated paused
updates. The full pinned controller lane currently has two failures; its
previous passing count predates these checks. The precise lifecycle and
reset-pose behavior need further reference comparisons before a fix.
The opt-in observer now also records the pinned controller's state, queue size,
tick offset and bone snapshot/reset metadata through public accessors and
selected reflected fields; it does not reproduce the reference implementation.
For the animated-root trace, the first zero-speed update leaves the last
rotation in the reference snapshot, marks its rotation channel inactive, and
records the reset tick. At the next half-tick sample the controller is stopped
and the observed rotation is halfway toward the fixture's zero rest pose; the fixture's
reference reset time is one tick. On base-animation resumption the saved
snapshot is used again. This explains why holding the last displayed pose is
insufficient, but other reset times, channels and animation states have not
yet been checked.

Another control constructs combined cube matrices from Minosoft's bound model rotation and pivot data and its test-only sequential bone calculation, while still using the reference's unrotated quad vertices. The root matrix matches the captured reference, and the child matrix differs only in translation by at most 1.9e-8. Its image nevertheless retains all 34 differences. Substituting only the reference child X translation makes the image match the reference; substituting only Y or Z does not. These controls are tied to one zero-scale pose, the experimental GUI shader, viewport and GPU driver; they do not establish the exact operation causing the X rounding or prove a production fix.

The same geometry run now separately probes all 816 matched faces on the GPU. It runs the pinned Minecraft light include on the captured packed normal with fixed light directions in the standalone capture basis, and Minosoft's production normal and shade functions on the matched native input and matrix. The independent verifier checks the frame and face inventory, reference bytes and shader calculations, and separately reconstructs native normals for well-conditioned matrices and exactly zero matrices. In the pinned run this checks 684 transforms; another 132 near-singular samples match at least one candidate direction from the two bounded shader branches, allowing either sign. The exact branch and sign for those 132 remain unchecked because the float arithmetic is sensitive to rounding. Of the shader samples, 811 differed by more than 0.005, with a maximum difference of about 0.593. This controlled comparison is not a live world draw, rendered lighting comparison, or parity pass; in particular Minosoft's current directional shade uses a different lighting scheme.

The diagnostic retains the rounded nanoseconds and float deltas from the old path, and their sums since the observed game epoch. At the disputed sample the absolute game clock is `1.9999999940395354` seconds, while separately rounded frame durations sum to `2.000000013` seconds and float inputs sum to approximately `2.000000098720193` seconds. The delta conversion had already crossed the boundary before the controller comparison; a double comparison cannot recover discarded time.

The world parity runner now asks Gradle to continue to the routed-feature comparison if the pose task fails. When either task writes evidence, the failed consolidated lane links its manifest-bound result and reports finite matrix errors directly; invalid or mismatched result manifests are rejected. Replaying the failing retained capture runs both tasks: the routed feature also differs at the loop boundary, with root error `0.026702409` and arm error `0.041319482`. This shows the same timing issue through the routed feature, not a live framebuffer result. The lane remains failed and absent result files are not treated as passing tests.

An independent pinned-controller probe feeds the captured absolute timestamps directly to GeckoLib 4.4.4 and checks its internal tick offset: the controller retains the startup epoch at the below-boundary sample and resets at the next sample. The two retained traces confirm that Minecraft's observed animation tick equals entity age plus the recorded float partial tick for their 497 samples. Other game states and rendering routes still need independent clock evidence.

The skeletal entity feature also includes its render interpolation fraction when supplying `query.life_time`, using the entity's integer age and `EntityRenderInfo.partialTick`. The pinned reference lifetime comparison includes fractional ticks at normal and double animation speed, and core tests cover fraction bounds and non-finite input. A live query capture and the armor, item and block-entity routes remain unverified.

Candidate preflight now compares exported cube origin, size, rotation, rotated-cube pivot and bone ownership against the Blockbench source, including the Bedrock axis conversions. For unambiguous outliners it also compares all exported bone names, parentage, pivots and rest rotations, including empty bones; missing, extra, reparented or moved empty bones are flagged for review. Disabled or exporter-generated groups can require manual interpretation. It detects moved, resized, differently rotated or reassigned cubes even when the count is unchanged, and reports uncomparable or over-limit input for review. One-to-one pairing handles overlapping tolerances without depending on export order; a bounded search reports ambiguous inputs for review if its budget is exhausted. Loose or ambiguous source hierarchies are reported for review. Unrotated cube pivots are ignored because Blockbench omits them from the export. A retained isolated Blockbench-generated rotation ladder verifies two differently rotated cubes and pivots, in addition to mutated source/export controls; two independent generations reproduced its geometry, animation and texture bytes. Matching cubes do not verify materials or all source-to-export behavior.

The candidate box-UV comparison now uses the exported cube's own mirror flag, consistent with the tested GeckoLib 4.4.4 behavior; an omitted cube flag no longer inherits a bone mirror for that comparison. The audit separately retains its review finding when a mirrored bone has a cube with an omitted flag. Regression controls cover omitted and explicit cube flags against mirrored and unmirrored source geometry.

Candidate preflight also recognizes bone-level `inflate` as a known geometry field. Its existing source-to-export check compares the effective cube inflation, including a cube override or inherited bone value, and flags mismatches or values it cannot compare. This removes an incorrect unknown-field finding; it does not expand the visual or cross-version coverage of inflation.

The bone hierarchy comparison runs independently of cube pairing. Regression controls remove a cube or make its dimensions uncomparable while also changing a bone parent, and require both findings. A malformed source outliner is reported even when a cube count mismatch prevents pairing.

The same source audit compares pivots and rest rotations on the cube-owning bones and their ancestors, with Blockbench's Bedrock axis conversions. A second retained Blockbench-generated fixture has distinct nonzero rotations on both nested bones and both cubes; two independent generations reproduced its geometry, animation and texture bytes. Its candidate-specific pinned geometry and animation comparisons and all twelve paired native-shader views pass in the tested run. These checks do not cover every bone or animation feature and are not Minecraft game-framebuffer comparisons.

For box-UV cubes, candidate preflight also compares source UV offsets and mirror flags with the exported cube mirror state, while keeping them paired with the corresponding cube geometry. For supported per-face UVs it compares face presence, rectangles and rotation, including the Bedrock top/bottom reversal. A retained synthetic project with six asymmetric face rectangles was exported twice by Blockbench with identical source, geometry, animation and texture bytes; its pinned candidate comparisons and all twelve paired native-shader views pass in the tested run. Missing, malformed, mirrored per-face or material-specific UV properties remain flagged for review. Offset, inherited mirror, override and mismatch cases have synthetic audit tests; independently authored nondefault box-UV fixtures and broader per-face combinations remain open.

The retained inherited-mirror diagnostic exposes a target-specific difference: Blockbench can export a mirrored box cube through `bone.mirror` while omitting `cube.mirror`, but the pinned GeckoLib 4.4.4 baker uses the cube flag. Candidate preflight flags this case even if the source matches the Bedrock inheritance convention. Two Blockbench exports of the synthetic source reproduced all retained bytes. The finding calls for review of this target; it does not infer an artistic decision.

Candidate render reports now show a separate explicit-cube-mirror control when inherited mirror flags are present. It derives a geometry with only those omitted cube flags materialized, retains that geometry and paired native-shader images, and records pixel differences from the unmodified candidate. The visual gate checks the derivation, image hashes and recomputed counts; the report verifier also checks the retained geometry and inventory. This is a hypothetical diagnostic control, not a modification to the export, a Minecraft framebuffer capture or automatic approval.

The source audit also compares cube inflation against the effective cube or bone value in the exported geometry. Changed or uncomparable inflation is reported along with the other cube transform findings.

For bounded, single-layer embedded PNGs, candidate preflight compares decoded source and exported ARGB pixels, including transparent pixels. A one-pixel modified export with its manifest hash updated produces a review finding rather than passing by name alone. External or layered textures, malformed PNGs and inputs exceeding the comparison budget remain review findings. This does not assess filtering, render mode, color management, animation or companion material maps.

The report's selected-input stability snapshot includes the texture audit and the actual retained fixture bytes as well as their manifests. It checks those hashes before and after a run; a missing or changed selected file fails the stability check. Earlier reports did not include every one of these inputs, and the snapshot is not a hash of the entire consumer worktree.

The retained-report verifier compares the recorded selected-source inventory
with current bytes and checks both retained and current candidate snapshots.
Its result is a freshness check, not validation of generated artifacts or a
compatibility decision. Runtime registries and their controller-related tests
are now included in the selected inputs; reports produced before the expanded
inventory are stale under this check.

Candidate preflight compares bounded numeric linear source keyframes with exported bone channels, including Blockbench's rotation/position axis signs, snapped times, and single-key uniform-scale compression. It flags changed or missing channels and values, and marks expressions, nonlinear curves, events, global rotations and other unsupported source structures for review. This is a source-to-export check, not proof of controller timing, event delivery or general Molang parity.

The source audit also compares explicit animation duration and loop/hold/once settings, including Blockbench's four-decimal duration rounding and its loop default for an empty zero-length clip. Unsupported source or export playback forms remain findings. This does not establish runtime loop boundaries, dynamic timing expressions or controller behavior.

The rotated Blockbench fixture passes its bounded source audit and reference geometry/animation comparisons. An earlier strict same-shader comparison differed at neutral yaw 180° and 270°. The outer entity transform now composes the standing turn and yaw using quaternion half-angle arithmetic while preserving X/Y/Z order; the native shader uses normalized cofactors for the inverse-transpose normal direction. All twelve paired images now match in the tested run. CPU/reference geometry checks still use tolerances and do not prove full framebuffer parity.

The candidate renderer now retains CPU-position substitution, isolated-face, UV and GPU normal/shade probes for ordinary paired candidates as well as the Naturalist fixtures. Before the outer-rotation change, the CPU-position control matched the reference at both failing yaws, matched UV differences were zero, and the yaw-180 isolated faces retained their differences with the alternate triangle diagonal. GPU probes show small normal and shade differences on the rotated arm faces. Skipping the earlier local-normal normalization did not change the two original failing images. The report checks candidate diagnostic images, probe inventories and quad pairings before accepting the retained evidence.

At yaw 270°, the pinned reference applies the standing 180° turn and view yaw as one quaternion, while Minosoft's mesh already includes the standing turn. The native transform now uses the combined angle and reverses the already-baked standing turn. A retained separated-facing negative control reproduces the previous 608-pixel discrepancy in the rotated fixture without changing the production gate. A firefly yaw-135 regression exposed additional inverse-transpose rounding; using cofactors without the determinant's common magnitude restored its paired pixels. GPU controls cover reflected and nonuniform scales, very large and small matrix and normal magnitudes, extreme anisotropy and zero-scale fallbacks; these bounded checks are not exhaustive.

Do not upgrade a row because a parser, a single fixture, a controller summary,
or a shader compilation succeeded. Closure requires a scoped, independently
checked reference and the listed applicable behavior. Unknown source features
must remain visible rather than silently treated as accepted.

The pinned GeckoLib 4.4.4 geometry reader requires both `description.texture_width` and `description.texture_height`; integral values written as JSON decimals are accepted. Minosoft also rejects either missing field and identifies it in the parse error. The reference ladder checks both readers against the same malformed geometry, and candidate auditing flags the omission. Fractional, nonpositive, and out-of-range dimensions are outside Minosoft’s integer atlas representation and are rejected rather than silently substituted.

An optional `--geckoNaturalistJar <path>` acceptance argument audits the pinned Naturalist 5.0.0-pre.4 Fabric 1.20.4 jar (SHA-512 `de03e454b3f06769c62a981f800952bc2e13d9879532238f657de4b175ff19b46b3b8729ec9be1dd7551dbc8780740ebd089e771b67a030c6f5987c353ca7f9a`). It retains `javap` output for selected renderers and flags recursive translucent-buffer branches and a firefly eyes pass. It snapshots the original firefly geometry and animation, compares geometry against GeckoLib, checks animation structure, and compares all firefly bone pose components at six times against the real GeckoLib processor with animation time explicitly set. The snapshot is hash-checked before and after the run. This does not execute the mod's renderers or prove general Molang or full game parity. A missing optional jar is reported as unassessed; a supplied wrong jar fails the run.

The same pinned jar supplies an independently retained alligator geometry, animation and base texture snapshot. Ten upstream comparisons cover its baked, facing and rendered positions and UVs, cube normals and winding, and neutral hierarchy positions, UVs and normals. The constant-only baby transform exposed an omitted-duration difference: GeckoLib reports Double.MAX_VALUE ticks when inferred keyframe time is zero. Minosoft now represents that case as unbounded; its animation structure matches the reference. Within-clip poses for the five alligator animations match with explicitly supplied animation time. A separate controller-to-controller comparison exercises the bite one-shot before and after its end. An earlier direct-sampling mismatch across a forced-loop reset reflected different comparison semantics, not established runtime divergence. Candidate preflight flags omitted durations.

The alligator paired native-shader capture covers four neutral yaws and four samples for each of five clips. An earlier run differed by 20 pixels in the swim clip at 0.037 seconds. A control that rendered upstream vertices in native face order reproduced the native image exactly, identifying submission order as the cause in that controlled view. Minosoft now follows the pinned GeckoLib bone-tree and cube-face order; strict images pass in the tested views. The reference ladder also checks ordered faces for mirrored and per-face UV cubes, and checks the complete neutral hierarchy order. Alligator material layers and Minecraft framebuffer pixels remain unverified.

The hierarchy-order ladder includes multiple roots, forward parent references, interleaved definitions, and sixteen colliding sibling names that force hash-map growth. These are bounded checks against the pinned upstream implementation, not a claim for other GeckoLib versions.

The pinned alligator renderer registers GeckoLib's `AutoGlowingGeoLayer`. Its original glow mask is retained with the snapshot. A reference lane loads the source and conventionally named mask through Minosoft's asset-stack `GeckoGlowTextureLoader`, then compares both derived buffers against GeckoLib's actual `GeoGlowingTextureMeta` for every pixel and synthetic alpha edge cases; five of 16,384 real mask pixels are selected. It also checks preservation of base texture metadata. The Naturalist alligator route now registers the automatic layer and bakes both derived textures. A real-asset loader test compares both baked buffers to the upstream outputs, and a synthetic integration test checks transactional reload, rejection and rollback. A native OpenGL control checks reconstruction and depth writing with a negative control. These checks do not establish full Minecraft framebuffer, shader-pack, animated-mask or generalized mod-layer parity.

The model retains an unsplit base mesh alongside the split texture. Previews, disabled glow predicates and closed layer registrations select that base so glow-mask pixels do not disappear when the glow pass is absent. A lifecycle test checks selection before and after closing the registration; live entity pixels and cross-thread frame transitions remain unverified.

Paired alligator base-and-glow views use the upstream processed textures and captured GeckoLib vertices against Minosoft's processed textures and mesh, with the same native shader and glow depth/blend state. The strict gate checks all 24 paired images and a base-only negative control; the latter confirms visible glow in the two side views. These are controlled native-shader comparisons, not Minecraft client captures or proof of the live entity submission path.

The optional firefly lane retains paired native-shader images at eight neutral angles and four controlled animation samples. A former positive-Z depth projection paired a left-handed depth direction with OpenGL's front-face convention, hiding the eyes and exposing misleading back faces. The camera now looks toward negative Z. With that corrected camera the twelve firefly base views match in the tested run; a retained unshaded control and transform-feedback normal probes remain available. These are controlled native-shader images, not Minecraft game framebuffers.

The pinned firefly renderer also submits `textures/entity/firefly/glow.png` as a separate pass. Its renderer explicitly uses cutout without culling for the base. The layer bytecode selects the eyes render type when the tracked `GLOW_TICKS_REMAINING` value is positive and the cutout render type otherwise. The report retains the exact glow texture and both renderer and entity bytecode, and the original paired reference images show the base texture alone. Minecraft 1.20.4's inherited tracked-field declarations account for 17 slots before the two firefly fields; a live wire-layout check is still needed. The Naturalist adapter registers both state-dependent passes. A real-asset integration test activates the adapter, verifies every decoded glow texture pixel, bakes both layer meshes, and checks tracked selection and registration closure on a retained instance. An initialized proxy entity also drives tracked values through the actual `SkeletalFeature.update` path, toggling the firefly layer off, on and off, and the feature exposes a translucent pass. With a headless render system, the same test calls both production feature passes and counts base, cutout, and eyes mesh submissions across those state changes; it does not check real framebuffer pixels. Minosoft uses dedicated cutout and additive eyes states. The pinned Minecraft eyes shader preserves zero-alpha texels and uses the supplied vertex color without directional face shading. Native skeletal eyes draws now preserve zero-alpha texels and disable directional shading. A controlled GPU comparison runs the pinned Minecraft fragment with identity fog and additive blending at six alpha values, using a side-facing normal and negative controls for zero-alpha discard and directional shading. A separate native GPU control draws through a retained skeletal instance and production uniform delegate, checking enabled, reset, and enabled-again behavior to catch state leaking between draws. Filtering, actual game lighting and full eyes-shader parity remain unverified. Pass ordering, live pixels, and Minecraft framebuffer parity remain unverified.

A separate OpenGL reference control executes the pinned Minecraft eyes
fragment with the pinned fog include, a nonwhite vertex color, a nonwhite
color modulator and a partially transparent texel. It checks all four
channels before fog, at both fog boundaries, at the midpoint and past the
end. These reference samples establish the controlled shader behavior only;
they do not run the Minecraft client. It also executes the pinned vertex fog
function at (3, 4, 0): spherical and cylindrical shapes produce distances 5
and 4 and distinct fades. Minosoft's fog state now represents both shapes,
defaults to spherical, and uploads the selection to native and Iris programs.
Automatic selection from world conditions is not implemented. A
separate native GPU control chooses
fog inputs that reduce texture alpha by approximately one half and compares
the red channel with the pinned Minecraft fragment at its half-fog point. In
the initial local run Minecraft produced red 128 while Minosoft produced red
255 and alpha 64. Native GeckoLib eyes draws now use an eyes-specific mode to
attenuate RGBA using a vertex-interpolated spherical or cylindrical distance and smoothstep fade. The
strict `:geckoEyesFogParityTest` lane compares red at seven distances before,
within and beyond the fog range along each camera axis; it allows three RGB
levels for the pixel-center offset in the native plane. It also checks alpha
at the midpoint, disabled fog, fog-color independence and the old alpha-only
path as a negative control. The lane is part of the consolidated acceptance
report. A larger-plane control also compares five native pixels with the
pinned Minecraft fog-distance function and eyes fragment; it uses a synthetic
vertex program and identity projection. Another controlled comparison checks
five cylindrical samples against the pinned fog function and uses the spherical
shape as a negative control. Two dedicated lanes check retained native uniform
upload and Iris frame-state shape upload. Minosoft now selects cylindrical fog
in its ordinary, non-fluid, non-darkness branch for 1.20.4 worlds with Overworld
effects; its existing fluid, blindness and void fog options retain spherical
shape. The selection and shape revision changes have focused tests. This does
not establish full world fog parity: powder snow is not yet handled, other
dimensions and versions need reference coverage, water can select cylindrical
fog in Minecraft, and perspective interpolation remains unverified. A
reference-client world capture records the RenderSystem fog state at the first
fixture renderer entry and validates it against the retained client log. In the
tested flat Overworld on Minecraft 1.20.4, it observed cylindrical shape,
start 172.8 and end 192.0, with no camera submersion, blindness, darkness or
rain. The probe additionally identifies the fixture's buffered render layer
and reads the actual OpenGL fog uniforms immediately after its cutout shader
bind; shape and distances match the renderer-entry state in this run. The
manifest and consolidated runner validate both observations against the log.
Direct terrain-fog controls additionally retain four view distances (32, 64,
192 and 1024 blocks), including both clamp extremes. Minosoft's bounded 1.20.4
ordinary-air path now uses the matching start distance; previously its
192-block start was 168 rather than the observed 172.8. A focused test checks
those four values. These controls call Minecraft's fog setup directly rather
than capturing four world draws.
The same disposable client directly invokes Minecraft's terrain fog setup with
temporarily injected blindness and darkness; both select spherical fog at the
sampled instant. The controls restore the effects and RenderSystem state and
are retained in the manifest, but do not exercise a shader draw or the full
effect lifetime. Minosoft's blindness fog distances and darkness behavior
still need independent parity checks.
The strict `:geckoCutoutFogParityTest` executes the pinned Minecraft 1.20.4
cutout fragment with real fog and compares a partially transparent controlled
texel with the native skeletal path. This exposed a mismatch with Minosoft's
legacy fog equation. GeckoLib skeletal instances now select a linear RGB fog
mode; the controlled comparison passes, and retained-instance checks verify
selection, reset on another model, eyes override and restoration. The GPU control
checks seven distances around both fog boundaries, preserves texel alpha, and
includes disabled/colorless and legacy-fog controls. The runner requires its
execution markers. An additional cylindrical comparison checks five interpolated
pixels and a spherical negative control against Minecraft's fog-distance
function. A further synthetic perspective control uses projection coefficients
from the retained world capture with deliberately varying clip W; five pixels
match and a constant-W negative control differs. It uses a synthetic vertex
program and transformed quad, not a live world framebuffer
or complete material and perspective parity. It is included in the consolidated
lane list.
The live world probe now also retains the actual fixture shader's model-view,
projection and inverse-view-rotation uniforms at the same bind point. In the
tested draw the model-view was identity, projection was perspective, and the
inverse-view rotation was nonidentity. These matrices are validated against the
retained log; they have not yet been used for a matched perspective fog draw.
One world observation does not define automatic selection for other conditions
or prove complete framebuffer parity.
A separate GPU
control compares a partially transparent, multicolor texel using nonwhite
reference vertex and modulator colors against their product as the native tint.
It checks RGB and alpha and includes a white-tint negative control. This does
not verify how a live layer supplies those colors. The static material report
retains RGB crops of both shader results and the negative control; the
consolidated verifier checks all three hashes and rejects an identical negative
control. Alpha is checked by the GPU test, not shown in those RGB crops. A missing
Minecraft jar explicitly skips the reference-only control and fails the strict
lane setup.

The retained `SkeletalInstance.drawMesh` GPU control additionally enables,
resets and re-enables the eyes-fog uniform with visible RGB checks. The
Naturalist firefly's loader/feature route checks the retained uniform selection
through unlit, lit and unlit tracked states, including reset by opaque draws.
The latter uses a headless renderer and does not establish live-world pixels.

The firefly diagnostic sheet includes lit and unlit views using the pinned glow texture. Additional frames execute the production `SkeletalFeature` opaque and translucent draws in OpenGL using the Naturalist adapter registration, a proxy entity, and the model and layers produced by Minosoft's loader. A further composite uses captured GeckoLib vertices and the pinned Minecraft eyes fragment, controlled white vertex color and identity fog over a shared native-shader base. With the corrected camera, the eyes contribute visible pixels and the twelve feature views match that composite in the tested run. The gate verifies image and jar hashes, the visible contribution, a same-geometry native control, and reversed-winding, no-cull and no-depth controls. A same-program diagnostic uses a test-only unshaded cutout base. This does not exercise a live server or a complete Minecraft game framebuffer.

The corrected camera exposed an alligator bite-pose difference previously hidden by the inverted depth direction: 116 pixels differed by one color level on the lower jaw. The first 64 isolated-face pixel probes matched UV samples, and an alternate triangle diagonal did not remove the difference. GPU normal probes reported native shade 0.9000001 and upstream shade 0.9 for that face. Gecko bone rotations now use the reference quaternion half-angle composition, and the strict alligator base and glow comparisons pass for all 24 paired images in the corrected-camera run. The report verifier checks the identity, pairing and finite inputs of all 144 matched-quad normal probes.

The bite pose combines a −22.5° head rotation with a 67.5° jaw rotation. A probe using the pinned JOML 1.10.5 `Quaternionf.rotationX` and `Matrix3f.rotate` operations produced equal 0.707106709 components for the chained normal matrix; composing full-angle float sine and cosine produced 0.707106829 and 0.707106709, matching the asymmetry in the earlier native transform. The quaternion path is also compared against the pinned `Matrix4f` for chained, mixed-axis and greater-than-one-revolution rotations. The upstream normal matrix is still assembled separately from the pose matrix; exact normal rounding across arbitrary scales and rotations remains unverified.

An earlier run found two pixels differing at 0.017 seconds, one on each wing. Isolated-face and floating-point fragment probes showed interpolated UVs on opposite sides of an alpha texel boundary. The native mesh used the opposite triangle diagonal for those faces; using the GeckoLib diagonal removed both differences. GeckoLib cube faces now select the matching diagonal for UP, NORTH and EAST. The pinned geometry ladder checks diagonal correspondence as well as winding across its mirrored, per-face UV and other fixtures. The harness retains isolated images, alternate-diagonal controls and fragment and vertex probes when a mismatch occurs. These results do not establish full game or other-driver parity.

Restarting or transitioning a neutral expression-driven clip samples the previous pose with the manager's active expression context and registered easing resolver. A retained-instance test covers that path; the firefly visual capture also exercises it when restarting its clip.

The upstream hierarchy comparison also covers zero scale on each root axis, all root axes together, and one child axis. Rendered vertex positions match for these bounded cases. For each tested zero root scale, the pinned upstream renderer emits NaN for all three normal components on all 48 vertices. Minosoft instead uses a bounded shader fallback for singular matrices. An OpenGL transform-feedback test executes the shared production normal function through both skeletal shadow bridge inputs: for each zero axis it checks a surviving axis normal and a collapsed axis normal, and it checks full collapse. This is an observed difference, and singular shading and pixel parity remain unverified.

Candidate preflight flags numeric zero and negative scale components, including nested pre/post vectors. A negative value can cross zero during interpolation; it does not necessarily do so. Expressions remain separately flagged because their runtime values cannot be determined by this static audit. These warnings do not prove that all possible singular transforms have been found.

### Explicit Blockbench mirror export

The local Blockbench fork now writes the cube's mirror value explicitly when a
box-UV cube is mirrored under a mirrored bone. The old inherited-only export
remains an input compatibility diagnostic; `blockbench-gecko-explicit-mirror`
retains the same source and a new export whose only geometry difference is the
explicit cube flag. Content Forge's isolated-editor mirror check exercises all
four bone/cube flag combinations. The corrected candidate passed the existing
pinned GeckoLib geometry and paired native-shader visual lanes in the
`gecko-fixed-mirror-acceptance-20261205` report; it remains
`preflight-incomplete`, not a compatibility or artistic approval.

An experimental standalone Fabric client under
`acceptance/geckolib-reference-client` has also captured the original fixture
in the real Minecraft 1.20.4 framebuffer using GeckoLib 4.4.4. Its bounded
runner pins the library, retains source hashes and checks PNG visibility and
clipping. It currently renders a neutral object on a GUI screen without a
world or MoLang queries; this initial capture did not yet match camera, lighting, dimensions or
pixels with Minosoft; the later opt-in combined framebuffer lane is described below.

The experimental client now also renders the old inherited-only and new explicit
mirror geometries in the same GUI session, with the same texture, pose and
view, and then repeats the original. It checks that the input geometry differs
only by that cube flag, that both captures are visible and unclipped, that the
silhouettes match, and that the repeat is pixel-identical. On the local Apple
GPU, the two game captures differ at 15,961 pixels and the repeat differs at
zero. This confirms a visible effect in that controlled game path, not the
correctness of all exports, actual entity rendering or Minosoft pixel parity.

The reference-client runner has an optional experimental comparison with the
explicit-mirror candidate's native-shader image. It verifies the fixture and
native image hashes, reconstructs the recorded orthographic framing in the game
GUI, and uses an empirically adjusted GUI offset. In the local 256-by-256
comparison, foreground intersection over union is 0.97259 (82 game-only and
81 native-only foreground pixels); 5,667 overlapping pixels differ in RGB.
This exposes a remaining discrepancy, not a passing visual gate. The two render
paths do not yet have matched lighting, shaders, filtering, or proven camera
and depth conventions, and this is not an entity-in-world comparison.

An opt-in unshaded control now isolates part of that lighting difference for
the opaque explicit-mirror fixture. The native candidate capture uses
`-PgeckoUnshadedControl=true` to retain a second frame with directional shading
disabled. The reference client renders the same game fixture using Minecraft's
eyes shader in a test-only opaque, depth-writing render layer; it repeats that
frame and requires exact repeat pixels. The runner checks the opaque texture,
input and image hashes, unchanged silhouettes, and a visible lighting effect
on both sides. On the local capture, 5,667 overlapping foreground pixels
differ in RGB with the ordinary render paths; 121 differ in the unshaded
control. Foreground intersection and union remain 5,784 and 5,947. The
control indicates that lighting explains much of this case's color difference;
the residual boundaries, texture filtering, camera/depth conventions, other
materials and actual world/entity paths remain unverified. The test-only game
layer is not a production material or compatibility gate.

The earlier experimental GUI offset caused the remaining unshaded alignment
difference on the local display. With the GUI transform and framebuffer crop
centered, the real Minecraft reference and Minosoft unshaded control have the
same 5,865-pixel foreground silhouette and identical RGB for every foreground
pixel. The runner now enforces this narrow check and requires a one-pixel-shifted
crop to differ; the shifted control has 163 game-only, 163 native-only and 245
color-different overlapping pixels. The repeated game frame is identical.
The ordinary shaded views still differ at 5,730 overlapping pixels. This gate
covers this pinned, opaque, neutral-pose GUI fixture and local rendering
environment, not shaded-material parity, animation, other platforms, or a live
entity path. Background colors and alpha are not part of the foreground RGB
gate. The broader compatibility assessment remains incomplete.

The real-client control now also exercises GeckoLib 4.4.4's actual controller,
animation processor and renderer for `animation.fixture.wave` at 0, 0.5, 1.0
and 1.5 seconds. A test renderer injects fixed `DataTickets.TICK` values into
`GeoModel.handleAnimations`, then invokes GeckoLib's rerender path to avoid a
second wall-clock update. This skips ordinary layer callbacks and runs without
a client world or MoLang queries. For each time the runner verifies source and
native-frame hashes, nonempty images, an identical repeated game frame, and
exact unshaded foreground silhouette and RGB agreement with Minosoft. It also
requires visible motion and verifies the shifted-crop negative control. All
four samples passed on the local tested environment. This is not evidence for
real-time scheduling, transitions, events, rendering layers, other clips,
production lighting, or a networked entity lifecycle.

The same fixed-clock client now samples the second fixture clip, named
`animation.fixture.trigger`, at 0, 0.25, 0.5 and 0.75 seconds. It plays the
clip as a forced loop to match the bounded within-clip samples; it does **not**
exercise GeckoLib's trigger API. On the tested environment three samples match
exactly and the 0.25-second sample differs at one RGB pixel (game `30ff30`,
Minosoft `202020`, pixel 121,55). The runner retains the report and exits 2
for this unresolved exact comparison, rather than weakening the threshold.

A separate reference-only control draws the wave fixture, then another fixture
with the same baked geometry through a different renderer/model object, then
returns to the first renderer at the identical injected tick. The return frame
matches the second fixture instead of the earlier wave frame (6,106 differing
pixels from the earlier wave); advancing the first tick by 0.000001 restores
its prior pixels. The frame is stable on repeat. This is an observation of the
specified no-world, injected-clock rerender harness and shared cached geometry;
it is not yet a demonstrated live entity defect or a Minosoft parity result.
Investigate instance isolation and scheduling before generalizing it.

For that one-pixel mismatch, the client now retains four ±0.001/gui-scale
camera-position probes and two compressed OpenGL depth-range probes. The
original differing pixel persists in all six; the narrowest depth range adds
two further color differences. A CPU projection of the hash-checked GeckoLib
reference vertices estimates that the pixel center lies within two nearly
coincident faces: their interpolated model Z values are approximately
0.02224847 and 0.02223993, and their atlas texels are the two observed colors.
This is a useful edge/depth hypothesis, not GPU fragment attribution or proof
of the cause. The unperturbed exact gate still fails; no production renderer or
acceptance threshold was changed.

The disputed 0.25-second pixel now has actual GPU quad-isolation evidence. The
reference client filters the 48 emitted vertices to render quad 7, quad 9, both
in either submission order, or neither; it checks the expected stream counts
and repeats the full draw after the controls. Both individual quads cover the
pixel and produce the same respective dark and green texels in the game and
native captures. Game quad depths read back as the same float bits
`1056827501`; its `LEQUAL` draw chooses the later quad, and reversing their
submission order or using `LESS` changes the winning color. The native capture
uses `LESS`; its isolated 32-bit depth readbacks differ (`1056853054` and
`1056853082`), and the nearer quad wins in either order and under either depth
function. The game framebuffer reports 32-bit floating depth; the native
capture's default framebuffer reports 32-bit normalized depth. With both full
draws forced to `LESS`, this particular sample matches; with both forced to
`LEQUAL`, it still differs by one pixel. Those forced-state runs are controls,
not the normal game comparison or a production fix. Different projection and
attachment details remain to be matched before attributing the difference to a
single cause, and the default exact gate remains failed.

A separate, explicitly marked native diagnostic now uses a test-only
`GL_DEPTH_COMPONENT32F` framebuffer, `LEQUAL`, and a reconstructed Minecraft
GUI Z calculation based on the observed projection and model-view matrices.
With the observed GUI model scale of 38.258324, all eight fixed-clock samples
retain the same result as the normal native capture: seven match and the
0.25-second sample differs at one RGB pixel. At that pixel the experimental
native isolated depths are adjacent float values (`1056827500`, `1056827501`),
while both game depths read `1056827501`. Matching attachment type and this
approximate depth reconstruction alone therefore does not close the difference;
the exact game vertex/projection operation sequence still needs investigation.
The experimental shader is rejected by the normal visual-parity test, the
consolidated report verifier, and the real-client comparison runner. It cannot
turn this failing production comparison green.

The depth reconstruction now also records the actual GUI-space vertices emitted
by GeckoLib for the two quads and uses OpenGL transform feedback to observe the
reconstructed native vertex path. The runner maps all eight vertices by their
reference quad and UV, verifies the observed GUI scales and projection
coefficients, and records both source hashes. In the local test, the reconstructed
native GUI Z is one float ULP higher for six vertices and equal for two. The
same sample still differs by one pixel. These observations narrow the remaining
precision investigation, but they do not prove the ULP differences caused the
pixel result: the game shader's clip-space output has not been measured. The
experimental shader remains excluded from production parity gates.

The client can now run the game's already-compiled vertex shader in a separate
transform-feedback program and retain the eight clip-space positions, alongside
the game-emitted GUI vertices. On the tested GPU, six reconstructed native
probe vertices differ from the game clip Z by one float ULP and two match. A
separate test-only control subtracts one ULP from positive reconstructed GUI Z:
the six vertices then match the game probe, while two other vertices differ.
Across all eight captured animation samples, the biased and unbiased native
images are pixel-identical, and the original 0.25-second game/native mismatch
remains. This rules out that uniform one-ULP adjustment as a fix; it does not
prove or disprove a more specific precision interaction. The game shader is
re-linked in a separate transform-feedback program, so the probe is not a
capture of the original draw program's vertex outputs. Both perturbed and
unperturbed reconstructions remain explicitly excluded from production parity.


The five strict framebuffer and ladder failures in the retained local run are
the same RGB disagreement at crop coordinate (121, 55). The diagnostic now
projects the shared endpoints of quads 7 and 9 from the captured game shader's
re-linked transform-feedback positions to framebuffer coordinates. The pixel
center is approximately 0.000455 pixels from that edge; shifting the center one
pixel horizontally changes the distance to approximately 0.663 pixels. This
quantifies the sensitivity of this fixture and checks the shared endpoints; it
does not capture the original draw program's outputs, prove fragment ownership,
or justify relaxing the strict gate.

An additional native transform-feedback probe now records clip-space X/Y as
well as the experimental depth observations for those vertices. In the local
comparison the signed edge distances were -0.000455 pixels for the game probe
and -0.000419 pixels for the native probe, on the same side and approximately
0.000036 pixels apart. This weakens a simple opposite-side displacement
explanation; it does not exclude subpixel rasterization, depth precision, or
differences between the probe programs and the original draws. The experiment
continues to be excluded from the production parity gate.

The isolated draw setup now records viewport, reported subpixel precision,
multisample enablement, sample-buffer count and scissor enablement in each
client. In the local run both reported four subpixel bits, zero sample buffers
and samples, multisampling enabled and scissor disabled; the game viewport was
1708×960 and the native control was 256×256. Mapping the game to the centered
crop and hypothetically rounding both probe edges to the nearest 1/16 pixel
produces the same endpoints. This is a model, not evidence that the driver uses
that exact rounding rule, and does not close the remaining depth or pixel gap.

A separate clip-space replay now submits the recorded game and experimental
native probe coordinates to a solid-color, float-depth framebuffer. It checks
draw-order and offscreen negative controls and verifies the replayed isolated
depth bits against each corresponding prior capture. In the local run the game
coordinates reproduced equal quad depths and order-dependent winners, while
the native coordinates reproduced adjacent depth values and the same nearer
quad winning in both orders. This directly demonstrates that the recorded
coordinate and depth difference is sufficient for the observed isolated-quad
behavior under this replay. The probes are re-linked programs, and the replay
uses triangle fans and solid colors, so this is not proof of the original draws'
complete behavior or a general renderer fix.

The clip replay also swaps the sampled Z components independently, requiring
identical clip W. In the local control, game X/Y and viewport retained equal
quad depths and order-dependent winners when supplied native Z; native X/Y and
viewport retained adjacent depths and the same winner when supplied game Z.
This shows that swapping Z alone did not change the observed behavior in these
two controls. The X/Y positions and viewport setup vary together, and the
replay does not capture the original draw programs, so the result does not
identify which part of the X/Y rasterization path caused the difference.
Two further controls rescale the captured game X/Y into the centered 256×256
viewport while retaining either game's or native's Z values. Both reproduced
the native control's adjacent depth bits and order-independent winner, whereas
the full game viewport produced equal depth bits. The rescaling itself is done
in float and may introduce rounding, so this shows the combined crop mapping
and viewport change is sufficient in the replay; it does not isolate the
driver's viewport calculation from the rescaling arithmetic.

The inverse replay maps native X/Y into the full game-sized viewport; in the
local control it reproduces the game's equal-depth, order-dependent result
with either set of Z values. A separate full-model native control now renders
into a 1708×960 float-depth framebuffer and crops the same centered 256×256
region. With the normal native shader, the trigger quarter sample and two wave
samples each still differ at one foreground RGB pixel. With the experimental
game-depth reconstruction, the trigger sample matches, while those two wave
samples still each differ at one pixel. Both paths use test-only framebuffer
state, the latter also changes the shader, and neither may enter the normal
candidate parity gate. The normal strict comparisons remain unchanged.
For the two wave differences, the retained reference vertex lists are equal
and both disagreements occur at crop pixel (95, 187). A CPU projection and
interpolation identifies an approximate hit on quad 1 within 0.000065 texels
of a U boundary. Its two adjacent texture pixels have the observed native blue
and game yellow colors. This is evidence of a texture-boundary sensitivity,
not a GPU fragment capture or proof that depth is irrelevant.

An opt-in full-viewport native fragment probe now samples the isolated wave face
at that pixel and its horizontal neighbors into a floating-point attachment.
In the local run, the native and upstream-vertex paths through the same native
probe shader both measured fixture U = 0.24999483, about 0.00008272 texels below
the boundary. A covered adjacent pixel was about 0.06426 texels from that
boundary; the opposite neighbor did not cover the isolated face. The texture
colors around the boundary agree with the two images. This is actual native GPU
interpolation for a separate probe shader, not a Minecraft fragment UV or proof
of the original draw's fragment ownership. The experiment is rejected by the
normal candidate parity gates.

The reference client now also captures quad 1's emitted wave vertices and
re-links Minecraft's compiled vertex shader with an isolated UV fragment probe
after saving the regular screenshot. At pixel (95, 187), the local game probe
reports the isolated face uncovered while the native isolated probe reports it
covered; both cover neighboring pixel (94, 187). Thus, in these controls the
wave difference is consistent with a coverage difference rather than simply
opposite interpolated U values on the same face. The probes use separate
fragment shaders and an isolated quad; they do not prove the original full
draw's fragment ownership. Normal screenshots and the strict gate are unchanged.

Transform feedback from those separate vertex probes places the pixel center on
the same side of their nearest projected edge, within 0.00054 pixels in both
cases. A hypothetical four-bit nearest-grid model gives the same snapped edge;
the reported subpixel precision does not establish the driver's rounding rule.
A further full-viewport, solid-color triangle-fan replay of the captured clip
positions reproduced each probe's coverage at the disputed pixel and both
neighbors on the recorded Apple M5 Max run. An offscreen negative control and
covered-neighbor positive control passed. This isolates the difference to these
captured clip positions and rasterization setup in that replay; it does not
prove ownership in the original draws or explain the driver's edge rule.

### Variable-speed controller boundaries

Two pinned GeckoLib processor comparisons now change speed across a loop or
a two-stage queue, including a pause and a local snapshot restoration. The
loop case exposed accumulated Float frame-delta rounding just below an exact
loop boundary: GeckoLib had restarted the loop while Minosoft waited until
a subsequent update. The local loop completion comparison now uses the same
Float boundary precision as queue completion; this bounded loop trace agrees
with the pinned reference. The existing non-boundary and controller regressions
remain required.

The queue case also now agrees on the tested cadence. After the fast-forwarded
final stage stops, a slower update moves the reference clock back into that
stage and GeckoLib resumes it. Minosoft retains the completed final stage and
revisits it under the same condition. The comparisons restore snapshots while
stopped and check the resumed pose, repeated final-stage sound events, and the
local finished, queue and stage APIs through two repeated stop/resume cadences,
including pauses. Other cadence, stage, event, predicate and snapshot combinations remain open;
this is not evidence that all variable-speed behavior is supported.

Two further pinned controller traces combine five-tick transitions, two- or
eight-tick waits, pauses, faster and slower updates, and snapshot restoration.
Both reach the wait, final stage and completion, and their controller states
match at every sampled tick. Expanded comparisons of five pose channels and
event delivery exposed differences in both traces. The pinned reference resets
animated channels on the first update after entering the wait; Minosoft now
does the same, and the five sampled channels agree through both wait and final
stages in these traces. A short-wait control with no transition also passes.
Independent startup traces with
zero-, two-, five- and ten-tick transitions show that the reference holds
events until transition completion, then delivers all event keyframes reached
by that clock. Minosoft now retains a separate event offset through snapshot
restoration and bounds each loop's event horizon until the actual loop restart.
The tested startup and loop traces agree with the reference.
The nonzero cases also exercise loop restart and snapshot restoration. A
reference-only control checks the complete sound sequence over two cycles: for
a five-tick transition, events at 0, 0.1 and 0.25 seconds arrive together at
ticks 5 and 45, followed by the 0.4- and 0.5-second events at ticks 8/48 and
10/50 respectively. This is an observation of the pinned synthetic fixture and
regular cadence, not a general guarantee. Two independent reference controls
also verify the final-stage sound at tick 30 after a two-tick wait and tick 39
after an eight-tick wait under the recorded changing-speed cadence. The
reference-controller lane now passes 123 tests with no skips. The queued-stage
event boundary dispatches keyframes when the wait completes; a matrix of one-,
two- and eight-tick waits and zero-, two- and five-tick transitions covers five
event times, including the 0.15-second floating-point boundary and snapshot
restoration. In this matrix the initial dispatch follows the transition duration
even when the wait is longer. These are bounded traces; other wait durations,
speed changes and event combinations remain unverified. Two additional traces
compare consecutive two- and three-tick waits, controller state, first and
final animation events, and snapshot restoration with zero- and five-tick
transitions; the local queue retains both distinct wait stages.
Twelve traces compare queue state and six final-stage sound events at
three-tick update intervals, across short and long waits, zero- and five-tick
transitions, and half, normal and double speed. Each trace reaches the wait and
delivers reference events; two snapshot restores are included. The half-speed
cases exposed an event offset being overwritten by transition overshoot;
Minosoft now retains the previously established offset in those cases. Other
sparse cadences and dynamic speed patterns remain unverified. Two additional
three-tick-cadence traces use a repeated pause, double-speed and half-speed
pattern with an eight-tick wait and zero- or five-tick transition. Both verify
that at least two speeds were observed during the wait and final stage, and
compare controller state and delivered final-stage events after snapshot
restoration. This is one dynamic pattern, not exhaustive speed coverage.

A consolidated local run after the controller changes passed the 109-test
reference-controller lane, the candidate and Naturalist lanes, and the four
isolated Minecraft world checks. The core lane reported one skipped world-pose
test; its separate world lane passed. The strict GUI framebuffer lane still
failed three quarter-second trigger checks and the ladder lane failed two,
each reporting one differing foreground RGB pixel. Input and selected-source
stability checks passed. This run does not establish full compatibility.

The core task no longer discovers the world-pose test without its required
captured manifest. That test remains required in the separate Minecraft world
lane, and a report without a Minecraft client Java now explicitly lists all
three Minecraft lanes as not run. A routing verification ran 107 core tests
without skips and separately compared 323 retained world pose samples against
the prior capture; this is not a new Minecraft world capture.

The consolidated report also has an opt-in Minecraft GUI framebuffer lane.
It creates a fresh native capture and game capture for the retained diagnostic
fixture, verifies the neutral and shifted controls and eight animation samples,
and reports the current one-pixel mismatch as a failure. This is an unshaded
fixed-clock GUI comparison, not a full game-world or production-material test.

The real-client GUI report also captures the retained cube-rotation,
bone-rotation and per-face UV fixtures using the same unshaded test material.
The runner verifies fixture inputs, shared texture, visibility, repeat frames
and a difference from the base fixture; the consolidated verifier checks the
retained image hashes and crops. These are static game screenshots, not yet
matched Minosoft images or artistic approval. The camera was fitted to the
mirror fixture and is not a general dynamic-framing implementation. An earlier
shaded-view manifest accidentally referenced the later depth-probe crop; new
runs record and independently verify the actual shaded-view crop. The strict
unshaded animation failure was unaffected by that reporting error.

A separate shared-camera diagnostic now pairs the three game ladder frames
with Minosoft's unshaded native skeletal shader at the neutral pose. The
report hashes each fixture, image, and camera input, checks repeated game
frames and a shifted-crop negative control, and compares foreground pixels.
All three fixtures matched in the local test. The borrowed camera is explicitly
marked and rejected by ordinary candidate parity verifiers. These bounded
neutral GUI comparisons do not cover animation, production material lighting,
world routes, other platforms, or artistic approval.

The shared-camera diagnostic also compares the three fixture wave clips at
0, 0.5, 1.0 and 1.5 seconds. Each game frame is repeated, checked for motion,
and compared with a hash-checked native frame; a shifted game crop supplies a
negative control. In the local run all twelve fixed-time samples matched.
The injected GeckoLib clock and rerender path skip ordinary layer callbacks;
this does not establish real-time animation or in-world entity behavior.

The same three game/native fixtures now also sample the trigger-named clip at
0, 0.25, 0.5 and 0.75 seconds. It is forced to loop and does not test the
trigger API. In the local run the rotated-cube fixture matched at all four
times; the bone-rotation and per-face fixtures each differ by one foreground
RGB pixel at 0.25 seconds, while their other samples match. The paired report
retains these as failures. The comparisons remain fixed-clock, unshaded GUI
controls and do not establish production material or world-route parity.

The Minecraft GUI client also calls GeckoLib's trigger API on a fixture whose
predicate selects the wave clip. A fixed-clock trace checks trigger acceptance,
transition, running, completion, and return to wave, and retains repeated
framebuffer images. Five matching-time game frames compare with Minosoft's
within-clip native samples; the game transition and stop frames are visual
references only. In the exploratory run the game trigger quarter pose showed
the same one-pixel mismatch seen in the forced-loop sample. Minosoft's trigger
controller has not yet been driven through the real-client framebuffer path;
network events, layer callbacks, and real-time behavior remain unverified.

The isolated native capture now drives Minosoft's GeckoLibControllerSet
through the same trigger sequence as the game client, applies the production
pose binder and compares state and pixels at eight phases. The first run
exposed that Minosoft discarded channels absent from the triggered clip during
the initial transition; a new direct GeckoLib processor comparison reproduced
that behavior. Minosoft now retains those channels during the transition. In
the local rerun seven of eight game/native trigger frames match; the quarter
frame retains the existing one-pixel renderer difference. This test uses
injected ticks and an isolated shader, not real-time entity lifecycle or
production material rendering.

The eight-phase native trigger capture now registers an adapted controller
binding and exercises the retained skeletal instance's GeckoLibAnimationManager
through its host-event trigger route, rather than calling a bare controller and
pose binder directly. In the local test all controller states and seven of
eight paired frames match; the quarter frame retains the one-pixel mismatch.
This uses an isolated instance and injected ticks, not a live entity, network
event, production material, or normal Minecraft render-layer lifecycle.

The real-client diagnostic now runs the ordinary GeckoLib object renderer on
the neutral fixture with a no-op layer, checking pre-render, both per-bone
callbacks, and the layer render callback across repeated frames. In the local
run its screenshot matched the previous unshaded game frame and native neutral
control. The no-op layer does not validate layer textures, blending, pass order
or animated layers; the controlled animation captures still use rerender.

The ordinary game-renderer layer control now also redraws the neutral model
through GeckoLib's layer callback with an opaque green tint. A separate
Minosoft native-shader control draws the corresponding base and tinted passes
using LEQUAL. The local probe changed 5,730 game pixels without changing the
silhouette, and the game/native foreground RGB matched exactly. This is a
test-only opaque, unshaded state; it does not establish translucent blending,
layer-specific textures, general pass ordering, or live entity behavior.

The normal game-renderer layer diagnostic also draws a green alpha 128/255
pass using SRC_ALPHA/ONE_MINUS_SRC_ALPHA, LEQUAL depth testing and disabled
depth writes. In the local probe, its foreground matches the equivalent
Minosoft native-shader control, differs from both neutral and opaque controls,
and preserves the silhouette. This is a single unshaded, same-texture case;
it does not establish production render-type routing, general layer sorting,
other textures, or world rendering.

The normal game-renderer diagnostic now registers two distinct translucent
red and green layers in both orders. It verifies actual callback order, stable
frames and a visible color difference when reversed; native unshaded controls
reproduce both local game frames exactly. This verifies explicit registration
order for one same-texture, neutral-pose setup, not automatic layer sorting,
production material selection, or other render paths.

The real game layer diagnostic also binds a separate synthetic 16×16 texture
with alpha values 0, 128 and 255 over the base texture. A separately baked
Minosoft mesh uses the same texture and explicit unshaded straight-alpha
state. The local comparison matched, changed 3,455 pixels versus the base,
and preserved the silhouette. The suite retains the texture fingerprint and
alpha inventory. This fixture is diagnostic, not an authored production
asset, and does not establish general texture routing or production render
state.

An additional eyes-layer diagnostic uses the normal GeckoLib object renderer
and a distinct synthetic texture containing nonzero RGB under zero alpha.
Minosoft registers the corresponding full-bright EYES layer and draws it
through `SkeletalFeature`; an independently configured native draw provides a
control. A depth-only base isolates the additive pass. In the local probe,
both native outputs matched the Minecraft reference over all 5,865 foreground
pixels. This is a fixed GUI pose with a test-only base, not a world entity,
general shader-pack comparison, or proof of all layer ordering and materials.

The opt-in Minecraft lane also creates a disposable flat integrated world and
spawns a GeckoLib diagnostic entity on its server. The client tracks the same
ID and UUID over the local connection and its real `GeoEntityRenderer` draws
the animated fixture. Retained before, present, and after-removal images,
renderer counts, server and client removal, and diagnostic texture visibility
are checked. The rendered pose trace also requires the wave clip's root and arm
rotation and the arm's translation and scale to advance across entity ages; two
real-time screenshots are retained. A Minosoft parser and animation evaluator
test compares those observed channels at GeckoLib's recorded controller times,
with a shifted-time negative control. It also compares the root and arm
model-space matrices emitted by the world renderer to the corresponding
Minosoft retained hierarchy, including a wrong-coordinate-basis control. The
Minecraft world images are not a Minosoft world or remote-server comparison;
world lighting and scene content may vary.

The world trace now records every rendered frame and its animation clock. The
acceptance lane replays those frame deltas through a registered retained
`GeckoLibAnimationManager`, checking both bone matrices and the active clip,
including a live GeckoLib loop reset. It remains an isolated Minosoft retained
instance; it does not yet exercise Minosoft's networked world entity path.
Another integration check replays the exact server-generated spawn payload into
a Minosoft test session after synthesized Fabric registry synchronization. The
decoded non-living entity selects the routed `RoutedSkeletalEntityRenderer` and its
`SkeletalFeature`; production content discovery and baking use hash-checked fixture assets in a dummy render context, and the test compares both matrices
after removing the outer entity rotation. It checks mismatched model identity,
controller state across model retirement and replacement, controller-registration
closure, and a synthesized destroy packet. A separate entity-manager integration
test checks route registration after spawn, replacement and closure at the render
boundary. This is
packet replay without a live Minosoft socket or world framebuffer. The disposable
Minecraft server also supports a loopback-only status probe and repeated spawn
packet creation; neither check logs in Minosoft. A separate isolated offline
client attempt reached real Fabric registry synchronization, then rejected the
fixture and eight GeckoLib example entity types without client definitions and
disconnected before play. A subsequent integration-test-only bootstrap used the
server-observed definitions, mounted the fixture assets, joined the same kind of
loopback world, and captured a visible routed entity with its wave controller.
The optional `live_client_run.py` command now aligns and verifies the player
position, yaw and pitch, suppresses the overlapping observer avatar in the
reference client, and retains screenshots from both clients. It verifies the
retained entity and screenshots, including removal and a same-camera
diagnostic-color negative control. Both clients now record actual eye and
projection state at capture. In a local 1.20.4 reference run the vertical FOV
was 70 degrees in both, but Minosoft's standing eye was 0.09 blocks lower
because the player inherited the generic entity height multiplier. Standing
players now use a 1.62-block eye height for a 1.8-block player, and the live
gate requires sampled eye positions to agree within 0.02 blocks. Other player
poses retain their prior behavior and need independent reference checks. The
reference client now requests the Minosoft default window size, and the live
gate requires identical framebuffer dimensions and angular projection terms.
Depth projection, lighting and animation time are not matched.
The reference camera record now includes the fixture's latest rendered bone
channels, draw number, and controller clock, checked against its draw trace.
The Minosoft controller observation is sampled in the screenshot callback, and
the runner selects a visible frame within 0.15 seconds of the reference's
estimated loop phase, using at most 32 captures. The capture records bounded
retained local bone properties and reports four converted root and arm channel
differences against the reference draw. It verifies the diagnostic wave's
keyframes and gates phase-adjusted channel residuals using explicit tolerances.
These observations do not yet prove
the screenshots share an animation pose or synchronized clocks.
The camera samples are not synchronized frame timestamps. Matched world-framebuffer parity
and broader real-mod and version coverage remain open (FORGE-4, FORGE-12).

Live screenshot metadata now records the Minosoft render-frame fog state, and
the live evidence verifier validates it alongside the Minecraft fog and matrix
log evidence. In the tested run both selected cylindrical fog, but Minosoft's
10-chunk profile produced start/end 144/160 while the Minecraft reference
recorded 172.8/192 at 12 chunks. The live runner now pins both disposable
clients to 10 chunks; in the tested rerun both observations selected cylindrical
fog with start/end 144/160, and the verifier gates shape and distances within
0.1 blocks. The reported states come from independent draws and do not establish
synchronized or framebuffer parity; fog colors and full shader inputs still
need a controlled comparison.
The reference probe now reads the fixture shader's actual fog-color uniform,
and the live report compares it with the Minosoft capture's retained color. In
one matched-distance run the values were approximately (0.684, 0.789, 0.969,
1.0) and (0.427, 0.592, 0.906, 1.0), respectively. These observations are
independently timed and do not isolate color computation from world state;
the difference was reported without treating it as a color-parity verdict.
The live runner now freezes its disposable server at time 6000 with clear
weather and checks both clients' sampled time and weather. In the tested run
Minecraft's fixture shader recorded approximately (0.706, 0.815, 1.000, 1.0),
while Minosoft's capture recorded (120, 167, 255, 255) in 8-bit RGBA. The
color difference persists with those matched inputs, but the samples remain
independently timed and biome sampling, transitions and other color inputs have
not yet been isolated in that observation.
Point-sample diagnostics now record biome identity and raw sky/fog colors in
both clients. In the fixed-environment run both identified `minecraft:plains`
with fog RGB 12638463 and sky RGB 7907327; Minosoft's sampled fog matched the
sky RGB exactly. Its current ordinary fog manager prefers the skybox color,
whose Overworld base uses biome sky color. Minecraft's shader color was closer
to the raw biome fog color. The samples use different positions and are not the
blended biome inputs, so this narrows the cause without proving the complete
Minecraft fog-color calculation.
The reference fixture now records Minecraft's cubic biome-fog sample,
dimension-adjusted sample, sky color and brightness. At fixed noon, clear air
and 10 chunks, a bounded check reproduces the captured shader RGB by blending
the adjusted biome fog toward the sky with the observed view-distance factor.
This confirms the input distinction for that fixture only; biome boundaries,
weather, other times and effects remain unverified.
The 1.20.4 ordinary Overworld path now blends sampled biome fog toward sky
color using view distance and day brightness, with rain/thunder attenuation.
In the fixed-noon clear fixture Minosoft recorded RGB (180, 207, 255), within
two 8-bit levels of the pinned Minecraft shader; the live verifier now gates
this fixed-environment color observation. The blend is an approximation:
Minosoft's biome sampler differs from Minecraft's cubic sample, and directional
sunrise, altitude, weather and other times require independent parity checks.
The reference world can now validate fixture visibility at night using a
darker magenta threshold while retaining the removal control. A clear midnight
capture recorded fog RGB approximately (0.03769, 0.04240, 0.07508); a focused
Minosoft color-model test matches that reference within two 8-bit levels when
given the reference's black sampled sky and the plains fog color. This is a
controlled model comparison, not a live Minosoft midnight sky or framebuffer
comparison. Live weather and directional sunrise remain unverified.
The reference world also supports a fixed rainy configuration. At noon, a
captured 0.21 rain gradient produced fog RGB approximately (0.62994, 0.72325,
0.90123). A focused Minosoft model test matches within two 8-bit levels when
given that gradient and the reference sky color quantized to 8-bit. The sample
is a partial rain transition, not a live Minosoft weather match; other rain
strengths and directional sunrise still need reference comparisons.
An additional fixed-noon storm capture recorded rain gradient 0.21 and
effective thunder gradient 0.0441, with fog RGB approximately (0.61443,
0.70494, 0.87752). A focused Minosoft color-model test matches that sample
within two 8-bit levels when supplied the reference sky and gradients. This
does not verify Minosoft's live weather synchronization or sky calculation,
and covers one storm transition rather than the full weather range.
Minecraft's rendered thunder gradient weights thunder by rain; the server sends
the underlying gradient, which Minosoft's weather handlers retain. Fog now
uses the rain-weighted value. A focused test covers a 0.21/0.21 transition and
zero rain, then compares the resulting color with the captured reference. The
packet-to-render transition and Minosoft sky weather handling still need live checks.
The optional live runner now supports a settled thunderstorm, delaying fixture
spawn until weather gradients reach full strength. In a tested same-server run,
both clients reported rain and thunder 1.0; Minosoft's sampled fog RGB
(42, 47, 67) was within two 8-bit levels of the Minecraft fixture shader's
approximately (0.164, 0.184, 0.260). The verifier checks both weather samples,
fog shape, distances and color. These independently timed observations do not
prove transition behavior, exact sky inputs or framebuffer parity.
Live verification now also rechecks the selected Minosoft source inventory and
the reference-capture source fingerprints against the current worktree; stale
or incomplete selected inputs fail verification. This inventory is not a hash
of every source or runtime dependency. The phase-search failure now reports how
many frames were visible and phase-matched to aid diagnosis without relaxing its
acceptance limits.
The bounded phase search now varies its polling cadence and retains each
attempt's frame, phase delta and visibility result. Live verification checks
that the selected capture is the first visible phase match and binds the trace
to its frame and controller delta. Each attempt's image and capture metadata
are now retained; verification rechecks their hashes, diagnostic color counts
and controller phase. A clear-weather live run exercised the selected image;
multiple retained candidates and tampering are covered by focused tests.
The live report links a contact sheet with each attempt's image, phase delta,
visibility counts, selection or rejection reason and metadata. Exhausted
searches also produce this sheet after their retained candidates are checked.
In a settled-storm run the fifteenth attempt
was selected. This improves diagnosability and reduces fixed-cadence aliasing;
it does not guarantee a match within 32 attempts or synchronize the framebuffers.
In a later settled-storm run four of 32 frames were visible and four were
phase matches, but none met both criteria, so the run failed as intended. A
clear-weather rerun selected its first frame and passed the image recount.
`fog_color_compare.py` validates a retained rainy capture's source hashes and
log observations, then feeds its actual sky, rain, biome and fog values into
Minosoft's color function. The optional Minecraft portion of the consolidated
report regenerates the rainy capture, runs the comparison and retains its test
result; stale or altered reference evidence is rejected.

A pinned-reference controller probe now checks all nine root rotation, position
and scale components after a triggered transition is paused and the predicate
is disabled. For reset durations of one and four ticks, the reference linearly
returns each component to its rest value over the configured duration. Both
reference checks pass at multiple intermediate times and after completion. They
characterize GeckoLib behavior; they do not assert Minosoft parity. The two
existing changing-speed transition parity gates remain failing, and a correct
native lifecycle and configurable bone-reset implementation remain necessary.
The retained JUnit trace is in
`content-forge/work/reviews/gecko-channel-reset-asserted-20261206/`.

A separate native-versus-reference gate now compares rotation, position and
scale through the stopped-trigger reset with the default reset duration, in
both delta and absolute clock modes. It also restores the controller snapshot
at an intermediate reset sample. Both modes currently fail: the native
controller keeps its trigger and does not reproduce the reference reset across
all nine components. A full pinned controller run on this worktree executed 249
tests with four failures: these two reset cases and the two previously reported
changing-speed transition cases. The retained XML and static HTML report are in
`content-forge/work/reviews/gecko-reset-parity-20261206/`. The configurable
four-tick case remains reference-only until Minosoft exposes that capability.

Fourteen additional pinned-reference cases characterize a transition after it
has advanced and speed is reduced. For both ordinary and triggered animations,
the current stage is cleared when speed becomes exactly zero, but remains
selected for the sampled positive speeds down to 0.000001. In the triggered
case the trigger flag is retained on the first zero-speed sample and cleared
on the next. These are reference behavior checks, not native parity checks;
they show that the outstanding lifecycle mismatch is not limited to triggers.
The retained trace is in `content-forge/work/reviews/gecko-zero-transition-20261206/`.

Minosoft now retains the last pose when an advancing transition reaches zero
speed, exposes the cleared stage, and processes the following stop and bone
reset separately. Reset duration is configurable on the controller set; reset
progress and its source pose are included in controller snapshots. Native
comparisons now cover all nine pose components at one- and four-tick durations
in both clock modes, with a snapshot restoration during reset. The 14 sampled
ordinary and triggered speed cases also compare native and reference stage and
trigger state. After forcing test recompilation, the pinned controller suite
passed 265 tests with no failures; the retained report is in
`content-forge/work/reviews/gecko-reset-runtime-verified-20261206/`.
These checks cover the tested single-controller schedules. Reset interactions
between multiple controllers, retriggering during the pending stop, model
binding of nondefault reset durations, and full renderer parity remain open.

Four further native-versus-reference cases exercise a trigger arriving during
an ordinary or triggered pending zero-speed stop, with speed remaining zero or
resuming. The comparison checks trigger and stage state plus root Y rotation.
Starting a new trigger cancels the prior pending stop; repeating the active
trigger during that pending stop preserves it. A positive-duration transition
can also stop at zero speed before making positive progress. The corresponding
runtime changes pass the complete pinned controller suite: 269 tests, no
failures. XML and a static HTML report are retained in
`content-forge/work/reviews/gecko-pending-retrigger-verified-20261206/`.
That earlier run did not establish behavior for other retrigger timings,
multiple controllers, all pose channels in the retrigger case, or framebuffer
output; the following run extends its channel coverage.

The pending-stop retrigger comparison now checks all position, rotation and
scale components on both root and arm bones, using the original fixture plus
constant and keyframed values. The twelve cases combine an initially active
or inactive trigger with paused or resumed playback. The pinned controller
lane passes 301 tests without skips; its [retained report](../../../../content-forge/work/reviews/gecko-retrigger-channels-20261207/html-report/index.html)
and manifest include source and reference-jar fingerprints. This covers the
specified retrigger timing and single-controller fixture, not arbitrary timing,
controller composition, or rendered output.

The same retrigger cases now include two controllers in both iteration orders,
with reference order checked explicitly. When the overlay ran first, twelve
cases exposed incorrect transition-source poses in Minosoft. A newly pending
queued transition now starts from the pose produced by preceding controllers
in the current update. The resulting [reference run](../../../../content-forge/work/reviews/gecko-layered-retrigger-20261207/html-report/index.html)
passes all 326 tests without skips, including the original single-controller
cases; local controller API and binding-registry tests also pass. This covers
the specified fixture and trigger schedules, not every layering, weighting or
event combination. Because the controller implementation changed, earlier
live captures whose fingerprints include it are historical and require a new
capture before they can be verified against the current source.

The retrigger ladder now also includes a disjoint-channel fixture: the base
animation drives position and rotation, while the triggered animation and
overlay drive scale. All twelve new cases fail against the pinned processor,
including the single-controller cases. For example, after the base controller
stops at tick 3.0, the reference resets a position component from 1.5 to
1.125 at tick 3.25 and 0.75 at tick 3.5; Minosoft instead reports 1.5 and
then 0.0. Later resumption can also reuse the stale source pose. Reference
snapshot observations show that the omitted channels reset over the configured
bone-reset duration while the new clip is active. These failures remain enabled
in the [current reference run](../../../../content-forge/work/reviews/gecko-disjoint-reset-failure-20261207/html-report/index.html):
338 tests, 12 failures, no skips. The earlier 326-test pass predates this
coverage.

Minosoft now retains reset state for individual inactive bone channels, keeps
channels already handled by the stopped-layer reset from being applied twice,
and resumes newly active channels from the appropriate retained source. The
state is included in controller snapshots; the disjoint-channel cases restore
their snapshot partway through reset. The [new reference run](../../../../content-forge/work/reviews/gecko-disjoint-reset-fixed-20261207/html-report/index.html)
passes all 338 tests without skips, including both controller orders and the
existing changing-speed transition checks. Local controller API and binding
tests also passed. These comparisons cover the tested clips and reset timing;
other channel combinations, reload migrations and live rendered behavior
remain unverified. Earlier live reports fingerprint the previous controller
implementation and require a fresh capture against this source.

The disjoint-channel retrigger ladder now also exercises a four-tick bone
reset, in addition to one tick, across single and two-controller orders and
with snapshot restoration. The longer reset exposed nine mismatches when a
channel became active again before its reset completed: the reference uses the
retained reset snapshot as the new transition source, while Minosoft used the
partially faded value. Minosoft now retains that source until the reset is
complete. The [current pinned controller report](../../../../content-forge/work/reviews/gecko-reset-duration-retrigger-20261207/html-report/index.html)
passes 350 tests without skips, and the local controller API and binding tests
pass. This does not establish arbitrary reset durations or all layer and clip
combinations. The controller source changed after the most recent consolidated
and live captures, so those reports are historical under the fingerprint
verifier until regenerated.

The disjoint-channel snapshot control now restores into a newly constructed
controller set after advancing the original, then continues comparing every
component to the pinned processor. This covers compatible new-instance
migration for the tested one- and four-tick resets and both controller orders.
The [reference run](../../../../content-forge/work/reviews/gecko-reset-snapshot-new-instance-20261207/html-report/index.html)
passes all 350 tests without skips; incompatible or partially restored layer
sets and live reloads remain separate cases.

An additional eight cases remove the overlay controller during the mixed-channel
reset, restore the remaining controller into a new set, and remove the same
controller from the pinned processor. They initially failed because partial
restoration discarded shared reset state and did not retain the removed
controller's last channel values. Partial restore now retains the shared
snapshot, starts a reset for abandoned channels whose clip is available, and
updates an overlapping active transition source without restarting its clock.
The [current reference run](../../../../content-forge/work/reviews/gecko-partial-layer-migration-20261207/html-report/index.html)
passes 358 tests without skips; local controller API and binding tests pass.
These cases remove one known overlay with its clip still available; missing
clip metadata, other controller orders and live reload behavior remain
unverified. Earlier consolidated and live reports fingerprint the preceding
controller source and must be refreshed for current-source evidence.

The removal ladder now covers an overlay placed before the main controller and
a separately named overlay clip omitted from the replacement generation. Four
missing-clip cases initially failed because the new generation could not look up
the removed clip's channels. Layer snapshots now retain those channel targets,
with a clip lookup fallback for older snapshots. The [reference run](../../../../content-forge/work/reviews/gecko-missing-clip-migration-20261207/html-report/index.html)
passes 374 tests without skips, including the expanded partial-migration cases;
local controller API and binding tests pass. These are controlled processor and
new-controller-set comparisons, not a live resource reload. Earlier live and
consolidated reports predate this controller source change.

The reset snapshot check now advances the controller after taking the snapshot,
then restores it and continues comparing to GeckoLib. The [current controller
run](../../../../content-forge/work/reviews/gecko-reset-snapshot-mutation-20261207/html-report/index.html)
passes 338 tests without skips. A fresh [live review](../../../../content-forge/work/reviews/gecko-live-channel-reset-long-20261207/minosoft-live-review.html)
also passed and was independently recomputed against the current source: the
block phase difference was 0.03885 seconds and all six facing differences were
below 0.03873 seconds. An earlier default-lifetime attempt stopped during phase
search after a slow client startup; the successful retry used the supported
3000-tick hold. The live fixture exercises one controller, so it does not
establish the mixed-channel reset behavior in a live render or pixel parity.

A fresh [live review](../../../../content-forge/work/reviews/gecko-live-layered-controller-20261207/minosoft-live-review.html)
was captured after that change and independently recomputed from the retained
logs, frames and current source fingerprints. The ordinary block phase
difference was 0.02850 seconds; all six facing samples were within 0.04
seconds. The [new lighting replay](../../../../content-forge/work/reviews/gecko-live-layered-light-20261207/report/index.html)
passed its pairing and GPU controls but still measured a maximum production
shade difference of 0.26305 across the asynchronous captures. The experimental
candidate matched all twelve game-phase shade samples, while two live-phase
samples differed by more than 0.005. These exploratory captures exercise the
fixture's single controller and do not establish live multi-controller behavior
or framebuffer parity.

Controller binding registrations can now provide an animatable-wide bone-reset
duration; the existing registration overload retains the one-tick default.
Both bound headless and retained managers receive that value. A retained-model
integration test drives a four-tick reset, checks the headless pose and retained
transform after one tick, and restores a retained instance midway through the
reset. The four tests in `GeckoLibAnimationManagerTest` and nine controller
binding registry unit tests passed. The integration report is retained in
`content-forge/work/reviews/gecko-reset-binding-20261206/`. This verifies the
binding and one translation fixture, not reset interactions among controllers
or a framebuffer comparison.

A two-controller pinned-reference comparison now covers an active overlay
sharing the resetting controller's translation channel and an overlay animating
a separate rotation channel. The separate-channel case initially exposed the
native overlay erasing translation. Layer composition now retains channels that
the overlay clip does not animate, including while the lower clip resets; the
reset clip identity is included in migration snapshots. Both new cases pass,
and the pinned controller suite passes 271 tests. The 28 controller API unit
tests, including existing replace/add coverage, also pass. The pinned report is
retained in `content-forge/work/reviews/gecko-two-controller-verified-20261206/`.
This covers one fixed controller order and two channel selections, not all
multi-controller transitions, reset ownership or rendered framebuffer pixels.

The two-controller reset comparison now covers both registration orders. When
the resetting controller is last and both clips animate translation, GeckoLib
starts its transition from the pose already written by the preceding controller
and leaves the shared channel with that active controller after the stop. The
native runtime now uses the preceding pose as the source when selecting a new
raw animation and prevents a reset from overwriting an earlier active channel.
All four sampled order/channel combinations pass, as do the full 273 pinned
controller tests and 28 controller API tests. The reference report is retained
in `content-forge/work/reviews/gecko-controller-reverse-attempt-20261206/`.
Other controller combinations, transition sources, reset ownership and
framebuffer output remain open.

The two-controller stop/reset gate now covers translation, rotation and scale,
shared and separate channels, and both controller orders: twelve cases compare
all nine bone pose components against the pinned processor and restore both
controller snapshots during reset. The complete pinned controller suite passes
281 tests; its static report and XML are in
`content-forge/work/reviews/gecko-two-controller-all-channels-full-20261206/`.
The fixtures exercise constant channels on one bone and do not establish parity
for multiple bones, arbitrary keyframes, more than two controllers, all reset
schedules or production framebuffer output.

The two-controller reset cases now animate both root and arm bones with
independent values, and include constant and two-keyframe linear channels.
The resulting 24 cases compare all nine pose components, both controller orders
and shared or separate channel selection, including a snapshot restore. The
complete pinned controller suite passes 293 tests. XML and static HTML are
retained in `content-forge/work/reviews/gecko-two-controller-keyframes-full-20261206/`.
These fixtures do not cover every easing, bone hierarchy, controller count or
framebuffer result.

A consolidated run on the current worktree, with the explicit-mirror candidate
and optional Minecraft client lanes enabled, retained its static report at
`content-forge/work/reviews/gecko-consolidated-current-20261206/index.html`.
The primary Gradle lanes passed, including the 293-case controller reference
suite, but the consolidated verdict is failed. The Minecraft GUI and ladder
gates each retained a one-foreground-pixel mismatch at the trigger quarter
sample; the scale framebuffer gate reported 11 differing and two unassessed
poses out of 68; and the world lighting gate reported all 12 ordinary and
reflected faces outside the 0.005 tolerance. The rain-fog capture failed its
visibility integrity check: the required magenta entity was absent from the
retained entity image, so this run does not supply a valid rain comparison.
The optional Naturalist jar was not supplied and its lanes are not assessed in
this run. These outcomes are not artistic approval or complete framebuffer
parity.

The failed rain capture exposed a framebuffer timing problem: screenshots
were taken from client ticks, which could observe an incomplete frame even
when entity renderer calls had occurred. World entity images are now requested
on ticks and captured at the end of the game render, before buffer swap. The
probe waits for a completed entity image before requesting removal. It records
per-frame draw counts; the world and rain verifiers reject missing, reordered,
or lifecycle-inconsistent frame records, and source fingerprints include the
new render hook. A fresh rainy noon capture passed with 3,350 magenta fixture
pixels and none after removal; the pinned rain fog-color comparison passed.
A separate clear-world run passed with the item and placed-block probes enabled
(2,752 fixture pixels and none after removal). Their reports are in
`content-forge/work/reviews/gecko-rain-frame-verified-20261206/` and
`content-forge/work/reviews/gecko-world-frame-verified-20261206/`.
The world-capture tests (36), fog verifier test, and consolidated-verifier
tests (47) passed. These checks improve capture validity; the previous
consolidated run predates this source change, and the remaining pixel, scale,
and world-lighting gates are not resolved by the new captures.

The positive-determinant GPU reconstruction is now also checked directly
against Minecraft's 14-case MatrixStack scale ladder. Five cases qualify:
identity, uniform positive, nonuniform positive, very small positive scales,
and one single-operation two-axis reflection. Across their 15 axis samples,
the largest raw-component difference was below 0.0000005 and the packed
results matched within 0.000001 normalized units. The consolidated world
verifier checks the complete 15-sample inventory against captured raw and packed
values; mutation tests reject changed or missing samples. A static table is
retained at `content-forge/work/reviews/gecko-normal-matrix-candidate-20261206/scale-normal-ladder.html`.
This is an experimental shader calculation, not a production lighting fix.
A positive final determinant is still insufficient for separately applied
reflections, and singular or negative-determinant transforms are not assessed
by this candidate. The 48 consolidated-verifier unit tests pass.

The reference client now records an isolated camera-orientation normal ladder:
six Y rotations, each followed by a 37-degree model rotation and positive
nonuniform scale, with all three axis normals passed through Minecraft's actual
matrix stack and byte packer. An experimental GPU reconstruction matches all
18 raw samples within 0.0000003 and their packed values within 0.000001
normalized units. Applying correspondingly rotated captured world-light vectors
shows a roughly 0.00249 variation in the X-axis shade across these samples,
caused by view-space normal quantization. The consolidated verifier checks the
reference inventory, candidate outputs and shader calculation; tampering and
missing-data controls are covered by 49 verifier tests. A static table is in
`content-forge/work/reviews/gecko-camera-normal-gpu-20261206/camera-normal-ladder.html`.
These are direct game matrix-stack controls and synthetic view rotations, not
live camera draws, production shader behavior or framebuffer parity. They
support retaining camera orientation as well as transform history when
implementing Minecraft-style world lighting.

The camera-normal ladder now includes ten synthetic Y-X-Z view orientations:
the six earlier yaw-only samples plus four combined pitch/roll cases. A fresh
Minecraft MatrixStack capture and GPU comparison matched all 30 axis normals
within 0.0000003 raw and 0.000001 normalized packed units; the independent
verifier also recomputes rotated light inputs and sampled shade. The retained
static report is `content-forge/work/reviews/gecko-camera-xyz-gpu-20261206/camera-normal-ladder.html`.
The world-capture tests (37), consolidated verifier tests (49), placed vertex
pairing and GPU light probe passed. These controls cover one positive-scale
model transform; they do not establish live camera matrices, reflected transform
history, production shading or framebuffer parity.

The independent live-client and block-report verifiers now recheck the completed
Minecraft frame records against the client log, and the live block verifier
also rechecks the camera-normal ladder. The selected live-source inventory now
includes the Gecko controller and evaluator, retained animation managers,
skeletal upload code, and skeletal shade and buffer shaders; earlier live
reports with a smaller inventory are therefore stale under this verifier.
Negative tests reject changed frame or camera evidence, and all 106 reference
client Python tests pass. The selected inventory still does not hash every
consumer source or runtime dependency. This strengthens report integrity; it
does not implement separate normal-transform history or establish lighting
parity.

The live aligned reference screenshot is now captured at the end of the same
rendered frame as its camera and fixture pose; the verifier checks its frame
sequence, draw number, positive same-frame draw count and log ordering. The
disposable world anchors the observer to a loaded surface and uses flight to
hold both clients in place. Minecraft's dynamic FOV effect is disabled for
this controlled comparison so flight does not alter its configured projection.
A fresh full live run and independent saved-evidence recheck passed, including
entity removal, placed-block lifecycle and six-facing captures. The aligned
eye positions and angular projection terms matched in that run. Its static
review is `content-forge/work/reviews/gecko-live-frame-alignment-final-20261207/minosoft-live-review.html`.
The captured world has asynchronous animation and different lighting and depth
ranges; this is not a framebuffer-parity claim. All 106 reference-client and
49 consolidated-verifier Python tests passed.

Placed-block present and removed images and all six facing images are now
captured from completed game frames rather than client ticks. For present and
facing frames, the probe waits for a block-renderer call in that frame and
retains that frame's animation pose and camera; the ordinary block also retains
its matching vertex and normal streams. Phase barriers are rechecked on the
captured frame. The verifier rejects missing, stale, reordered or mismatched
frame records, including a removed frame with a draw. A fresh live two-client
run and independent recheck passed all six facings and the block lifecycle;
the block reference image contained 692 diagnostic pixels and the removal
control contained none. The static review is
`content-forge/work/reviews/gecko-live-block-frame-20261207/minosoft-live-review.html`.
All 106 reference-client Python tests passed, including frame-record mutation
controls. These are phase-matched exploratory images, not exact framebuffer
or lighting parity.

The scale-normal GPU audit now executes the production skeletal vertex include for all 816 captured scale-ladder face samples and compares its shade with the game-packed-normal light replay in a shared synthetic basis. In the retained `content-forge/work/reviews/gecko-production-scale-light-20261207/report/index.html`, 536/540 positive-scale, 144/144 zero-scale, and 131/132 reflected-scale samples differ by more than 0.005. This diagnostic exercises the actual production shader but is not a live-world or framebuffer gate. Its GPU test passes when evidence collection succeeds; the measured differences remain unresolved.

The consolidated runner now adds a separate production-shade acceptance gate for all 540 positive-scale samples, using the 0.005 tolerance and the independently verified inventory. The measurement test may pass while this gate fails. Zero and reflected scale remain diagnostic and do not count toward this gate.

The Gecko block renderer now selects a view-space packed-normal two-light shader for each bone whose own and ancestor scales have positive history. Separate or zero-scale operations retain the prior shading path; this positive-scale change does not extend to other Gecko render routes. The acceptance ladder exercises the actual shader and the bound comparison still uses a synthetic basis; a rotated-camera control checks shader inputs, while live-world and framebuffer parity require their separate lanes.

The block-lighting eligibility mask now follows each bone’s ancestry, so a reflected sibling does not disable positive-scale lighting elsewhere in the model. The mask covers all 64 transform slots; a zero, reflected, or non-finite scale excludes its descendants. This selection change does not implement reflected-normal parity.

The block shader reconstruction now also covers a scale operation reflecting two axes together: that operation has a positive determinant, unlike two separately applied one-axis reflections. The eligibility mask tests each operation and its ancestors, and the GPU acceptance inventory now includes 552 faces (540 positive-scale and 12 two-axis reflected). Zero-scale and odd-determinant operations remain on the prior path and outside this gate.

The scale ladder capture now records the reference normal matrix at every cube stage. A verifier checks all 136 cube records, translation invariance, emitted face normals, and packed bytes across 816 faces, retaining finite, extreme, and non-finite classifications. This captures the reference operation history needed to diagnose reflected and singular normal behavior; it does not implement the missing native normal history.

The reference normal-matrix capture now includes 136 bone transitions (incoming parent, isolated local, and combined result). The verifier checks parent-to-child and bone-to-cube continuity; an isolated GPU probe replays the 136 captured cube matrices over all 816 faces, checks byte packing including infinities and NaNs, and compares the reference light function. These are reference-input controls, not native reflected-normal parity.

The reference capture isolates each bone rotation axis and its scale factors, preserving Z/Y/X operation order. A Minosoft normal-matrix accumulator and an independent float32 verifier match all 136 captured bone transitions (408 rotation steps and 136 scale steps), including non-finite cases. The accumulator currently consumes captured reference operations; deriving normal scale factors from native animation state and using them for production rendering remain unimplemented.

The ordered normal-matrix replay now derives its 408 rotation axes from native evaluated bone rotations, and 113 of 136 normal-scale operations from finite nonzero positive-determinant native scales. The remaining 23 operations use captured reference factors. The reference checks and mutation tests pass for this ladder; the normal-history accumulator is not wired into the production renderer, and zero and odd-determinant scale factors remain unimplemented.

The operation replay now derives its initial normal orientation from native yaw and propagates computed parent matrices through the fixture hierarchy. All 136 incoming parent checks and resulting stages pass with 23 reference-supplied scale operations remaining. This is an integration diagnostic, not a production normal-history path.

A separate strict normal-scale range gate now compares the native helper with the pinned game matrix stack across 5,324 finite positive-determinant triples (including simultaneous two-axis reflections). The maximum relative component error is about 0.00000207, but 48 axis results cross a packed-byte boundary, so this lane currently fails. The earlier 552-face ladder gate remains narrower and does not prove exact packing across this range. Zero and odd-determinant scales are not assessed by the new range gate.

The range gate now sends each packed-byte discrepancy through the production Gecko block-light shader using the same isolated scale and axis, and compares it to the captured reference byte and pinned reference light function. This separately tests the lighting consequence of the helper discrepancy; it does not prove world or framebuffer parity and does not suppress the strict helper-packing failure.

A subsequent reference-informed iterative inverse-cube-root approximation replaces the exact mathematical cube root in the diagnostic normal-scale helper. Its float operation order and fitted seed were evaluated against the pinned binary’s observed results. A widened strict gate passes 16,036 positive-determinant inputs, including the original grid, neighboring byte boundaries, and 8,192 deterministic varied triples; all 48,108 packed-axis bytes match. This does not establish correctness for zero, odd-determinant, reciprocal-overflow, or arbitrary untested inputs, and the helper is not yet the production normal-history path.

The reference-informed normal-scale helper now covers finite odd-determinant and zero-scale inputs, including the observed non-finite outputs and uniform-negative case. A separate pinned-reference test checks 16,716 inputs, including signed zero and selected extreme finite cases, with raw factor bits compared. The 136-bone ladder replay now uses native-derived factors for every operation. This is still not wired into production rendering and does not establish full compatibility beyond the tested inputs.

`TransformInstance` now exposes a diagnostic reference-basis normal replay using its evaluated bone rotation and scale state, including native-derived reflected and zero scale factors. All 136 captured ladder bones match the reference operation results under the existing finite/non-finite comparison; branch isolation and copied-pose behavior have unit coverage. The method has not been wired into the production normal buffer, and the world reflected-light and framebuffer gates remain separate.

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
