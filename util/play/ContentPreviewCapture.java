/*
 * Minosoft
 * Copyright (C) 2026 Jacob Repp
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Validation and output paths for content preview captures. */
final class ContentPreviewCapture {
    private ContentPreviewCapture() {}

    static void validateItemPreviewBatch(List<Play.PreviewAsset> assets) {
        Play.require(!assets.isEmpty() && assets.size() <= 64, "A preview batch must contain 1–64 assets.");
        if (assets.size() > 1) {
            Play.require(assets.stream().allMatch(asset -> asset.kind().equals("item")), "Batch preview currently supports items only.");
            Play.require(assets.stream().map(Play.PreviewAsset::id).distinct().count() == assets.size(), "Duplicate item in preview batch.");
        }
    }

    static void validateBatchItemScene(Play.PreviewAsset expected, JsonNode result) {
        JsonNode entities = result.path("scene").path("entities");
        Play.require(entities.isArray(), "Batch capture has no same-frame entity diagnostics.");
        List<JsonNode> displays = new ArrayList<>();
        entities.forEach(entity -> { if (entity.path("type").asText().equals("minecraft:item_display")) displays.add(entity); });
        Play.require(displays.size() == 1 && displays.get(0).path("item").asText().equals(expected.id()),
            "Batch capture did not show exactly the requested item display: " + expected.id());
    }

    static Path previewBatchOutput(Path output, int index) {
        String filename = output.getFileName().toString();
        int extension = filename.lastIndexOf('.');
        String stem = extension < 0 ? filename : filename.substring(0, extension);
        String suffix = extension < 0 ? "" : filename.substring(extension);
        return output.resolveSibling(stem + "-" + (index + 1) + suffix);
    }

    static Path previewPageOutput(Path output, int pageIndex, int totalPages, boolean allPages) {
        if (!allPages || totalPages == 1) return output;
        String fileName = output.getFileName().toString();
        int suffix = fileName.lastIndexOf('.');
        String stem = suffix > 0 ? fileName.substring(0, suffix) : fileName;
        String extension = suffix > 0 ? fileName.substring(suffix) : ".png";
        String pageName = String.format(
            Locale.ROOT, "%s-states-%03d-of-%03d%s", stem, pageIndex + 1, totalPages, extension
        );
        return output.resolveSibling(pageName);
    }

    static Path previewManifestPath(Path output) {
        String fileName = output.getFileName().toString();
        int suffix = fileName.lastIndexOf('.');
        String stem = suffix > 0 ? fileName.substring(0, suffix) : fileName;
        return output.resolveSibling(stem + ".json");
    }

    static Path previewCaptureSetPath(Path output) {
        String fileName = output.getFileName().toString();
        int suffix = fileName.lastIndexOf('.');
        String stem = suffix > 0 ? fileName.substring(0, suffix) : fileName;
        return output.resolveSibling(stem + ".capture-set.json");
    }

}
