package br.com.llmcodereview.experiment.controller;

import br.com.llmcodereview.experiment.service.*;
import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/experiments/context-crbench/run-definition")
public class RunDefinitionController {
    private final ExperimentRunCheckpointService checkpoints;
    private final ObjectMapper mapper;
    public RunDefinitionController(ExperimentRunCheckpointService checkpoints,ObjectMapper mapper) {
        this.checkpoints=checkpoints;this.mapper=mapper;
    }
    public record Definition(String runId,String parserVersion,boolean resumeSupported,RunExperimentRequest request) { }
    @GetMapping("/{runId}") public Definition get(@PathVariable String runId) throws java.io.IOException {
        var record=checkpoints.get(runId);
        var request=record.getOriginalRequestJson()==null?null:
                mapper.readValue(record.getOriginalRequestJson(),RunExperimentRequest.class);
        String evaluationProtocol = record.getRunDefinitionJson() == null ? ""
                : mapper.readTree(record.getRunDefinitionJson()).path("evaluationProtocol").asText();
        boolean evaluationCompatible = request == null
                || (request.task() != 2 && request.task() != 3)
                || (request.task() == 2 && Task2EvaluationPolicy.VERSION.equals(evaluationProtocol))
                || (request.task() == 3 && Task3EvaluationPolicy.VERSION.equals(evaluationProtocol));
        return new Definition(runId,record.getResponseParserVersion(),
                request!=null && evaluationCompatible && ExperimentResponseParser.VERSION.equals(record.getResponseParserVersion()),request);
    }
}
