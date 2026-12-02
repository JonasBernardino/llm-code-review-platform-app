import { task2EvaluationNote, task3EvaluationNote } from '../task2-evaluation';
import { RunUsageComponent } from '../run-usage/run-usage.component';
import { CommonModule } from '@angular/common';
import { Component, OnDestroy, OnInit, computed, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import {
  AsyncRunExperimentResponse,
  ExperimentApi,
  RunDefinition,
  ExperimentResult,
  ExperimentRunProgress,
  RunExperimentRequest,
  RunExperimentResponse,
  TaskMetricsResponse,
} from '../experiment-api';
import { playExecutionCompletedSound, playExecutionErrorSound } from '../audio-feedback';

@Component({
  selector: 'app-classic-experiment',
  imports: [CommonModule, FormsModule, RunUsageComponent],
  templateUrl: './classic-experiment.component.html',
  styleUrl: './classic-experiment.component.css',
})
export class ClassicExperimentComponent implements OnInit, OnDestroy {
  readonly task2EvaluationNote = task2EvaluationNote;
  readonly task3EvaluationNote = task3EvaluationNote;
  private readonly providerDefaults: Record<string, { modelName: string; modelKey: string }> = {
    ollama: { modelName: 'qwen2.5-coder:latest', modelKey: 'qwen2_5_coder_latest_local' },
    dashscope: { modelName: 'qwen3.5-plus', modelKey: 'qwen3_5_plus_dashscope' },
    openai: { modelName: 'gpt-4o-mini', modelKey: 'gpt_4o_mini_openai' },
    deepseek: { modelName: 'deepseek-chat', modelKey: 'deepseek_chat_deepseek' },
  };

  readonly request = signal<RunExperimentRequest>({
    task: 1,
    contextType: 1,
    provider: 'ollama',
    modelName: 'qwen2.5-coder:latest',
    modelKey: 'qwen2_5_coder_latest_local',
    finalJsonDir:
      'C:\\Users\\jonas\\OneDrive\\Documentos\\MESTRADO IFPB\\Dataset ContextCRBench\\ContextCRBench\\final_json',
    limit: 10,
    temperature: 0,
    numCtx: 0,
    datasetName: 'ContextCRBench-final_json',
    repoContextMode: '',
  });

  readonly resultLimit = signal(50);
  readonly runIdFilter = signal('');
  readonly results = signal<ExperimentResult[]>([]);
  readonly running = signal(false);
  readonly loadingResults = signal(false);
  readonly loadingMetrics = signal(false);
  readonly error = signal<string | null>(null);
  readonly runResponse = signal<RunExperimentResponse | null>(null);
  readonly asyncRunResponse = signal<AsyncRunExperimentResponse | null>(null);
  readonly progress = signal<ExperimentRunProgress | null>(null);
  readonly metrics = signal<TaskMetricsResponse | null>(null);

  private resultsRevision = 0;
  private metricsRevision = 0;
  private progressTimerId: number | null = null;
  private readonly sessionKey = 'crbench:classic:last-run';
  private terminalSoundRun: string | null = null;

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
      ? 'Calculado com todos os resultados da execução selecionada.'
      : 'Visualizacao dos resultados carregados da consulta atual para a task selecionada.',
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

  constructor(private readonly api: ExperimentApi) {}

  ngOnInit(): void {
    this.loadResults();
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
    this.clearProgressTimer();

    this.api.runExperimentAsync(this.request()).subscribe({
      next: (response) => {
        this.asyncRunResponse.set(response);
        this.runIdFilter.set(response.runId);
        this.loadDefinition(response.runId);
        this.request.update((current) => ({ ...current, resumeRunId: undefined }));
        this.persistLastRun(response.runId);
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
      if (saved.request) this.request.set(saved.request);
      this.runIdFilter.set(saved.runId);
      this.loadDefinition(saved.runId);
      this.pollProgress(saved.runId);
      this.loadResults(saved.runId);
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

    const provider = this.request().provider || 'ollama';
    if (this.request().repoContextMode === 'STATIC') {
      return provider === 'ollama'
        ? 'ollama-static-repo'
        : provider === 'dashscope'
          ? 'dashscope-static-repo'
          : provider === 'deepseek'
            ? 'deepseek-static-repo'
            : 'openai-static-repo';
    }

    return provider === 'ollama'
      ? 'ollama'
      : provider === 'dashscope'
        ? 'dashscope'
        : provider === 'deepseek'
          ? 'deepseek'
          : 'openai';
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

  private formatError(err: unknown): string {
    if (typeof err === 'object' && err !== null && 'message' in err) {
      return String((err as { message: unknown }).message);
    }

    return 'Falha ao comunicar com a API.';
  }
}
