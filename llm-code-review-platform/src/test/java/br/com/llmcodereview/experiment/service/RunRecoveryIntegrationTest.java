package br.com.llmcodereview.experiment.service;
import br.com.llmcodereview.experiment.domain.*;
import br.com.llmcodereview.experiment.repository.*;
import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import javax.sql.DataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest
@ActiveProfiles("test")
class RunRecoveryIntegrationTest {
 @Autowired RunExecutionCoordinator locks;
 @Autowired InterruptedRunRecovery recovery;
 @Autowired ExperimentRunCheckpointService checkpoints;
 @Autowired ExperimentRunProgressTracker progress;
 @Autowired ExperimentRunRecordRepository records;
 @Autowired DataSource source;
 private RunExperimentRequest request(String resume) {
  return new RunExperimentRequest(1,1,"deepseek","fixture","key","fixture-path",2,0.0,0,"fixture","",resume,false);
 }
 @Test void restartRecoversOrphansButDoesNotInterruptAnotherLiveInstance() {
  String orphan=UUID.randomUUID().toString(),active=UUID.randomUUID().toString();
  records.save(new ExperimentRunRecord(orphan,"fixture",1,1,"fixture","key",2));
  records.save(new ExperimentRunRecord(active,"fixture",1,1,"fixture","key",2));
  var anotherInstance=new RunExecutionCoordinator(source);
  var lease=anotherInstance.tryAcquire(active).orElseThrow();
  try {
   recovery.recover();assertEquals("PAUSED_RETRYABLE",records.findById(orphan).orElseThrow().getStatus());
   assertEquals("RUNNING",records.findById(active).orElseThrow().getStatus());
   assertTrue(locks.tryAcquire(active).isEmpty());
   assertThrows(org.springframework.web.server.ResponseStatusException.class,()->locks.acquire(active));
  } finally {lease.close();}
  recovery.recover();assertEquals("PAUSED_RETRYABLE",records.findById(active).orElseThrow().getStatus());
 }
 @Test void duplicatedResumeCannotResetProgressAndDefinitionsMustMatch() {
  String run=UUID.randomUUID().toString();
  progress.startRun(run,request(null),"fixture",2,"{}","hash");
  try {
   assertThrows(org.springframework.web.server.ResponseStatusException.class,()->progress.startRun(run,request(run),"fixture",2,"{}","hash"));
   assertEquals("RUNNING",progress.getProgress(run).status());
  } finally {progress.releaseRun(run);}
  recovery.recover();assertEquals("PAUSED_RETRYABLE",new ExperimentRunProgressTracker(checkpoints,locks).getProgress(run).status());
  assertThrows(IllegalArgumentException.class,()->progress.startRun(run,request(run),"fixture",2,"{}","changed"));
  progress.startRun(run,request(run),"fixture",2,"{}","hash");
  try {assertEquals(0,progress.getProgress(run).savedItems());} finally {progress.releaseRun(run);}
 }
 @Test void historicalResumeIsRejectedWithoutChangingResults() {
  String run=UUID.randomUUID().toString();records.save(new ExperimentRunRecord(run,"fixture",1,1,"fixture","key",2));
  assertThrows(IllegalArgumentException.class,()->progress.startRun(run,request(run),"fixture",2,"{}","hash"));
  assertNull(records.findById(run).orElseThrow().getResponseParserVersion());
 }
}
