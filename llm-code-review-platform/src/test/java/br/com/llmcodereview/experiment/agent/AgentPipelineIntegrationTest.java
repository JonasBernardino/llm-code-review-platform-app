package br.com.llmcodereview.experiment.agent;

import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import br.com.llmcodereview.experiment.repository.*;
import br.com.llmcodereview.experiment.service.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
class AgentPipelineIntegrationTest {
    @MockitoSpyBean AgenticExperimentRunService service;
    @MockitoSpyBean RepositoryContextService contextService;
    @MockitoSpyBean ExperimentToolCallTraceRepository tools;
    @Autowired ExperimentRunResultRepository results;
    @Autowired ExperimentModelInvocationRepository calls;
    @Autowired ExperimentRunRecordRepository checkpoints;
    @Autowired ObjectMapper mapper;
    @Autowired br.com.llmcodereview.experiment.controller.AgentAuditController audit;
    @TempDir Path dir;

    private RunExperimentRequest request(int task,int ck,String resume) {
        return new RunExperimentRequest(task,ck,"deepseek","fake","fake-key",dir.toString(),1,0.0,0,"fixture","",resume,false);
    }
    private void fixture() throws Exception {
        Files.writeString(dir.resolve("1.json"),"""
            {"id":1,"full_name":"fixture/repo","lang":"java","diff_hunk":"stream change",
             "diff_hunk_head":"header","diff_hunk_content_with_line_number":"[][1] stream change",
             "all_line_number":["[][1]"],"comment_lines":["[][1]"],"merged":false,
             "issue_title":"SECRET_ISSUE","issue_body":"issue description",
             "pr_title":"SECRET_PR","pr_body":"pr description",
             "snippet_before":"SECRET_BEFORE","snippet_after":"SECRET_AFTER",
             "review_comment":["SECRET_REVIEW"],"pr_comment":["SECRET_COMMENT"],"content_after":"SECRET_FILE"}
            """);
        doReturn(new RepositoryContext("fixture/repo","fixture_repo.md","fixture_repo.md",true,
                "# Streams\nPreserve stream errors.",40,"fixture-hash")).when(contextService).findContext("fixture/repo");
    }
    private ChatLanguageModel model(int task) {
        var model=mock(ChatLanguageModel.class);
        when(model.generate(anyList())).thenReturn(new Response<>(AiMessage.from("{\"needs_additional_context\":false,\"context_question\":\"\",\"requested_context_type\":\"none\"}"),new TokenUsage(10,5),null));
        String response=task==1?"{\"is_merged\":true,\"reason\":\"fixture\"}":task==2?"{\"lines\":[],\"reason\":\"fixture\"}":"{\"comment\":\"fixture\"}";
        when(model.generate(anyList(),anyList())).thenReturn(new Response<>(AiMessage.from(response),new TokenUsage(10,5),null));
        doReturn(model).when(service).buildChatModel(any(),anyDouble());
        return model;
    }

    @Test void all24TaskContextCombinationsKeepSourcesAndPrefetchDespiteFalsePlanner() throws Exception {
        fixture();
        for(int task=1;task<=3;task++) for(int ck=1;ck<=8;ck++) {
            var model=model(task);
            String run=service.run(request(task,ck,null)).runId();
            if (task == 2) {
                assertEquals(Task2EvaluationPolicy.VERSION, results.findByRunId(run).get(0).getEvaluationProtocol());
                assertTrue(checkpoints.findById(run).orElseThrow().getAgentManifestJson().contains(Task2EvaluationPolicy.VERSION));
            }
            if (task == 3) {
                assertEquals(Task3EvaluationPolicy.VERSION, results.findByRunId(run).get(0).getEvaluationProtocol());
                assertTrue(checkpoints.findById(run).orElseThrow().getAgentManifestJson().contains(Task3EvaluationPolicy.VERSION));
            }
            var invocations=calls.findByRunIdOrderByIdAsc(run);
            assertEquals(2,invocations.size());
            assertEquals("CONTEXT_PLANNING",invocations.get(0).callPhase);
            assertTrue(invocations.get(1).toolsJson.contains("searchRepositoryGuidelines"));
            for(var invocation:invocations) {
                String input=invocation.messagesJson;
                assertEquals(ck==2||ck==4||ck==8,input.contains("SECRET_ISSUE"));
                assertEquals(ck==3||ck==4||ck==8,input.contains("SECRET_PR"));
                assertEquals(ck==5||ck==7||ck==8,input.contains("SECRET_BEFORE"));
                assertEquals(ck==6||ck==7||ck==8,input.contains("SECRET_AFTER"));
                assertFalse(input.contains("SECRET_REVIEW"));assertFalse(input.contains("SECRET_COMMENT"));assertFalse(input.contains("SECRET_FILE"));
                assertFalse(invocation.verifierEnabled);
            }
            var traces=tools.findAll().stream().filter(t->run.equals(t.getRunId())).toList();
            assertEquals(1,traces.size());assertEquals("SERVICE_PREFETCH",traces.get(0).getCallOrigin());
            assertNotNull(checkpoints.findById(run).orElseThrow().getAgentManifestSha256());
            assertEquals(checkpoints.findById(run).orElseThrow().getAgentManifestSha256(),audit.manifest(run).fingerprint());
            assertEquals(30,audit.costs(run).stream().mapToLong(c->c.tokens()==null?0:c.tokens()).sum());
            verify(model,times(1)).generate(anyList(),anyList());
        }
    }

