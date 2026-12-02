package br.com.llmcodereview.experiment.agent;
import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import br.com.llmcodereview.experiment.dto.response.*;
import br.com.llmcodereview.experiment.repository.*;
import br.com.llmcodereview.experiment.service.*;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.output.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.web.client.RestClient;
import java.nio.file.*;
import java.time.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles({"test","official"})
class OfficialExecutionSmokeTest {
 @LocalServerPort int port;
 @MockitoSpyBean AgenticExperimentRunService service;
 @MockitoSpyBean RepositoryContextService contexts;
 @Autowired ExperimentRunResultRepository results;
 @Autowired ExperimentModelInvocationRepository calls;
 @Autowired ExperimentMetricsService metrics;
 @Autowired org.springframework.core.env.Environment environment;
 @TempDir Path dir;
 private RunExperimentRequest request(String resume) {
  return new RunExperimentRequest(1,1,"deepseek","smoke-fixture","key",dir.toString(),2,0.0,0,"OPERATIONAL-SMOKE","",resume,false);
 }
 @Test void officialProfileHttpPauseAndResumeKeepsSavedItemAndOriginalResponse() throws Exception {
  assertEquals("false",environment.getProperty("spring.devtools.restart.enabled"));
  for(int id=1;id<=2;id++) Files.writeString(dir.resolve(id+".json"),
    "{\"id\":"+id+",\"full_name\":\"fixture/repo\",\"lang\":\"java\",\"diff_hunk\":\"authorized change\",\"merged\":false}");
  doReturn(new RepositoryContext("fixture/repo","fixture.md","fixture.md",true,"# Safety\nPreserve errors.",25,"hash"))
    .when(contexts).findContext("fixture/repo");
  var model=mock(ChatLanguageModel.class);var reviewed=new AtomicInteger();
  when(model.generate(anyList())).thenReturn(new Response<>(AiMessage.from("{\"needs_additional_context\":false,\"context_question\":\"\",\"requested_context_type\":\"none\"}"),new TokenUsage(10,2),null));
  when(model.generate(anyList(),anyList())).thenAnswer(invocation->{
    if(reviewed.incrementAndGet()==2) throw new IllegalStateException("simulated interruption");
    return new Response<>(AiMessage.from("Explanation before JSON.\n{\"is_merged\":false,\"reason\":\"fixture\"}"),new TokenUsage(10,3),null);
  });doReturn(model).when(service).buildChatModel(any(),anyDouble());
  var api=RestClient.create("http://127.0.0.1:"+port+"/api/experiments/context-crbench");
  String run=api.post().uri("/run-async-agentic").body(request(null)).retrieve().body(AsyncRunExperimentResponse.class).runId();
  await(api,run,"PAUSED_RETRYABLE");
  var saved=results.findByRunId(run);assertEquals(1,saved.size());assertEquals("1",saved.get(0).getDatasetItemId());
  assertEquals("EXTRACTED_OBJECT",saved.get(0).getResponseExtractionMethod());
  assertTrue(saved.get(0).getResponseText().startsWith("Explanation"));
  assertEquals(1,metrics.calculateMetrics(1,run).get(0).parsedItems());
  int firstCalls=(int)calls.findByRunIdOrderByIdAsc(run).stream().filter(c->c.datasetItemId.equals("1")).count();
  api.post().uri("/run-async-agentic").body(request(run)).retrieve().toBodilessEntity();
  await(api,run,"COMPLETED");
  assertEquals(2,results.findByRunId(run).size());
  assertEquals(2,results.findByRunId(run).stream().map(r->r.getDatasetItemId()).distinct().count());
  assertEquals(firstCalls,calls.findByRunIdOrderByIdAsc(run).stream().filter(c->c.datasetItemId.equals("1")).count());
  assertEquals(1,calls.findByRunIdOrderByIdAsc(run).stream().filter(c->c.errorMessage!=null).count());
  assertEquals(2,metrics.calculateMetrics(1,run).get(0).parsedItems());
 }
 private void await(RestClient api,String run,String expected) throws Exception {
  Instant deadline=Instant.now().plusSeconds(10);
  while(Instant.now().isBefore(deadline)) {
   var progress=api.get().uri("/progress/"+run).retrieve().body(ExperimentRunProgressResponse.class);
   if(expected.equals(progress.status())) return;
   Thread.sleep(20);
  }
  fail("Expected state "+expected);
 }
}
