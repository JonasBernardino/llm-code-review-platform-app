package br.com.llmcodereview.experiment.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecifications;
import dev.langchain4j.data.message.*;
import dev.langchain4j.model.chat.ChatLanguageModel;
import java.util.*;

/** Bounded tool loop with an explicit final, tool-free decision call. */
final class AgentReviewRunner {
    static final int MAX_TOOL_ROUNDS = 3;
    private final ObjectMapper mapper;
    AgentReviewRunner(ObjectMapper mapper) { this.mapper=mapper; }

    String review(ChatLanguageModel model, RepositoryTools tools, String system, String user) {
        return run(model,tools,system+"\n"+AgentReviewInstructions.TEXT,user);
    }

    String verify(ChatLanguageModel model,RepositoryTools tools,String system,String user,String initial) {
        var method=AiMergeDecisionVerifier.class.getDeclaredMethods()[0];
        var annotation=method.getAnnotation(dev.langchain4j.service.SystemMessage.class);
        String renderedSystem=String.join(annotation.delimiter(),annotation.value()).replace("{{sysPrompt}}",system);
        var userAnnotation=method.getAnnotation(dev.langchain4j.service.UserMessage.class);
        String renderedUser=String.join(userAnnotation.delimiter(),userAnnotation.value())
                .replace("{{initialDecision}}",initial).replace("{{userPrompt}}",user);
        return run(model,tools,renderedSystem,renderedUser);
    }

    private String run(ChatLanguageModel model,RepositoryTools tools,String system,String user) {
        List<ChatMessage> history=new ArrayList<>();
        history.add(SystemMessage.from(system));
        history.add(UserMessage.from(user));
        var specs=ToolSpecifications.toolSpecificationsFrom(tools);
        for(int round=0;round<MAX_TOOL_ROUNDS;round++) {
            AiMessage response=model.generate(List.copyOf(history),specs).content();
            if(!response.hasToolExecutionRequests()) return response.text();
            history.add(response);
            for(ToolExecutionRequest call:response.toolExecutionRequests()) {
                history.add(ToolExecutionResultMessage.from(call, execute(tools,call)));
            }
        }
        history.add(UserMessage.from("Tool rounds exhausted. Return the task's final JSON using existing evidence. Report unresolved questions honestly."));
        AiMessage response=model.generate(List.copyOf(history)).content();
        if(response.hasToolExecutionRequests()) throw new IllegalStateException("Model requested tools on the final tool-free turn");
        return response.text();
    }

    private String execute(RepositoryTools tools, ToolExecutionRequest call) {
        try {
            var args=mapper.readTree(call.arguments()==null?"{}":call.arguments());
            if(!args.isObject()) return "INVALID_ARGUMENTS: expected an object; use the declared schema.";
            return switch(call.name()) {
                case "readRepositoryGuidelines" -> tools.readRepositoryGuidelines();
                case "prepareRepositoryReviewBrief" -> tools.prepareRepositoryReviewBrief(required(args,"focus"));
                case "searchRepositoryGuidelines" -> tools.searchRepositoryGuidelines(required(args,"keyword"));
                default -> "UNKNOWN_TOOL: only the frozen repository document is accessible.";
            };
        } catch(Exception ex) { return "INVALID_ARGUMENTS: provide a nonblank string using the declared schema."; }
    }

    private String required(com.fasterxml.jackson.databind.JsonNode args,String key) {
        var value=args.get(key);
        if(value==null || !value.isTextual() || value.asText().isBlank()) throw new IllegalArgumentException(key);
        return value.asText();
    }
}
