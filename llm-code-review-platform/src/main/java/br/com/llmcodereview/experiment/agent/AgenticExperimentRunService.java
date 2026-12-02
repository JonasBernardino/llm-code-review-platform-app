package br.com.llmcodereview.experiment.agent;

import br.com.llmcodereview.experiment.domain.ExperimentModelCallTrace;
import br.com.llmcodereview.experiment.domain.ExperimentRunResult;
import br.com.llmcodereview.experiment.domain.ExperimentToolCallTrace;
import br.com.llmcodereview.experiment.dto.request.RunExperimentRequest;
import br.com.llmcodereview.experiment.dto.response.AsyncRunExperimentResponse;
import br.com.llmcodereview.experiment.dto.response.RunExperimentResponse;
import br.com.llmcodereview.experiment.prompt.ContextCrBenchPromptBuilder;
import br.com.llmcodereview.experiment.prompt.PromptPair;
import br.com.llmcodereview.experiment.repository.ExperimentModelCallTraceRepository;
import br.com.llmcodereview.experiment.repository.ExperimentModelInvocationRepository;
import br.com.llmcodereview.experiment.repository.ExperimentRunResultRepository;
import br.com.llmcodereview.experiment.repository.ExperimentToolCallTraceRepository;
import br.com.llmcodereview.experiment.service.ExperimentRunProgressTracker;
import br.com.llmcodereview.experiment.service.ExperimentRunResultFactory;
import br.com.llmcodereview.experiment.service.RepositoryContext;
import br.com.llmcodereview.experiment.service.RepositoryContextService;
import br.com.llmcodereview.llm.LlmProvider;
import br.com.llmcodereview.llm.LlmProviderSettingsResolver;
import br.com.llmcodereview.llm.OllamaProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.output.TokenUsage;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Service
public class AgenticExperimentRunService {

    static final String PROTOCOL = "source-bound-retrieval-v2";
    private static final Logger log = LoggerFactory.getLogger(AgenticExperimentRunService.class);
    private static final boolean OPENAI_SERIALIZER_CONFIGURED = configureOpenAiSerializer();
    private static final Pattern CODE_BLOCK_PATTERN = Pattern.compile("```(?:\\w+)?[ \\t]*\\n(.*?)```", Pattern.DOTALL);
    private final ObjectMapper objectMapper;
    private final ContextCrBenchPromptBuilder promptBuilder;
    private final OllamaProperties ollamaProperties;
    private final ExperimentRunResultRepository repository;
    private final ExperimentModelCallTraceRepository modelCallTraceRepository;
    private final ExperimentToolCallTraceRepository toolCallTraceRepository;
    private final ExperimentRunProgressTracker progressTracker;
    private final TaskExecutor taskExecutor;
    private final RepositoryContextService repositoryContextService;
    private final ExperimentRunResultFactory resultFactory;
    private final LlmProviderSettingsResolver providerSettingsResolver;
    private final AgentVerificationDecisionPolicy decisionPolicy;
    private final ExperimentModelInvocationRepository invocationRepository;
    private final br.com.llmcodereview.experiment.repository.ExperimentRunRecordRepository checkpointRepository;
    private final org.springframework.transaction.support.TransactionTemplate itemTransaction;
    private final br.com.llmcodereview.experiment.service.RunObservationService observation;
    private final Set<String> activeRuns = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public AgenticExperimentRunService(
            ObjectMapper objectMapper,
            ContextCrBenchPromptBuilder promptBuilder,
            OllamaProperties ollamaProperties,
            ExperimentRunResultRepository repository,
            ExperimentModelCallTraceRepository modelCallTraceRepository,
            ExperimentToolCallTraceRepository toolCallTraceRepository,
            ExperimentRunProgressTracker progressTracker,
            TaskExecutor taskExecutor,
            RepositoryContextService repositoryContextService,
            ExperimentRunResultFactory resultFactory,
            LlmProviderSettingsResolver providerSettingsResolver,
            AgentVerificationDecisionPolicy decisionPolicy,
            ExperimentModelInvocationRepository invocationRepository,
            br.com.llmcodereview.experiment.repository.ExperimentRunRecordRepository checkpointRepository,
            org.springframework.transaction.PlatformTransactionManager transactionManager,
            br.com.llmcodereview.experiment.service.RunObservationService observation
    ) {
        this.objectMapper = objectMapper;
        this.promptBuilder = promptBuilder;
        this.ollamaProperties = ollamaProperties;
        this.repository = repository;
        this.modelCallTraceRepository = modelCallTraceRepository;
        this.toolCallTraceRepository = toolCallTraceRepository;
        this.progressTracker = progressTracker;
        this.taskExecutor = taskExecutor;
        this.repositoryContextService = repositoryContextService;
        this.resultFactory = resultFactory;
        this.providerSettingsResolver = providerSettingsResolver;
        this.decisionPolicy = decisionPolicy;
        this.invocationRepository = invocationRepository;
        this.checkpointRepository = checkpointRepository;
        this.observation = observation;
        this.itemTransaction = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
    }

