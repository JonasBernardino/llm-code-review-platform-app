package br.com.llmcodereview.experiment.domain;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "experiment_model_call_traces")
public class ExperimentModelCallTrace {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(length = 36, nullable = false) private String runId;
    private Long experimentRunResultId;
    @Column(nullable = false) private String datasetItemId;
    @Column(nullable = false) private Integer task;
    @Column(nullable = false) private Integer contextType;
    @Column(nullable = false) private String backend;
    @Column(nullable = false) private String modelName;
    @Column(nullable = false) private String callOrigin;
    @Column(nullable = false) private String callPhase;
    @Column(nullable = false) private Integer sequenceNumber;
    @Column(nullable = false) private Integer inputChars;
    @Column(nullable = false) private Integer outputChars;
    private Long inputTokensEstimated;
    private Long outputTokensEstimated;
    private Long inputTokensActual;
    private Long outputTokensActual;
    private Long totalTokensActual;
    @Column(nullable = false) private Long latencyMillis;
    private Boolean decision;
    @Column(columnDefinition = "TEXT") @JdbcTypeCode(SqlTypes.LONGVARCHAR) private String promptText;
    @Column(columnDefinition = "TEXT") @JdbcTypeCode(SqlTypes.LONGVARCHAR) private String responseText;
    private Boolean initialDecision;
    private Boolean verifierDecision;
    private Boolean finalDecision;
    @Column(columnDefinition = "TEXT") @JdbcTypeCode(SqlTypes.LONGVARCHAR) private String decisionChangeReason;
    @Column(columnDefinition = "TEXT") @JdbcTypeCode(SqlTypes.LONGVARCHAR) private String evidenceBasis;
    @Column(columnDefinition = "TEXT") @JdbcTypeCode(SqlTypes.LONGVARCHAR) private String evidenceLocation;
    private Boolean evidenceLocationVerified;
    @Column(columnDefinition = "TEXT") @JdbcTypeCode(SqlTypes.LONGVARCHAR) private String errorMessage;
    @Column(nullable = false) private Instant startedAt;
    @Column(nullable = false) private Instant finishedAt;

    protected ExperimentModelCallTrace() { }

    public ExperimentModelCallTrace(String runId, Long resultId, String itemId, Integer task, Integer contextType,
                                    String backend, String modelName, String origin, String phase, int sequence,
                                    int inputChars, int outputChars, long latencyMillis, Boolean decision,
                                    String errorMessage, Instant startedAt, Instant finishedAt) {
        this(runId, resultId, itemId, task, contextType, backend, modelName, origin, phase, sequence,
                inputChars, outputChars, latencyMillis, decision, errorMessage, startedAt, finishedAt,
                null, null, null, null, null, null, null, null);
    }

    public ExperimentModelCallTrace(String runId, Long resultId, String itemId, Integer task, Integer contextType,
                                    String backend, String modelName, String origin, String phase, int sequence,
                                    int inputChars, int outputChars, long latencyMillis, Boolean decision,
                                    String errorMessage, Instant startedAt, Instant finishedAt,
                                    String promptText, String responseText, Boolean initialDecision,
                                    Boolean verifierDecision, Boolean finalDecision, String decisionChangeReason,
                                    String evidenceBasis, String evidenceLocation) {
        this.runId = runId; this.experimentRunResultId = resultId; this.datasetItemId = itemId;
        this.task = task; this.contextType = contextType; this.backend = backend; this.modelName = modelName;
        this.callOrigin = origin; this.callPhase = phase; this.sequenceNumber = sequence;
        this.inputChars = inputChars; this.outputChars = outputChars;
        this.inputTokensEstimated = estimate(inputChars); this.outputTokensEstimated = estimate(outputChars);
        this.latencyMillis = latencyMillis; this.decision = decision; this.errorMessage = errorMessage;
        this.promptText = promptText; this.responseText = responseText;
        this.initialDecision = initialDecision; this.verifierDecision = verifierDecision;
        this.finalDecision = finalDecision; this.decisionChangeReason = decisionChangeReason;
        this.evidenceBasis = evidenceBasis; this.evidenceLocation = evidenceLocation;
        this.startedAt = startedAt; this.finishedAt = finishedAt;
    }

    public ExperimentModelCallTrace(String runId, Long resultId, String itemId, Integer task, Integer contextType,
                                    String backend, String modelName, String origin, String phase, int sequence,
                                    int inputChars, int outputChars, Long inputTokensActual, Long outputTokensActual,
                                    Long totalTokensActual, long latencyMillis, Boolean decision, String errorMessage,
                                    Instant startedAt, Instant finishedAt, String promptText, String responseText,
                                    Boolean initialDecision, Boolean verifierDecision, Boolean finalDecision,
                                    String decisionChangeReason, String evidenceBasis, String evidenceLocation) {
        this(runId, resultId, itemId, task, contextType, backend, modelName, origin, phase, sequence,
                inputChars, outputChars, latencyMillis, decision, errorMessage, startedAt, finishedAt,
                promptText, responseText, initialDecision, verifierDecision, finalDecision,
                decisionChangeReason, evidenceBasis, evidenceLocation);
        this.inputTokensActual = inputTokensActual;
        this.outputTokensActual = outputTokensActual;
        this.totalTokensActual = totalTokensActual;
    }

    private long estimate(int chars) { return Math.max(0, Math.round(chars / 4.0)); }
    public Long getId() { return id; }
    public String getRunId() { return runId; }
    public Long getExperimentRunResultId() { return experimentRunResultId; }
    public String getDatasetItemId() { return datasetItemId; }
    public Integer getTask() { return task; }
    public Integer getContextType() { return contextType; }
    public String getBackend() { return backend; }
    public String getModelName() { return modelName; }
    public String getCallOrigin() { return callOrigin; }
    public String getCallPhase() { return callPhase; }
    public Integer getSequenceNumber() { return sequenceNumber; }
    public Integer getInputChars() { return inputChars; }
    public Integer getOutputChars() { return outputChars; }
    public Long getInputTokensEstimated() { return inputTokensEstimated; }
    public Long getOutputTokensEstimated() { return outputTokensEstimated; }
    public Long getInputTokensActual() { return inputTokensActual; }
    public Long getOutputTokensActual() { return outputTokensActual; }
    public Long getTotalTokensActual() { return totalTokensActual; }
    public Long getLatencyMillis() { return latencyMillis; }
    public Boolean getDecision() { return decision; }
    public String getPromptText() { return promptText; }
    public String getResponseText() { return responseText; }
    public Boolean getInitialDecision() { return initialDecision; }
    public Boolean getVerifierDecision() { return verifierDecision; }
    public Boolean getFinalDecision() { return finalDecision; }
    public String getDecisionChangeReason() { return decisionChangeReason; }
    public String getEvidenceBasis() { return evidenceBasis; }
    public String getEvidenceLocation() { return evidenceLocation; }
    public Boolean getEvidenceLocationVerified() { return evidenceLocationVerified; }
    public void setEvidenceLocationVerified(Boolean value) { this.evidenceLocationVerified = value; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
}
