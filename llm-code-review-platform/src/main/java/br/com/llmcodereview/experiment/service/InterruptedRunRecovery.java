package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.repository.ExperimentRunRecordRepository;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class InterruptedRunRecovery {
    private final RunExecutionCoordinator coordinator;
    private final ExperimentRunRecordRepository records;
    private final ExperimentRunCheckpointService checkpoints;
    public InterruptedRunRecovery(RunExecutionCoordinator coordinator, ExperimentRunRecordRepository records,
                                  ExperimentRunCheckpointService checkpoints) {
        this.coordinator=coordinator; this.records=records; this.checkpoints=checkpoints;
    }
    @EventListener(ApplicationReadyEvent.class)
    public void recover() {
        for (var record : records.findByStatus("RUNNING")) {
            // A second instance must never interrupt work whose PostgreSQL lock is still held.
            coordinator.tryAcquire(record.getRunId()).ifPresent(lease -> {
                try (lease) { checkpoints.recoverInterrupted(record.getRunId()); }
            });
        }
    }
}