    public RunExperimentResponse run(RunExperimentRequest request) throws IOException {
        Instant observationStartedAt = Instant.now();
        PreparedRun preparedRun = prepareRun(request);
        startPreparedRun(preparedRun, request, observationStartedAt);
        try {
            RunExperimentResponse response = executePreparedRun(preparedRun, request);
            progressTracker.complete(preparedRun.runId());
            return response;
        } catch (Exception ex) {
            progressTracker.fail(preparedRun.runId(), asException(ex));
            throw ex;
        } finally { activeRuns.remove(preparedRun.runId()); progressTracker.releaseRun(preparedRun.runId()); }
    }

    public AsyncRunExperimentResponse runAsync(RunExperimentRequest request) throws IOException {
        Instant observationStartedAt = Instant.now();
        PreparedRun preparedRun = prepareRun(request);
        startPreparedRun(preparedRun, request, observationStartedAt);

        try { taskExecutor.execute(() -> {
            try {
                executePreparedRun(preparedRun, request);
                progressTracker.complete(preparedRun.runId());
            } catch (Exception ex) {
                progressTracker.fail(preparedRun.runId(), asException(ex));
                log.error("Async ContextCRBench Agentic run failed: runId={}", preparedRun.runId(), ex);
            } finally { activeRuns.remove(preparedRun.runId()); progressTracker.releaseRun(preparedRun.runId()); }
        }); } catch (RuntimeException ex) {
            activeRuns.remove(preparedRun.runId());
            try { progressTracker.fail(preparedRun.runId(), ex); } finally { progressTracker.releaseRun(preparedRun.runId()); }
            throw ex;
        }

        return new AsyncRunExperimentResponse(
                preparedRun.runId(),
                "RUNNING",
                preparedRun.files().size(),
                preparedRun.datasetName(),
                request.task(),
                request.contextType(),
                request.modelName(),
                request.modelKey()
        );
    }

    private PreparedRun prepareRun(RunExperimentRequest request) throws IOException {
        Path finalJsonDir = Path.of(request.finalJsonDir()).toAbsolutePath().normalize();
        if (!Files.isDirectory(finalJsonDir)) {
            throw new IllegalArgumentException("finalJsonDir is not a directory: " + finalJsonDir);
        }

        String datasetName = request.datasetName() == null || request.datasetName().isBlank()
                ? "ContextCRBench-Agentic"
                : request.datasetName();
        double temperature = request.temperature() == null ? 0.0 : request.temperature();
        String runId = request.resumeRunId() == null || request.resumeRunId().isBlank()
                ? UUID.randomUUID().toString() : request.resumeRunId();
        LlmProvider provider = LlmProvider.fromRequest(request.provider());

        List<Path> files;
        if (request.resumeRunId() != null && !request.resumeRunId().isBlank()) {
            var previous = invocationRepository.findByRunIdOrderByIdAsc(runId);
            if (previous.isEmpty() && !repository.findByRunId(runId).isEmpty())
                throw new IllegalArgumentException("Start a new run for the updated retrieval protocol");
            if (previous.stream().anyMatch(call -> !PROTOCOL.equals(call.protocolVersion)
                    || !java.util.Objects.equals(call.verifierEnabled, request.useVerifier())
                    || !java.util.Objects.equals(call.task, request.task())
                    || !java.util.Objects.equals(call.contextType, request.contextType())
                    || !java.util.Objects.equals(call.modelName, request.modelName())))
                throw new IllegalArgumentException("Resume must keep the same protocol, verifier, task, context and model");
        }
        try (Stream<Path> stream = Files.list(finalJsonDir)) {
            Stream<Path> sorted = stream
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparingInt(this::jsonNumericStem));
            if (request.limit() != null && request.limit() > 0) {
                sorted = sorted.limit(request.limit());
            }
            files = sorted.toList();
        }

        log.info(
                "Starting Agentic ContextCRBench run: runId={}, datasetName={}, task={}, contextType={}, provider={}, modelName={}, modelKey={}, finalJsonDir={}, limit={}, temperature={}, numCtx={}",
                runId,
                datasetName,
                request.task(),
                request.contextType(),
                provider,
                request.modelName(),
                request.modelKey(),
                finalJsonDir,
                request.limit(),
                temperature,
                request.numCtx()
        );

