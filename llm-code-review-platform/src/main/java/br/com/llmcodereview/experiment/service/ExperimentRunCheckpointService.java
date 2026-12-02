package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.domain.ExperimentRunRecord;
import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import br.com.llmcodereview.experiment.repository.ExperimentRunRecordRepository;
import br.com.llmcodereview.experiment.repository.ExperimentRunResultRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExperimentRunCheckpointService {
    private final ExperimentRunRecordRepository repository;
    private final ExperimentRunResultRepository resultRepository;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;

    public ExperimentRunCheckpointService(ExperimentRunRecordRepository repository, ExperimentRunResultRepository resultRepository, com.fasterxml.jackson.databind.ObjectMapper mapper) {
        this.mapper = mapper;
        this.repository = repository;
        this.resultRepository = resultRepository;
    }

    public int getExistingSavedCount(String runId) { return Math.toIntExact(resultRepository.countByRunId(runId)); }

    @Transactional
    public ExperimentRunRecord startOrResume(String runId, RunExperimentRequest request, String datasetName,
                                              int totalItems, String definitionJson, String definitionHash) {
        var existing=repository.findById(runId);
        if (request.resumeRunId()!=null && !request.resumeRunId().isBlank() && existing.isEmpty())
            throw new IllegalArgumentException("Run not found");
        var record=existing.orElseGet(() -> new ExperimentRunRecord(runId,datasetName,request.task(),
                request.contextType(),request.modelName(),request.modelKey(),totalItems));
        if ("COMPLETED".equals(record.getStatus())) throw new IllegalStateException("Run already completed: "+runId);
        if (existing.isPresent() && (!ExperimentResponseParser.VERSION.equals(record.getResponseParserVersion())
                || !java.util.Objects.equals(definitionHash,record.getRunDefinitionSha256())))
            throw new IllegalArgumentException("Historical or changed run definition: start a new Run ID for this version");
        record.freezeDefinition(definitionJson,definitionHash);
        try {
            var original=mapper.valueToTree(request);
            ((com.fasterxml.jackson.databind.node.ObjectNode)original).remove("resumeRunId");
            record.freezeRequest(mapper.writeValueAsString(original));
        } catch(com.fasterxml.jackson.core.JsonProcessingException ex) { throw new IllegalStateException(ex); }
        record.resume(totalItems);
        record.reconcileSaved(getExistingSavedCount(runId));
        return repository.save(record);
    }

    @Transactional
    public void reconcileSaved(String runId) {
        repository.findById(runId).ifPresent(record -> {
            record.reconcileSaved(getExistingSavedCount(runId)); repository.save(record);
        });
    }
    @Transactional
    public void recoverInterrupted(String runId) {
        repository.findById(runId).filter(r -> "RUNNING".equals(r.getStatus())).ifPresent(record -> {
            int count=getExistingSavedCount(runId);
            if (count>=record.getTotalItems()) {record.reconcileSaved(count);record.complete();}
            else record.interruptAfterRestart(count);
            repository.save(record);
        });
    }

    @Transactional
    public void markSaved(String runId, String datasetItemId) {
        repository.findById(runId).ifPresent(record -> { record.markSaved(datasetItemId); record.reconcileSaved(getExistingSavedCount(runId)); repository.save(record); });
    }

    @Transactional
    public void pause(String runId, String datasetItemId, Exception exception) {
        repository.findById(runId).ifPresent(record -> { record.reconcileSaved(getExistingSavedCount(runId)); record.pause(datasetItemId, exception); repository.save(record); });
    }

    @Transactional
    public void complete(String runId) {
        repository.findById(runId).ifPresent(record -> { record.complete(); repository.save(record); });
    }

    public ExperimentRunRecord get(String runId) {
        return repository.findById(runId).orElseThrow(() -> new IllegalArgumentException("Run not found: " + runId));
    }
}
