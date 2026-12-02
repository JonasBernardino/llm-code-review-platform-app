package br.com.llmcodereview.experiment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "experiment_run_checkpoints")
public class ExperimentRunRecord {
    @Id
    @Column(length = 36)
    private String runId;

    @Column(nullable = false)
    private String status;
    @Column(nullable = false)
    private Integer totalItems;
    @Column(nullable = false)
    private Integer processedItems;
    @Column(nullable = false)
    private Integer savedItems;
    private String currentDatasetItemId;
    @Column(columnDefinition = "TEXT")
    private String errorMessage;
    @Column(nullable = false)
    private Instant startedAt;
    private Instant finishedAt;
    @Column(nullable = false)
    private String datasetName;
    private Integer task;
    private Integer contextType;
    private String modelName;
    private String modelKey;
    @Column(columnDefinition = "TEXT")
    private String agentManifestJson;
    private String agentManifestSha256;
    private String agentProtocolVersion;
    private Instant observationStartedAt;
    private String observationProtocol;

    @Column(columnDefinition="TEXT")
    private String runDefinitionJson;
    private String runDefinitionSha256;
    @Column(columnDefinition="TEXT")
    private String originalRequestJson;
    public String getOriginalRequestJson() { return originalRequestJson; }
    public void freezeRequest(String json) { if(originalRequestJson==null) originalRequestJson=json; }
    private String responseParserVersion;
    public String getRunDefinitionJson() { return runDefinitionJson; }
    public String getRunDefinitionSha256() { return runDefinitionSha256; }
    public String getResponseParserVersion() { return responseParserVersion; }
    public void freezeDefinition(String json, String sha256) {
        if (runDefinitionSha256 != null && !runDefinitionSha256.equals(sha256))
            throw new IllegalArgumentException("Resume requires the same configuration and dataset");
        runDefinitionJson=json; runDefinitionSha256=sha256;
        responseParserVersion=br.com.llmcodereview.experiment.service.ExperimentResponseParser.VERSION;
    }
    public void reconcileSaved(int count) { savedItems=count; processedItems=count; }
    public void interruptAfterRestart(int count) {
        reconcileSaved(count);
        pause(null, new IllegalStateException("Backend restarted; saved results preserved. Resume with the original configuration."));
    }

    protected ExperimentRunRecord() { }

    public ExperimentRunRecord(String runId, String datasetName, Integer task, Integer contextType,
                               String modelName, String modelKey, int totalItems) {
        this.runId = runId;
        this.datasetName = datasetName;
        this.task = task;
        this.contextType = contextType;
        this.modelName = modelName;
        this.modelKey = modelKey;
        this.totalItems = totalItems;
        this.processedItems = 0;
        this.savedItems = 0;
        this.status = "RUNNING";
        this.startedAt = Instant.now();
    }

    public void resume(int totalItems) {
        this.status = "RUNNING";
        this.totalItems = totalItems;
        this.errorMessage = null;
        this.finishedAt = null;
    }

    public void markSaved(String datasetItemId) {
        this.currentDatasetItemId = datasetItemId;
        this.processedItems++;
        this.savedItems++;
        this.errorMessage = null;
    }

    public void pause(String datasetItemId, Exception exception) {
        this.status = "PAUSED_RETRYABLE";
        this.currentDatasetItemId = datasetItemId;
        this.errorMessage = exception.getMessage();
        this.finishedAt = Instant.now();
    }

    public void complete() {
        this.status = "COMPLETED";
        this.finishedAt = Instant.now();
        this.currentDatasetItemId = null;
        this.errorMessage = null;
    }

    public String getRunId() { return runId; }
    public String getStatus() { return status; }
    public Integer getTotalItems() { return totalItems; }
    public Integer getProcessedItems() { return processedItems; }
    public Integer getSavedItems() { return savedItems; }
    public String getCurrentDatasetItemId() { return currentDatasetItemId; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
    public String getDatasetName() { return datasetName; }
    public Integer getTask() { return task; }
    public Integer getContextType() { return contextType; }
    public String getModelName() { return modelName; }
    public String getModelKey() { return modelKey; }
    public String getAgentManifestJson() { return agentManifestJson; }
    public String getAgentManifestSha256() { return agentManifestSha256; }
    public String getAgentProtocolVersion() { return agentProtocolVersion; }
    public Instant getObservationStartedAt() { return observationStartedAt; }
    public String getObservationProtocol() { return observationProtocol; }
    public void startObservation(Instant at, boolean resuming) {
        // A resumed historical run cannot acquire a new start time retroactively.
        if(observationStartedAt==null && resuming) return;
        if(observationStartedAt==null) observationStartedAt=at;
        observationProtocol="run-usage-v1";
    }
    public void freezeAgentManifest(String protocol, String json, String sha256) {
        if (agentManifestSha256 != null && !agentManifestSha256.equals(sha256))
            throw new IllegalArgumentException("Run configuration differs from its frozen manifest; start a new run");
        agentProtocolVersion = protocol; agentManifestJson = json; agentManifestSha256 = sha256;
    }
}
