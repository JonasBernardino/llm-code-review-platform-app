package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.agent.AgenticExperimentRunService;
import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import br.com.llmcodereview.experiment.repository.ExperimentModelInvocationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class Task2PreflightIntegrationTest {
    @Autowired ExperimentRunService classic;
    @Autowired AgenticExperimentRunService agent;
    @Autowired ExperimentModelInvocationRepository calls;
    @TempDir Path dir;

    @Test void rejectsTask1DatasetBeforeModelCallsInAllThreeModes() throws Exception {
        Files.writeString(dir.resolve("1.json"), """
                {"id":1,"merged":true,"comment_lines":["[][1]"],"all_line_number":["[][1]"]}
                """);
        long before = calls.count();
        for (String mode : new String[]{"", "static", "agent"}) {
            var request = new RunExperimentRequest(2, 1, "deepseek", "fixture", "key", dir.toString(),
                    1, 0.0, 0, "fixture", mode.equals("static") ? "static" : "", null, false);
            var error = assertThrows(IllegalArgumentException.class,
                    () -> { if (mode.equals("agent")) agent.run(request); else classic.run(request); });
            assertTrue(error.getMessage().contains("merged must be false"));
        }
        assertEquals(before, calls.count());
    }
}
