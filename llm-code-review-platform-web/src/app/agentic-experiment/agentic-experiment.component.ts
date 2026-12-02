import { task2EvaluationNote, task3EvaluationNote } from '../task2-evaluation';
import { RunUsageComponent } from '../run-usage/run-usage.component';
import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import {
  AgentManifest,
  AsyncRunExperimentResponse,
  ExperimentApi,
  RunDefinition,
  ExperimentResult,
  ExperimentRunProgress,
  RunExperimentRequest,
  RunExperimentResponse,
  TaskMetricsResponse,
  ToolCallTraceResponse,
} from '../experiment-api';
import { playExecutionCompletedSound, playExecutionErrorSound } from '../audio-feedback';

@Component({
  selector: 'app-agentic-experiment',
  imports: [CommonModule, FormsModule, RunUsageComponent],
  templateUrl: './agentic-experiment.component.html',
  styleUrl: './agentic-experiment.component.css',
})
export class AgenticExperimentComponent implements OnInit, OnDestroy {
  readonly task2EvaluationNote = task2EvaluationNote;
  readonly task3EvaluationNote = task3EvaluationNote;
  private readonly providerDefaults: Record<string, { modelName: string; modelKey: string }> = {
    ollama: { modelName: 'qwen2.5-coder:latest', modelKey: 'qwen2_5_coder_latest_local_agentic' },
    dashscope: { modelName: 'qwen3.5-plus', modelKey: 'qwen3_5_plus_dashscope_agentic' },
    openai: { modelName: 'gpt-4o-mini', modelKey: 'gpt_4o_mini_openai_agentic' },
    deepseek: { modelName: 'deepseek-chat', modelKey: 'deepseek_chat_deepseek_agentic' },
  };

  readonly request = signal<RunExperimentRequest>({
    task: 1,
    contextType: 1,
    provider: 'ollama',
    modelName: 'qwen2.5-coder:latest',
    modelKey: 'qwen2_5_coder_latest_local_agentic',
    finalJsonDir:
      'C:\\Users\\jonas\\OneDrive\\Documentos\\MESTRADO IFPB\\Dataset ContextCRBench\\ContextCRBench\\final_json',
    limit: 10,
    temperature: 0,
    numCtx: 0,
    datasetName: 'ContextCRBench-Agentic',
    repoContextMode: '',
    verifierEnabled: false,
  });

  readonly agentManifest = signal<AgentManifest | null>(null);
  readonly manifestDetails = computed(() => {
    try { return JSON.parse(this.agentManifest()?.manifestJson || 'null') as {
      selectedCount: number;
      contextType: number;
      verifierEnabled: boolean;
      selectedItems: { filename: string; sha256: string }[];
      budgets: { maxToolRounds: number; maxToolCalls: number; maxRetrievedChars: number; maxOutputTokens: number };
      latencySemantics: string;
    } | null; } catch { return null; }
  });

  readonly resultLimit = signal(50);
  readonly runIdFilter = signal('');
  readonly results = signal<ExperimentResult[]>([]);
  readonly running = signal(false);
  readonly loadingResults = signal(false);
  readonly loadingMetrics = signal(false);
  readonly loadingToolTraces = signal(false);
  readonly error = signal<string | null>(null);
  readonly runResponse = signal<RunExperimentResponse | null>(null);
  readonly asyncRunResponse = signal<AsyncRunExperimentResponse | null>(null);
  readonly progress = signal<ExperimentRunProgress | null>(null);
  readonly toolTraces = signal<ToolCallTraceResponse[]>([]);
  readonly toolTracesLoadedRunId = signal<string | null>(null);
  readonly toolTracesError = signal<string | null>(null);
  readonly metrics = signal<TaskMetricsResponse | null>(null);

  private progressTimerId: number | null = null;
  private readonly sessionKey = 'crbench:agentic:last-run';
  private terminalSoundRun: string | null = null;
  private resultsRevision = 0;
  private metricsRevision = 0;

  // Use all server-side results for the run, never the limited table page or mixed treatments.
  readonly taskOneMetrics = computed(() => {
    const metric = this.metrics();
    return {
      tp: metric?.tp ?? 0, fp: metric?.fp ?? 0, tn: metric?.tn ?? 0, fn: metric?.fn ?? 0,
      total: metric?.parsedItems ?? 0,
      accuracy: (metric?.accuracy ?? 0) * 100,
      precision: (metric?.precision ?? 0) * 100,
      recall: (metric?.recall ?? 0) * 100,
      f1: (metric?.f1 ?? 0) * 100,
    };
  });

