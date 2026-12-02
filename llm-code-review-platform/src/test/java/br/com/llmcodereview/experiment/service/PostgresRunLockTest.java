package br.com.llmcodereview.experiment.service;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
class PostgresRunLockTest {
 @Test
 @EnabledIfEnvironmentVariable(named="CRBENCH_TEST_PG_URL",matches=".+")
 void realPostgresBlocksOtherInstancesAndReleasesAtConnectionClose() {
  var source=new DriverManagerDataSource(System.getenv("CRBENCH_TEST_PG_URL"),System.getenv("CRBENCH_TEST_PG_USER"),System.getenv("CRBENCH_TEST_PG_PASSWORD"));
  var first=new RunExecutionCoordinator(source);var second=new RunExecutionCoordinator(source);
  String run=UUID.randomUUID().toString();
  var held=first.tryAcquire(run).orElseThrow();
  try {assertTrue(second.tryAcquire(run).isEmpty());first.assertOwned(run);} finally {held.close();}
  try(var resumed=second.tryAcquire(run).orElseThrow()) {second.assertOwned(run);}
 }
}
