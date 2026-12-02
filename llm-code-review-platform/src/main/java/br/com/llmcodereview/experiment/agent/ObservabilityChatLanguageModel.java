package br.com.llmcodereview.experiment.agent;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;

import java.util.List;
import java.util.ArrayList;
import java.util.stream.Collectors;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import java.time.Instant;
import java.time.Duration;
import java.util.function.Consumer;

/** Decorates a LangChain4j model and accumulates provider-reported token usage per phase. */
final class ObservabilityChatLanguageModel implements ChatLanguageModel {
    private final ChatLanguageModel delegate;
    private TokenUsage usage;
    private final List<String> invocations = new ArrayList<>();
    private final ObjectMapper serializer = new ObjectMapper()
            .setVisibility(PropertyAccessor.FIELD, JsonAutoDetect.Visibility.ANY);
    private Consumer<Invocation> listener = invocation -> {};
    private String phase = "UNSPECIFIED";
    private int sequence;
    private boolean lastInvocationRecorded;
    synchronized boolean lastInvocationRecorded() { return lastInvocationRecorded; }

    void onInvocation(Consumer<Invocation> listener) { this.listener = listener; }
    void beginPhase(String phase) { this.phase = phase; resetUsage(); }

    ObservabilityChatLanguageModel(ChatLanguageModel delegate) {
        this.delegate = delegate;
    }

    synchronized void resetUsage() {
        usage = null;
        invocations.clear();
    }

    synchronized TokenUsage usage() {
        return usage;
    }

    synchronized String actualPrompt() {
        return invocations.stream().collect(Collectors.joining("\n\n--- MODEL CALL ---\n\n"));
    }

    synchronized java.util.Map<String, String> toolSchemas() {
        java.util.Map<String, String> schemas = new java.util.LinkedHashMap<>();
        for (String invocation : invocations) {
            int marker = invocation.indexOf("\nTOOL SCHEMAS:\n");
            if (marker < 0) continue;
            String block = invocation.substring(marker + "\nTOOL SCHEMAS:\n".length());
            for (String line : block.split("\\n")) {
                int separator = line.indexOf(" => ");
                if (separator > 0) schemas.put(line.substring(0, separator), line.substring(separator + 4));
            }
        }
        return java.util.Map.copyOf(schemas);
    }

    @Override
    public synchronized Response<AiMessage> generate(List<ChatMessage> messages) {
        captureInvocation(messages, List.of());
        return invoke(messages, List.of(), () -> delegate.generate(messages));
    }

    @Override
    public synchronized Response<AiMessage> generate(List<ChatMessage> messages, List<ToolSpecification> tools) {
        captureInvocation(messages, tools);
        return invoke(messages, tools, () -> delegate.generate(messages, tools));
    }

    private Response<AiMessage> invoke(List<ChatMessage> messages, List<ToolSpecification> tools,
                                      java.util.function.Supplier<Response<AiMessage>> operation) {
        Instant started = Instant.now();
        lastInvocationRecorded = false;
        int number = ++sequence;
        String messagesJson = json(messages);
        String toolsJson = json(tools == null ? List.of() : tools);
        Response<AiMessage> result = null;
        RuntimeException failure = null;
        try { result = capture(operation.get()); return result; }
        catch (RuntimeException ex) { failure = ex; throw ex; }
        finally {
            Instant finished = Instant.now();
            Invocation invocation = new Invocation(phase, number, messagesJson, toolsJson,
                    result == null ? null : json(result), result == null ? null : result.tokenUsage(),
                    started, finished, Duration.between(started, finished).toMillis(),
                    failure == null ? null : failure.getClass().getSimpleName() + ": " + failure.getMessage());
            try { listener.accept(invocation); lastInvocationRecorded = true; }
            catch (RuntimeException persistenceError) {
                if (failure != null) failure.addSuppressed(persistenceError);
                else throw persistenceError;
            }
        }
    }

    private String json(Object value) {
        try { return serializer.writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalStateException("Cannot serialize model invocation", ex); }
    }

    record Invocation(String phase, int sequence, String messagesJson, String toolsJson,
                      String responseJson, TokenUsage usage, Instant startedAt, Instant finishedAt,
                      long latencyMillis, String errorMessage) {}

    private Response<AiMessage> capture(Response<AiMessage> response) {
        if (response != null && response.tokenUsage() != null) {
            usage = TokenUsage.sum(usage, response.tokenUsage());
        }
        return response;
    }

    private void captureInvocation(List<ChatMessage> messages, List<ToolSpecification> tools) {
        StringBuilder payload = new StringBuilder("ACTUAL CHAT MESSAGES:\n");
        messages.forEach(message -> payload.append(message).append('\n'));
        if (tools != null && !tools.isEmpty()) {
            payload.append("\nTOOL SCHEMAS:\n");
            tools.forEach(tool -> payload.append(tool.name()).append(" => ").append(tool).append('\n'));
        }
        invocations.add(payload.toString());
    }
}
