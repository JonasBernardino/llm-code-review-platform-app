package br.com.llmcodereview.experiment.service;
import br.com.llmcodereview.experiment.repository.*;
import br.com.llmcodereview.experiment.domain.ExperimentRunRecord;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import java.nio.file.Path;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest
@ActiveProfiles("test")
class VersionedResponseIntegrationTest {
 @Autowired ExperimentRunResultFactory factory;
 @Autowired ExperimentRunResultRepository results;
 @Autowired ExperimentRunRecordRepository checkpoints;
 @Autowired ExperimentMetricsService metrics;
 @Autowired ExperimentResultQueryService query;
 @Autowired InterruptedRunRecovery recovery;
 @Autowired ObjectMapper mapper;
 private br.com.llmcodereview.experiment.domain.ExperimentRunResult result(String run,String id) throws Exception {
  return factory.create(run,"fixture",mapper.readTree("{\"id\":\""+id+"\",\"full_name\":\"fixture/repo\",\"lang\":\"java\",\"merged\":false}"),
    Path.of("fixture.json"),1,1,"fixture","fixture","key",0.0,0,"system","user",
    "Explanation before JSON.\n{\"is_merged\":false}",0.1);
 }
 @Test void newPolicyPreservesRawOutputAndDoesNotReinterpretHistoricalRows() throws Exception {
  String recent=UUID.randomUUID().toString(),old=UUID.randomUUID().toString();
  var saved=results.save(result(recent,"1"));var historical=result(old,"1");historical.recordParsing(null,null,null);results.save(historical);
  var currentMetric=metrics.calculateMetrics(1,recent).get(0);var oldMetric=metrics.calculateMetrics(1,old).get(0);
  assertEquals(1,currentMetric.tn());assertEquals(0,currentMetric.invalidItems());
  assertEquals(0,oldMetric.parsedItems());assertEquals(1,oldMetric.invalidItems());
  assertTrue(saved.getResponseText().startsWith("Explanation"));
  assertEquals("false",query.findResults(1,1,"key",recent,10).get(0).predictedIsMerged());
  assertNull(query.findResults(1,1,"key",old,10).get(0).predictedIsMerged());
 }
 @Test void recoveryCountsCommittedResultsInsteadOfStaleCheckpointCounters() throws Exception {
  String run=UUID.randomUUID().toString();
  checkpoints.save(new ExperimentRunRecord(run,"fixture",1,1,"fixture","key",2));
  results.save(result(run,"1"));recovery.recover();
  var checkpoint=checkpoints.findById(run).orElseThrow();assertEquals(1,checkpoint.getSavedItems());
  assertEquals("PAUSED_RETRYABLE",checkpoint.getStatus());
  // If the last item committed before a crash, recovery must complete rather than duplicate it.
  checkpoint.resume(2);checkpoints.save(checkpoint);results.save(result(run,"2"));recovery.recover();
  checkpoint=checkpoints.findById(run).orElseThrow();assertEquals(2,checkpoint.getSavedItems());assertEquals("COMPLETED",checkpoint.getStatus());
 }
}
