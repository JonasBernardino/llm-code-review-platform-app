package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.domain.ExperimentModelCallTrace;
import br.com.llmcodereview.experiment.dto.response.ModelCallTraceResponse;
import br.com.llmcodereview.experiment.repository.ExperimentModelCallTraceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ModelCallTraceQueryService {
    private final ExperimentModelCallTraceRepository repository;

    public List<ModelCallTraceResponse> findTraces(String runId, String datasetItemId) {
        if (runId == null || runId.isBlank()) return List.of();
        List<ExperimentModelCallTrace> traces = datasetItemId == null || datasetItemId.isBlank()
                ? repository.findByRunIdOrderByIdAsc(runId)
                : repository.findByRunIdAndDatasetItemIdOrderByIdAsc(runId, datasetItemId);
        return traces.stream().map(this::toResponse).toList();
    }

    private ModelCallTraceResponse toResponse(ExperimentModelCallTrace t) {
        return new ModelCallTraceResponse(t.getId(), t.getRunId(), t.getExperimentRunResultId(), t.getDatasetItemId(),
                t.getTask(), t.getContextType(), t.getBackend(), t.getModelName(), t.getCallOrigin(), t.getCallPhase(),
                t.getSequenceNumber(), t.getInputChars(), t.getOutputChars(), t.getInputTokensEstimated(),
                t.getOutputTokensEstimated(), t.getInputTokensActual(), t.getOutputTokensActual(), t.getTotalTokensActual(),
                t.getLatencyMillis(), t.getDecision(), t.getErrorMessage(), t.getStartedAt(), t.getFinishedAt(),
                t.getPromptText(), t.getResponseText(), t.getInitialDecision(), t.getVerifierDecision(),
                t.getFinalDecision(), t.getDecisionChangeReason(), t.getEvidenceBasis(), t.getEvidenceLocation(),
                t.getEvidenceLocationVerified());
    }
}
