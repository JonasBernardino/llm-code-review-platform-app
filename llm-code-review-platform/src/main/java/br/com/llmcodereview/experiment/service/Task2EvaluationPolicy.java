package br.com.llmcodereview.experiment.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;

/** Task 2 labels are validation/evaluation data; never additional model context. */
public final class Task2EvaluationPolicy {
    public static final String VERSION = "task2-paper-v1";
    public static final String LEGACY = "task2-legacy-any-valid-only";

    private Task2EvaluationPolicy() {}

    public static void validateItem(JsonNode item, Path source) {
        String error = null;
        JsonNode truth = item.get("comment_lines");
        if (!item.path("merged").isBoolean() || item.path("merged").asBoolean())
            error = "merged must be false";
        else if (truth == null || !truth.isArray() || truth.size() != 1
                || !truth.get(0).isTextual() || !truth.get(0).asText().matches("\\[\\d*]\\[\\d*]")
                || "[][]".equals(truth.get(0).asText()))
            error = "comment_lines must contain exactly one annotated line marker; do not choose an arbitrary line from a range";
        else {
            boolean present = false;
            JsonNode allowed = item.path("all_line_number");
            if (allowed.isArray()) for (JsonNode marker : allowed) present |= marker.equals(truth.get(0));
            if (!present) error = "the reference marker must belong to all_line_number";
        }
        if (error != null) throw new IllegalArgumentException("Task 2 dataset incompatible with " + VERSION
                + " at " + source + ": " + error + ". Select a dedicated Task 2 dataset; no model call was made.");
    }
}
