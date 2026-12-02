package br.com.llmcodereview.experiment.dto.response;

import java.time.Instant;

public record ModelCallTraceResponse(Long id, String runId, Long experimentRunResultId, String datasetItemId,
                                     Integer task, Integer contextType, String backend, String modelName,
                                     String callOrigin, String callPhase, Integer sequenceNumber,
                                     Integer inputChars, Integer outputChars, Long inputTokensEstimated,
                                     Long outputTokensEstimated, Long inputTokensActual, Long outputTokensActual,
                                     Long totalTokensActual, Long latencyMillis, Boolean decision, String errorMessage,
                                     Instant startedAt, Instant finishedAt, String promptText, String responseText,
                                     Boolean initialDecision, Boolean verifierDecision, Boolean finalDecision,
                                     String decisionChangeReason, String evidenceBasis, String evidenceLocation,
                                     Boolean evidenceLocationVerified) { }
