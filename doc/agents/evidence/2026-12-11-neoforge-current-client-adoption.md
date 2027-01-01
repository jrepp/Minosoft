<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: current user client adoption after normal mixed-pack acceptance

The preceding two checkpoints qualified three-module activation, bounded static
texture paging and ordinary remote container routing in isolated clients. The
user's running Core+Generators client was still the older upgrade candidate.
This checkpoint installs the already-tested common implementation in that user
trajectory; it does not migrate the world or add IE to the running authority.

## Current runtime

The direct external client changed from PID 34037/generation 5 to PID
13401/generation 6 on trajectory `mekanism-solar-20261210`, account NeoForgeSolar.
It runs the immutable distribution
`build/install/minosoft-hot-reload/immersive-containers-fixed-20261211`, main JAR
SHA-256 `c2fe75a1573e3bf6257075fb37d46011cb8cd6ea1140213519f1c4875c3ce7a4`.
The source authority PID 6148 on 25568 remained running throughout. Pack root,
fingerprint `149c59301512a2d15b75fdb5be83b9ad557ada2455740043b72ade95ae8e46a1`,
home, profiles, shared assets and account are unchanged. The conditional mixed
frontend is inactive for this two-module catalog. Current `mods.inventory`
reports Mekanism and Generators 10.5.20.41 as partial, with the updated processor,
factory, upgrade and remaining-capability notes.

Native before/after state and slot snapshots match: all 16 occupied slots,
position (2.525513592164971,100,-0.8339086932299927), yaw -44.118046,
pitch 53.440712, creative mode and health 20. No world/inventory grant or fixture
commands were issued to the user authority. Readiness reports joined/render-ready,
and the native framebuffer shows the existing world and held item. Static arrays
use eight pages, with first-bucket depth 1,813 under the 2,048-layer hardware
limit; there are no prior invalid-array warnings or OpenGL 1281/1282 errors.
The retained substrate uses the built-in shader with no shader pack.

The original user process was confirmed terminal before launching its replacement.
The separate Fabric island client PID 27900 remains joined/render-ready and was
not restarted or changed. This is a direct-client adoption check, not a new claim
about play-parent watcher/recompile acceptance or frame-time performance.

## Evidence limit and capture correction

The immediate pre-adoption full entity-NBT request exceeded the old RCON helper's
single-response read and was truncated. Consequently it cannot prove an exact
before/after comparison of all entity NBT. Immediate native slot identities/counts
and pose do match. A complete post-adoption source read also confirms the full
Inventory NBT equals the last independently verified inventory in
`neoforge-upgrades-user-after-authority.txt`, including nested item state.
Do not describe this as a complete immediate before/after entity-NBT comparison.

The out-of-source capture helper now reads matching command-response fragments
through a distinct read-only completion marker, enforces response IDs and a 1 MiB
aggregate budget, and receives the first response before sending the marker.
That ordering avoids coalescing requests on this source RCON implementation.
The complete current entity response is 6,725 bytes and retains its closing root
compound. Future captures should use complete bounded responses or explicit
small subpath queries instead of assuming one RCON response packet is complete.

## Verification and remaining work

The adopted immutable binary is the one accepted by the preceding Java 25 suite:
3,349 root cases (804 skipped), 116 launcher cases, 188 integration cases across
50 classes, and guardrails with 4,695 sources/361 accepted-debt entries. No
production source changed for this adoption. Additional evidence is native
rejoin, live mod inventory, source inventory reference comparison, framebuffer,
substrate, exact preserved pose/slots and independent authority/Fabric liveness.

The shared external frontend architecture, pinned reference lane and numerous
Mekanism gameplay paths work, but the entire compatibility program is not
complete. Additional machine menus, non-cube port/security controls, equipped
gear/tool/module behavior, rendering parity, IE specialized gameplay and a shared
Fabric/NeoForge gameplay authority remain incomplete. The user world currently
contains only the two original modules; the three-module lane remains separately
qualified. LOADOUT-7 and the active goal remain open.

Raw receipts are retained in the configured out-of-source modpack store under
`inspection/neoforge-current-adoption-*`, including the acceptance receipt,
launch arguments, before/after state, complete current source NBT, capture and
source-response limitation. They are runtime evidence, not human approval or
Content Forge catalog grades.
