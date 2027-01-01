<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# LOADOUT-7: Placed tank fluid volumes

The pinned NeoForge frontend now translates Mekanism reduced tile tags into
immutable native contained-fluid volumes. Five tank entity factories are owned
beside the other source-format contributions. Initial chunk tags and
`mekanism:update_tile` use the same bounded decoder. Invalid data rejects before
replacing accepted state; partial tags retain unspecified fields. Menus and
world presentation remain independent.

`ContainedFluidVolume` describes local bounds, texture, RGBA, face selection and
emission. `ContainedFluidBlockEntityRenderer` owns at most two native meshes,
prepares replacements before retiring accepted buffers, retains unchanged
geometry, and retires every layer on drop/unload. It uses the existing block
shader and lightmap in the translucent pass. Neither generic class interprets
Mekanism fields. Ordinary owned block-model contributions prepare materials
before static texture upload and retain the authored shell.

## Source and automated evidence

Source commit `b66db9e2592b7f848b1379521926c3e17a965223`, RenderFluidTank,
ModelRenderer, TileEntityFluidTank and pinned fluid definitions establish the
1,400-stage geometry, valve bounds, steam expansion/opacity and lava glow. The
helper exports seven original PacketUpdateTile payloads per tier: empty, low,
half, full, valve, lava and steam. These detached original observations use
explicitly seeded amounts/scales; they are not native-render golden references.
The 51 upgrade cases and menu corpus remain separate.

All 35 payloads replay through registered channels and native content factories.
Checks cover geometry, valve bounds, alpha/emission, malformed-update rollback,
partial tags, duplicate owners, mesh retention, failed replacement, clearing and
repeated retirement. All 199 integration checks across 54 classes passed without
skips. Root tests reported 3,351 tests, 804 skips and zero failures/errors;
launcher tests passed all 116 checks. The helper and immutable distribution
built. Guardrails passed 4,712 source files with the existing 361 accepted-debt
entries and four compliance matrices. No baseline adjustment was used.

## Native acceptance

The isolated Core+Generators+IE authority 61057 ran the original mods. Client
68209/generation 10 visibly rendered Basic tank empty, half/full water, lava and
translucent steam. Source commands seeded these fluids; this qualifies
presentation, not bucket conservation. Rejoined client 77747/generation 11
restored steam from initial chunk state. An explicit empty fluid stack removed
the volume. An empty FluidTanks list alone did not clear source storage; that
failed setup attempt is retained and not counted as clearing acceptance.

The owned cell (4,-60,3) was proven air by the authority pre-placement log,
restored with a compare-owned command, then verified air. Probe inventory was
empty, advancements revoked, and the actor returned to spawn. Both clients
exited. The RCON stop helper asserted zero players before stopping authority
61057; its log confirms all dimensions saved. The retired endpoint is absent.

## User adoption and evidence location

User trajectory `mekanism-solar-20261210` now runs client 85299/generation 10 from
immutable distribution `world-tank-20261211`. Main JAR SHA-256:
`ce110c4158d699b6b62058d1e65a31449329354c3d00ea572cb2266b00edb528`.
Authority 6148 was not restarted. All 16 occupied native slots and complete
source inventory match before/after. Ender items, position, rotation, UUID,
health, experience, selected slot, mode and dimension match. The client is
joined/render-ready. Fabric island client 27900 remains render-ready and was
not mutated.

Raw evidence is in `~/Library/Caches/Minosoft/modpacks/inspection/`
under prefix `neoforge-world-tank-`; original fixtures are in
`neoforge-world-tank-original-20261211`. The acceptance JSON records hashes,
checks, cleanup and adoption. Native PNGs were inspected directly; no automated
visual grade or human approval is claimed. `git diff --check` passed.

## Remaining scope

World fluid volumes now render for the pinned Core/Generators materials,
including steam. Native visual acceptance covers Basic tier; other tiers have
original-packet coverage. Live valve flow, every-fluid parity, custom tint/tag
overrides, other-mod fluids and shader-pack parity remain unqualified. The
existing world shell still lacks its source tier tint and atlas overrides.
Full slot filters/equipment, sided automation, remaining machine/tool/module
interfaces, local gameplay authority, and combined/arbitrary loader execution
remain unfinished. The full goal remains active.
