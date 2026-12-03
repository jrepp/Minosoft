#!/bin/sh
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.
#
# Runs the structural guardrails straight from source (no Gradle, about one
# second). Options: --verbose, --tighten, --report.
set -eu
root="$(cd "$(dirname "$0")/.." && pwd)"
java_bin="${MINOSOFT_JAVA_HOME:+$MINOSOFT_JAVA_HOME/bin/}java"
case "$("$java_bin" -version 2>&1)" in
    *'version "25.'*) ;;
    *) echo "guardrails: Java 25 is required (set MINOSOFT_JAVA_HOME or use the repository .envrc)." >&2; exit 2 ;;
esac
cd "$root"
exec "$java_bin" guardrails/src/main/java/de/bixilon/minosoft/guardrails/Guardrails.java "$@"