  readonly displayedRunId = computed(
    () => this.runIdFilter() || this.asyncRunResponse()?.runId || this.runResponse()?.runId || '',
  );
  readonly isTaskOne = computed(() => this.request().task === 1);
  readonly summaryTitle = computed(() => `Resumo Task ${this.request().task}`);
  readonly summaryDescription = computed(() =>
    this.isTaskOne()
      ? 'Progresso da execucao, resultados salvos e rastros das ferramentas.'
      : 'Progresso da execucao e visualizacao dos resultados para a task selecionada.',
  );
  readonly hasMetrics = computed(() => this.metrics() !== null);
  readonly runDefinition = signal<RunDefinition | null>(null);
  readonly loadingDefinition = signal(false);
  readonly canResume = computed(() => this.progress()?.runId === this.runIdFilter()
    && this.progress()?.status === 'PAUSED_RETRYABLE' && this.runDefinition()?.resumeSupported === true);

  startNewExperiment(): void {
    this.request.update(current => ({...current, resumeRunId: undefined}));
    this.runExperiment();
  }
  loadSelectedRun(): void {
    const runId = this.runIdFilter().trim();
    this.runIdFilter.set(runId);
    if (!runId) return;
    this.loadDefinition(runId, true);
  }
  private loadDefinition(runId: string, refresh = false): void {
    this.runDefinition.set(null); this.loadingDefinition.set(true);
    this.api.getRunDefinition(runId).subscribe({
      next: definition => {
        if (runId !== this.runIdFilter()) return;
        this.runDefinition.set(definition); this.loadingDefinition.set(false);
        if (definition.request) this.request.set({...definition.request, resumeRunId: undefined});
        if (refresh) { this.pollProgress(runId); this.loadResults(runId); }
      },
      error: err => {
        if (runId !== this.runIdFilter()) return;
        this.loadingDefinition.set(false); this.error.set(this.formatError(err));
      },
    });
  }

  readonly progressPercent = computed(() => {
    const current = this.progress();
    if (!current || current.totalItems === 0) {
      return 0;
    }
    return (current.processedItems / current.totalItems) * 100;
  });

  readonly noToolTraceMessage = computed(() => {
    if (this.toolTracesError()) return this.toolTracesError();
    if (this.loadingToolTraces()) {
      return '';
    }
    if (!this.displayedRunId()) {
      return '';
    }
    if (this.toolTracesLoadedRunId() !== this.displayedRunId()) return '';
    if (this.toolTraces().length > 0) {
      return '';
    }
    return 'A consulta foi concluída e não encontrou rastros de ferramentas para esta execução.';
  });

  constructor(private readonly api: ExperimentApi) {}

  ngOnInit(): void {
    this.restoreLastRun();
  }

  ngOnDestroy(): void {
    this.clearProgressTimer();
  }

  updateRequest<K extends keyof RunExperimentRequest>(key: K, value: RunExperimentRequest[K]): void {
    this.request.update((current) => ({ ...current, [key]: value }));
  }

  updateProvider(provider: string): void {
    const defaults = this.providerDefaults[provider] ?? this.providerDefaults['ollama'];
    this.request.update((current) => ({
      ...current,
      provider,
      modelName: defaults.modelName,
      modelKey: defaults.modelKey,
    }));
  }

  updateRunIdFilter(value: string): void {
    this.clearProgressTimer();
    this.runIdFilter.set(value);
    this.runDefinition.set(null); this.loadingDefinition.set(false);
    this.progress.set(null); this.metrics.set(null); this.results.set([]); this.running.set(false);
  }

  clearRunIdFilter(): void {
    this.updateRunIdFilter('');
    this.loadResults();
  }

  runExperiment(): void {
    this.running.set(true);
    this.error.set(null);
    this.runResponse.set(null);
    this.asyncRunResponse.set(null);
    this.progress.set(null);
    this.terminalSoundRun = null;
    this.toolTraces.set([]);
    this.agentManifest.set(null);

    this.clearProgressTimer();

    this.api.runExperimentAgenticAsync(this.request()).subscribe({
      next: (response) => {
        this.asyncRunResponse.set(response);
        this.runIdFilter.set(response.runId);
        this.loadDefinition(response.runId);
        this.request.update((current) => ({ ...current, resumeRunId: undefined }));
        this.persistLastRun(response.runId);
        this.loadAgentMetadata(response.runId);
        this.pollProgress(response.runId);
      },
      error: (err) => {
        this.error.set(this.formatError(err));
        this.running.set(false);
      },
    });
  }

