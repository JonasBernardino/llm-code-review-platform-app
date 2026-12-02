package br.com.llmcodereview.experiment.service;
import br.com.llmcodereview.experiment.domain.*;
import br.com.llmcodereview.experiment.repository.*;
import br.com.llmcodereview.experiment.controller.RunUsageController;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class RunUsageServiceTest {
  private final ExperimentModelInvocationRepository calls=mock(ExperimentModelInvocationRepository.class);
  private final ExperimentModelCallTraceRepository phases=mock(ExperimentModelCallTraceRepository.class);
  private final ExperimentRunRecordRepository checkpoints=mock(ExperimentRunRecordRepository.class);
  private final ExperimentRunResultRepository results=mock(ExperimentRunResultRepository.class);
  private final RunUsageService service=new RunUsageService(calls,phases,checkpoints,results);
  private ExperimentModelInvocation call(String protocol,String phase,Long input,Long output,Long total,String error) {
    var c=new ExperimentModelInvocation();c.protocolVersion=protocol;c.callPhase=phase;c.inputTokensActual=input;
    c.outputTokensActual=output;c.totalTokensActual=total;c.errorMessage=error;c.latencyMillis=100L;return c;
  }
  @Test void sameDefinitionsForStaticAndAgentWithoutDoubleCounting() {
    for(var protocol:List.of("static-observability-v1","source-bound-retrieval-v2")) {
      when(calls.findByRunIdOrderByIdAsc(protocol)).thenReturn(List.of(call(protocol,"DECISION",10L,2L,12L,null),
        call(protocol,"DECISION",null,null,null,"HTTP failure"),call(protocol,"DECISION",0L,0L,0L,null)));
      var usage=service.get(protocol);
      assertEquals(protocol.startsWith("static")?"STATIC":"AGENT",usage.mode());
      assertEquals(12L,usage.totals().totalTokens());assertEquals(3,usage.totals().records());
      assertEquals(1,usage.totals().errorsRecorded());assertEquals(1,usage.totals().missingTotal());
      assertEquals(300,usage.totals().modelMillis());assertEquals(usage.totals(),usage.phases().get(0).usage());
      verify(phases,never()).findByRunIdOrderByIdAsc(protocol);
    }
  }
  @Test void legacyEstimatesAreExcludedAndNoUsageIsNull() {
    var now=Instant.now();
    var phase=new ExperimentModelCallTrace("old",null,"1",1,8,"ollama","model","STATIC","DECISION",1,
      4000,800,100,true,null,now,now);
    when(phases.findByRunIdOrderByIdAsc("old")).thenReturn(List.of(phase));
    var usage=service.get("old");assertEquals("LEGACY_PHASES",usage.recordSource());
    assertNull(usage.totals().totalTokens());assertNull(usage.totals().inputTokens());
    assertEquals(1,usage.totals().missingTotal());assertFalse(usage.attemptCoverageKnown());
    assertTrue(usage.notices().stream().anyMatch(n->n.contains("Estimativas")));
  }
  @Test void newCoverageAndWallStartAreExplicitAndCsvEscapesCells() {
    var checkpoint=mock(ExperimentRunRecord.class);
    when(checkpoints.findById("csv")).thenReturn(Optional.of(checkpoint));
    when(checkpoint.getObservationProtocol()).thenReturn("run-usage-v1");
    when(checkpoint.getObservationStartedAt()).thenReturn(Instant.parse("2026-10-18T10:00:00Z"));
    when(checkpoint.getFinishedAt()).thenReturn(Instant.parse("2026-10-18T10:00:02Z"));
    when(checkpoint.getStatus()).thenReturn("COMPLETED");when(checkpoint.getModelName()).thenReturn("=model,\"x\"");
    var usage=service.get("csv");assertTrue(usage.attemptCoverageKnown());assertEquals(2000L,usage.wallMillis());
    assertEquals("REQUEST_START_INCLUDES_PREPARATION",usage.wallTimeBasis());
    String csv=new String(new RunUsageController(service).csv("csv").getBody(),java.nio.charset.StandardCharsets.UTF_8);
    assertTrue(csv.contains("input_tokens,output_tokens,total_tokens"));assertTrue(csv.contains("\"'=model,\"\"x\"\"\""));
    assertTrue(csv.contains("\"ALL\""));
  }
  @Test void historicalResumeCannotRetroactivelyAcquireNewWallStart() {
    var checkpoint=new ExperimentRunRecord("legacy","fixture",1,8,"model","key",1);
    checkpoint.startObservation(Instant.now(),true);
    assertNull(checkpoint.getObservationStartedAt());assertNull(checkpoint.getObservationProtocol());
    var newRun=new ExperimentRunRecord("new","fixture",1,8,"model","key",1);
    var requestStart=Instant.now().minusSeconds(2);newRun.startObservation(requestStart,false);
    newRun.startObservation(Instant.now(),true);assertEquals(requestStart,newRun.getObservationStartedAt());
    assertEquals("run-usage-v1",newRun.getObservationProtocol());
  }
  @Test void unknownRunIsNotPresentedAsZeroCost() {
    assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.get("missing"));
  }
}
