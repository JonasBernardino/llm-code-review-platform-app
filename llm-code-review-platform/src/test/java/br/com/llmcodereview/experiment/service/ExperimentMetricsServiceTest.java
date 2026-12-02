package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.domain.ExperimentRunResult;
import br.com.llmcodereview.experiment.dto.response.TaskMetricsResponse;
import br.com.llmcodereview.experiment.repository.ExperimentRunResultRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class ExperimentMetricsServiceTest {
    @Test void doesNotMixIndependentRunsWhenFilterIsAbsent() {
        assertEquals(List.of(),metricsService.calculateMetrics(1,null));
        assertEquals(List.of(),metricsService.calculateMetrics(1," "));
    }

    @Autowired
    private ExperimentMetricsService metricsService;

    @Autowired
    private ExperimentRunResultRepository repository;

    @Test
    void task1CalculatesBinaryClassificationMetrics() {
        repository.deleteAll();
        repository.save(result("run-task-1", 1, "{\"is_merged\": true}", "true"));
        repository.save(result("run-task-1", 1, "{\"is_merged\": false}", "true"));

        TaskMetricsResponse metrics = only(metricsService.calculateMetrics(1, "run-task-1"));

        assertEquals(2, metrics.parsedItems());
        assertEquals(1, metrics.tp());
        assertEquals(1, metrics.fn());
        assertEquals(0.5, metrics.recall());
        assertEquals(2, metrics.totalItems());
    }

    @Test
    void task2CalculatesRankingMetrics() {
        repository.deleteAll();
        repository.save(result("run-task-2", 2, "{\"lines\": [\"[1][1]\", \"[2][2]\"]}", "[\"[2][2]\"]"));

        TaskMetricsResponse metrics = only(metricsService.calculateMetrics(2, "run-task-2"));

        assertEquals(1, metrics.parsedItems());
        assertEquals(0.0, metrics.top1Accuracy());
        assertEquals(1.0, metrics.top3Accuracy());
        assertEquals(0.5, metrics.mrr());
    }

    @Test
    void task3CalculatesTextSimilarityMetrics() {
        repository.deleteAll();
        repository.save(result("run-task-3", 3, "{\"comment\": \"Use null check here.\"}", "[\"Use null check here.\"]"));

        TaskMetricsResponse metrics = only(metricsService.calculateMetrics(3, "run-task-3"));

        assertEquals(1, metrics.parsedItems());
        assertEquals(1.0, metrics.exactMatch());
        assertEquals(1.0, metrics.avgBleu());
        assertEquals(1.0, metrics.avgRouge1());
        assertEquals(1.0, metrics.avgRouge2());
        assertEquals(1.0, metrics.avgRougeL());
        assertEquals(1.0, metrics.avgEditSimilarity());
        assertEquals(1.0, metrics.avgTokenF1());
    }

    @Test
    void paperTask3UsesRawFallbackAndAllItemsAsDenominatorForEveryBackend() {
        for (String backend : List.of("deepseek", "deepseek-static-repo", "langchain4j-deepseek-agentic-repo")) {
            repository.deleteAll();
            var direct = task3PaperResult(backend, "1", "{\"comment\":\"Use null check here.\"}");
            var fenced = task3PaperResult(backend, "2", "```json\n{\"comment\":\"Use null check here.\"}\n```");
            repository.saveAll(List.of(direct, fenced));

            var metric = only(metricsService.calculateMetrics(3, "paper-task3"));
            assertEquals(Task3EvaluationPolicy.VERSION, metric.evaluationProtocol());
            assertEquals(2, metric.totalItems());
            assertEquals(2, metric.parsedItems());
            assertEquals(0, metric.invalidItems());
            assertEquals(2, metric.metricDenominator());
            assertEquals(0.5, metric.exactMatch());
            org.junit.jupiter.api.Assertions.assertTrue(metric.avgEditSimilarity() > 0.5);
            org.junit.jupiter.api.Assertions.assertTrue(metric.avgEditSimilarity() < 1.0);
        }
    }

    @Test
    void historicalTask3KeepsStrictParserAndValidOnlyDenominator() {
        repository.deleteAll();
        repository.save(result("legacy-task3", 3, "{\"comment\":\"Use null check here.\"}", "[\"Use null check here.\"]"));
        repository.save(result("legacy-task3", 3, "broken JSON", "[\"Use null check here.\"]"));
        var metric = only(metricsService.calculateMetrics(3, "legacy-task3"));
        assertEquals(Task3EvaluationPolicy.LEGACY, metric.evaluationProtocol());
        assertEquals(1, metric.metricDenominator());
        assertEquals(1, metric.parsedItems());
        assertEquals(1.0, metric.exactMatch());
    }

    @Test
    void paperTask2CountsInvalidOutputsAsMissesForAllThreeBackends() {
        for (String backend : List.of("deepseek", "deepseek-static-repo", "langchain4j-deepseek-agentic-repo")) {
            repository.deleteAll();
            var hit = paperResult(backend, "1", "{\"lines\":[\"[][7]\"]}");
            var miss = paperResult(backend, "2", "{\"lines\":[\"[][8]\"]}");
            var truncated = paperResult(backend, "3", "{\"lines\":[");
            var empty = paperResult(backend, "4", "{\"lines\":[]}");
            repository.saveAll(List.of(hit, miss, truncated, empty));
            var metric = only(metricsService.calculateMetrics(2, "paper-run"));
            assertEquals(4, metric.totalItems());
            assertEquals(2, metric.parsedItems());
            assertEquals(2, metric.invalidItems());
            assertEquals(4, metric.metricDenominator());
            assertEquals(Task2EvaluationPolicy.VERSION, metric.evaluationProtocol());
            assertEquals(0.25, metric.top1Accuracy());
            assertEquals(0.25, metric.top3Accuracy());
            assertEquals(0.25, metric.top5Accuracy());
            assertEquals(0.25, metric.top10Accuracy());
            assertEquals(0.25, metric.mrr());
        }
    }

    @Test
    void historicalTask2KeepsAnyReferenceAndValidOnlyDenominator() {
        repository.deleteAll();
        repository.save(result("legacy-task2", 2, "{\"lines\":[\"[][8]\"]}", "[\"[][7]\",\"[][8]\"]"));
        repository.save(result("legacy-task2", 2, "broken JSON", "[\"[][7]\"]"));
        var metric = only(metricsService.calculateMetrics(2, "legacy-task2"));
        assertEquals(Task2EvaluationPolicy.LEGACY, metric.evaluationProtocol());
        assertEquals(1, metric.metricDenominator());
        assertEquals(1.0, metric.top1Accuracy());
    }

    private ExperimentRunResult paperResult(String backend, String id, String response) {
        var result = new ExperimentRunResult("paper-run", "fixture", id, 2, 1, backend, "fixture", "key",
                0.0, 0, "system", "user", response, "[\"[][7]\"]", 1.0);
        result.recordEvaluationProtocol(Task2EvaluationPolicy.VERSION);
        return result;
    }

    private ExperimentRunResult task3PaperResult(String backend, String id, String response) {
        var result = new ExperimentRunResult("paper-task3", "fixture", id, 3, 1, backend, "fixture", "key",
                0.0, 0, "system", "user", response, "[\"Use null check here.\"]", 1.0);
        result.recordEvaluationProtocol(Task3EvaluationPolicy.VERSION);
        return result;
    }

    private TaskMetricsResponse only(List<TaskMetricsResponse> metrics) {
        assertEquals(1, metrics.size());
        return metrics.get(0);
    }

    private ExperimentRunResult result(String runId, int task, String responseText, String groundTruthJson) {
        return new ExperimentRunResult(
                runId,
                "test-dataset",
                "1",
                task,
                8,
                "test-backend",
                "test-model",
                "test-model",
                0.0,
                null,
                "system",
                "user",
                responseText,
                groundTruthJson,
                1.0
        );
    }
}
