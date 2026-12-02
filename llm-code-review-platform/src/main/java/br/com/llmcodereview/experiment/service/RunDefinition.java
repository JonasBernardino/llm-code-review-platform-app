package br.com.llmcodereview.experiment.service;

import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Frozen static-run input/configuration identity; never sent to the model. */
public record RunDefinition(String json, String sha256) {
    public static RunDefinition capture(ObjectMapper mapper, RunExperimentRequest request, List<Path> files,
                                        RepositoryContextService repositories, Map<String,Object> runtime) throws java.io.IOException {
        Map<String,Object> spec=new TreeMap<>();
        var config=mapper.valueToTree(request);
        ((com.fasterxml.jackson.databind.node.ObjectNode)config).remove("resumeRunId");
        spec.put("request",config); spec.put("runtime",runtime); spec.put("responseParserVersion",ExperimentResponseParser.VERSION);
        if (request.task() == 2) spec.put("evaluationProtocol", Task2EvaluationPolicy.VERSION);
        if (request.task() == 3) spec.put("evaluationProtocol", Task3EvaluationPolicy.VERSION);
        List<Map<String,String>> items=new ArrayList<>(); Set<String> ids=new HashSet<>();
        Map<String,String> docs=new TreeMap<>();
        for(var file:files) {
            byte[] raw=Files.readAllBytes(file); var item=mapper.readTree(raw);
            if (request.task() == 2) Task2EvaluationPolicy.validateItem(item, file);
            if (request.task() == 3) Task3EvaluationPolicy.validateItem(item, file);
            if(!ids.add(item.path("id").asText())) throw new java.io.IOException("Duplicate dataset item ID");
            items.add(Map.of("file",file.getFileName().toString(),"sha256",hash(raw)));
            if("STATIC".equalsIgnoreCase(request.repoContextMode())) {
                String repo=item.path("full_name").asText();
                if(!docs.containsKey(repo)) docs.put(repo,repositories.findContext(repo).contentSha256());
            }
        }
        spec.put("items",items);spec.put("repositoryDocuments",docs);
        Map<String,String> code=new TreeMap<>();
        var types=new ArrayList<Class<?>>(List.of(RunDefinition.class,ExperimentRunService.class,
                ExperimentRunResultFactory.class,ExperimentResponseParser.class,
                Task2EvaluationPolicy.class,Task3EvaluationPolicy.class,
                br.com.llmcodereview.experiment.prompt.ContextCrBenchPromptBuilder.class,
                br.com.llmcodereview.llm.DirectModelInvocation.class,
                br.com.llmcodereview.llm.OllamaClient.class,br.com.llmcodereview.llm.OpenAiCompatibleClient.class));
        for(int i=0;i<types.size();i++) {
            Class<?> type=types.get(i);types.addAll(List.of(type.getDeclaredClasses()));
            String name=type.getName().substring(type.getName().lastIndexOf('.')+1)+".class";
            try(var resource=type.getResourceAsStream(name)) {
                if(resource==null) throw new java.io.IOException("Missing class "+name);
                code.put(type.getName(),hash(resource.readAllBytes()));
            }
        }
        for(int task=1;task<=3;task++) {
            String resource="/prompts/task"+task+"_prefix.txt";
            try(var stream=RunDefinition.class.getResourceAsStream(resource)) {code.put(resource,hash(stream.readAllBytes()));}
        }
        spec.put("codeAndPromptHashes",code);
        String json=mapper.writer().with(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsString(spec);
        return new RunDefinition(json,hash(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    private static String hash(byte[] bytes) {
        try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(Exception ex) {throw new IllegalStateException(ex);}
    }
}
