package br.com.llmcodereview.experiment.service;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ExperimentResponseParserTest {
 private final ExperimentResponseParser parser=new ExperimentResponseParser(new ObjectMapper());
 @Test void extractsTheTwoObservedFormsWithoutChangingTheirDecision() {
  for(String prefix:new String[]{"Based on my analysis of the diff and available context:\n", "The guidelines don't resolve this. Based on the evidence:\n"}) {
   var parsed=parser.parse(prefix+"{\"is_merged\":false,\"reason\":\"literal { brace and \\\"quote\\\"\"}",1);
   assertTrue(parsed.valid(),parsed.error());assertFalse(parsed.json().get("is_merged").asBoolean());
   assertEquals("EXTRACTED_OBJECT",parsed.method());
  }
 }
 @Test void acceptsDirectAndMarkdownObjectsForAllTasks() {
  String[] replies={"{\"is_merged\":true}","{\"lines\":[\"[][1]\"]}","{\"comment\":\"Use a guard\"}"};
  for(int task=1;task<=3;task++) {
   assertEquals("DIRECT_JSON",parser.parse(replies[task-1],task).method());
   assertEquals("MARKDOWN_JSON",parser.parse("```json\n"+replies[task-1]+"\n```",task).method());
   assertTrue(parser.parse("Explanation\n"+replies[task-1]+"\nEnd.",task).valid());
  }
 }
 @Test void parsesTheExactSaved38260ResponseWithoutChangingItsDecision() throws Exception {
  try(var stream=getClass().getResourceAsStream("/parser/38260-response.txt")) {
   assertNotNull(stream);
   String raw=new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
   var parsed=parser.parse(raw,1);
   assertTrue(parsed.valid(),parsed.error());assertTrue(parsed.json().get("is_merged").asBoolean());
   assertEquals("EXTRACTED_OBJECT",parsed.method());assertEquals("single-object-v2",ExperimentResponseParser.VERSION);
  }
 }
 @Test void ignoresBalancedCodeAndArrayIndexesForAllTasks() {
  String prose="The guard is `if !scatter { return batchResp }`; inspect batch.keys[i] and keys[0].\n";
  String[] outputs={"{\"is_merged\":false}","{\"lines\":[\"[][1]\"]}","{\"comment\":\"Preserve the guard\"}"};
  for(int task=1;task<=3;task++) {
   var parsed=parser.parse(prose+outputs[task-1],task);
   assertTrue(parsed.valid(),parsed.error());
   assertEquals("EXTRACTED_OBJECT",parsed.method());
   assertEquals(outputs[task-1],parsed.normalized());
  }
 }
 @Test void stillRejectsCompetingObjectsAndMalformedTaskResponsesAfterCode() {
  String prose="Code { return batchResp } and batch.keys[i].\n";
  for(String response:new String[]{
    "{\"is_merged\":true} {\"is_merged\":false}",
    "{} {\"is_merged\":true}",
    "{\"is_merged\":\"true\"} {\"is_merged\":false}",
    "{\"is_merged\":true,\"is_merged\":false} {\"is_merged\":true}",
    "{\"is_merged\":tru} {\"is_merged\":false}",
    "[ {\"is_merged\":false} ] {\"is_merged\":true}",
    "{\"is_merged\":true} {\"is_merged\":false",
    "{\"is_merged\":true,\"reason\":null}"}) {
   assertFalse(parser.parse(prose+response,1).valid(),response);
  }
 }
 @Test void rejectsAmbiguityTruncationDuplicateKeysAndWrongTypes() {
  for(String text:new String[]{"{\"is_merged\":true} {\"is_merged\":false}",
    "Explanation {\"is_merged\":true} then {\"is_merged\":false}",
    "```json\n{\"is_merged\":true}\n```\n```json\n{\"is_merged\":false}\n```",
    "Explanation {\"is_merged\":true", "{\"is_merged\":true,\"is_merged\":false}",
    "{\"is_merged\":\"true\"}","{\"reason\":\"missing decision\"}", "true",
    "{\"is_merged\":true,\"reason\":1}","[ {\"is_merged\":true} ]"})
   assertFalse(parser.parse(text,1).valid(),text);
  assertFalse(parser.parse("{\"lines\":[1]}",2).valid());
  assertFalse(parser.parse("{\"lines\":[\"[][]\"]}",2).valid());
  assertFalse(parser.parse("{\"comment\":null}",3).valid());
  assertFalse(parser.parse("{\"comment\":\" \"}",3).valid());
  assertTrue(parser.parse("{\"lines\":[]}",2).valid()); // empty ranking retains existing metric policy
 }
}
