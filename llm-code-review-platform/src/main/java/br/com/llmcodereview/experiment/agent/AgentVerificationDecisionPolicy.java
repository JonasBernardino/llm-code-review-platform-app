package br.com.llmcodereview.experiment.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;
import java.util.Map;

/**
 * Adjudicates an independent verifier response without treating uncertainty as a blocker.
 * This class is deliberately provider-free so its behavior can be tested without an LLM call.
 */
@Component
public class AgentVerificationDecisionPolicy {

    private static final Pattern LINE_LOCATION = Pattern.compile(
            "(?i)(\\bline\\s*\\d+|:\\d+(?:\\s*[-–]\\s*\\d+)?|\\[\\d+\\])");

    private final ObjectMapper objectMapper;

    public AgentVerificationDecisionPolicy(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public Decision adjudicate(String initialResponse, String verifierResponse) {
        return adjudicate(initialResponse, verifierResponse, Map.of());
    }

    public Decision adjudicate(String initialResponse, String verifierResponse, String availableContext) {
        return adjudicate(initialResponse, verifierResponse,
                availableContext == null ? Map.of() : Map.of("diff", availableContext));
    }

    public Decision adjudicate(String initialResponse, String verifierResponse, Map<String, String> sources) {
        Boolean initialDecision = booleanField(initialResponse, "is_merged");
        Boolean verifierDecision = booleanField(verifierResponse, "is_merged");
        String evidenceBasis = textField(verifierResponse, "evidence_basis");
        String evidenceLocation = textField(verifierResponse, "evidence_location");
        boolean concreteBlocker = Boolean.TRUE.equals(booleanField(verifierResponse, "has_blocker"))
                && "high".equalsIgnoreCase(textField(verifierResponse, "blocker_confidence"))
                && Boolean.FALSE.equals(verifierDecision)
                && !blank(evidenceBasis)
                && !blank(textField(verifierResponse, "failure_input"))
                && !blank(textField(verifierResponse, "observed_behavior"))
                && !blank(textField(verifierResponse, "expected_behavior"))
                && hasVerifiedCitations(verifierResponse, sources);

        String finalResponse = initialResponse;
        String reason;
        if (verifierResponse == null || verifierDecision == null) {
            reason = "VERIFIER_INVALID_OR_UNPARSEABLE";
        } else if (Boolean.TRUE.equals(initialDecision) && concreteBlocker) {
            finalResponse = verifierResponse;
            reason = "VERIFIER_CONFIRMED_CONCRETE_BLOCKER";
        } else if (Boolean.TRUE.equals(initialDecision) && Boolean.FALSE.equals(verifierDecision)) {
            reason = "VERIFIER_DISAGREED_WITHOUT_LOCATABLE_BLOCKER";
        } else if (Boolean.FALSE.equals(initialDecision) && Boolean.TRUE.equals(verifierDecision)) {
            reason = "VERIFIER_DISAGREED_INITIAL_REJECTION_RETAINED";
        } else {
            reason = "NO_CHANGE";
        }

        return new Decision(initialResponse, verifierResponse, finalResponse,
                initialDecision, verifierDecision, booleanField(finalResponse, "is_merged"),
                reason, evidenceBasis, evidenceLocation, concreteBlocker);
    }

    private Boolean booleanField(String response, String field) {
        JsonNode node = parse(response);
        if (node == null) return null;
        JsonNode value = node.get(field);
        return value != null && value.isBoolean() ? value.asBoolean() : null;
    }

    private String textField(String response, String field) {
        JsonNode node = parse(response);
        if (node == null) return null;
        JsonNode value = node.get(field);
        return value != null && value.isTextual() ? value.asText() : null;
    }

    private JsonNode parse(String response) {
        if (response == null || response.isBlank()) return null;
        try {
            return objectMapper.readTree(response);
        } catch (Exception ignored) {
            return null;
        }
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private boolean locatableEvidence(String value, String availableContext) {
        if (blank(value)) return false;
        boolean hasVerifiableShape = LINE_LOCATION.matcher(value).find()
                || value.contains("```")
                || value.matches(".*`[^`]+`.*")
                || value.matches(".*\".{8,}\".*");
        if (!hasVerifiableShape) return false;
        if (blank(availableContext)) return true;
        String normalized = value.trim().toLowerCase();
        String normalizedContext = availableContext.toLowerCase();
        if (normalizedContext.contains(normalized)) return true;
        // A line reference is verifiable when its line number is present in the rendered context;
        // quoted/code literals must occur literally, preventing invented evidence descriptions.
        var line = Pattern.compile("(?i)(?:line\\s*|:|\\[)(\\d+)").matcher(value);
        if (line.find() && normalizedContext.contains(line.group(1))) return true;
        var literal = Pattern.compile("`([^`]+)`|\"([^\"]{8,})\"").matcher(value);
        while (literal.find()) {
            String candidate = literal.group(1) != null ? literal.group(1) : literal.group(2);
            if (!normalizedContext.contains(candidate.toLowerCase())) return false;
        }
        return true;
    }

    public boolean isEvidenceLocationVerifiable(String value, String availableContext) {
        if (blank(value) || blank(availableContext)) return false;
        var literals = Pattern.compile("`([^`]+)`").matcher(value);
        boolean found = false;
        while (literals.find()) {
            String quote = literals.group(1);
            if (quote.length() < 8 || !availableContext.contains(quote)) return false;
            found = true;
        }
        return found;
    }

    /** Exact source-bound quotes; instructions and schemas are never source evidence. */
    public boolean hasVerifiedCitations(String response, Map<String, String> sources) {
        JsonNode node = parse(response);
        if (node == null || sources == null) return false;
        JsonNode citations = node.path("evidence_citations");
        if (!citations.isArray() || citations.isEmpty()) return false;
        for (JsonNode citation : citations) {
            String source = citation.path("source").asText("");
            String quote = citation.path("quote").asText("");
            if (quote.length() < 8 || !sources.containsKey(source)
                    || !sources.get(source).contains(quote)) return false;
        }
        return true;
    }

    public record Decision(
            String initialResponse,
            String verifierResponse,
            String finalResponse,
            Boolean initialDecision,
            Boolean verifierDecision,
            Boolean finalDecision,
            String decisionChangeReason,
            String evidenceBasis,
            String evidenceLocation,
            boolean concreteBlocker
    ) {
    }
}
