# Effective machine access policies

LOADOUT-7 remains partial. This checkpoint distinguishes a machine's local mode
from the effective owner policy through shared native state and presentation.
Security Desk policy/trust editing and the wider mod-compatibility scope remain open.

## Boundary and behavior

`MekanismSecurityConfigurations` consumes only the synchronized
`Mekanism/general.toml` protection boolean, with byte/depth/type/duplicate bounds,
one publication per session, and owned retirement. Missing configuration stays
unknown instead of guessing a protection default. Invalid candidates cannot
replace an accepted value.

`MekanismSecurityPolicy` translates the original rule at the source edge: public
never tightens another mode; private tightens public/trusted; trusted tightens
public only. A requested override has an effect only when it is more restrictive
and protection is enabled. Disabled protection yields effective public, with no
override marker. Unknown protection yields no claimed effective mode.

`MachineSecurityState` carries local/effective modes, protection status and the
applied-override marker without loader-specific behavior in native UI/tooling.
The source adapter normalizes both ordinary property updates and Bio-Generator
activity refreshes. The native panel labels the control `Local`, then separately
shows `Effective`, `Owner policy`, or `Protection: off`. The existing command
ownership/owner-UUID checks remain authoritative for requests; displayed effective
mode is not a replacement for source-server permission decisions.

## Original oracle and fixture isolation

The opt-in original helper queries the real block-security capability on unattached
source tiles and invokes original `SecurityUtils.getFinalData` for every combination
of three local modes, three owner modes, requested override on/off and protection
on/off. There are 36 cases for each of 66 supported machine/storage variants,
2,376 total. Every sample records original effective mode/override output and the
actual original container tracker payload.

Protection is seeded only in the original cached Boolean fields for this bounded
fixture, then both fields are restored in `finally`; mode and override fields are
also restored. This private reflection is confined to the explicit original
reference helper. It does not enter Minosoft or modify the persisted source config.

An initial helper used the original public config setter, which also autosaves;
rapid cycling raced the isolated config watcher. That corpus is diagnostic and
is not accepted. The server was gracefully stopped with zero players, and its
config was restored from the retained original file whose SHA-256 exactly matched
the pre-test hash. The revised helper exported a fresh corpus without watcher
errors. The persisted config hash matches before export, after export and after
native tests. A stale-helper startup from an earlier failed helper build was also
stopped before any client joined; it does not qualify this checkpoint.

The opt-in operator-only `minosoft_reference_security` fixture command invokes
original policy setters on an already loaded source-owned tile. It is installed
only in the isolated reference authority, never the consumer or normal developer
pack. It seeds native test policy; it does not claim native Security Desk editing.

## Consumer and native evidence

All 2,376 original cases pass the native adapter, including source-mode ordering,
requested/applied override distinction and protection-off behavior. Unknown config
also clears effective claims. Additional checks cover strict boolean parsing,
malformed/duplicate/oversized/deep documents, one-session publication, failed
replacement and retirement. Existing owner-only command and identity checks pass.

Final native owner generation 28 first places an Energized Smelter normally. Its
local public mode remains unchanged while source-seeded private/trusted policies
update the effective caption through ordinary tracker updates. Public never
overrides; a private policy without override leaves effective public. A native
local-private request remains private under a trusted policy, and returning local
public reapplies trusted policy. Close/reopen retains local public / effective
private in window 2. A newly placed Basic Chemical Tank separately shows private
and trusted overrides below its equipment slots.

Native visitor generation 29 is denied by the original authority while the
Smelter is locally public with a private owner override. After restoring the
original public/no-override policy and camera pose, its native menu opens with
local/effective public and disabled owner controls. Clicking cannot change state.

Twelve saved PNGs pass 476 exact slot-border checks, twelve Inventory labels, and
visible effective-policy text regions. Ten Smelter screens retain 39 slots each;
two tank screens retain 43 each. The denied world-only frame fails the same screen
oracle. These qualify visibility and the named native workflows, not every
possible policy/render context, disabled-protection native play, or human approval.

## Validation, restoration and adoption

The final regression passes 238 integration tests in 69 classes with no skips,
3,363 root tests in 382 classes with 804 optional skips, and 116 launcher tests
in 23 classes. All have zero failures/errors. Guardrails pass 4,745 sources and
four compliance matrices at the unchanged 361-entry baseline.

Both compare-owned blocks are removed and verified as air. Native test inventories
are cleared, advancements revoked and spawn poses restored. The owner's original
public/no-override policy is restored before cleanup. Original general config
SHA-256 remains `70ae42562bc8d17f823400c34ea24ea290da240bb3fd53962072b6d7708158ec`.
Both probe clients exit; guarded zero-player shutdown retires isolated authority
33190 and its debug endpoint. Diagnostic authorities 31485/32095 also exit.

User client 38270/generation 18 adopts immutable `security-policy-20261211`,
main JAR SHA-256
`860aaa753ab02b671ec212b10b58185556de932c5df660a7eb4155559ca4610c`.
The exact 16 occupied native slots, pose and eleven complete source account fields
match before/after. Authority 6148 is not restarted. Fabric island client 27900
remains render-ready without mutation. Previous user client 26733 exits.

Raw evidence is under `~/Library/Caches/Minosoft/modpacks/inspection/`,
prefix `neoforge-security-policy-`. The accepted corpus is
`neoforge-security-policy-original-20261211`; `neoforge-security-policy-acceptance.json`
hashes source and evidence. Config-diagnostic corpus/output is retained separately
and excluded from accepted original/native claims.

Security Desk/trust-list editing, additional machine menus/tools/modules, fluid
world tier tint and item-layer ExtraFaceData, broader IE formation/wires and local
simulation, arbitrary mod execution and combined Fabric/NeoForge authority remain
incomplete. Effective-policy normalization is verified; the full thread goal and
LOADOUT-7 are not complete.
