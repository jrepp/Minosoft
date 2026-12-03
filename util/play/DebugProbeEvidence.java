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
 */


import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.bixilon.minosoft.debug.DebugJson;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Compact rerun index and evidence skeleton. It never interprets passing contracts as pixel acceptance. */
final class DebugProbeEvidence {
    private DebugProbeEvidence() { }
    static ObjectNode write(DebugProbeRunner.Endpoint endpoint, ObjectNode report) throws IOException {
        ObjectNode index = DebugProbeRunner.object("name", report.path("name").asText()).put("status", report.path("status").asText());
        index.set("endpoints", report.path("endpoints"));
        index.set("counters", report.path("counters"));
        index.set("restoration", report.path("restoration"));
        index.put("visualAcceptance", "unreviewed");
        ArrayNode attachments = index.putArray("attachments");
        gather(report.path("results"), attachments);
        ObjectNode indexArtifact = endpoint.save("index", DebugJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsBytes(index), "application/json");
        StringBuilder markdown = new StringBuilder("# Probe evidence: ").append(report.path("name").asText()).append("\n\n")
            .append("Execution: **").append(report.path("status").asText()).append("**. Visual acceptance: **unreviewed**.\n\n")
            .append("- Observed pixel change: pending visual comparison.\n")
            .append("- Contract assertions: see named results in the report.\n")
            .append("- Remaining artifacts and incomplete backend coverage: record after inspection.\n")
            .append("- Restoration: ").append(report.path("restoration").size()).append(" compensation results in the index.\n\n")
            .append("[Machine-readable index](").append(indexArtifact.path("name").asText()).append(")\n\n");
        for (JsonNode attachment : attachments) markdown.append("- [").append(attachment.path("name").asText()).append("](").append(attachment.path("name").asText()).append(")\n");
        ObjectNode result = DebugJson.MAPPER.createObjectNode();
        result.set("index", indexArtifact);
        result.set("notes", endpoint.save("evidence", markdown.toString().getBytes(StandardCharsets.UTF_8), "text/markdown"));
        return result;
    }
    private static void gather(JsonNode node, ArrayNode result) {
        if (node.isObject() && node.has("path") && node.has("sha256") && node.has("mediaType")) result.add(node);
        else if (node.isContainerNode()) node.forEach(child -> gather(child, result));
    }
}
