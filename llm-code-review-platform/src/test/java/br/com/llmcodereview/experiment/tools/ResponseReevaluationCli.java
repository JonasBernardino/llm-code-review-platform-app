package br.com.llmcodereview.experiment.tools;

import br.com.llmcodereview.experiment.service.ExperimentResponseParser;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;

/** Offline, provider-free reevaluation. Reads an exported snapshot and writes a separate report only. */
public final class ResponseReevaluationCli {
    public static void main(String[] args) throws Exception {
        if(args.length!=2) throw new IllegalArgumentException("Usage: input-snapshot.json output-report.json");
        var mapper=new ObjectMapper();
        var parser=new ExperimentResponseParser(mapper);
        Path input=Path.of(args[0]), output=Path.of(args[1]);
        if(input.toAbsolutePath().normalize().equals(output.toAbsolutePath().normalize()))
            throw new IllegalArgumentException("The output must not overwrite the original snapshot");
        var snapshot=mapper.readTree(Files.readString(input));
        var report=mapper.createObjectNode();
        report.put("parserVersion",ExperimentResponseParser.VERSION);
        report.put("inputSha256",java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input))));
        var rows=report.putArray("results");
        for(var row:snapshot) {
            var parsed=parser.parse(row.path("response_text").asText(),row.path("task").asInt());
            var item=row.deepCopy();
            ((com.fasterxml.jackson.databind.node.ObjectNode)item).remove("response_text");
            var target=(com.fasterxml.jackson.databind.node.ObjectNode)item;
            target.put("reevaluated_valid",parsed.valid());target.put("reevaluated_method",parsed.method());
            target.put("reevaluated_error",parsed.error());target.put("reevaluated_normalized_json",parsed.normalized());
            rows.add(target);
        }
        Files.writeString(output,mapper.writerWithDefaultPrettyPrinter().writeValueAsString(report));
        System.out.println("Offline evaluation written; rows="+rows.size()+", parser="+ExperimentResponseParser.VERSION);
    }
}
