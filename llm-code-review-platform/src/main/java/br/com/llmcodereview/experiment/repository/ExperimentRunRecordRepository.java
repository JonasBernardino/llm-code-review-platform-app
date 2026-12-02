package br.com.llmcodereview.experiment.repository;

import br.com.llmcodereview.experiment.domain.ExperimentRunRecord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExperimentRunRecordRepository extends JpaRepository<ExperimentRunRecord, String> {
    java.util.List<ExperimentRunRecord> findByStatus(String status);
}
