<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Native character rendering for Content Forge (FORGE-12)

Run `./play.sh serve /absolute/path/to/private-spool` with Java 25, a populated Gradle cache and a working OpenGL display. The Play launcher selects the separate Serve entry point before Play initializes a trajectory. No live game, remote listener or debug endpoint is needed. The persistent parent reads one UTF-8 JSON line at a time from stdin and returns one JSON line on stdout. Close stdin to finish after the current job.

```json
{"op":"capabilities"}
{"op":"render","job":"8914a5f7aa004ab68d65834e0c199f89","front":180,"keys":true}
```

Create a fresh 32-lowercase-hex job directory in the spool. Under its candidate directory provide the schema-1 Gecko candidate manifest with SHA-256 entries for source.bbmodel, fixture.geo.json, fixture.animation.json and textures/texture-01.png. Specify the atlas dimensions. The service accepts front 0 or 180 degrees. It runs the existing native candidate task with a sheet profile, preserving the default reference fixture behavior. Outputs are render.log and native/manifest.json with hashed frame files. Check the ok field and job identity before reading the output. Missing results, including skipped GPU tests, are failures. Retry with a fresh ID.

Use one private spool per Minosoft checkout. The spool lock serializes render builds across parents because Gradle rebuilds a common consumer JAR. Do not run manual builds in parallel against that checkout. Each request has a fresh Gradle test worker, an isolated hidden GLFW context and a ten-minute execution timeout. Startup and lock waiting are separate. The service does not delete the spool. The caller owns retention and must only submit trusted local assets.

Each character uses a single static atlas, at most 16 clips, 64 transforms and 16,383 quads in native sheet mode. The reference capture limit remains 4,096 quads. Eight neutral yaws and eight evenly spaced poses per clip give diagnostic evidence for the native skeletal shader. When capabilities advertises `keys: true`, send the optional boolean `keys: true` to also capture sorted distinct Blockbench animator key times and both authored clip endpoints at the front yaw. The service accepts up to 32 distinct times per clip and 512 per actor, including endpoints. The additional manifest views carry `authoredKey: true` and the source time in `seconds`. The capture evaluates the clip timeline directly, including the terminal pose of looping and one-shot clips. Omit `keys` for the original sample set. Live controllers, extra render layers, world lighting and Minecraft parity require separate checks.

Run `./gradlew :play-util:test --tests ServeTest` for framing and path checks. Run the Content Forge character preview CLI against a retained pack for end-to-end validation.
