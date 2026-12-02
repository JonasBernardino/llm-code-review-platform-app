package br.com.llmcodereview.experiment.repository;

import br.com.llmcodereview.experiment.domain.ExperimentRunResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ExperimentRunResultRepository extends JpaRepository<ExperimentRunResult, Long> {
    // Filter and page in SQL: loading the historical prompts before limiting can exhaust the heap.
    // Keep the previous Integer.parseInt ordering, including nonnumeric/overflow IDs at the end.
    @Query(value = """
            select r.* from experiment_run_results r
            where (cast(:task as integer) is null or r.task = :task)
              and (cast(:contextType as integer) is null or r.context_type = :contextType)
              and (cast(:modelKey as varchar) is null or r.model_key = :modelKey)
              and (cast(:runId as varchar) is null or r.run_id = :runId)
            order by r.task, r.context_type,
              case when r.dataset_item_id ~ '^[+-]?[0-9]+$' then
                case when cast(r.dataset_item_id as numeric) between -2147483648 and 2147483647
                  then cast(r.dataset_item_id as integer) else 2147483647 end
                else 2147483647 end,
              r.id
            """, nativeQuery = true)
    List<ExperimentRunResult> findFilteredResults(@Param("task") Integer task,
            @Param("contextType") Integer contextType, @Param("modelKey") String modelKey,
            @Param("runId") String runId, Pageable pageable);

    long countByRunId(String runId);
    List<ExperimentRunResult> findByRunId(String runId);
}
