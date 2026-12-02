package br.com.llmcodereview.experiment.service;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import java.util.*;

/** Deterministic output interpretation; never repairs JSON, chooses a decision or invokes an LLM. */
public final class ExperimentResponseParser {
    public static final String VERSION = "single-object-v2";
    private static final java.util.regex.Pattern TASK_FIELD = java.util.regex.Pattern.compile(
            "(?:\"(?:is_merged|lines|comment)\"|\\b(?:is_merged|lines|comment)\\b)\\s*:");
    private final ObjectMapper strict;
    public ExperimentResponseParser(ObjectMapper mapper) {
        strict = mapper.copy().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }
    public record Parsed(JsonNode json, String method, String error) {
        public boolean valid() { return error == null && json != null; }
        public String normalized() { return valid() ? json.toString() : null; }
    }
    public Parsed parse(String raw, int task) {
        if (raw == null || raw.isBlank()) return invalid("EMPTY_RESPONSE");
        String text = raw.trim();
        JsonNode direct = read(text);
        if (direct != null) return validate(direct, task, "DIRECT_JSON");
        List<JsonNode> candidates = new ArrayList<>();
        Deque<Character> stack = new ArrayDeque<>();
        boolean quoted = false, escaped = false;
        int start = -1;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (stack.isEmpty()) {
                if (ch == '{' || ch == '[') { start = i; stack.push(ch); }
                continue;
            }
            if (quoted) {
                if (escaped) escaped = false;
                else if (ch == '\\') escaped = true;
                else if (ch == '"') quoted = false;
                continue;
            }
            if (ch == '"') quoted = true;
            else if (ch == '{' || ch == '[') stack.push(ch);
            else if (ch == '}' || ch == ']') {
                char open = stack.pop();
                if ((open == '{') != (ch == '}')) return invalid("UNBALANCED_JSON");
                if (stack.isEmpty()) {
                    String segment = text.substring(start, i + 1);
                    JsonNode candidate = read(segment);
                    if (candidate != null && candidate.isObject()) {
                        // Count every valid object, even one with the wrong task schema.
                        // Never choose the most convenient decision from competing objects.
                        candidates.add(candidate);
                    } else if (TASK_FIELD.matcher(segment).find()) {
                        // Do not hide a malformed/duplicate-key response behind another object.
                        return invalid("MALFORMED_OR_NON_OBJECT_TASK_RESPONSE");
                    }
                    // Balanced non-JSON code such as { return batchResp } and index
                    // expressions such as [i] or [0] are not JSON object candidates.
                }
            }
        }
        if (!stack.isEmpty() || quoted) return invalid("INCOMPLETE_JSON");
        if (candidates.size() != 1) return invalid("EXPECTED_ONE_JSON_OBJECT_FOUND_" + candidates.size());
        JsonNode extracted = candidates.get(0);
        String method = text.startsWith("```") && text.endsWith("```") ? "MARKDOWN_JSON" : "EXTRACTED_OBJECT";
        return validate(extracted, task, method);
    }
    private Parsed validate(JsonNode node, int task, String method) {
        if (!node.isObject()) return invalid("EXPECTED_JSON_OBJECT");
        String error = switch (task) {
            case 1 -> node.path("is_merged").isBoolean() ? null : "is_merged must be boolean";
            case 2 -> validLines(node.get("lines")) ? null : "lines must be an array of line-marker strings";
            case 3 -> node.path("comment").isTextual() && !node.path("comment").asText().isBlank()
                    ? null : "comment must be a nonblank string";
            default -> "Unsupported task";
        };
        for (String field : List.of("reason", "context_analysis"))
            if (node.has(field) && !node.get(field).isTextual()) error = field + " must be a string";
        return error == null ? new Parsed(node, method, null) : new Parsed(null, method, error);
    }
    private boolean validLines(JsonNode lines) {
        if (lines == null || !lines.isArray()) return false;
        for (JsonNode line : lines)
            if (!line.isTextual() || !line.asText().matches("\\[\\d*]\\[\\d*]") || line.asText().equals("[][]")) return false;
        return true;
    }
    private JsonNode read(String value) {
        try { return strict.readTree(value); } catch (Exception ex) { return null; }
    }
    private Parsed invalid(String error) { return new Parsed(null, "INVALID", error); }
}
