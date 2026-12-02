package br.com.llmcodereview.experiment.agent;

import dev.langchain4j.agent.tool.Tool;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

public class RepositoryTools {
    public static final int MAX_CALLS = 8;
    public static final int MAX_RETRIEVED_CHARS = 24000;
    private static final int OUTPUT_PREVIEW_LIMIT = 2000;
    private final String repoContext;
    private final RepositoryGuidelineIndex index;
    private final List<RepositoryToolCall> toolCalls = new ArrayList<>();
    private final Map<String,String> returnedSources = new LinkedHashMap<>();
    private final Map<String,String> cache = new LinkedHashMap<>();
    private int retrievedChars;
    private String phase = "CONTEXT_RETRIEVAL";
    public void beginPhase(String phase) { this.phase = phase; }
    public Map<String,String> returnedSources() { return Map.copyOf(returnedSources); }
    public RepositoryTools(String repoContext) {
        this.repoContext = repoContext == null ? "" : repoContext;
        this.index = new RepositoryGuidelineIndex(this.repoContext);
    }

    @Tool("Read the frozen repository document. Large documents return a technical overview, not the directory tree. Only this document is accessible; no files, symbols, links or historical approvals can be fetched.")
    public String readRepositoryGuidelines() {
        return trace("readRepositoryGuidelines", null, () -> {
            if (repoContext.length() <= 8000) return repoContext;
            return index.retrieve("architecture safety compatibility testing error handling performance configuration", 7000)
                    + "\n[Document exceeds reading limit. Search for a specific rule.]";
        });
    }

    @Tool("Prepare literal guideline sections for the review focus. Only the frozen document is available. NO_MATCH leaves uncertainty unresolved and is never a reason to approve or reject.")
    public String prepareRepositoryReviewBrief(String focus) {
        return trace("prepareRepositoryReviewBrief", focus, () -> index.retrieve(focus, 4500));
    }

    @Tool("Search literal guideline sections for a concrete rule or configuration. Returns surrounding context and source headings. Cannot resolve source symbols, callers, tests or PR approval status.")
    public String searchRepositoryGuidelines(String keyword) {
        return trace("searchRepositoryGuidelines", keyword, () -> index.retrieve(keyword, 6000));
    }

    public List<RepositoryToolCall> toolCalls() {
        return List.copyOf(toolCalls);
    }

    public void attachSchemas(java.util.Map<String, String> schemas) {
        if (schemas == null || schemas.isEmpty()) return;
        for (int i = 0; i < toolCalls.size(); i++) {
            RepositoryToolCall call = toolCalls.get(i);
            toolCalls.set(i, call.withSchema(schemas.get(call.toolName())));
        }
    }

    private String trace(String toolName, String input, ToolOperation operation) {
        Instant calledAt = Instant.now();
        String key = toolName + "\n" + (input == null ? "" : input.strip());
        String output;
        if (toolCalls.size() >= MAX_CALLS || retrievedChars >= MAX_RETRIEVED_CHARS) {
            output = "BUDGET_EXHAUSTED: use the already supplied evidence; unresolved questions are not defects.";
        } else {
            output = cache.computeIfAbsent(key, ignored -> operation.run());
            int remaining = MAX_RETRIEVED_CHARS - retrievedChars;
            if (output.length() > remaining) output = output.substring(0, remaining);
            retrievedChars += output.length();
        }
        String source = "repository_" + (toolCalls.size() + 1);
        returnedSources.put(source, output);
        output = "[Evidence source: " + source + "]\n" + output;
        long durationMillis = Duration.between(calledAt, Instant.now()).toMillis();
        toolCalls.add(new RepositoryToolCall(
                toolName,
                input,
                preview(output),
                output.length(),
                sha256(output),
                durationMillis,
                calledAt,
                null,
                phase
        ));
        return output;
    }

    private String preview(String output) {
        if (output.length() <= OUTPUT_PREVIEW_LIMIT) {
            return output;
        }
        return output.substring(0, OUTPUT_PREVIEW_LIMIT);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    @FunctionalInterface
    private interface ToolOperation {
        String run();
    }

}
