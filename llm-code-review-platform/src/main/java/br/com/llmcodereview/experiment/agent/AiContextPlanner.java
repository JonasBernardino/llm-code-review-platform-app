package br.com.llmcodereview.experiment.agent;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * Selects a focused question for mandatory pre-retrieval. It never gates reviewer tools.
 */
public interface AiContextPlanner {

    @SystemMessage("""
        You are the context-planning step of a senior code reviewer.
        First inspect the diff and the benchmark context that is available.
        Select the most relevant repository-level question for the mandatory initial retrieval.
        You do not control tool availability and must not reject or approve the merge.

        Return valid JSON only, with exactly this shape:
        {
          "needs_additional_context": true,
          "context_question": "a short focused query using concrete symbols and technical concerns from the authorized input",
          "requested_context_type": "repository_guideline"
        }

        Request additional context when there is a concrete uncertainty regarding:
        - Project-specific guidelines, coding standards, or architectural conventions;
        - Public API modification, deprecation, or binary/source compatibility rules;
        - Specific testing, error-handling, or security requirements documented in the repository.
        In these cases, set "needs_additional_context": true, specify "context_question", and set
        "requested_context_type": "repository_guideline".

        The retrieval capability exposes repository guidelines and documentation. It cannot resolve
        external symbols, find cross-repo callers, verify historical approvals, or run tests.
        Use only the supplied input. Do not invent hidden requirements or modern-version violations.
        For a self-contained hunk, focus on documented conventions relevant to the actual change.
        """)
    @UserMessage("""
        Available context inventory:
        {{contextManifest}}

        Review input:
        {{userPrompt}}
        """)
    String planContext(
            @V("contextManifest") String contextManifest,
            @V("userPrompt") String userPrompt
    );
}
