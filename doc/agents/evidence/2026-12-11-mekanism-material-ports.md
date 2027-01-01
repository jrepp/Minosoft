<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->
# Mekanism fluid and chemical side controls

LOADOUT-7 remains active. This checkpoint extends the existing neutral port
selector with the fluid, gas and infusion policies declared by the pinned
Mekanism 10.5.20.41 / NeoForge 20.4.253 processors and factories. It does not
establish complete Mekanism compatibility.

## Boundary and source evidence

`MekanismMaterialPorts` normalizes original transmission families into typed
`MachinePortConfiguration` values before common presentation or command dispatch.
The Separator exposes water input and distinct primary/secondary gas outputs;
the Infuser and infusing factories expose infusion routes; the Osmium Compressor
and compressing factories expose gas input/output; purification and injection
machines/factories expose gas input. This covers 21 hosts and 22 domain bindings.
Common screens use the existing domain selector and typed mode/role values.

Processor hosts publish all domains atomically after validating each supplied
array. Missing fields retain accepted domains, incomplete policies withdraw only
their domain, and invalid mixed updates preserve the entire previous snapshot.
Requests require an owned, synchronized, open menu, a live connection and a
matching world block. They await source acknowledgement without prediction.

The isolated original-code exporter now records ITEM, FLUID, GAS and INFUSION
families through `PortRouteObservation`, retaining original permission flags,
supported states and command bytes. All 65 material route states and 396 commands
pass through the normal native host/menu/payload boundary. Tests also cover NBT
round trips, malformed updates, partial withdrawal and retired owners. The
existing 45-host energy/item corpus remains green. A test fixture initially
replaced its host between the Separator's two domains; replacement rejection now
runs after both domains so assertions use the actual current entity.

## Native source-authoritative workflow

Isolated mixed Core+Generators+IE authority 33733 and client 37991/generation 14
used immutable distribution `material-ports-20261211`. Four prechecked air cells
held a south-facing Separator, a water tank above it, a charged cube behind it
and a chemical tank to its west. Source commands explicitly seeded 10 mB water
and 100,000 J. Gas ejection was explicitly enabled in this fixture; this is not
evidence of a native eject toggle or survival-earned resources.

With all fluid/gas sides disabled, a 47-active-tick sample retained all water in
the upper tank. Native mouse clicks selected Fluid ports and enabled TOP input:
the pump emptied into the Separator, which retained all 10 mB while redstone
mode HIGH prevented processing. A native redstone click selected LOW. The
original server executed five water recipes, producing 10 hydrogen and 5 oxygen
and retaining 98,000 J: exactly 2,000 J consumed. Both products remained held
while gas ports were disabled. A native click selected Chemical ports and LEFT
primary output. Exactly 10 hydrogen transferred to the west tank; 5 oxygen
remained in the Separator. Recipient storage is source-NBT evidence, not a claim
that chemical-tank native menus or rendering are qualified.

A fresh menu (window 2) retained TOP fluid input and LEFT primary gas output.
Six saved PNGs pass 240 exact slot-border checks and six Inventory-label checks
using ImageIO at 1928x1118, scale four, origin (612,211), border RGB 0x3a404d.
The bounded label region contains 1,816 white pixels in each capture. The oracle
and output are retained with raw evidence. Preview impressions are not the pixel
oracle; no GUI-buffer defect or repair is claimed.

All four owned cells were compare-owned restored and verified as air. Probe
inventory was empty, advancements revoked and pose restored to spawn. The probe
exited after a source kick; authority stopped after explicit zero-player
observation and the RCON stop guard. Its debug endpoint is absent.

## Checks, adoption and limits

Java 25 checks pass: 206 integration checks across 59 classes without skips,
3,353 root tests (804 optional skips) and 116 launcher checks; no failures or
errors. Helper compilation, main compilation and immutable installation passed.
Guardrails cover 4,722 source files at the unchanged 361 accepted-debt entries,
plus four compliance matrices, 41 rows and 46 pinned artifacts.

Core+Generators client 40542/generation 13 now runs the same candidate binary:
main JAR SHA-256
`4122442f2e27f097c40f5a43742c1775f5f29bbf2a28213f798cd485e1b3d017`.
Authority 6148 was not restarted. All 16 occupied native slots match, and complete
source Inventory, EnderItems, Pos, Rotation, UUID, Health, XpLevel, XpP,
SelectedItemSlot, playerGameType and Dimension match before/after. The client is
negotiated and render-ready. Fabric island client 27900 remains render-ready
and was not mutated. Previous user client 25365 exited.

Raw evidence lives under
`~/Library/Caches/Minosoft/modpacks/inspection/`, prefix
`neoforge-material-ports-`. Original fixtures are in
`neoforge-material-ports-original-20261211`; `acceptance.json` hashes the corpus
manifest, source changes and retained evidence. No human approval is implied.

Material policies are source-fixture qualified on the declared 21 hosts; native
fluid/gas transfers are qualified on the Separator. Native infusion transfer,
ejection/security controls, other machines, tools/modules, tier shell colors,
broader IE/local simulation, arbitrary source-mod execution and combined loader
authority remain incomplete. The adapter still accurately reports partial.
