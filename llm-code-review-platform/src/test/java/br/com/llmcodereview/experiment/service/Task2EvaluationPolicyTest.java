package br.com.llmcodereview.experiment.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class Task2EvaluationPolicyTest {
    private final ObjectMapper mapper = new ObjectMapper();
    @Test void acceptsOnlyUnmergedSingleAnnotatedLinePresentInTheHunk() throws Exception {
        var item = mapper.readTree("""
                {"merged":false,"comment_lines":["[][7]"],"all_line_number":["[][7]","[][8]"]}
                """);
        assertDoesNotThrow(() -> Task2EvaluationPolicy.validateItem(item, Path.of("fixture.json")));
        var object = (com.fasterxml.jackson.databind.node.ObjectNode) item;
        object.put("merged", true);
        assertThrows(IllegalArgumentException.class, () -> Task2EvaluationPolicy.validateItem(item, Path.of("fixture.json")));
        object.put("merged", false);
        object.putArray("comment_lines").add("[][7]").add("[][8]");
        assertThrows(IllegalArgumentException.class, () -> Task2EvaluationPolicy.validateItem(item, Path.of("fixture.json")));
        object.putArray("comment_lines").add("[][9]");
        assertThrows(IllegalArgumentException.class, () -> Task2EvaluationPolicy.validateItem(item, Path.of("fixture.json")));
        object.remove("merged");
        assertThrows(IllegalArgumentException.class, () -> Task2EvaluationPolicy.validateItem(item, Path.of("fixture.json")));
    }
}
