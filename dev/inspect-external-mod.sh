#!/bin/sh
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.
set -eu
if [ "$#" -ne 2 ]; then
    printf '%s\n' 'Usage: dev/inspect-external-mod.sh ARTIFACT_JAR OUTPUT_JSON' >&2
    exit 2
fi
root="$(cd "$(dirname "$0")/.." && pwd)"
if [ -n "${MINOSOFT_JAVA_HOME:-}" ]; then
    export JAVA_HOME="$MINOSOFT_JAVA_HOME"
fi
java_bin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
case "$("$java_bin" -version 2>&1)" in
    *'version "25.'*) ;;
    *) printf '%s\n' 'Java 25 is required; set JAVA_HOME or MINOSOFT_JAVA_HOME.' >&2; exit 2 ;;
esac
"$root/gradlew" -p "$root" :installDist
exec "$java_bin" -cp "$root/build/install/minosoft/lib/*" \
    de.bixilon.minosoft.modding.loader.external.ExternalModInspectCli "$@"