    @Test void itemAndTracesRollbackTogetherAndResumeRejectsChangedInputs() throws Exception {
        fixture();model(1);
        doThrow(new IllegalStateException("trace persistence failure")).when(tools).saveAll(any());
        assertThrows(IllegalStateException.class,()->service.run(request(1,8,null)));
        var checkpoint=checkpoints.findAll().stream().filter(c->c.getStatus().equals("PAUSED_RETRYABLE") && c.getModelName().equals("fake")).findFirst().orElseThrow();
        assertTrue(results.findByRunId(checkpoint.getRunId()).isEmpty());
        assertEquals(2,calls.findByRunIdOrderByIdAsc(checkpoint.getRunId()).size());
        Files.writeString(dir.resolve("1.json"),Files.readString(dir.resolve("1.json")).replace("stream change","changed fixture"));
        assertThrows(IllegalArgumentException.class,()->service.run(request(1,8,checkpoint.getRunId())));
    }

    @Test void invalidPlannerStillPrefetchesAndCorpusCannotChangeMidItem() throws Exception {
        fixture();var model=model(1);
        when(model.generate(anyList())).thenAnswer(invocation->{
            doReturn(new RepositoryContext("fixture/repo","fixture_repo.md","fixture_repo.md",true,"# Streams\nCHANGED_RULE",23,"other-hash"))
                    .when(contextService).findContext("fixture/repo");
            return Response.from(AiMessage.from("not JSON"));
        });
        String run=service.run(request(1,1,null)).runId();
        var trace=tools.findAll().stream().filter(t->run.equals(t.getRunId())).findFirst().orElseThrow();
        assertTrue(trace.getOutputPreview().contains("Preserve stream errors"));
        assertFalse(trace.getOutputPreview().contains("CHANGED_RULE"));
        verify(contextService,times(1)).findContext("fixture/repo");
        assertEquals(1,audit.costs(run).stream().mapToLong(c->c.missingTokens()).sum());
    }

    @Test void optionalVerifierMustPassActualSourceValidationInProductionPath() throws Exception {
        fixture();
        for(boolean validQuote:new boolean[]{false,true}) {
            var model=model(1);
            String quote=validQuote?"stream change":"unseenCall()";
            String verification="{\"is_merged\":false,\"has_blocker\":true,\"blocker_confidence\":\"high\",\"reason\":\"fixture\","
                    +"\"evidence_basis\":\"fixture\",\"failure_input\":\"fixture state\",\"observed_behavior\":\"fixture outcome\","
                    +"\"expected_behavior\":\"fixture requirement\",\"evidence_citations\":[{\"source\":\"diff\",\"quote\":\""+quote+"\"}]}";
            when(model.generate(anyList(),anyList())).thenReturn(Response.from(AiMessage.from("{\"is_merged\":true}")))
                    .thenReturn(Response.from(AiMessage.from(verification)));
            var req=request(1,8,null);
            req=new RunExperimentRequest(req.task(),req.contextType(),req.provider(),req.modelName(),req.modelKey(),req.finalJsonDir(),req.limit(),req.temperature(),req.numCtx(),req.datasetName(),req.repoContextMode(),null,true);
            String run=service.run(req).runId();
            assertEquals(!validQuote,mapper.readTree(results.findByRunId(run).get(0).getResponseText()).path("is_merged").asBoolean());
            assertEquals(1,calls.findByRunIdOrderByIdAsc(run).stream().filter(c->c.callPhase.equals("VERIFICATION")).count());
        }
    }

    @Test void auditedPlannerProviderFailureDoesNotDisableReviewTools() throws Exception {
        fixture();var model=model(1);
        when(model.generate(anyList())).thenThrow(new IllegalStateException("simulated provider failure"));
        String run=service.run(request(1,1,null)).runId();
        assertEquals("COMPLETED",checkpoints.findById(run).orElseThrow().getStatus());
        assertEquals(1,calls.findByRunIdOrderByIdAsc(run).stream().filter(c->c.errorMessage!=null).count());
        verify(model).generate(anyList(),argThat((java.util.List<dev.langchain4j.agent.tool.ToolSpecification> specs)->specs.size()==3));
    }
}
