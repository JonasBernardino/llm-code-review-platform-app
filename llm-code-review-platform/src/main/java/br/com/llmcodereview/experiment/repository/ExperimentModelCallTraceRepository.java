package br.com.llmcodereview.experiment.repository;

import br.com.llmcodereview.experiment.domain.ExperimentModelCallTrace;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ExperimentModelCallTraceRepository extends JpaRepository<ExperimentModelCallTrace, Long> {
    List<ExperimentModelCallTrace> findByRunIdOrderByIdAsc(String runId);
    List<ExperimentModelCallTrace> findByRunIdAndDatasetItemIdOrderByIdAsc(String runId, String datasetItemId);
}
