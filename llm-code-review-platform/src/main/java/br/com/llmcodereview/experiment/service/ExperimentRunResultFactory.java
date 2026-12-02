package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.domain.ExperimentRunResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.file.Path;

@Service
@RequiredArgsConstructor
public class ExperimentRunResultFactory {


    private final ObjectMapper objectMapper;

    public ExperimentRunResult create(
            String runId,
            String datasetName,
            JsonNode datasetItem,
            Path sourceDatasetFile,
            Integer task,
            Integer contextType,
            String backend,
            String modelName,
            String modelKey,
            Double temperature,
            Integer numCtx,
            String systemPrompt,
            String userPrompt,
            String responseText,
            Double latencySeconds
    ) {
        if (task == 2) Task2EvaluationPolicy.validateItem(datasetItem, sourceDatasetFile);
        if (task == 3) Task3EvaluationPolicy.validateItem(datasetItem, sourceDatasetFile);
        var parsedResponse = new ExperimentResponseParser(objectMapper).parse(responseText, task);
        JsonNode groundTruthNode = groundTruthNode(datasetItem, task);

        var result = new ExperimentRunResult(
                runId,
                datasetName,
                requiredText(datasetItem, "id"),
                requiredText(datasetItem, "full_name"),
                requiredText(datasetItem, "lang"),
                sourceDatasetFile.toAbsolutePath().normalize().toString(),
                toJsonString(datasetItem),
                task,
                contextType,
                backend,
                modelName,
                modelKey,
                temperature,
                numCtx,
                systemPrompt,
                userPrompt,
                responseText,
                toJsonString(groundTruthNode),
                groundTruthCount(groundTruthNode, task),
                extractTextField(parsedResponse.json(), "reason"),
                extractTextField(parsedResponse.json(), "context_analysis"),
                extractJsonField(parsedResponse.json(), "lines"),
                extractTextField(parsedResponse.json(), "comment"),
                parsedResponse.valid(),
                parsedResponse.error(),
                latencySeconds
        );
        result.recordParsing(ExperimentResponseParser.VERSION, parsedResponse.method(), parsedResponse.normalized());
        if (task == 2) result.recordEvaluationProtocol(Task2EvaluationPolicy.VERSION);
        if (task == 3) result.recordEvaluationProtocol(Task3EvaluationPolicy.VERSION);
        return result;
    }

    private JsonNode groundTruthNode(JsonNode datasetItem, int task) {
        return switch (task) {
            case 1 -> datasetItem.get("merged");
            case 2 -> datasetItem.get("comment_lines");
            case 3 -> datasetItem.get("review_comment");
            default -> throw new IllegalArgumentException("Unsupported task: " + task);
        };
    }

    private int groundTruthCount(JsonNode groundTruthNode, int task) {
        if (groundTruthNode == null || groundTruthNode.isNull()) {
            return 0;
        }
        if (task == 1) {
            return 1;
        }
        if (groundTruthNode.isTextual()) {
            return 1;
        }
        if (!groundTruthNode.isArray()) {
            return 0;
        }
        int count = 0;
        for (JsonNode node : groundTruthNode) {
            if (node != null && !node.isNull()) {
                count++;
            }
        }
        return count;
    }

    private String extractTextField(JsonNode json, String fieldName) {
        if (json == null || json.isNull()) {
            return null;
        }
        if (json.isTextual() && "comment".equals(fieldName)) {
            return json.asText();
        }
        JsonNode field = json.get(fieldName);
        return field != null && field.isTextual() ? field.asText() : null;
    }

    private String extractJsonField(JsonNode json, String fieldName) {
        if (json == null || json.isNull()) {
            return null;
        }
        JsonNode field = json.get(fieldName);
        return field == null || field.isNull() ? null : toJsonString(field);
    }

    private String requiredText(JsonNode data, String fieldName) {
        JsonNode value = data.get(fieldName);
        if (value == null || value.isNull()) {
            throw new IllegalArgumentException("Missing required dataset field: " + fieldName);
        }
        return value.asText();
    }

    private String toJsonString(JsonNode node) {
        if (node == null || node.isNull()) {
            return "null";
        }
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Could not serialize JSON node", ex);
        }
    }

}
