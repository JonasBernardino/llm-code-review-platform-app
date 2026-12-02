package br.com.llmcodereview.experiment.service;
import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import br.com.llmcodereview.experiment.repository.*;
import br.com.llmcodereview.llm.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
@SpringBootTest
@ActiveProfiles("test")
class StaticUsageIntegrationTest {
 @Autowired ExperimentRunService service;
 @Autowired ExperimentModelInvocationRepository calls;
 @Autowired ExperimentRunResultRepository results;
 @Autowired RunUsageService usage;
 @MockitoBean LlmProviderSettingsResolver settings;
 @MockitoSpyBean RepositoryContextService contexts;
 @TempDir Path dir;
 @Test void staticAndStaticRepoPersistActualUsageAndFailedCallsWithoutChangingCk() throws Exception {
  Files.writeString(dir.resolve("1.json"),"""
   {"id":1,"full_name":"fixture/repo","lang":"java","diff_hunk":"authorized diff","diff_hunk_head":"header",
    "merged":false,"issue_title":"SECRET_ISSUE","pr_title":"SECRET_PR","snippet_before":"SECRET_BEFORE",
    "snippet_after":"SECRET_AFTER","review_comment":["SECRET_REVIEW"],
    "diff_hunk_content_with_line_number":"[][1] authorized diff",
    "comment_lines":["[][1]"],"all_line_number":["[][1]"]}
   """);
  doReturn(new RepositoryContext("fixture/repo","fixture_repo.md","fixture_repo.md",true,"SOURCE_RULE",11,"hash"))
    .when(contexts).findContext("fixture/repo");
  var body=new AtomicReference<String>();var reply=new AtomicReference<String>();
  reply.set("{\"choices\":[{\"message\":{\"content\":\"{\\\"is_merged\\\":true,\\\"reason\\\":\\\"fixture\\\"}\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":2,\"total_tokens\":12}}");
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/chat/completions",exchange->{
    body.set(new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
    byte[] response=reply.get().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,response.length);
    exchange.getResponseBody().write(response);exchange.close();
  });server.start();
  try {
   when(settings.resolve(LlmProvider.DEEPSEEK)).thenReturn(new LlmProviderSettingsResolver.ProviderSettings(
     LlmProvider.DEEPSEEK,"http://127.0.0.1:"+server.getAddress().getPort(),"test-key",10,0));
   for(String mode:new String[]{"","static"}) {
    var request=new RunExperimentRequest(1,1,"deepseek","fixture-static","key",dir.toString(),1,0.0,0,"fixture",mode,null,false);
    var run=service.run(request).runId();var stored=calls.findByRunIdOrderByIdAsc(run);
    assertEquals(1,stored.size());assertEquals(12L,stored.get(0).totalTokensActual);
    assertFalse(stored.get(0).messagesJson.contains("SECRET_"));assertFalse(stored.get(0).messagesJson.contains("test-key"));
    assertEquals(1,results.findByRunId(run).size());assertEquals(12L,usage.get(run).totals().totalTokens());
    assertTrue(usage.get(run).attemptCoverageKnown());assertEquals(1,usage.get(run).totals().records());
    assertEquals(mode.equals("static"),body.get().contains("SOURCE_RULE"));
   }
   reply.set("{\"choices\":[{\"message\":{\"content\":\"{\\\"lines\\\":[\\\"[][1]\\\"]}\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":2,\"total_tokens\":12}}");
   for(String mode:new String[]{"","static"}) {
    var request=new RunExperimentRequest(2,1,"deepseek","fixture-static","key",dir.toString(),1,0.0,0,"fixture",mode,null,false);
    var run=service.run(request).runId();
    assertEquals(Task2EvaluationPolicy.VERSION,results.findByRunId(run).get(0).getEvaluationProtocol());
    assertEquals(1,calls.findByRunIdOrderByIdAsc(run).size());
    assertFalse(body.get().contains("SECRET_"));
    assertEquals(mode.equals("static"),body.get().contains("SOURCE_RULE"));
   }
   reply.set("{\"choices\":[{\"message\":{\"content\":\"{\\\"comment\\\":\\\"fixture review\\\"}\"}}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":2,\"total_tokens\":12}}");
   for(String mode:new String[]{"","static"}) {
    var request=new RunExperimentRequest(3,1,"deepseek","fixture-static","key",dir.toString(),1,0.0,0,"fixture",mode,null,false);
    var run=service.run(request).runId();
    assertEquals(Task3EvaluationPolicy.VERSION,results.findByRunId(run).get(0).getEvaluationProtocol());
    assertEquals(1,calls.findByRunIdOrderByIdAsc(run).size());
    assertFalse(body.get().contains("SECRET_REVIEW"));
    assertEquals(mode.equals("static"),body.get().contains("SOURCE_RULE"));
   }
   reply.set("{\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":1,\"total_tokens\":8}}");
   assertThrows(IllegalStateException.class,()->service.run(new RunExperimentRequest(1,1,"deepseek","fixture-static","key",dir.toString(),1,0.0,0,"fixture","",null,false)));
   var error=calls.findAll().stream().filter(c->c.errorMessage!=null && "fixture-static".equals(c.modelName)).findFirst().orElseThrow();
   assertEquals(8L,error.totalTokensActual);assertTrue(results.findByRunId(error.runId).isEmpty());
   assertEquals(1,usage.get(error.runId).totals().errorsRecorded());
  } finally {server.stop(0);}
 }
}
