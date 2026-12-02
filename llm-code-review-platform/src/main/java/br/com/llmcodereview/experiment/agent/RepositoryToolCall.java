package br.com.llmcodereview.experiment.agent;

import java.time.Instant;

public record RepositoryToolCall(
        String toolName,
        String input,
        String outputPreview,
        int outputChars,
        String outputSha256,
        long durationMillis,
        Instant calledAt,
        String toolSchema,
        String callPhase
) {
    public RepositoryToolCall withSchema(String schema) {
        return new RepositoryToolCall(toolName, input, outputPreview, outputChars,
                outputSha256, durationMillis, calledAt, schema, callPhase);
    }
}
