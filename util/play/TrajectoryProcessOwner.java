/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of
 * Minecraft.
 */

/** Conservative process ownership for a selected trajectory; unknown legacy identities still conflict. */
final class TrajectoryProcessOwner {
    private TrajectoryProcessOwner() {}

    static boolean mayOwn(String[] arguments, String selected) {
        if (arguments == null || arguments.length > 4096) return true;
        String declared = null;
        for (int i = 0; i < arguments.length; i++) {
            String argument = arguments[i];
            String value;
            if (argument.startsWith("--mod-trajectory=")) value = argument.substring("--mod-trajectory=".length());
            else if (argument.equals("--mod-trajectory")) {
                if (++i == arguments.length) return true;
                value = arguments[i];
            } else continue;
            if (declared != null || !value.matches("[A-Za-z0-9][A-Za-z0-9._-]*")) return true;
            declared = value;
        }
        return declared == null || declared.equals(selected);
    }
}
