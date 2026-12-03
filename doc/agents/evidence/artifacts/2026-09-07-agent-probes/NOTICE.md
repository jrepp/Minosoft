<!--
  Minosoft
  Copyright (C) 2026 Jacob Repp

  This program is free software: you can redistribute it and/or modify it under
  the terms of the GNU General Public License as published by the Free Software
  Foundation, either version 3 of the License, or (at your option) any later
  version.

  This program is distributed in the hope that it will be useful, but WITHOUT
  ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
  FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.

  You should have received a copy of the GNU General Public License along with
  this program. If not, see <https://www.gnu.org/licenses/>.
-->

# Artifact notice

These are reviewed diagnostic references consumed by the named probe workflow in
[the evidence note](../../2026-09-07-agent-native-probes.md). The JSON reports and
original tooling are GPL-3.0-or-later. Screenshots depict the configured resource
and shader packs; their underlying artwork retains its original authorship and
licenses, as recorded by the `distant-horizons-bliss` pack definition and immutable
artifact store. This notice does not relicense that artwork.

The PNGs retain original debug-channel bytes. `probe-evidence.json` records hashes,
source endpoint generations, exact frames, crops and pose metadata. Source is the
agent-native probe implementation committed alongside these references, following
rendering commit `856ec1b84`; pack fingerprint and Apple capture environment are
recorded in the evidence note. These references have no pixel-equality pass
threshold: they support visual diagnosis of explicitly unresolved artifacts.
Comparison metrics use the named plan's thresholds and require interpretation.

Reproduce using `play.sh probe run acceptance/probes/NAME.json --trajectory
small-survival --json` from the documented creative pose and exact pack. Semantic
buffers use the source-pixel region recorded in the index. Recapture only after
checking presentation/fixtures and reviewing new images; update the index hashes,
environment, source revision and evidence conclusions together. A backend or
source-buffer size change requires new qualification, not silent replacement.
