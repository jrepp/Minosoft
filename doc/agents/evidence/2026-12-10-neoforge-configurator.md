<!-- Copyright (C) 2026 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later -->

# LOADOUT-7: shared item modes and Configurator selection

The Configurator's eleven source modes had no native selector. A shared owned
item-mode contribution now supplies stable mode IDs, bounded labels/choices,
authoritative snapshots and a command handle tied to the current held stack.
The native mode menu opens with R for a supported main/offhand item. Cycling is
local selection; Apply sends one request and closes. Reopening reads replicated
state, without predicting an attachment change.

## Shared contract and source edge

`ItemModeControls` participates in the same contribution publication as existing
asset/model/protocol services. One quiescent callback owner gates snapshot reads
and selections. Handles reject retired/replaced registration identities,
disconnected/non-playing/spectator contexts and a replaced held stack. Unknown
mode IDs reject before invoking the source command. Snapshots copy and freeze up
to 32 unique choices and bound labels/title/IDs. Engine/UI code contains no
source ordinal, packet name, NBT attachment path or loader brand.

The exact source adapter supports ConfiguratorMode's eleven values. Its attachment
is an IntTag at `neoforge:attachments` → `mekanism:configurator_mode`; missing means
mode zero, and source modulo semantics are preserved for integer ordinals.
Malformed/oversized attachment maps hide the control. `PacketRadialModeChange`
uses EquipmentSlot MAINHAND/OFFHAND ordinals 0/1, an empty root path and one mode
ordinal. Only the adapter encodes those bytes. A session must have completed the
matching source negotiation/registry mapping without failure before the control
is available. Actual block use remains on the normal interaction packet path;
no configuration or energy mutation is simulated locally.

## Automated checks

Pure tests cover missing/default/int modulo attachment decoding, wrong types,
all 22 hand/mode encodings, invalid ordinal rejection, and immutable bounded
choice declarations. Integration checks exercise current-state reads, all source
requests without prediction, source readiness, stale stack identity, disconnect,
unknown choices, duplicate registration, repeated cleanup and replacement-owner
rejection. An initial compile used the wrong render-context GUI accessor; the
binding now obtains the native renderer through the standard renderer manager.

This extends publication to twelve service families; it does not establish
complete generation replacement, native source gameplay authority or arbitrary
external tool support. The mode menu only advertises declared contributions.

## Native acceptance

The updated client joined the unchanged isolated source authority on port 25568.
A temporary Configurator was granted into the previously empty offhand. R opened
the native selector at Current: Items. Six selector clicks chose Energy while
the current label retained Items; Apply sent the request. Source inventory NBT
then contained mode IntTag 6, and reopening showed Current: Energy. The R default
avoids the developer camera chord on V.

With Energy selected, four native shift-right-clicks on a temporary Basic cable
cycled its North raw connection through PUSH/PULL/NONE/NORMAL (1/2/3/0). This
checks configuration of that selected face, not full Configurator multipart
selection parity. The fixture was then replaced by an empty north-facing Basic
Cube. Four native shift-right-clicks cycled its energy front through
INPUT_OUTPUT/NONE/INPUT/OUTPUT (7/0/1/4), restoring the initial policy. The source
NBT and native port rendering both changed; ImageIO checks found 9,296 changed
pixels in the disabled-port region and zero restored-region differences.

Save/flush plus normal client restart preserved the full original-plus-tool
inventory and fixture cube NBT byte-exactly. The fresh client reopened the menu
at Current: Energy, proving the value came from replicated attachment state.
A complete source-server restart was not performed for this increment.

Cleanup removed the offhand tool and fixture cube, restored the original pose,
and verified exact original inventory/three machine NBT plus noon, weather,
presentation and shader invariants. Pressing R afterward with the ordinary held
item opened no menu. The source client remains joined/render-ready (parent 35381,
JVM 35543), and the main creative island remains ready (parent 27771, JVM 27900),
without rebuild, restart or world mutation.

The root suite passed 2,510 cases, with 804 skips and no failures/errors (3,314
total). All 33 configured integration cases passed without skips. Normal native
preparation compiled and exercised the final R binding after the initial key
choice. Structural checks pass for 4,580 source files, 361 existing debts and
four matrices/40 rows/43 pins; no baseline or completeness claim was raised.

External receipts use `neoforge-configurator-` in the modpack inspection store.
The acceptance JSON records menu/source mode agreement, exact configuration
cycles, framebuffer checks, save/rejoin and restoration separately from full
Configurator parity and actual second-mod interoperability.

## Remaining scope

Full Configurator parity, exact source radial-menu presentation, unsupported tool
modes' gameplay, survival acquisition, source shader parity and actual second-mod
interoperability remain unqualified. Overall support stays partial.
