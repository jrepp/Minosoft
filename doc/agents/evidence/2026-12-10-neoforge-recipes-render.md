<!-- Copyright (C) 2026 Jacob Repp -->
# Original recipe decoding and smelter render — LOADOUT-7

## Shared recipe boundary

`ExternalRecipeDecoders` and `ExternalIngredientDecoders` provide owned,
quiescent packet-decoder registrations. `RecipesS2CP` retains vanilla factories
and asks this neutral extension point for external serializers. Unsupported
unframed serializers fail at their header, and duplicate recipe identifiers or
counts outside 0–65,536 are rejected before publication.

The exact Mekanism edge translates its recipe wire schemas into ordinary native
crafting, special-crafting and `ProcessingRecipe` data. Shared processing data
preserves item alternatives/counts, exact/partial NBT conditions, resource tags,
resource registries/quantities, chance products, durations, energy input/output,
energy multipliers and separate reversible conversions. Joules use the host
`ProcessEnergy.JOULE` identifier; no automatic energy-system conversion or local
machine execution is implied. Server-defined crafting recipes retain their
serializer/category as vanilla special recipes do; their execution remains
server-authoritative.

`NeoForgeItemIngredients` handles expanded item stacks and the original NBT
ingredient codec marker. The pinned fixture uses `neoforge:nbt`; unknown custom
ingredient types are explicitly rejected. NBT fields and attachment conditions
are retained separately from display stacks. Network NBT has bounds on depth,
elements, byte counts and strings, rejects duplicate compound keys and nonfinite
numbers, and uses the canonical `ItemStackUtil` for native stack construction.
The existing no-argument `readItemStack()` API remains available; its overload
allows a bounded NBT reader without duplicating native item interpretation.

An unsigned-energy boundary test exposed the dependency's `readVarLong` using
32-bit intermediate shifts and rejecting the tenth byte. The neutral
`NetworkVarLong` helper reads all 64 bits with a bounded ten-byte decoder and
rejects overflowing high bits. The Mekanism edge uses it for quantities and
unsigned fixed-point energy. Other existing dependency call sites are unchanged.

## Original packet acceptance

`MekanismRecipesIntegrationTest` reads the original server packet exported by
`reference-server-neoforge`, verifies SHA-256
`226afa6876251177a1e2d5c37efce6af30d983541c9d35fcde88e6c53f26cf39`,
materializes the authoritative content catalog, and consumes every byte:

- 2,747 recipes total; 1,246 processing recipes across 26 process serializers.
- Light-blue + red pigment consumes one of each and outputs two magenta.
- Redstone conversion preserves 10,000 J; unsigned maximum preserves
  `18446744073709551615.9999` exactly.
- Vanilla raw-iron smelting retains raw iron input and iron ingot output.
  Upstream Mekanism derives its smelter recipes from vanilla smelting recipes;
  this packet does not contain a direct `mekanism:smelting` entry.
- NBT-constrained ingredients retain the `Damage:0` condition.
- Oversized alternatives, excessive nesting, invalid negative ingredient counts
  and invalid fixed-point fractions reject.

The NBT unit tests cover body alignment, duplicate keys, depth, oversized/negative
arrays and nonfinite values. VarLong tests cover high bits, signed extrema,
following-byte alignment and malformed tenth bytes. Java 25 focused tests passed,
as did the original catalog/handshake/command and Fabric registry-sync regressions.
Structural checks passed with 363 accepted-debt entries and no new allowance.

## Normal OpenGL observation

A normal rendering client (not the headless probe) joined the same isolated
reference server with the original Mekanism asset ZIP and generated standalone
base assets. On macOS, this repository explicitly rejects `-XstartOnFirstThread`;
the accepted launch omits it. The client reported playing/render-ready and 313
loaded chunks. The current recipe and command packets no longer produce the
previous decode exceptions.

The owned fixture now includes a 5×7 stone platform at y=99 around the Energized
Smelter at `(0,100,0)`. The probe stood at `(0.5,100,-3.5)`, yaw 0, pitch 16.
A temporary local noon presentation made the machine visible without changing
server time. The reviewed framebuffer shows the original smelter's front and top
textures through the ordinary block model renderer. This is one block-model
observation, not a complete upstream rendering or item-model parity claim.

Local artifacts under `~/Library/Caches/Minosoft/modpacks/inspection/`:

- `neoforge-smelter-render.png` and its scene JSON.
- `neoforge-client-render.log` and `neoforge-initial-substrate.json`.
- `neoforge-recipes-checks.log` and `neoforge-recipes-boundaries.log`.

The render log still reports unsupported special item models (18 item IDs) and
a weighted fallback-model bake exception. Their scope and fixes remain open;
the successful smelter render does not close those findings. No performance
qualification is inferred from this exploratory run.

The temporary noon, hidden arm/HUD and cloud suppression were restored. The
owned probe disconnected gracefully; its tool process exited and trajectory
endpoint discovery returned an empty list. The reference server/platform and
player's fixture position intentionally remain for the next machine-screen run.
The existing crescent Fabric game remains joined/render-ready and was not
repacked, moved or restarted.

## Remaining goal acceptance at this checkpoint

The later [machine interaction checkpoint](2026-12-10-neoforge-machine-interaction.md) records payload/container adaptation, real processing and full server restart, while retaining the remaining limits below as historical scope.

Play-payload adaptation must cover advanced open-screen/container state and the
Mekanism machine synchronization contract. Native machine slots, gauges and
interaction must be verified against real server processing/energy changes.
Regular pack provisioning and the common mod/tool inventory still need the
NeoForge lane, followed by client-driven processing, save/rejoin and cleanup
acceptance. A negotiated channel list does not prove handler implementation.
