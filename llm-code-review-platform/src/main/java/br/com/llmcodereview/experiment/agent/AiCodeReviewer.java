package br.com.llmcodereview.experiment.agent;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

public interface AiCodeReviewer {

    @SystemMessage("{{sysPrompt}}\n" + AgentReviewInstructions.TEXT)
    @UserMessage("{{userPrompt}}")
    String reviewCode(
        @V("sysPrompt") String sysPrompt,
        @V("userPrompt") String userPrompt
    );
}
