package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.repository.ExperimentRunRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;

@Service
public class RunObservationService {
    private final ExperimentRunRecordRepository checkpoints;
    public RunObservationService(ExperimentRunRecordRepository checkpoints) { this.checkpoints=checkpoints; }
    @Transactional
    public void start(String runId, Instant requestStartedAt, boolean resuming) {
        var checkpoint=checkpoints.findById(runId).orElseThrow();
        checkpoint.startObservation(requestStartedAt, resuming);
        checkpoints.save(checkpoint);
    }
}