  private persistLastRun(runId: string): void {
    localStorage.setItem(this.sessionKey, JSON.stringify({ runId, request: this.request() }));
  }

  private restoreLastRun(): void {
    try {
      const raw = localStorage.getItem(this.sessionKey);
      if (!raw) return;
      const saved = JSON.parse(raw) as { runId?: string; request?: RunExperimentRequest };
      if (!saved.runId) return;
      if (saved.request) {
        const request = { ...saved.request } as RunExperimentRequest & { agentProtocol?: unknown };
        delete request.agentProtocol;
        this.request.set({ ...request, verifierEnabled: request.verifierEnabled === true });
      }
      this.runIdFilter.set(saved.runId);
      this.loadDefinition(saved.runId, true);
    } catch {
      localStorage.removeItem(this.sessionKey);
    }
  }

  resumeExperiment(): void {
    const runId = this.runIdFilter();
    if (!runId || !this.canResume() || this.running() || this.loadingDefinition()) return;
    this.loadingDefinition.set(true);
    this.api.getRunDefinition(runId).subscribe({
      next: definition => {
        if (runId !== this.runIdFilter()) return;
        this.loadingDefinition.set(false);
        if (!definition.resumeSupported || !definition.request) {
          this.error.set('Execução histórica: inicie um novo Run ID nesta versão.'); return;
        }
        this.request.set({...definition.request, resumeRunId: runId});
        this.runExperiment();
      },
      error: err => { this.loadingDefinition.set(false); this.error.set(this.formatError(err)); },
    });
  }

  loadResults(runIdOverride?: string): void {
    const revision = ++this.resultsRevision;
    this.loadingResults.set(true);
    this.error.set(null);

    const current = this.request();
    const effectiveRunId = runIdOverride ?? this.runIdFilter();
    this.loadAgentMetadata(effectiveRunId);
    this.api
      .getResults({
        task: current.task,
        contextType: current.contextType,
        modelKey: current.modelKey,
        runId: effectiveRunId,
        limit: this.resultLimit(),
      })
      .subscribe({
        next: (results) => {
          if (revision !== this.resultsRevision || effectiveRunId !== this.runIdFilter()) return;
          this.results.set(results);
          this.loadingResults.set(false);
          this.loadMetrics(effectiveRunId, results);
        },
        error: (err) => {
          if (revision !== this.resultsRevision || effectiveRunId !== this.runIdFilter()) return;
          this.error.set(this.formatError(err));
          this.loadingResults.set(false);
          this.metrics.set(null);
        },
      });
  }

  loadMetrics(runIdOverride?: string, resultsOverride?: ExperimentResult[]): void {
    const revision = ++this.metricsRevision;
    this.loadingMetrics.set(true);
    const effectiveRunId = runIdOverride ?? this.runIdFilter();
    if (!effectiveRunId) {
      this.metrics.set(null);
      this.loadingMetrics.set(false);
      return;
    }
    const expectedBackend = this.currentBackend(resultsOverride ?? this.results());

    this.api.getMetrics(this.request().task, effectiveRunId).subscribe({
      next: (metricsList) => {
        if (revision !== this.metricsRevision || effectiveRunId !== this.runIdFilter()) return;
        const metric =
          metricsList.find(
            (item) => item.contextType === this.request().contextType && item.backend === expectedBackend,
          ) || null;
        this.metrics.set(metric);
        this.loadingMetrics.set(false);
      },
      error: () => {
        if (revision !== this.metricsRevision || effectiveRunId !== this.runIdFilter()) return;
        this.metrics.set(null);
        this.loadingMetrics.set(false);
      },
    });
  }

