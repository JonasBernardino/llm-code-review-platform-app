package br.com.llmcodereview.experiment.controller;

import br.com.llmcodereview.experiment.repository.ExperimentRunRecordRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@RestController
@RequestMapping("/api/experiments/context-crbench")
public class AgentAuditController {
    private final ExperimentRunRecordRepository checkpoints;
    private final JdbcTemplate jdbc;
    public AgentAuditController(ExperimentRunRecordRepository checkpoints, JdbcTemplate jdbc) {
        this.checkpoints=checkpoints;this.jdbc=jdbc;
    }
    public record Manifest(String runId,String protocolVersion,String fingerprint,String manifestJson) {}
    public record Cost(String phase,long calls,Long tokens,long millis,long errors,long missingTokens) {}

    @GetMapping("/agent-manifests/{runId}")
    public Manifest manifest(@PathVariable String runId) {
        var row=checkpoints.findById(runId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
        if(row.getAgentManifestJson()==null) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Historical run has no frozen manifest");
        return new Manifest(runId,row.getAgentProtocolVersion(),row.getAgentManifestSha256(),row.getAgentManifestJson());
    }

    @GetMapping("/agent-costs")
    public List<Cost> costs(@RequestParam String runId) {
        return jdbc.query("""
                SELECT call_phase, count(*) calls, sum(total_tokens_actual) tokens,
                       sum(latency_millis) millis,
                       sum(CASE WHEN error_message IS NOT NULL THEN 1 ELSE 0 END) errors,
                       sum(CASE WHEN total_tokens_actual IS NULL THEN 1 ELSE 0 END) missing
                FROM experiment_model_invocations WHERE run_id = ? GROUP BY call_phase ORDER BY call_phase
                """,(rs,n)-> {
                    long value=rs.getLong("tokens"); Long tokens=rs.wasNull()?null:value;
                    return new Cost(rs.getString("call_phase"),rs.getLong("calls"),tokens,rs.getLong("millis"),rs.getLong("errors"),rs.getLong("missing"));
                },runId);
    }
}
