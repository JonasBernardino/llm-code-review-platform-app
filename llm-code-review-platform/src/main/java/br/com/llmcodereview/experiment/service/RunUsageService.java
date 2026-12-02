package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.domain.*;
import br.com.llmcodereview.experiment.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Function;

/** Same measurement definitions for static and agent runs; never uses character estimates. */
@Service
public class RunUsageService {
    private final ExperimentModelInvocationRepository invocations;
    private final ExperimentModelCallTraceRepository traces;
    private final ExperimentRunRecordRepository checkpoints;
    private final ExperimentRunResultRepository results;
    public RunUsageService(ExperimentModelInvocationRepository invocations,ExperimentModelCallTraceRepository traces,
                           ExperimentRunRecordRepository checkpoints,ExperimentRunResultRepository results) {
        this.invocations=invocations;this.traces=traces;this.checkpoints=checkpoints;this.results=results;
    }
    private record Call(String item,String phase,Long input,Long output,Long total,long millis,boolean error) {}
    public record Totals(long records,long errorsRecorded,Long inputTokens,Long outputTokens,Long totalTokens,
                         long missingInput,long missingOutput,long missingTotal,long modelMillis) {}
    public record Phase(String phase,Totals usage) {}
    public record Usage(String runId,String mode,String status,Integer task,Integer contextType,String modelName,String provider,
                        Double temperature,Integer numCtx,int selectedItems,int savedItems,String itemsFingerprint,
                        String recordSource,boolean attemptCoverageKnown,String wallTimeBasis,Long wallMillis,
                        Totals totals,List<Phase> phases,List<String> notices) {}