  pollProgress(runId: string): void {
    this.api.getProgress(runId).subscribe({
      next: (progress) => {
        if (this.runIdFilter() !== runId) return;
        this.progress.set(progress);

        if (progress.status === 'COMPLETED') {
          if (this.terminalSoundRun !== `${runId}:COMPLETED`) {
            this.terminalSoundRun = `${runId}:COMPLETED`;
            playExecutionCompletedSound();
          }
          this.running.set(false);
          this.clearProgressTimer();
          this.loadResults(runId);
          this.loadToolTraces(runId);
          return;
        }

        if (progress.status === 'FAILED' || progress.status === 'PAUSED_RETRYABLE') {
          if (this.terminalSoundRun !== `${runId}:ERROR`) {
            this.terminalSoundRun = `${runId}:ERROR`;
            playExecutionErrorSound();
          }
          this.running.set(false);
          this.error.set(progress.errorMessage || 'Execucao interrompida. Os itens salvos foram preservados.');
          this.clearProgressTimer();
          return;
        }

        this.running.set(true);
        this.scheduleNextPoll(runId);
      },
      error: (err) => {
        this.error.set(this.formatError(err));
        this.running.set(false);
        this.clearProgressTimer();
      },
    });
  }

  scheduleNextPoll(runId: string): void {
    this.clearProgressTimer();
    this.progressTimerId = window.setTimeout(() => this.pollProgress(runId), 1200);
  }

  clearProgressTimer(): void {
    if (this.progressTimerId !== null) {
      window.clearTimeout(this.progressTimerId);
      this.progressTimerId = null;
    }
  }

  formatPercent(value: number): string {
    return value.toFixed(2);
  }

  formatMetricPercent(value: number | null | undefined): string {
    if (value === null || value === undefined) {
      return '-';
    }
    return `${(value * 100).toFixed(2)}%`;
  }

  formatSeconds(value: number | null | undefined): string {
    if (value === null || value === undefined) {
      return '-';
    }
    return `${value.toFixed(1)}s`;
  }

  predictionLabel(item: ExperimentResult): string {
    return item.predictionSummary || '-';
  }

  groundTruthLabel(item: ExperimentResult): string {
    return item.groundTruthSummary || item.groundTruthJson || '-';
  }

  currentBackend(results: ExperimentResult[]): string {
    if (results[0]?.backend) {
      return results[0].backend;
    }

    return this.request().provider === 'deepseek'
      ? 'langchain4j-deepseek-agentic-repo'
      : this.request().provider === 'dashscope'
      ? 'langchain4j-dashscope-agentic-repo'
      : this.request().provider === 'openai'
        ? 'langchain4j-openai-agentic-repo'
        : 'langchain4j-ollama-agentic-repo';
  }

  usesBooleanBadge(item: ExperimentResult): boolean {
    return item.task === 1;
  }

  tablePreview(value: string | null | undefined, maxChars = 220): string {
    if (!value) {
      return '-';
    }
    const normalized = value.replace(/\s+/g, ' ').trim();
    if (normalized.length <= maxChars) {
      return normalized;
    }
    return `${normalized.slice(0, maxChars - 3)}...`;
  }

  loadToolTraces(runIdOverride?: string): void {
    const runId = runIdOverride ?? this.displayedRunId();
    if (!runId) {
      this.toolTraces.set([]);
      this.toolTracesLoadedRunId.set(null);
      this.toolTracesError.set(null);
      return;
    }

    this.toolTracesLoadedRunId.set(null);
    this.toolTracesError.set(null);
    this.loadingToolTraces.set(true);
    this.api.getToolTraces(runId).subscribe({
      next: (traces) => {
        if (runId !== this.displayedRunId()) return;
        this.toolTraces.set(traces);
        this.toolTracesLoadedRunId.set(runId);
        this.loadingToolTraces.set(false);
      },
      error: (err) => {
        if (runId !== this.displayedRunId()) return;
        this.toolTracesError.set('Não foi possível carregar os rastros. Isso não indica ausência de chamadas de ferramentas.');
        this.error.set(this.formatError(err));
        this.loadingToolTraces.set(false);
      },
    });
  }

  loadAgentMetadata(runId: string): void {
    if (!runId) { this.agentManifest.set(null); return; }
    this.api.getAgentManifest(runId).subscribe({
      next: (manifest) => { if (this.displayedRunId() === runId) this.agentManifest.set(manifest); },
      error: () => { if (this.displayedRunId() === runId) this.agentManifest.set(null); },
    });

  }

  private formatError(err: unknown): string {
    if (typeof err === 'object' && err !== null && 'message' in err) {
      return String((err as { message: unknown }).message);
    }

    return 'Falha ao comunicar com a API.';
  }
}
