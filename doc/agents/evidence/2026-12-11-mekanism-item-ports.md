<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: Typed item-side routing and native hopper automation

All nine adapted processors and 36 factory variants now expose energy and item
ports through the same source-neutral MachinePortControl. The API retains legacy
single-domain methods, with default compatibility for existing providers, and
adds bounded multiple-domain configuration and explicit-domain requests.
MachinePortKind identifies the resource family; immutable MachinePortRole values
preserve purpose separately from access permission. A separator's output-1
container slot can therefore retain bidirectional access without losing its
primary-output purpose. Power-item and auxiliary routes remain distinct from
ordinary resource input/output and from the electrical energy domain.

Role/mode arrays require six entries before copying; snapshots detach and freeze
both arrays. The common panel selects among normalized domains and labels typed
roles; no source ordinal or upstream class reaches it. Selected domain remains
stable across acknowledged state changes, and disappears safely when unavailable.
The resource/port sidebar switch is now labeled Ports. Rendering and hit testing
share the same selector and sidebar positions.

## Source edge and ownership

MekanismPortHost replaces the energy-only source host. Cube providers retain a
single energy configuration; processors atomically publish known energy and item
policy. The pinned frontend maps componentConfig.config6 and ITEM transmission 6
into minecraft:item, typed permissions and route roles. Electrical transmission
0 and the existing primary-energy snapshot remain compatible. Unsupported routes
for the exact block reject; partial item arrays withdraw item controls without
inventing policy. Malformed mixed-domain tags preserve the entire accepted
snapshot. Reconstructed upstream tags stay inside the adapter.

Commands require an owned, current, synchronized menu, matching loaded block,
live PLAYING connection and known requested domain. Explicit-domain requests use
the same quiescent command owner and original source channel; no state is
predicted. Unknown domains, replaced blocks, disconnected sessions and retired
owners reject. The normal external loader owns the source hosts beside existing
Fabric/native contribution formats. Tooling's existing summary adds typed
portDomains while retaining the legacy primary ports field.

## Original observations and tests

Pinned original source commit: b66db9e2592b7f848b1379521926c3e17a965223. The opt-in
reference helper observes each registered item ConfigInfo, its supported
DataTypes and ISlotInfo input/output permissions, then serializes original
PacketUpdateTile and PacketSideData objects. Across all 45 machines it records
250 supported route states, plus initial/restored policy for each (340 state
payloads total), and all six sides by three actions (810 command payloads).
Original policy is restored after detached observation. These are exact source
fixtures, not native gameplay or artistic approval.

Replay checks verify every supported route's direction and purpose, full
original command bytes, domain ownership, no prediction, malformed mixed-tag
rollback, partial policy withdrawal and lifecycle rejection. Unit checks prove
immutable roles and rejection of oversized inputs before traversal. Common UI
checks prove domain selection, retention, route labels and callback binding.

Final Java 25 validation passed: 205 integration checks across 58 classes with
zero skips/failures/errors; 3,353 root tests with 804 optional skips and zero
failures/errors; all 116 launcher checks. Helper and immutable distribution
builds passed. Guardrails passed 4,720 source files at the unchanged 361 accepted-
debt entries, with four compliance matrices (41 rows/46 pinned artifacts). No
baseline adjustment was used. Git diff --check passed.

## Native original-authority workflow

The isolated Core+Generators+IE authority 5125 and native client 17948/generation
13 used the ordinary external frontend. Five prechecked fixture cells held a
Smelter, charged cube, input/output hoppers and output chest. One iron ore and
100,000 J were seeded explicitly through source commands; this is not a claim
that ingredients were earned in survival.

With energy available and top item input disabled, an active 36-tick sample kept
the ore in the input hopper. The native domain selector displayed Item ports;
next on TOP enabled input. The hopper inserted the ore and the original Smelter
processed it. With bottom disabled, one completed ingot remained in the machine
and both output hopper/chest were empty. Selecting bottom INPUT also retained
the output. A further native next selected OUTPUT, and the lower hopper moved
exactly one iron ingot to the chest. Both hoppers and machine inventory were
empty afterward. Cube energy was 70,000 J and machine storage 20,000 J: exactly
10,000 J consumed from the original 100,000 J. Electrical side policy was not
changed by item-domain requests.

A second native machine menu retained top INPUT/bottom OUTPUT. The actor then
opened the ordinary chest and retrieved the one ingot through native shift-click;
source inventory confirmed count one and the chest empty. The test item was
removed only after recovery evidence was recorded. All five owned cells were
compare-owned restored and verified, actor inventory was empty, advancements
revoked, and pose restored to spawn. The probe exited. The isolated authority
stopped after explicit zero-player observation and its RCON stop guard; the
retired endpoint is absent.

Five saved energy/item menu PNGs pass 195 exact slot-border checks and five
inventory-label checks, with a world-only negative control. Captures are local
macOS native-client images at 1928x1118 and GUI scale four; the existing checked
layout uses origin (612,211), border RGB 0x3a404d and at least 200 white pixels in
the bounded Inventory-label region. These pixel checks qualify retained widgets;
image-preview impressions are not an oracle. The test remains in
MekanismProcessorPortCaptureIntegrationTest. No GUI-buffer repair is claimed.

## Adoption and evidence

The live Core+Generators trajectory mekanism-solar-20261210 now runs client
25365/generation 12, immutable distribution item-ports-20261211, main JAR SHA-256
4e60fc61394dad1772f91b107d636d3f192f661b7199be9e9cbecba00fe28bed.
Authority 6148 was not restarted. All 16 occupied native slots and complete source
inventory match before/after, along with ender items, position, rotation, UUID,
health, experience, selected slot, game mode and dimension. The client is
negotiated/joined/render-ready. Fabric island client 27900 remains render-ready
and was not mutated.

Raw evidence resides under ~/Library/Caches/Minosoft/modpacks/inspection/
with prefix neoforge-item-ports-. Original fixtures are in
neoforge-item-ports-original-20261211. The acceptance JSON hashes retained
artifacts, source manifest and source files. No human approval is implied.

Item-side policy is source-fixture qualified on all 45 named processors/factories;
native hopper processing/recovery is qualified on the Smelter. Other item filters,
eject controls, fluid/chemical ports, security and remaining machine/tool/module
behavior, tier shell colors, broader IE/local simulation, arbitrary source-mod
execution and combined loader authority remain incomplete. LOADOUT-7 and the
full goal remain active.