    public Usage get(String runId) {
        var checkpoint=checkpoints.findById(runId).orElse(null);
        var saved=results.findByRunId(runId);
        var nativeCalls=invocations.findByRunIdOrderByIdAsc(runId);
        var legacy=nativeCalls.isEmpty()?traces.findByRunIdOrderByIdAsc(runId):List.<ExperimentModelCallTrace>of();
        if(checkpoint==null && saved.isEmpty() && nativeCalls.isEmpty() && legacy.isEmpty())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Run not found");
        List<Call> calls=new ArrayList<>();
        nativeCalls.forEach(c->calls.add(new Call(c.datasetItemId,c.callPhase,c.inputTokensActual,c.outputTokensActual,
                c.totalTokensActual,c.latencyMillis==null?0:c.latencyMillis,c.errorMessage!=null)));
        legacy.forEach(c->calls.add(new Call(c.getDatasetItemId(),c.getCallPhase(),c.getInputTokensActual(),c.getOutputTokensActual(),
                c.getTotalTokensActual(),c.getLatencyMillis()==null?0:c.getLatencyMillis(),c.getErrorMessage()!=null)));
        String source=!nativeCalls.isEmpty()?"INVOCATIONS":!legacy.isEmpty()?"LEGACY_PHASES":"NO_RECORDS";
        boolean agent=nativeCalls.stream().anyMatch(c->c.protocolVersion!=null && !c.protocolVersion.startsWith("static-"))
                || legacy.stream().anyMatch(c->"AGENT".equals(c.getCallOrigin()))
                || (checkpoint!=null && checkpoint.getAgentProtocolVersion()!=null)
                || saved.stream().anyMatch(r->r.getBackend().contains("agentic"));
        String mode=agent?"AGENT":saved.stream().anyMatch(r->r.getBackend().contains("static-repo"))?"STATIC_REPO":"STATIC";
        List<String> notices=new ArrayList<>();
        if(source.equals("LEGACY_PHASES")) notices.add("Histórico por fase: falhas e continuações não registradas não podem ser reconstituídas. Estimativas por caracteres são excluídas.");
        if(source.equals("NO_RECORDS")) notices.add("Ainda não há registros de consumo para esta execução.");
        boolean coverage=checkpoint!=null && "run-usage-v1".equals(checkpoint.getObservationProtocol());
        if(!coverage && source.equals("INVOCATIONS")) notices.add("Registro histórico de invocações: a cobertura de tentativas HTTP internas depende da versão do cliente.");
        Instant start=checkpoint==null?null:checkpoint.getObservationStartedAt()!=null?checkpoint.getObservationStartedAt():checkpoint.getStartedAt();
        Instant end=checkpoint==null?null:checkpoint.getFinishedAt()==null?Instant.now():checkpoint.getFinishedAt();
        String wallBasis=checkpoint==null?"UNAVAILABLE":checkpoint.getObservationStartedAt()!=null?"REQUEST_START_INCLUDES_PREPARATION":"LEGACY_CHECKPOINT_START";
        if(wallBasis.equals("LEGACY_CHECKPOINT_START")) notices.add("Tempo histórico do checkpoint: pode excluir preparação anterior ao início registrado.");
        notices.add("O intervalo de parede inclui pausas e esperas; o tempo de modelo soma apenas as invocações registradas.");
        Totals totals=sum(calls);
        if(totals.missingInput()+totals.missingOutput()+totals.missingTotal()>0)
            notices.add("Há tokens indisponíveis. As somas são parciais; ausência não significa consumo zero.");
        var first=saved.isEmpty()?null:saved.get(0);
        if(saved.stream().map(r->r.getTemperature()+":"+r.getNumCtx()+":"+r.getModelName()).distinct().count()>1)
            notices.add("A execução contém configurações distintas nos resultados salvos; não representa uma condição única.");
        Map<String,List<Call>> phases=new TreeMap<>();
        calls.forEach(c->phases.computeIfAbsent(c.phase(),ignored->new ArrayList<>()).add(c));
        return new Usage(runId,mode,checkpoint==null?"UNKNOWN":checkpoint.getStatus(),
                checkpoint!=null?checkpoint.getTask():first==null?null:first.getTask(),
                checkpoint!=null?checkpoint.getContextType():first==null?null:first.getContextType(),
                checkpoint!=null?checkpoint.getModelName():first==null?null:first.getModelName(),
                first==null?null:provider(first.getBackend()),
                first==null?null:first.getTemperature(),first==null?null:first.getNumCtx(),
                checkpoint==null?saved.size():checkpoint.getTotalItems(),saved.size(),fingerprint(saved),source,coverage,wallBasis,
                start==null||end==null?null:Math.max(0,Duration.between(start,end).toMillis()),totals,
                phases.entrySet().stream().map(e->new Phase(e.getKey(),sum(e.getValue()))).toList(),List.copyOf(notices));
    }

    private String provider(String backend) {
        if(backend==null) return null;
        for(String value:List.of("ollama","dashscope","openai","deepseek"))
            if(Arrays.asList(backend.split("-")).contains(value)) return value;
        return null;
    }

    private Totals sum(List<Call> rows) {
        return new Totals(rows.size(),rows.stream().filter(Call::error).count(),nullableSum(rows,Call::input),nullableSum(rows,Call::output),nullableSum(rows,Call::total),
                rows.stream().filter(c->c.input()==null).count(),rows.stream().filter(c->c.output()==null).count(),rows.stream().filter(c->c.total()==null).count(),rows.stream().mapToLong(Call::millis).sum());
    }
    private Long nullableSum(List<Call> rows,Function<Call,Long> value) {
        var known=rows.stream().map(value).filter(Objects::nonNull).toList();
        return known.isEmpty()?null:known.stream().mapToLong(Long::longValue).sum();
    }
    private String fingerprint(List<ExperimentRunResult> rows) {
        if(rows.isEmpty()) return null;
        String text=rows.stream().sorted(Comparator.comparing(ExperimentRunResult::getDatasetItemId))
                .map(r->r.getDatasetItemId()+":"+r.getRawDatasetItemJson()).collect(java.util.stream.Collectors.joining("\n"));
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch(java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
