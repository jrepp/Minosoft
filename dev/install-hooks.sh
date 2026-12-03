#!/bin/sh
# Minosoft
# Copyright (C) 2026 Jacob Repp
#
# This program is free software: you can redistribute it and/or modify it under
# the terms of the GNU General Public License as published by the Free Software
# Foundation, either version 3 of the License, or (at your option) any later
# version.
#
# Points this clone at the tracked hooks. A repository-local setting is used on
# purpose: it overrides a global core.hooksPath that disables hooks.
set -eu
cd "$(git rev-parse --show-toplevel)"
git config --local core.hooksPath .githooks
echo "Git hooks enabled: $(git config --get core.hooksPath)"
