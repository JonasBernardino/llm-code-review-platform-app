package br.com.llmcodereview.llm;

/** Text plus provider-reported usage for one direct model call. */
public record LlmCallResult(String text, Long inputTokens, Long outputTokens, Long totalTokens) {
}
