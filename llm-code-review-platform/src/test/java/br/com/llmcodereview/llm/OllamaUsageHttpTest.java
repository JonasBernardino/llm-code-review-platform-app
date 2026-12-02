package br.com.llmcodereview.llm;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
class OllamaUsageHttpTest {
 @Test void capturesRealOllamaResponseAndPreservesParameters() throws Exception {
  var reply=new AtomicReference<>("{\"message\":{\"content\":\"ok\"},\"prompt_eval_count\":21,\"eval_count\":4}");
  var request=new AtomicReference<String>();
  var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
  server.createContext("/api/chat",exchange->{
    request.set(new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
    byte[] bytes=reply.get().getBytes(java.nio.charset.StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,bytes.length);
    exchange.getResponseBody().write(bytes);exchange.close();
  });server.start();
  try {
    var properties=new OllamaProperties();properties.setBaseUrl("http://127.0.0.1:"+server.getAddress().getPort());
    var client=new OllamaClient(properties);var records=new ArrayList<DirectModelInvocation>();
    var result=client.chatWithUsage("fixture","system","authorized diff",0.0,4096,records::add);
    assertEquals("ok",result.text());assertEquals(25L,result.totalTokens());assertEquals(25L,records.get(0).totalTokens());
    var json=new com.fasterxml.jackson.databind.ObjectMapper().readTree(request.get());
    assertEquals(4096,json.path("options").path("num_ctx").intValue());assertEquals(0.0,json.path("options").path("temperature").doubleValue());
    assertFalse(json.path("stream").booleanValue());assertEquals("authorized diff",json.path("messages").get(1).path("content").asText());
    reply.set("{\"message\":{\"content\":\"ok\"},\"prompt_eval_count\":21}");
    assertNull(client.chatWithUsage("fixture","system","diff",0.0,0,records::add).totalTokens());
    reply.set("{\"prompt_eval_count\":7,\"eval_count\":1}");
    assertThrows(IllegalStateException.class,()->client.chatWithUsage("fixture","system","diff",0.0,0,records::add));
    assertEquals(8L,records.get(2).totalTokens());assertNotNull(records.get(2).errorMessage());
  } finally {server.stop(0);}
 }
}
