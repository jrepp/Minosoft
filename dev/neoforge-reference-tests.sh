#!/usr/bin/env bash
# Copyright (C) 2027 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
# Runs the NeoForge integration tests with the original packs and captures from the modpack cache.
# They are not in Git; tests without their files are skipped. Extra arguments go to Gradle.
set -euo pipefail
cd "$(dirname "$0")/.."
cache=${MINOSOFT_MODPACKS:-$HOME/Library/Caches/Minosoft/modpacks}
captures=$cache/inspection
[ -d "$captures" ] || { echo "No captures in $captures (set MINOSOFT_MODPACKS)." >&2; exit 2; }

# The prepared pack of a name; the one with the loader's own assets is the current layout.
pack() { dirname "$(find "$cache/packs/$1" -mindepth 2 -maxdepth 2 -name loader | sort | head -1)"; }
export MINOSOFT_NEOFORGE_PACK; MINOSOFT_NEOFORGE_PACK=$(pack mekanism-neoforge)
export MINOSOFT_NEOFORGE_GENERATORS_PACK; MINOSOFT_NEOFORGE_GENERATORS_PACK=$(pack mekanism-generators-neoforge)
export MINOSOFT_NEOFORGE_IMMERSIVE_PACK; MINOSOFT_NEOFORGE_IMMERSIVE_PACK=$(pack mekanism-immersive-neoforge)
export MINOSOFT_NEOFORGE_LOADER_ASSET_ARTIFACT=$MINOSOFT_NEOFORGE_PACK/loader/neoforge-20.4.253-universal.jar
# This one lies beside the recipes that the same server sent.
export MINOSOFT_REFERENCE_CATALOG; MINOSOFT_REFERENCE_CATALOG=$(find "$captures/reference-fixtures" -name registry-snapshot.json | sort | head -1)
export MINOSOFT_MACHINE_CAPTURE_ROOT=$captures MINOSOFT_PROCESSOR_PORT_CAPTURE_ROOT=$captures MINOSOFT_ITEM_PORT_CAPTURE_ROOT=$captures

for pair in BIO_GENERATOR:bio CENTRIFUGE:centrifuge CHEMICAL_PROCESSING:chemical-processing CONVERSION_REACTION:conversion-reaction \
    EJECTION:ejection FLUID_TANK_MENU:fluid-tank FOOD_COMBINER:food-combiner GAS_GENERATOR:gas HEATER:heaters ITEM_PORT:item-ports \
    MATERIAL_PORT:material-ports MODEL_LIGHT:model-light ORE_REFINING:ore-refining PIGMENT:pigment PLENISHER:plenisher \
    PROCESSOR_PORT:processor-ports PUMP:pump QIO_DRIVE:qio-drive QIO_TRANSFER:qio-transfer QIO_VISUAL:qio-models ROBIT_SKIN:robit-skins \
    SECURITY_DESK:security-desk SECURITY_POLICY:security-policy SECURITY:security UPGRADE:upgrades WORLD_TANK:world-tank; do
    export "MINOSOFT_${pair%%:*}_FIXTURES=$captures/neoforge-${pair#*:}-original-20261211"
done
export MINOSOFT_CHEMICAL_TANK_FIXTURES=$captures/neoforge-chemical-tank-original-controls-20261211
export MINOSOFT_SOLAR_ACTIVATION_FIXTURES=$captures/neoforge-solar-activation-original-corrected-20261211
export MINOSOFT_FACTORY_FIXTURES=$captures/neoforge-factory-menus-seeded-20261210
export MINOSOFT_GENERATED_FOOD_FIXTURES=$captures/neoforge-generated-food-first-build-20261211

restarted=$cache/server-instances/mekanism-immersive-neoforge-20261210/minosoft/registry-snapshot.json
export MINOSOFT_IE_ARTIFACT=$MINOSOFT_NEOFORGE_IMMERSIVE_PACK/mods/ImmersiveEngineering-1.20.4-11.7.0-184.jar
export MINOSOFT_IE_INITIAL_CATALOG=$MINOSOFT_NEOFORGE_IMMERSIVE_PACK/metadata/registry-snapshot.json
export MINOSOFT_IE_RESTART_CATALOG=$restarted MINOSOFT_IE_STRUCTURE_CATALOG=$restarted
export MINOSOFT_IE_AUTHORITY_FIXTURES=$captures MINOSOFT_IE_SYNC_FIXTURES=$captures
export MINOSOFT_IE_INGREDIENT_DECLARATIONS=$captures/neoforge-ie-ingredients-source-ingredient-declarations.bin
export MINOSOFT_IE_RECIPE_CATALOG=$captures/neoforge-ie-ingredients-source-registry-snapshot.json
export MINOSOFT_IE_RECIPE_PACKET=$captures/neoforge-ie-ingredients-source-recipes.bin
export MINOSOFT_IE_STRUCTURE_PACKET=$captures/neoforge-ie-structures-live-payload.bin

# Any prepared set of the models that mods refer to
for assets in "$cache"/content-providers/generated-compatibility/*/; do
    if [ -f "$assets/assets/minecraft/models/item/bucket.json" ] && [ -f "$assets/assets/minecraft/textures/block/lava_cauldron.png" ]; then
        export MINOSOFT_BUCKET_CONSUMER_ASSETS=${assets%/}; break
    fi
done

exec ./gradlew :integrationTest --tests '*neoforge*' --tests '*RemoteRegistryCatalog*' "$@"