        Map<String,Object> runtime = new TreeMap<>();
        if (provider == LlmProvider.OLLAMA) {
            runtime.put("baseUrl",ollamaProperties.getBaseUrl());
            runtime.put("timeoutSeconds",ollamaProperties.getTimeoutSeconds());
        } else {
            var settings = providerSettingsResolver.resolve(provider);
            runtime.put("baseUrl",settings.baseUrl()); runtime.put("timeoutSeconds",settings.timeoutSeconds());
        }
        AgentRunSnapshot snapshot = AgentRunSnapshot.capture(objectMapper, repositoryContextService, files, request, runtime);
        if (request.resumeRunId() != null && !request.resumeRunId().isBlank()) {
            var checkpoint = checkpointRepository.findById(runId).orElseThrow(() -> new IllegalArgumentException("Run not found"));
            if (!snapshot.sha256().equals(checkpoint.getAgentManifestSha256()))
                throw new IllegalArgumentException("Resume requires identical code, inputs, corpus and configuration; start a new run");
        }
        return new PreparedRun(runId, finalJsonDir, datasetName, temperature, files, snapshot);
    }

    private void startPreparedRun(PreparedRun run, RunExperimentRequest request, Instant observationStartedAt) {
        if (!activeRuns.add(run.runId())) throw new IllegalStateException("Run is already active");
        boolean started = false;
        try {
            progressTracker.startRun(run.runId(), request, run.datasetName(), run.files().size(),run.snapshot().json(),run.snapshot().sha256());
            started = true;
            var checkpoint = checkpointRepository.findById(run.runId()).orElseThrow();
            checkpoint.freezeAgentManifest(PROTOCOL, run.snapshot().json(), run.snapshot().sha256());
            checkpointRepository.save(checkpoint);
            observation.start(run.runId(), observationStartedAt, request.resumeRunId()!=null && !request.resumeRunId().isBlank());
        } catch (RuntimeException ex) {
            activeRuns.remove(run.runId());
            try { if (started) progressTracker.fail(run.runId(), ex); } finally { if (started) progressTracker.releaseRun(run.runId()); }
            throw ex;
        }
    }

    private RunExperimentResponse executePreparedRun(PreparedRun preparedRun, RunExperimentRequest request) throws IOException {
        Instant runStartedAt = Instant.now();
        int saved = repository.findByRunId(preparedRun.runId()).size();
        Set<String> alreadySaved = repository.findByRunId(preparedRun.runId()).stream()
                .map(ExperimentRunResult::getDatasetItemId).collect(java.util.stream.Collectors.toSet());
        LlmProvider provider = LlmProvider.fromRequest(request.provider());
        
        ObservabilityChatLanguageModel chatModel = new ObservabilityChatLanguageModel(buildChatModel(request, preparedRun.temperature()));

        for (Path file : preparedRun.files()) {
            Instant itemStartedAt = Instant.now();
            JsonNode data = preparedRun.snapshot().items().get(file);
            String datasetItemId = requiredText(data, "id");
            if (alreadySaved.contains(datasetItemId)) {
                continue;
            }
            progressTracker.markItemStarted(preparedRun.runId(), datasetItemId, saved + 1, preparedRun.files().size());
            
            // Generate standard prompts
            PromptPair prompt = promptBuilder.build(data, request.task(), request.contextType());
            
            // --- AGENTIC ENHANCEMENT: Fetch the repo context markdown ---
            String repoFullName = requiredText(data, "full_name");
            RepositoryContext repoContext = preparedRun.snapshot().documents().get(repoFullName);
            String backend = agenticBackend(provider);
            chatModel.onInvocation(call -> {
                var trace = new br.com.llmcodereview.experiment.domain.ExperimentModelInvocation();
                trace.runId = preparedRun.runId(); trace.datasetItemId = datasetItemId;
                trace.task = request.task(); trace.contextType = request.contextType();
                trace.modelName = request.modelName(); trace.callPhase = call.phase();
                trace.protocolVersion = PROTOCOL; trace.verifierEnabled = request.useVerifier();
                trace.sequenceNumber = call.sequence(); trace.messagesJson = call.messagesJson();
                trace.toolsJson = call.toolsJson(); trace.responseJson = call.responseJson();
                trace.errorMessage = call.errorMessage(); trace.startedAt = call.startedAt();
                trace.finishedAt = call.finishedAt(); trace.latencyMillis = call.latencyMillis();
                trace.inputTokensActual = tokenCount(call.usage(), "input");
                trace.outputTokensActual = tokenCount(call.usage(), "output");
                trace.totalTokensActual = tokenCount(call.usage(), "total");
                invocationRepository.save(trace);
            });
            Map<String, String> evidenceSources = AuthorizedEvidenceSources.from(data, request.contextType());

            String contextManifest = promptBuilder.describeAvailableContext(request.task(), request.contextType())
                    .replace("guidelines/structure", "guidelines (document only, no source code)");
            AiContextPlanner planner = AiServices.builder(AiContextPlanner.class)
                    .chatLanguageModel(chatModel)
                    .build();

            progressTracker.markModelCall(preparedRun.runId(), datasetItemId);
            chatModel.beginPhase("CONTEXT_PLANNING");
            Instant planningStartedAt = Instant.now();
            String planningResponse;
            String planningFailure = null;
            try { planningResponse = planner.planContext(contextManifest, prompt.userPrompt()); }
            catch (RuntimeException ex) {
                // A provider failure is already audited. Persistence failures must still stop the run.
                if (!chatModel.lastInvocationRecorded()) throw ex;
                planningResponse = null;
                planningFailure = "Planning invocation failed; continued with an authorized-input focus.";
            }
            Instant planningFinishedAt = Instant.now();
            TokenUsage planningUsage = chatModel.usage();
            ContextPlan contextPlan = parseContextPlan(planningResponse);
            String planningPrompt = chatModel.actualPrompt();
            modelCallTraceRepository.save(new ExperimentModelCallTrace(
                    preparedRun.runId(), null, datasetItemId, request.task(), request.contextType(),
                    backend, request.modelName(), "AGENT", "CONTEXT_PLANNING", 1,
                    planningPrompt.length(),
                    planningResponse == null ? 0 : planningResponse.length(),
                    tokenCount(planningUsage, "input"), tokenCount(planningUsage, "output"), tokenCount(planningUsage, "total"),
                    Duration.between(planningStartedAt, planningFinishedAt).toMillis(), null,
                    planningFailure != null ? planningFailure : contextPlan.valid() ? null : "Invalid planning JSON; used a deterministic focus from the authorized input.",
                    planningStartedAt, planningFinishedAt,
                    planningPrompt, planningResponse,
                    null, null, null, "CONTEXT_PLANNING", null, null
            ));

            RepositoryTools tools = new RepositoryTools(repoContext.content());
            String focus = contextPlan.valid() && !contextPlan.question().isBlank()
                    ? contextPlan.question() : String.join(" ", RepositoryGuidelineIndex.terms(prompt.userPrompt()));
            String retrievedRepoBrief = tools.prepareRepositoryReviewBrief(focus);
            String systemPromptWithBrief = augmentSystemPrompt(
                    prompt.systemPrompt(), contextManifest, contextPlan, retrievedRepoBrief)
                    + "\nAllowed benchmark evidence source IDs: " + evidenceSources.keySet()
                    + "\nAgent protocol: " + PROTOCOL;
            AiMergeDecisionVerifier verifier = (sys, user, initial) -> new AgentReviewRunner(objectMapper)
                    .verify(chatModel, tools, sys, user, initial);

            progressTracker.markModelCall(preparedRun.runId(), datasetItemId);
            chatModel.beginPhase("REVIEW");
            tools.beginPhase("REVIEW");
            Instant startedAt = Instant.now();
            
            // 3. Agent Execution
            String initialResponseText = new AgentReviewRunner(objectMapper).review(
                    chatModel, tools, systemPromptWithBrief, prompt.userPrompt());
            Instant reviewFinishedAt = Instant.now();
            TokenUsage reviewUsage = chatModel.usage();
            String reviewPrompt = chatModel.actualPrompt();
            tools.attachSchemas(chatModel.toolSchemas());
            Map<String, String> reviewedSources = new java.util.LinkedHashMap<>(evidenceSources);
            reviewedSources.putAll(tools.returnedSources());
            chatModel.beginPhase("VERIFICATION");
            tools.beginPhase("VERIFICATION");
            VerificationOutcome verification = verifyTask1Decision(
                    request.task(),
                    verifier,
                    systemPromptWithBrief,
                    prompt.userPrompt(),
                    initialResponseText,
                    preparedRun.runId(),
                    datasetItemId,
                    request.contextType(),
                    backend,
                    request.modelName(),
                    request.useVerifier(),
                    evidenceSources,
                    tools
            );
            TokenUsage verifierUsage = chatModel.usage();
            String responseText = verification.finalResponse();

            Instant itemFinishedAt = verification.verifierFinishedAt() == null
                    ? reviewFinishedAt : verification.verifierFinishedAt();
            double latencySeconds = Duration.between(itemStartedAt, itemFinishedAt).toMillis() / 1000.0;
            log.info(
                    "Agentic Model response received: runId={}, id={}, latencySeconds={}, responseChars={}",
                    preparedRun.runId(),
                    datasetItemId,
                    latencySeconds,
                    responseText.length()
            );

            ExperimentRunResult result = resultFactory.create(
                    preparedRun.runId(),
                    preparedRun.datasetName(),
                    data,
                    file,
                    request.task(),
                    request.contextType(),
                    backend,
                    request.modelName(),
                    request.modelKey(),
                    preparedRun.temperature(),
                    request.numCtx(),
                    systemPromptWithBrief
                            + "\n[verifier_enabled=" + request.useVerifier() + "]"
                            + "\n\n[Included Repo Context Length: " + repoContext.contentChars() + " chars, sha256=" + repoContext.contentSha256() + "]",
                    prompt.userPrompt(),
                    responseText,
                    latencySeconds
            );
            if (reviewPrompt == null || reviewPrompt.isBlank()) {
                reviewPrompt = renderedPrompt(AiCodeReviewer.class, "reviewCode",
                        Map.of("sysPrompt", systemPromptWithBrief, "userPrompt", prompt.userPrompt()));
            }
            final String capturedReviewPrompt = reviewPrompt;
            itemTransaction.executeWithoutResult(status -> {
            ExperimentRunResult savedResult = repository.save(result);
            ExperimentModelCallTrace reviewTrace = new ExperimentModelCallTrace(
                    preparedRun.runId(), savedResult.getId(), datasetItemId, request.task(), request.contextType(),
                    backend, request.modelName(), "AGENT", "REVIEW", 2,
                    capturedReviewPrompt.length(), initialResponseText.length(),
                    tokenCount(reviewUsage, "input"), tokenCount(reviewUsage, "output"), tokenCount(reviewUsage, "total"),
                    Duration.between(startedAt, reviewFinishedAt).toMillis(), extractBooleanField(initialResponseText, "is_merged"), null,
                    startedAt, reviewFinishedAt,
                    capturedReviewPrompt, initialResponseText,
                    verification.initialDecision(), verification.verifierDecision(), verification.finalDecision(),
                    verification.decisionChangeReason(), null, null
            );
            reviewTrace.setEvidenceLocationVerified(decisionPolicy.hasVerifiedCitations(initialResponseText, reviewedSources));
            modelCallTraceRepository.save(reviewTrace);
            if (verification.verifierResponse() != null) {
                String verifierPrompt = chatModel.actualPrompt();
                tools.attachSchemas(chatModel.toolSchemas());
                ExperimentModelCallTrace verifierTrace = new ExperimentModelCallTrace(
                        preparedRun.runId(), savedResult.getId(), datasetItemId, request.task(), request.contextType(),
                        backend, request.modelName(), "AGENT", "VERIFICATION", 3,
                        verifierPrompt.length(),
                        verification.verifierResponse().length(),
                        tokenCount(verifierUsage, "input"), tokenCount(verifierUsage, "output"), tokenCount(verifierUsage, "total"),
                        verification.verifierLatencyMillis(),
                        verification.verifierDecision(), null, verification.verifierStartedAt(),
                        verification.verifierFinishedAt(),
                        verifierPrompt,
                        verification.verifierResponse(), verification.initialDecision(),
                        verification.verifierDecision(), verification.finalDecision(),
                        verification.decisionChangeReason(), verification.evidenceBasis(),
                        verification.evidenceLocation()
                );
                verifierTrace.setEvidenceLocationVerified(
                        decisionPolicy.hasVerifiedCitations(verification.verifierResponse(), verificationSources(evidenceSources, tools)));
                modelCallTraceRepository.save(verifierTrace);
            }
            saveToolCallTraces(preparedRun, request, datasetItemId, repoFullName, repoContext, backend, savedResult, tools);
            });
            saved++;
            progressTracker.markItemSaved(preparedRun.runId());
        }

        return new RunExperimentResponse(
                saved,
                preparedRun.runId(),
                preparedRun.datasetName(),
                request.task(),
                request.contextType(),
                request.modelName(),
                request.modelKey()
        );
    }

    private int jsonNumericStem(Path path) {
        String fileName = path.getFileName().toString();
        String stem = fileName.substring(0, fileName.length() - ".json".length());
        return Integer.parseInt(stem);
    }

    private String requiredText(JsonNode data, String fieldName) {
        JsonNode value = data.get(fieldName);
        if (value == null || value.isNull()) {
            throw new IllegalArgumentException("Missing required dataset field: " + fieldName);
        }
        return value.asText();
    }

    ChatLanguageModel buildChatModel(RunExperimentRequest request, double temperature) {
        LlmProvider provider = LlmProvider.fromRequest(request.provider());
        return switch (provider) {
            case OLLAMA -> {
                OllamaChatModel.OllamaChatModelBuilder builder = OllamaChatModel.builder()
                        .baseUrl(ollamaProperties.getBaseUrl())
                        .modelName(request.modelName())
                        .temperature(temperature)
                        .timeout(Duration.ofSeconds(ollamaProperties.getTimeoutSeconds()))
                        .maxRetries(0)
                        .numPredict(2048);

                if (request.numCtx() != null && request.numCtx() > 0) {
                    builder.numCtx(request.numCtx());
                }

                yield builder.build();
            }
            case DASHSCOPE, OPENAI, DEEPSEEK -> {
                LlmProviderSettingsResolver.ProviderSettings settings = providerSettingsResolver.resolve(provider);
                yield OpenAiChatModel.builder()
                        .baseUrl(settings.baseUrl())
                        .apiKey(settings.apiKey())
                        .modelName(request.modelName())
                        .temperature(temperature)
                        .timeout(Duration.ofSeconds(settings.timeoutSeconds()))
                        .maxRetries(0)
                        .maxCompletionTokens(provider == LlmProvider.OPENAI ? 2048 : null)
                        .maxTokens(provider == LlmProvider.OPENAI ? null : 2048)
                        .build();
            }
        };
    }

    private String agenticBackend(LlmProvider provider) {
        return switch (provider) {
            case OLLAMA -> "langchain4j-ollama-agentic-repo-retrieval-v2";
            case DASHSCOPE -> "langchain4j-dashscope-agentic-repo-retrieval-v2";
            case OPENAI -> "langchain4j-openai-agentic-repo-retrieval-v2";
            case DEEPSEEK -> "langchain4j-deepseek-agentic-repo-retrieval-v2";
        };
    }

    private String augmentSystemPrompt(
            String baseSystemPrompt,
            String contextManifest,
            ContextPlan contextPlan,
            String retrievedRepoBrief
    ) {
        return baseSystemPrompt
                + "\n\nContext inventory used for this item:\n" + contextManifest
                + "\nRepository pre-retrieval is mandatory; tools remain available."
                + "\nPlanner focus valid: " + contextPlan.valid()
                + "\nFocused repository excerpts:\n" + retrievedRepoBrief
                + "\nExternal snapshot is not pinned to the historical PR. Verify scope and version applicability."
                + "\nMissing documentation is unresolved, not a defect or approval.";
    }

    private VerificationOutcome verifyTask1Decision(
            Integer task,
            AiMergeDecisionVerifier verifier,
            String systemPrompt,
            String userPrompt,
            String initialResponseText,
            String runId,
            String datasetItemId,
            Integer contextType,
            String backend,
            String modelName,
            boolean verifierEnabled,
            Map<String, String> evidenceSources,
            RepositoryTools tools
    ) {
        Boolean initialDecision = extractBooleanField(initialResponseText, "is_merged");
        if (!verifierEnabled) {
            return new VerificationOutcome(initialResponseText, null, initialResponseText,
                    initialDecision, null, initialDecision, "VERIFIER_DISABLED", null, null, 0,
                    null, null, false);
        }
        if (task == null || task != 1) {
            return new VerificationOutcome(initialResponseText, null, initialResponseText,
                    initialDecision, null, initialDecision, "NOT_TASK_1", null, null, 0,
                    null, null, false);
        }

        // Restore the qualification-era verifier contract: only positive decisions are
        // rechecked, and only a high-confidence concrete blocker can overturn them.
        if (!Boolean.TRUE.equals(initialDecision)) {
            return new VerificationOutcome(initialResponseText, null, initialResponseText,
                    initialDecision, null, initialDecision, "INITIAL_REJECTION_RETAINED", null, null, 0,
                    null, null, false);
        }

        Instant verifierStartedAt = Instant.now();
        String verifierResponse = verifier.verifyPositiveDecision(systemPrompt, userPrompt, initialResponseText);
        Instant verifierFinishedAt = Instant.now();
        Boolean verifierDecision = extractBooleanField(verifierResponse, "is_merged");
        Boolean hasBlocker = extractBooleanField(verifierResponse, "has_blocker");
        String confidence = extractTextField(verifierResponse, "blocker_confidence");
        var adjudication = decisionPolicy.adjudicate(initialResponseText, verifierResponse,
                verificationSources(evidenceSources, tools));
        boolean highConfidenceBlocker = adjudication.concreteBlocker();
        if (highConfidenceBlocker) {
            log.info(
                    "Qualification-era merge verifier overturned positive decision: runId={}, datasetItemId={}, confidence={}",
                    runId, datasetItemId, confidence
            );
            return new VerificationOutcome(initialResponseText, verifierResponse, verifierResponse,
                    initialDecision, verifierDecision, verifierDecision,
                    "HIGH_CONFIDENCE_BLOCKER",
                    verifierStartedAt, verifierFinishedAt,
                    Duration.between(verifierStartedAt, verifierFinishedAt).toMillis(),
                    adjudication.evidenceBasis(), adjudication.evidenceLocation(), true);
        }
        return new VerificationOutcome(
                initialResponseText, verifierResponse, initialResponseText,
                initialDecision, verifierDecision, initialDecision,
                "VERIFIER_DID_NOT_CONFIRM_HIGH_CONFIDENCE_BLOCKER",
                verifierStartedAt, verifierFinishedAt,
                Duration.between(verifierStartedAt, verifierFinishedAt).toMillis(),
                null, null, false
        );
    }

    private Map<String, String> verificationSources(Map<String, String> benchmark, RepositoryTools tools) {
        Map<String, String> sources = new java.util.LinkedHashMap<>(benchmark);
        sources.putAll(tools.returnedSources());
        return sources;
    }

    private Long tokenCount(TokenUsage usage, String kind) {
        if (usage == null) return null;
        Integer value = switch (kind) {
            case "input" -> usage.inputTokenCount();
            case "output" -> usage.outputTokenCount();
            case "total" -> usage.totalTokenCount();
            default -> null;
        };
        return value == null ? null : value.longValue();
    }

    /** Reconstructs the message sent by LangChain4j, including interface annotations. */
    private String renderedPrompt(Class<?> aiInterface, String methodName, Map<String, String> variables) {
        try {
            Method method = java.util.Arrays.stream(aiInterface.getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(methodName))
                    .findFirst()
                    .orElseThrow();
            SystemMessage system = method.getAnnotation(SystemMessage.class);
            UserMessage user = method.getAnnotation(UserMessage.class);
            String systemText = system == null ? "" : String.join(system.delimiter(), system.value());
            String userText = user == null ? "" : String.join(user.delimiter(), user.value());
            for (Map.Entry<String, String> entry : variables.entrySet()) {
                systemText = systemText.replace("{{" + entry.getKey() + "}}", entry.getValue());
                userText = userText.replace("{{" + entry.getKey() + "}}", entry.getValue());
            }
            return "SYSTEM MESSAGE (" + aiInterface.getSimpleName() + "):\n" + systemText
                    + "\n\nUSER MESSAGE:\n" + userText;
        } catch (RuntimeException ex) {
            return variables.toString();
        }
    }

    private ContextPlan parseContextPlan(String text) {
        JsonNode node = parseJson(text);
        if (node == null || !node.isObject()) {
            return new ContextPlan(false, "", false);
        }
        boolean needsContext = node.path("needs_additional_context").asBoolean(false);
        if (!node.path("needs_additional_context").isBoolean())
            return new ContextPlan(false, "", false);
        String requestedType = node.path("requested_context_type").asText("");
        if (needsContext && !"repository_guideline".equals(requestedType))
            return new ContextPlan(false, "", true);
        String question = node.path("context_question").asText("").trim();
        if (needsContext && question.isBlank()) {
            return new ContextPlan(false, "", false);
        }
        return new ContextPlan(needsContext, question, true);
    }

    private Boolean extractBooleanField(String text, String fieldName) {
        JsonNode node = parseJson(text);
        if (node == null) {
            return null;
        }
        if (node.isBoolean() && "is_merged".equals(fieldName)) {
            return node.asBoolean();
        }
        JsonNode value = node.get(fieldName);
        return value != null && value.isBoolean() ? value.asBoolean() : null;
    }

    private String extractTextField(String text, String fieldName) {
        JsonNode node = parseJson(text);
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(fieldName);
        return value != null && value.isTextual() ? value.asText() : null;
    }

    private JsonNode parseJson(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(stripCodeFence(text));
        } catch (Exception ex) {
            return null;
        }
    }

    private String stripCodeFence(String text) {
        String cleanText = text.trim();
        Matcher matcher = CODE_BLOCK_PATTERN.matcher(cleanText);
        return matcher.find() ? matcher.group(1).trim() : cleanText;
    }

    private void saveToolCallTraces(
            PreparedRun preparedRun,
            RunExperimentRequest request,
            String datasetItemId,
            String repoFullName,
            RepositoryContext repoContext,
            String backend,
            ExperimentRunResult savedResult,
            RepositoryTools tools
    ) {
        List<ExperimentToolCallTrace> traces = java.util.stream.IntStream.range(0, tools.toolCalls().size())
                .mapToObj(index -> {
                    var toolCall = tools.toolCalls().get(index);
                    return new ExperimentToolCallTrace(
                        preparedRun.runId(),
                        savedResult.getId(),
                        datasetItemId,
                        request.task(),
                        request.contextType(),
                        backend,
                        repoFullName,
                        repoContext.fileName(),
                        repoContext.path(),
                        repoContext.found(),
                        repoContext.contentChars(),
                        repoContext.contentSha256(),
                        toolCall.toolName(),
                        toolCall.input(),
                        toolCall.outputChars(),
                        toolCall.outputSha256(),
                        toolCall.outputPreview(),
                        toolCall.durationMillis(),
                        toolCall.calledAt(),
                        "CONTEXT_RETRIEVAL".equals(toolCall.callPhase()) ? "SERVICE_PREFETCH" : "AGENT",
                        toolCall.callPhase(),
                        index + 1,
                        toolResultStatus(toolCall.outputPreview()),
                        toolCall.toolSchema()
                    );
                })
                .toList();
        if (!traces.isEmpty()) {
            toolCallTraceRepository.saveAll(traces);
            log.info(
                    "Saved {} tool call trace(s): runId={}, datasetItemId={}, resultId={}",
                    traces.size(),
                    preparedRun.runId(),
                    datasetItemId,
                    savedResult.getId()
            );
        } else {
            log.warn(
                    "Agentic result completed without tool calls: runId={}, datasetItemId={}, task={}, contextType={}, repo={}",
                    preparedRun.runId(),
                    datasetItemId,
                    request.task(),
                    request.contextType(),
                    repoFullName
            );
        }
    }

    private String toolPhase(String toolName) {
        return switch (toolName) {
            case "prepareRepositoryReviewBrief" -> "BRIEF";
            case "searchRepositoryGuidelines" -> "GUIDELINE_SEARCH";
            case "readRepositoryGuidelines" -> "GUIDELINE_READ";
            default -> "REPOSITORY_CONTEXT";
        };
    }

    private String toolResultStatus(String output) {
        if (output == null || output.isBlank()) return "EMPTY";
        String normalized = output.toLowerCase(Locale.ROOT);
        if (normalized.contains("budget_exhausted")) return "BUDGET_EXHAUSTED";
        if (normalized.contains("no matches found") || normalized.contains("no repository guidelines")
                || normalized.contains("no relevant repository guidelines")) return "NO_MATCH";
        return "MATCH";
    }

    private Exception asException(Exception ex) {
        return ex;
    }

    private Exception asException(Throwable throwable) {
        return throwable instanceof Exception ex ? ex : new RuntimeException(throwable);
    }

    private record PreparedRun(
            String runId,
            Path finalJsonDir,
            String datasetName,
            double temperature,
            List<Path> files,
            AgentRunSnapshot snapshot
    ) {
    }

    private static boolean configureOpenAiSerializer() {
        try {
            java.lang.reflect.Field field = dev.ai4j.openai4j.Json.class.getDeclaredField("OBJECT_MAPPER");
            field.setAccessible(true);
            ObjectMapper mapper = (ObjectMapper) field.get(null);
            mapper.registerModule(new OpenAiChatRequestModule());
            return true;
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Could not configure OpenAI request serializer", ex);
        }
    }

    private static final class OpenAiChatRequestModule extends com.fasterxml.jackson.databind.module.SimpleModule {
        @Override
        public void setupModule(SetupContext context) {
            super.setupModule(context);
            context.addBeanSerializerModifier(new OpenAiChatRequestSerializerModifier());
        }
    }

    private static final class OpenAiChatRequestSerializerModifier extends com.fasterxml.jackson.databind.ser.BeanSerializerModifier {
        @Override
        public com.fasterxml.jackson.databind.JsonSerializer<?> modifySerializer(
                com.fasterxml.jackson.databind.SerializationConfig config,
                com.fasterxml.jackson.databind.BeanDescription beanDesc,
                com.fasterxml.jackson.databind.JsonSerializer<?> serializer
        ) {
            if (dev.ai4j.openai4j.chat.ChatCompletionRequest.class.isAssignableFrom(beanDesc.getBeanClass())
                    && serializer instanceof com.fasterxml.jackson.databind.ser.std.BeanSerializerBase base) {
                return new OpenAiChatRequestSerializer(base);
            }
            return serializer;
        }
    }

    private static final class OpenAiChatRequestSerializer extends com.fasterxml.jackson.databind.ser.BeanSerializer {
        OpenAiChatRequestSerializer(com.fasterxml.jackson.databind.ser.std.BeanSerializerBase src) {
            super(src);
        }

        @Override
        protected void serializeFields(
                Object bean,
                com.fasterxml.jackson.core.JsonGenerator gen,
                com.fasterxml.jackson.databind.SerializerProvider provider
        ) throws IOException {
            super.serializeFields(bean, gen, provider);
            if (bean instanceof dev.ai4j.openai4j.chat.ChatCompletionRequest req && requiresReasoningEffortNone(req)) {
                gen.writeStringField("reasoning_effort", "none");
            }
        }

        private static boolean requiresReasoningEffortNone(dev.ai4j.openai4j.chat.ChatCompletionRequest req) {
            if (req.model() == null) {
                return false;
            }
            String model = req.model().toLowerCase(Locale.ROOT);
            return model.contains("luna") || model.startsWith("gpt-5") || model.startsWith("gpt-6");
        }
    }

    private record ContextPlan(boolean needsAdditionalContext, String question, boolean valid) {
    }

    private record VerificationOutcome(
            String initialResponse,
            String verifierResponse,
            String finalResponse,
            Boolean initialDecision,
            Boolean verifierDecision,
            Boolean finalDecision,
            String decisionChangeReason,
            Instant verifierStartedAt,
            Instant verifierFinishedAt,
            long verifierLatencyMillis,
            String evidenceBasis,
            String evidenceLocation,
            boolean concreteBlocker
    ) {
    }
}
