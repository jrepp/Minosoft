<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Native Security Desk policy and trust editing

LOADOUT-7 remains partial. The pinned Mekanism Security Desk now uses a native
38-slot menu with owner-wide access mode, override and trusted-player editing.
Original server authority supplies acknowledgements and enforces permissions.
This closes the desk gap recorded in the [effective-policy checkpoint](2026-12-11-mekanism-security-policy.md);
it does not establish arbitrary NeoForge execution or complete Mekanism parity.

## Common model and source boundary

`MachineAccessPolicyControl` supplies typed requests to the common
`MachineAccessPolicyPanel`. Native rendering and tooling consume ordinary
`MachineAccessState`, not source opcodes. The state copies the trusted list into
an immutable snapshot, with at most 1,024 names and bounded owner/name lengths.
The panel shows two rows per page and retains all acknowledged rows. It preserves
the complete 16-character account input, and callback rows retain both their
index and expected name. Buttons do not optimistically change policy or trust.

`MekanismAccessPolicyCommands` translates requests only at the source edge.
It shares the existing menu generation's quiescent request gate and verifies
current session, container, block, revision and owner. Add accepts source account
syntax (ASCII letters, digits and underscore, 1–16 characters) and rejects a full
list. Remove rejects a shifted local row. The original remove wire still carries
only an index; this does not add a server-side concurrency guarantee to upstream.
Retired menus cannot issue requests.

`MekanismSecurityDeskProperties` decodes the original two trackers into common
access policy and a separate raw `component_mode` diagnostic. The desk does not
claim ordinary machine-local access state from that integer: its original
capability makes the desk itself owner-private. It has two item slots plus the
ordinary 36-slot player inventory, with no synthetic energy, upgrades, equipment
or local access controls. The native inventory follows the existing six-pixel
inventory offset convention. Original block resistance −1 is explosion
resistance, not mining hardness; ordinary desk mining hardness remains 3.5.

The original `mekanism:bounding_block` host is registered through the existing
content block-entity factory. Its bounded, single-hop `main` reference ends in
`MekanismBoundingBlockEntity`; ordinary content blocks delegate to the existing
`InteractBlockHandler` interface. Native input still sends the ordinary target
packet for original server forwarding. Self, malformed, distant and out-of-world
references cannot replace an accepted reference. Retirement disables callbacks
before factory removal. This qualifies the desk's upper part and headless
single-hop behavior, not arbitrary bounding geometry or recursive proxy walks.

## Original fixture and regression evidence

The opt-in isolated reference helper constructs an unattached original desk and
exports two tracker declarations, 38 slots, all six mode/override combinations,
a trusted-player sample, a nine-row paging sample, an emptied sample and exact
source command payloads. Its fake fixture owner is distinct from the native
player. A restoration scope restores detached policy even after failed export;
it never installs source classes in Minosoft. The persistent general config bytes
remain unchanged.

`NeoForgeSecurityDeskIntegrationTest` compares 21 emitted requests byte for byte
with original serializers: 12 mode requests, six override requests, one add and
two removals (indices 0 and 8). It covers non-owner, malformed, stale-row,
full-capacity, wrong-block and retired requests, and no optimistic publication.
The bounding host tests use real common factory/interaction interfaces.
`MachineAccessPolicyPanelIntegrationTest` covers complete name input, nine-row
pagination, clamping after shrink, owner gating, retained meshes and container
lifecycle. `MachineAccessStateTest` checks detached immutable lists and bounds.

The final regression passes 243 integration tests in 71 classes with no skips,
3,365 root tests in 383 classes with 804 optional skips, and 116 launcher tests in
23 classes. All have zero failures/errors. Guardrails pass 4,753 sources and four
compliance matrices (41 rows / 46 pinned artifacts) at the unchanged 361-entry
baseline. No new suppression or baseline relaxation is used.

## Native authority and interaction fixes

Final owner client 72801/generation 32 and visitor 74783/generation 2 connect to
isolated authority 52427 with Core, Generators and Immersive Engineering loaded.
The owner places the desk normally, opens one window, changes public → private →
trusted, enables override, and types/adds AccessVisitor with native input. A real
Smelter observes the owner-wide trusted override. The visitor cannot open the
owner-private desk, but can open the trusted Smelter with owner controls disabled.
Removing the visitor through the desk closes the visitor's open Smelter screen;
a fresh open is denied by the original server. Public/no-override/empty-trust
policy is restored through native controls. No reference policy fixture command
is used for this workflow. RCON is limited to setup, pose, inspection and cleanup.

The owner moves a fresh Basic Chemical Tank through the lock slot. Original item
NBT gains the owner's UUID and trusted mode 2, survives recovery into inventory,
then loses owner/security metadata through the unlock slot and is recovered as
the same item/count. The desk also reopens from its higher-part test pose;
the loaded upper entity is the adapted original bounding host.

Native probing exposed three defects, now covered by regression tests:

- The desk was missing from the source adapter's consumed-interaction set,
  causing main/offhand double opens. Its normal and bounding-host interactions
  now preserve the source consumption behavior.
- A delayed remote GUI callback could overwrite the newer protocol-owned opened
  container. Remote `ContainerScreen.onOpen` now respects that ownership;
  local/player inventory screens retain their existing initialization behavior.
- Forced server close removed the window map but left the active native
  container/screen open. `Container.close(force=true)` now clears the current
  opened container without echoing a close packet. Live visitor revocation
  passes after this fix.

Eleven desk PNGs and two Smelter PNGs pass 496 exact slot-border checks and 13
Inventory-label checks. Three denied/closed world-only controls fail the same
screen oracle. These are visibility and named-workflow checks, not human approval.
Earlier double-open and pre-forced-close probes remain in separate diagnostic
archives. A return-from-Smelter click initially used the previous camera target;
recorded pose/frame synchronization and a resumed open establish the accepted
menu. That interrupted driver log is retained, not reported as an uninterrupted
passing end-to-end run.

## Restoration and user adoption

Both native inventories are emptied, advancements revoked and spawn poses
restored. The two compare-owned machines and test platform are removed; all four
cells, including the upper bounding part, are verified air. Both probe clients
exit, zero-player guarded shutdown retires authority 52427, and both debug
endpoints disappear. Original general config SHA-256 is still
`70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.

User client 79166/generation 19 adopts immutable `security-desk-close-20261211`,
main JAR SHA-256
`d69bd402222be0dfa7f62f471718c4eb7ba8b5f424910bef334a58c40f006aea`.
Its 16 occupied native slots, player pose/health and eleven complete source
account fields match before/after. Authority 6148 is not restarted; prior client
38270 exits. Fabric island client 27900 remains render-ready without mutation.

Raw evidence lives under `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-security-desk-`. The original corpus is
`neoforge-security-desk-original-20261211`; the acceptance JSON hashes source,
fixtures, drivers and captures. Human approval and full-goal completion are false.
Additional machine menus/tools/modules, disabled-protection native play beyond
the prior fixture cases, fluid world tier tint and item-layer ExtraFaceData,
broader IE formation/wires and local simulation, arbitrary mod execution and
combined Fabric/NeoForge authority remain open.
