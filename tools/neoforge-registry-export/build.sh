#!/bin/bash
# Copyright (C) 2027 Jacob Repp; SPDX-License-Identifier: GPL-3.0-or-later
# build.sh <installed NeoForge server> <output jar>: compiles the exporter against the server's own libraries.
# Needs a JDK 21 or newer in JAVA_HOME; the jar runs on Java 17, which NeoForge 20.4 uses. Works for 20.4 and 21.1.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); server=$1; out=$2; classes=$(mktemp -d); trap 'rm -rf "$classes"' EXIT
classpath=$(find "$server/libraries" -name '*.jar' ! -path '*/net/minecraft/server/*' ! -name 'neoforge-*-server.jar' | tr '\n' ':')
minecraft=$(find "$server/libraries/net/minecraft/server" -name '*-srg.jar' | head -1)
# The loader's own jar goes first: it holds the patched game classes.
patched=$(find "$server/libraries/net/neoforged/neoforge" -name 'neoforge-*-server.jar' | head -1)
"$JAVA_HOME/bin/javac" --release 17 -proc:none -nowarn -cp "$patched:$minecraft:$classpath" -d "$classes" "$here"/forge/registryexport/*.java
mkdir -p "$classes/META-INF"; cp "$here"/META-INF/*.toml "$classes/META-INF/"
"$JAVA_HOME/bin/jar" --create --file "$out" -C "$classes" .
