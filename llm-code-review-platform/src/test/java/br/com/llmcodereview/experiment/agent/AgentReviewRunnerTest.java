package br.com.llmcodereview.experiment.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.*;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AgentReviewRunnerTest {
    @Test void toolsRemainAvailableAfterNoMatchAndExecutionIdsArePreserved() {
        var model=mock(ChatLanguageModel.class);
        var call=ToolExecutionRequest.builder().id("query-1").name("searchRepositoryGuidelines").arguments("{\"keyword\":\"stream\"}").build();
        when(model.generate(anyList(),anyList())).thenReturn(Response.from(AiMessage.from(call)))
                .thenReturn(Response.from(AiMessage.from("{\"is_merged\":true}")));
        var tools=new RepositoryTools("# Streams\nHandle stream errors.");
        tools.prepareRepositoryReviewBrief("unrelatedXYZ");tools.beginPhase("REVIEW");
        String result=new AgentReviewRunner(new ObjectMapper()).review(model,tools,"task","diff");
        assertTrue(result.contains("true"));
        assertEquals(2,tools.toolCalls().size());
        ArgumentCaptor<List<ChatMessage>> history=ArgumentCaptor.forClass(List.class);
        verify(model,times(2)).generate(history.capture(),argThat((List<dev.langchain4j.agent.tool.ToolSpecification> specs)->specs.size()==3));
        assertTrue(history.getAllValues().get(1).stream().anyMatch(m->m instanceof ToolExecutionResultMessage && m.toString().contains("query-1")));
    }

    @Test void repeatedToolRequestsEndInOneToolFreeDecisionCall() {
        var model=mock(ChatLanguageModel.class);
        var call=ToolExecutionRequest.builder().id("x").name("readRepositoryGuidelines").arguments("{}").build();
        when(model.generate(anyList(),anyList())).thenReturn(Response.from(AiMessage.from(call)));
        when(model.generate(anyList())).thenReturn(Response.from(AiMessage.from("{\"is_merged\":false}")));
        assertTrue(new AgentReviewRunner(new ObjectMapper()).review(model,new RepositoryTools("rules"),"task","diff").contains("false"));
        verify(model,times(AgentReviewRunner.MAX_TOOL_ROUNDS)).generate(anyList(),anyList());
        verify(model,times(1)).generate(anyList());
    }

    @Test void unknownToolsNeverReadExternalFiles() {
        var model=mock(ChatLanguageModel.class);
        var call=ToolExecutionRequest.builder().id("x").name("readFile").arguments("{\"path\":\"private.txt\"}").build();
        when(model.generate(anyList(),anyList())).thenReturn(Response.from(AiMessage.from(call)))
                .thenAnswer(invocation->{
                    List<ChatMessage> messages=invocation.getArgument(0);
                    assertTrue(messages.toString().contains("UNKNOWN_TOOL"));
                    return Response.from(AiMessage.from("{\"is_merged\":false}"));
                });
        var tools=new RepositoryTools("rules");
        new AgentReviewRunner(new ObjectMapper()).review(model,tools,"task","diff");
        assertTrue(tools.toolCalls().isEmpty());
    }
}
