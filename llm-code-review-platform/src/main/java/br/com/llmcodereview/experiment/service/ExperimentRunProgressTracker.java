package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.dto.response.ExperimentRunProgressResponse;
import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ExperimentRunProgressTracker {

    private final Map<String, ProgressState> states = new ConcurrentHashMap<>();
    private final ExperimentRunCheckpointService checkpointService;
    private final RunExecutionCoordinator coordinator;
    private volatile boolean stopping;

    @org.springframework.context.event.EventListener(org.springframework.context.event.ContextClosedEvent.class)
    public void onShutdown() { stopping=true; }
    public void releaseRun(String runId) { coordinator.release(runId); }

    public ExperimentRunProgressTracker(ExperimentRunCheckpointService checkpointService, RunExecutionCoordinator coordinator) {
        this.checkpointService = checkpointService;
        this.coordinator = coordinator;
    }

    public void startRun(String runId, RunExperimentRequest request, String datasetName, int totalItems, String definitionJson, String definitionHash) {
        if (stopping) throw new IllegalStateException("Backend is shutting down");
        coordinator.acquire(runId);
        try {
        checkpointService.startOrResume(runId, request, datasetName, totalItems, definitionJson, definitionHash);
        ProgressState state = new ProgressState();
        state.runId = runId;
        state.status = "RUNNING";
        state.totalItems = totalItems;
        state.processedItems = checkpointService.getExistingSavedCount(runId);
        state.savedItems = state.processedItems;
        state.currentStep = "Preparando execucao";
        state.startedAt = checkpointService.get(runId).getStartedAt();
        state.datasetName = datasetName;
        state.task = request.task();
        state.contextType = request.contextType();
        state.modelName = request.modelName();
        state.modelKey = request.modelKey();
        states.put(runId, state);
        } catch (RuntimeException ex) { coordinator.release(runId); throw ex; }
    }

    public void markItemStarted(String runId, String datasetItemId, int position, int totalItems) {
        if (stopping) throw new IllegalStateException("Backend is shutting down; resume this run later");
        coordinator.assertOwned(runId);
        ProgressState state = requiredState(runId);
        state.currentDatasetItemId = datasetItemId;
        state.currentStep = "Processando item " + position + " de " + totalItems;
        state.totalItems = totalItems;
    }

    public void markModelCall(String runId, String datasetItemId) {
        if (stopping) throw new IllegalStateException("Backend is shutting down; resume this run later");
        coordinator.assertOwned(runId);
        ProgressState state = requiredState(runId);
        state.currentDatasetItemId = datasetItemId;
        state.currentStep = "Aguardando resposta do modelo para o item " + datasetItemId;
    }

    public void markItemSaved(String runId) {
        ProgressState state = requiredState(runId);
        state.processedItems = checkpointService.getExistingSavedCount(runId);
        state.savedItems = state.processedItems;
        state.currentStep = "Resultado salvo";
        checkpointService.markSaved(runId, state.currentDatasetItemId);
    }

    public void complete(String runId) {
        ProgressState state = requiredState(runId);
        state.status = "COMPLETED";
        state.currentStep = "Execucao finalizada";
        state.finishedAt = Instant.now();
        state.currentDatasetItemId = null;
        checkpointService.complete(runId);
    }

    public void pauseAtFailedItem(String runId, String datasetItemId, Exception exception) {
        ProgressState state = requiredState(runId);
        state.status = "PAUSED_RETRYABLE";
        state.currentStep = "Execucao interrompida";
        state.errorMessage = exception.getMessage();
        state.currentDatasetItemId = datasetItemId;
        state.finishedAt = Instant.now();
        checkpointService.pause(runId, datasetItemId, exception);
    }

    public void fail(String runId, Exception exception) {
        ProgressState state = requiredState(runId);
        pauseAtFailedItem(runId, state.currentDatasetItemId, exception);
    }

    public ExperimentRunProgressResponse getProgress(String runId) {
        ProgressState state = states.get(runId);
        if (state == null) {
            var record = checkpointService.get(runId);
            return checkpointResponse(record);
        }
        state.savedItems = checkpointService.getExistingSavedCount(runId);
        state.processedItems = state.savedItems;
        Instant end = state.finishedAt != null ? state.finishedAt : Instant.now();
        double elapsedSeconds = Duration.between(state.startedAt, end).toMillis() / 1000.0;
        Double estimatedRemainingSeconds = null;
        if (!"COMPLETED".equals(state.status) && state.processedItems > 0 && state.totalItems > state.processedItems) {
            double avgSecondsPerItem = elapsedSeconds / state.processedItems;
            estimatedRemainingSeconds = avgSecondsPerItem * (state.totalItems - state.processedItems);
        }

        return new ExperimentRunProgressResponse(
                state.runId,
                state.status,
                state.totalItems,
                state.processedItems,
                state.savedItems,
                state.currentDatasetItemId,
                state.currentStep,
                state.errorMessage,
                state.startedAt,
                state.finishedAt,
                elapsedSeconds,
                estimatedRemainingSeconds,
                state.datasetName,
                state.task,
                state.contextType,
                state.modelName,
                state.modelKey
        );
    }

    private ExperimentRunProgressResponse checkpointResponse(br.com.llmcodereview.experiment.domain.ExperimentRunRecord record) {
        Instant end = record.getFinishedAt() != null ? record.getFinishedAt() : Instant.now();
        double elapsed = Duration.between(record.getStartedAt(), end).toMillis() / 1000.0;
        int actualSaved=checkpointService.getExistingSavedCount(record.getRunId());
        return new ExperimentRunProgressResponse(record.getRunId(), record.getStatus(), record.getTotalItems(),
                actualSaved, actualSaved, record.getCurrentDatasetItemId(),
                "PAUSED_RETRYABLE".equals(record.getStatus()) ? "Execucao interrompida" : record.getStatus(),
                record.getErrorMessage(), record.getStartedAt(), record.getFinishedAt(), elapsed, null,
                record.getDatasetName(), record.getTask(), record.getContextType(), record.getModelName(), record.getModelKey());
    }

    private ProgressState requiredState(String runId) {
        ProgressState state = states.get(runId);
        if (state == null) {
            throw new IllegalArgumentException("Run not found: " + runId);
        }
        return state;
    }

    private static final class ProgressState {
        private volatile String runId;
        private volatile String status;
        private volatile int totalItems;
        private volatile int processedItems;
        private volatile int savedItems;
        private volatile String currentDatasetItemId;
        private volatile String currentStep;
        private volatile String errorMessage;
        private volatile Instant startedAt;
        private volatile Instant finishedAt;
        private volatile String datasetName;
        private Integer task;
        private Integer contextType;
        private volatile String modelName;
        private volatile String modelKey;
    }
}
