package br.com.llmcodereview.experiment.agent;

import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import br.com.llmcodereview.experiment.prompt.ContextCrBenchPromptBuilder;
import br.com.llmcodereview.experiment.service.RepositoryContext;
import br.com.llmcodereview.experiment.service.RepositoryContextService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;

/** Application snapshot; raw labels never enter the planner/reviewer projection. */
record AgentRunSnapshot(Map<Path,JsonNode> items, Map<String,RepositoryContext> documents, String json, String sha256) {
    static AgentRunSnapshot capture(ObjectMapper mapper, RepositoryContextService service,
                                    List<Path> files, RunExperimentRequest request, Map<String,Object> runtime) throws IOException {
        Map<Path,JsonNode> items=new LinkedHashMap<>();
        Map<String,RepositoryContext> docs=new TreeMap<>();
        List<Map<String,String>> selected=new ArrayList<>();
        Set<String> ids=new HashSet<>();
        for(Path file:files) {
            byte[] bytes=Files.readAllBytes(file);
            JsonNode item=mapper.readTree(bytes);
            if (request.task() == 2) br.com.llmcodereview.experiment.service.Task2EvaluationPolicy.validateItem(item, file);
            if (request.task() == 3) br.com.llmcodereview.experiment.service.Task3EvaluationPolicy.validateItem(item, file);
            if(!ids.add(item.path("id").asText())) throw new IOException("Duplicate item ID in the selection");
            items.put(file,item);
            String repo=item.path("full_name").asText();
            if(!docs.containsKey(repo)) docs.put(repo,service.findContext(repo));
            selected.add(Map.of("filename",file.getFileName().toString(),"sha256",hash(bytes)));
        }
        Map<String,Object> spec=new TreeMap<>();
        spec.put("protocolVersion",AgenticExperimentRunService.PROTOCOL);
        spec.put("responseParserVersion",br.com.llmcodereview.experiment.service.ExperimentResponseParser.VERSION);
        if (request.task() == 2) spec.put("evaluationProtocol", br.com.llmcodereview.experiment.service.Task2EvaluationPolicy.VERSION);
        if (request.task() == 3) spec.put("evaluationProtocol", br.com.llmcodereview.experiment.service.Task3EvaluationPolicy.VERSION);
        spec.put("task",request.task()); spec.put("contextType",request.contextType());
        spec.put("provider",Objects.toString(request.provider(),"ollama").toLowerCase(Locale.ROOT));
        spec.put("runtime",runtime);
        spec.put("model",request.modelName());spec.put("modelKey",request.modelKey());
        spec.put("temperature",request.temperature()==null?0.0:request.temperature());
        spec.put("numCtx",request.numCtx()==null?0:request.numCtx());
        spec.put("verifierEnabled",request.useVerifier());
        spec.put("selectedCount",selected.size());spec.put("selectedItems",selected);
        spec.put("datasetDirectory",files.isEmpty()?request.finalJsonDir():files.get(0).getParent().toString());
        spec.put("datasetName",Objects.toString(request.datasetName(),"ContextCRBench-Agentic"));
        Map<String,Object> corpus=new TreeMap<>();
        docs.forEach((repo,doc)->corpus.put(repo,Map.of("sha256",doc.contentSha256(),"file",doc.path(),"found",doc.found())));
        spec.put("repositoryCorpus",corpus);
        spec.put("corpusTemporalPolicy","fixed external snapshot; not verified at historical PR revision");
        spec.put("latencySemantics","per-item latency includes planning, prefetch, review and optional verification; excludes run snapshot preparation");
        spec.put("budgets",Map.of("maxToolRounds",AgentReviewRunner.MAX_TOOL_ROUNDS,"maxToolCalls",RepositoryTools.MAX_CALLS,
                "maxRetrievedChars",RepositoryTools.MAX_RETRIEVED_CHARS,"maxOutputTokens",2048,"clientRetries",0));
        spec.put("javaVersion",System.getProperty("java.version"));
        Map<String,String> code=new TreeMap<>();
        List<Class<?>> fingerprinted = new ArrayList<>(List.of(br.com.llmcodereview.experiment.service.ExperimentResponseParser.class,
                br.com.llmcodereview.experiment.service.Task2EvaluationPolicy.class,
                br.com.llmcodereview.experiment.service.Task3EvaluationPolicy.class,
                br.com.llmcodereview.experiment.service.ExperimentRunResultFactory.class,
                AgenticExperimentRunService.class,AgentReviewRunner.class,AgentReviewInstructions.class,
                RepositoryTools.class,RepositoryGuidelineIndex.class,AiContextPlanner.class,AiMergeDecisionVerifier.class,
                AgentVerificationDecisionPolicy.class,AuthorizedEvidenceSources.class,ContextCrBenchPromptBuilder.class,
                AgentRunSnapshot.class,br.com.llmcodereview.experiment.service.RepositoryContextService.class,
                ObservabilityChatLanguageModel.class,RepositoryToolCall.class,
                dev.langchain4j.model.openai.OpenAiChatModel.class,dev.langchain4j.model.ollama.OllamaChatModel.class));
        for(int i=0;i<fingerprinted.size();i++) {
            Class<?> type=fingerprinted.get(i);
            fingerprinted.addAll(List.of(type.getDeclaredClasses()));
            String classFile=type.getName().substring(type.getName().lastIndexOf('.')+1)+".class";
            try(var stream=type.getResourceAsStream(classFile)) {
                if(stream==null) throw new IOException("Cannot fingerprint "+type.getName());
                code.put(type.getName(),hash(stream.readAllBytes()));
            }
        }
        for(int task=1;task<=3;task++) {
            String resource="/prompts/task"+task+"_prefix.txt";
            try(var stream=AgentRunSnapshot.class.getResourceAsStream(resource)) {
                if(stream==null) throw new IOException("Missing prompt "+resource);
                code.put(resource,hash(stream.readAllBytes()));
            }
        }
        spec.put("codeAndPromptHashes",code);
        String json=mapper.writer().with(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsString(spec);
        return new AgentRunSnapshot(Map.copyOf(items),Map.copyOf(docs),json,hash(json.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    static String hash(byte[] value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value)); }
        catch(java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
