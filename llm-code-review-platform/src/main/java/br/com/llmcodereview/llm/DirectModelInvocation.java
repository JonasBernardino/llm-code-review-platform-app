package br.com.llmcodereview.llm;

import java.time.*;
import java.util.*;
import java.util.function.*;

/** One direct client invocation, recorded even when transport or response validation fails. No headers. */
public record DirectModelInvocation(Map<String,Object> request, Map<String,Object> response,
                                    Long inputTokens, Long outputTokens, Long totalTokens,
                                    Instant startedAt, Instant finishedAt, long latencyMillis, String errorMessage) {
    static LlmCallResult observe(Map<String,Object> request, Supplier<Map<String,Object>> transport,
                                 Function<Map<String,Object>,LlmCallResult> parse, boolean ollama,
                                 Consumer<DirectModelInvocation> listener) {
        Instant start=Instant.now();
        Map<String,Object> response=null;
        RuntimeException failure=null;
        try { response=transport.get(); return parse.apply(response); }
        catch(RuntimeException ex) { failure=ex; throw ex; }
        finally {
            Instant end=Instant.now();
            Map<?,?> usage=response==null?Map.of():ollama?response:
                    response.get("usage") instanceof Map<?,?> value?value:Map.of();
            Long input=number(usage.get(ollama?"prompt_eval_count":"prompt_tokens"));
            Long output=number(usage.get(ollama?"eval_count":"completion_tokens"));
            Long total=ollama?(input!=null&&output!=null?input+output:null):number(usage.get("total_tokens"));
            var invocation=new DirectModelInvocation(request,response,input,output,total,start,end,
                    Duration.between(start,end).toMillis(),failure==null?null:failure.getClass().getSimpleName()+": "+failure.getMessage());
            try { listener.accept(invocation); }
            catch(RuntimeException persistenceError) {
                if(failure!=null) failure.addSuppressed(persistenceError); else throw persistenceError;
            }
        }
    }
    private static Long number(Object value) { return value instanceof Number number?number.longValue():null; }
}
