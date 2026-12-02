package br.com.llmcodereview.llm;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class DirectModelInvocationTest {
  @Test void capturesUsageEvenWhenResponseIsInvalid() {
    var calls=new ArrayList<DirectModelInvocation>();
    var raw=Map.<String,Object>of("usage",Map.of("prompt_tokens",12,"completion_tokens",3,"total_tokens",15));
    assertThrows(IllegalStateException.class,()->DirectModelInvocation.observe(Map.of("messages",List.of()),()->raw,
      response->{throw new IllegalStateException("empty choices");},false,calls::add));
    assertEquals(1,calls.size()); assertEquals(15L,calls.get(0).totalTokens());
    assertSame(raw,calls.get(0).response());assertTrue(calls.get(0).errorMessage().contains("empty choices"));
  }
  @Test void unavailableUsageIsNeverZeroOrPartialTotal() {
    var calls=new ArrayList<DirectModelInvocation>();
    DirectModelInvocation.observe(Map.of(),()->Map.of("prompt_eval_count",8),r->new LlmCallResult("ok",8L,null,null),true,calls::add);
    assertEquals(8L,calls.get(0).inputTokens());assertNull(calls.get(0).outputTokens());assertNull(calls.get(0).totalTokens());
    assertThrows(IllegalArgumentException.class,()->DirectModelInvocation.observe(Map.of(),()->{throw new IllegalArgumentException("HTTP failure");},
      r->null,false,calls::add));
    assertEquals(2,calls.size());assertNull(calls.get(1).totalTokens());assertNull(calls.get(1).response());
    assertTrue(calls.get(1).latencyMillis()>=0);
  }
  @Test void successfulZeroUsageAndPersistenceErrorsRemainExplicit() {
    var calls=new ArrayList<DirectModelInvocation>();
    DirectModelInvocation.observe(Map.of(),()->Map.of("usage",Map.of("prompt_tokens",0,"completion_tokens",0,"total_tokens",0)),
      r->new LlmCallResult("ok",0L,0L,0L),false,calls::add);
    assertEquals(0L,calls.get(0).totalTokens());assertNull(calls.get(0).errorMessage());
    assertThrows(IllegalStateException.class,()->DirectModelInvocation.observe(Map.of(),Map::of,r->new LlmCallResult("ok",null,null,null),false,
      call->{throw new IllegalStateException("database unavailable");}));
  }
}
