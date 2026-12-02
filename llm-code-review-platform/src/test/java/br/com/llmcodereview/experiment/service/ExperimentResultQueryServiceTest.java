package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.domain.ExperimentRunResult;
import br.com.llmcodereview.experiment.dto.response.ExperimentRunResultResponse;
import br.com.llmcodereview.experiment.repository.ExperimentRunResultRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@ActiveProfiles("test")
class ExperimentResultQueryServiceTest {

    @Autowired
    private ExperimentResultQueryService service;

    @Autowired
    private ExperimentRunResultRepository repository;

    @Autowired private EntityManagerFactory entityManagerFactory;

    @Test
    void filtersAndLimitsBeforeLoadingHistoricalTexts() {
        repository.deleteAll();
        repository.save(result("100", 2, "{}", "[]"));
        repository.save(result("2", 2, "{}", "[]"));
        repository.save(result("10", 2, "{}", "[]"));
        repository.save(result("1", 1, "{}", "true"));
        repository.save(new ExperimentRunResult("other-run", "dataset", "0", 2, 8,
                "backend", "model", "model-key", 0.0, 0, "system", "user", "{}", "[]", 1.0));
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        var page = service.findResults(2, 8, "model-key", "run-results", 2);
        assertEquals(List.of("2", "10"), page.stream().map(ExperimentRunResultResponse::datasetItemId).toList());
        assertEquals(2, statistics.getEntityLoadCount(), "Only the requested page may be materialized");
        assertEquals(0, service.findResults(2, 7, "model-key", "run-results", 2).size());
        assertEquals(0, service.findResults(2, 8, "different-model", "run-results", 2).size());
    }

    @Test
    void preservesNumericOrderingAndAcceptsBlankFilters() {
        repository.deleteAll();
        for (String id : List.of("x", "2147483648", "10", "02", "-1", "+3")) {
            repository.save(result(id, 2, "{}", "[]"));
        }
        var page = service.findResults(null, null, " ", "", 10);
        assertEquals(List.of("-1", "02", "+3", "10", "x", "2147483648"),
                page.stream().map(ExperimentRunResultResponse::datasetItemId).toList());
        assertEquals(1, service.findResults(null, null, null, null, 0).size());
    }

    @Test
    void exposesTaskAwarePredictionSummaries() {
        repository.deleteAll();
        repository.save(result("1", 1, "{\"is_merged\": true}", "true"));
        repository.save(result("2", 2, "{\"lines\": [\"[10][10]\", \"[][11]\"]}", "[\"[10][10]\"]"));
        repository.save(result("3", 3, "{\"comment\": \"Use null check here.\"}", "[\"Use null check here.\"]"));

        List<ExperimentRunResultResponse> results = service.findResults(null, null, null, null, 10);

        assertEquals("true", results.get(0).predictionSummary());
        assertEquals("[\"[10][10]\",\"[][11]\"]", results.get(1).predictionSummary());
        assertEquals("Use null check here.", results.get(2).predictionSummary());
        assertEquals("Use null check here.", results.get(2).groundTruthSummary());
    }

    private ExperimentRunResult result(String datasetItemId, int task, String responseText, String groundTruthJson) {
        return new ExperimentRunResult(
                "run-results",
                "dataset",
                datasetItemId,
                task,
                8,
                "backend",
                "model",
                "model-key",
                0.0,
                0,
                "system",
                "user",
                responseText,
                groundTruthJson,
                1.0
        );
    }
}
