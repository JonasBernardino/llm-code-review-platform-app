package br.com.llmcodereview.experiment.repository;
import br.com.llmcodereview.experiment.domain.ExperimentModelInvocation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface ExperimentModelInvocationRepository extends JpaRepository<ExperimentModelInvocation, Long> {
    List<ExperimentModelInvocation> findByRunIdOrderByIdAsc(String runId);
}
