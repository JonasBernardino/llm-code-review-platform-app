package br.com.llmcodereview.experiment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Task3EvaluationPolicyTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptsPaperEligibleItem() throws Exception {
        var item = mapper.readTree("""
                {"merged":false,"review_comment":["First comment","Second comment"]}
                """);
        assertDoesNotThrow(() -> Task3EvaluationPolicy.validateItem(item, Path.of("fixture.json")));
    }

    @Test
    void rejectsMergedOrMissingGroundTruth() throws Exception {
        var merged = mapper.readTree("{\"merged\":true,\"review_comment\":[\"comment\"]}");
        var missing = mapper.readTree("{\"merged\":false}");
        var malformed = mapper.readTree("{\"merged\":false,\"review_comment\":[1]}");
        assertThrows(IllegalArgumentException.class,
                () -> Task3EvaluationPolicy.validateItem(merged, Path.of("merged.json")));
        assertThrows(IllegalArgumentException.class,
                () -> Task3EvaluationPolicy.validateItem(missing, Path.of("missing.json")));
        assertThrows(IllegalArgumentException.class,
                () -> Task3EvaluationPolicy.validateItem(malformed, Path.of("malformed.json")));
    }

    @Test
    void reproducesRougeScoreNltkTokenizationAndStemming() {
        assertEquals(
                java.util.List.of("sky", "die", "lie", "tie", "news", "inning", "outing", "canning",
                        "proceed", "exceed", "succeed", "relat", "condit", "digit", "fulli", "logic",
                        "happi", "enjoy", "fli", "die", "spi", "agre", "motor"),
                Task3EvaluationPolicy.rougeTokens(
                        "Skies dying lying tying news innings outings cannings proceed exceed succeed "
                                + "relational conditional digitizer fulli logicalization happy enjoy "
                                + "flies dies spied agreed motoring"));
    }
}
