package br.com.llmcodereview.experiment.agent;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.data.message.*;
import dev.langchain4j.model.output.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ModelInvocationTest {
    @Test void recordsSuccessAndErrorWithIndependentUsage() throws Exception {
        ChatLanguageModel delegate=mock(ChatLanguageModel.class);
        var messages=List.<ChatMessage>of(UserMessage.from("authorized diff"));
        when(delegate.generate(messages)).thenReturn(new Response<>(AiMessage.from("{\"is_merged\":true}"),new TokenUsage(12,3),null))
                .thenThrow(new IllegalStateException("provider failure"));
        var model=new ObservabilityChatLanguageModel(delegate);
        var calls=new ArrayList<ObservabilityChatLanguageModel.Invocation>();
        model.onInvocation(calls::add);
        model.beginPhase("REVIEW"); model.generate(messages);
        assertEquals(15,calls.get(0).usage().totalTokenCount());
        assertTrue(calls.get(0).messagesJson().contains("authorized diff"));
        assertTrue(calls.get(0).responseJson().contains("is_merged"));
        model.beginPhase("VERIFICATION");
        assertThrows(IllegalStateException.class,()->model.generate(messages));
        assertEquals(2,calls.size());
        assertEquals("VERIFICATION",calls.get(1).phase());
        assertNull(calls.get(1).usage());
        assertTrue(calls.get(1).errorMessage().contains("provider failure"));
        openAiLunaToolRequestsSetReasoningEffortNoneAndMaxCompletionTokens();
    }

    private void openAiLunaToolRequestsSetReasoningEffortNoneAndMaxCompletionTokens() throws Exception {
        Class.forName(AgenticExperimentRunService.class.getName());
        var tool = dev.ai4j.openai4j.chat.Tool.from(dev.ai4j.openai4j.chat.Function.builder().name("readRepositoryGuidelines").build());
        var lunaWithTools = dev.ai4j.openai4j.chat.ChatCompletionRequest.builder()
                .model("gpt-5.6-luna")
                .maxCompletionTokens(2048)
                .tools(List.of(tool))
                .build();
        String jsonWithTools = dev.ai4j.openai4j.Json.toJson(lunaWithTools);
        assertTrue(jsonWithTools.contains("\"reasoning_effort\" : \"none\""));
        assertTrue(jsonWithTools.contains("\"max_completion_tokens\" : 2048"));
        assertFalse(jsonWithTools.contains("\"max_tokens\""));

        var gpt4oWithTools = dev.ai4j.openai4j.chat.ChatCompletionRequest.builder()
                .model("gpt-4o-mini")
                .maxCompletionTokens(2048)
                .tools(List.of(tool))
                .build();
        assertFalse(dev.ai4j.openai4j.Json.toJson(gpt4oWithTools).contains("reasoning_effort"));
    }
}
