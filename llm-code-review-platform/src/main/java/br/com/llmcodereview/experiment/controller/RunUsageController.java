package br.com.llmcodereview.experiment.controller;

import br.com.llmcodereview.experiment.service.RunUsageService;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

@RestController
@RequestMapping("/api/experiments/context-crbench/run-usage")
public class RunUsageController {
    private final RunUsageService service;
    public RunUsageController(RunUsageService service) { this.service=service; }
    @GetMapping("/{runId}") public RunUsageService.Usage get(@PathVariable String runId) { return service.get(runId); }

    @GetMapping(value="/{runId}/csv",produces="text/csv")
    public ResponseEntity<byte[]> csv(@PathVariable String runId) {
        var run=service.get(runId);
        StringBuilder text=new StringBuilder("\ufeffrun_id,mode,status,task,context_type,model,provider,temperature,num_ctx,selected_items,saved_items,items_fingerprint,record_source,attempt_coverage_known,wall_time_basis,wall_millis,phase,records,errors_recorded,input_tokens,output_tokens,total_tokens,missing_input,missing_output,missing_total,model_millis\r\n");
        List<RunUsageService.Phase> phases=new ArrayList<>();
        phases.add(new RunUsageService.Phase("ALL",run.totals()));phases.addAll(run.phases());
        for(var phase:phases) {
            var t=phase.usage();
            Object[] values={run.runId(),run.mode(),run.status(),run.task(),run.contextType(),run.modelName(),run.provider(),run.temperature(),run.numCtx(),
                    run.selectedItems(),run.savedItems(),run.itemsFingerprint(),run.recordSource(),run.attemptCoverageKnown(),run.wallTimeBasis(),run.wallMillis(),
                    phase.phase(),t.records(),t.errorsRecorded(),t.inputTokens(),t.outputTokens(),t.totalTokens(),t.missingInput(),t.missingOutput(),t.missingTotal(),t.modelMillis()};
            text.append(Arrays.stream(values).map(this::cell).collect(java.util.stream.Collectors.joining(","))).append("\r\n");
        }
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=run-usage.csv")
                .contentType(new MediaType("text","csv",StandardCharsets.UTF_8)).body(text.toString().getBytes(StandardCharsets.UTF_8));
    }
    private String cell(Object value) {
        if(value==null) return "";
        String text=value.toString();
        if(value instanceof String && text.matches("^[=+@-].*")) text="'"+text;
        return "\""+text.replace("\"","\"\"")+"\"";
    }
}
