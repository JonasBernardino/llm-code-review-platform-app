import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { Observable } from 'rxjs';

export interface RunExperimentRequest {
  task: number;
  contextType: number;
  provider: string;
  modelName: string;
  modelKey: string;
  finalJsonDir: string;
  limit: number;
  temperature: number;
  numCtx: number;
  datasetName: string;
  repoContextMode?: string;
  resumeRunId?: string;
  verifierEnabled?: boolean;
}

export interface AgentManifest {
  runId: string;
  protocolVersion: string;
  fingerprint: string;
  manifestJson: string;
}

export interface AgentPhaseCost {
  phase: string;
  calls: number;
  tokens: number | null;
  missingTokens: number;
  errors: number;
  millis: number;
}

export interface RunExperimentResponse {
  saved: number;
  runId: string;
  datasetName: string;
  task: number;
  contextType: number;
  modelName: string;
  modelKey: string;
}

export interface AsyncRunExperimentResponse {
  runId: string;
  status: string;
  requestedItems: number;
  datasetName: string;
  task: number;
  contextType: number;
  modelName: string;
  modelKey: string;
}

export interface ExperimentRunProgress {
  runId: string;
  status: string;
  totalItems: number;
  processedItems: number;
  savedItems: number;
  currentDatasetItemId: string | null;
  currentStep: string | null;
  errorMessage: string | null;
  startedAt: string;
  finishedAt: string | null;
  elapsedSeconds: number | null;
  estimatedRemainingSeconds: number | null;
  datasetName: string;
  task: number;
  contextType: number;
  modelName: string;
  modelKey: string;
}

export interface ExperimentResult {
  id: number;
  runId: string | null;
  datasetName: string;
  datasetItemId: string;
  task: number;
  contextType: number;
  backend: string;
  modelName: string;
  modelKey: string;
  temperature: number;
  numCtx: number | null;
  predictedIsMerged: string | null;
  predictedLinesJson: string | null;
  predictedComment: string | null;
  predictionSummary: string;
  groundTruthJson: string;
  groundTruthSummary: string;
  latencySeconds: number | null;
  createdAt: string;
  responseText: string;
  systemPrompt: string;
  userPrompt: string;
  responseParserVersion?: string | null;
  responseExtractionMethod?: string | null;
  responseParseError?: string | null;
  evaluationProtocol?: string | null;
}

export interface ResultFilters {
  task?: number;
  contextType?: number;
  modelKey?: string;
  runId?: string;
  limit?: number;
}

export interface TaskMetricsResponse {
  evaluationProtocol?: string | null;
  metricDenominator?: number | null;
  task: number;
  contextType: number;
  backend: string;
  totalItems: number;
  parsedItems: number;
  invalidItems: number;
  tp: number | null;
  fp: number | null;
  tn: number | null;
  fn: number | null;
  accuracy: number | null;
  precision: number | null;
  recall: number | null;
  f1: number | null;
  top1Accuracy: number | null;
  top3Accuracy: number | null;
  top5Accuracy: number | null;
  top10Accuracy: number | null;
  mrr: number | null;
  exactMatch: number | null;
  avgBleu: number | null;
  avgRouge1: number | null;
  avgRouge2: number | null;
  avgRougeL: number | null;
  avgEditSimilarity: number | null;
  avgTokenF1: number | null;
  avgLatency: number;
}

export interface ToolCallTraceResponse {
  id: number;
  runId: string;
  experimentRunResultId: number;
  datasetItemId: string;
  task: number;
  contextType: number;
  backend: string;
  repoFullName: string;
  repoContextFileName: string;
  repoContextPath: string;
  repoContextFound: boolean;
  repoContextChars: number;
  repoContextSha256: string;
  toolName: string;
  inputText: string | null;
  outputChars: number;
  outputSha256: string;
  outputPreview: string;
  durationMillis: number;
  callOrigin: string | null;
  callPhase: string | null;
  sequenceNumber: number | null;
  executionAttempt: number;
  resultStatus: string | null;
  calledAt: string;
}

export interface ModelCallTraceResponse {
  id: number;
  runId: string;
  experimentRunResultId: number | null;
  datasetItemId: string;
  task: number;
  contextType: number;
  backend: string;
  modelName: string;
  callOrigin: string;
  callPhase: string;
  sequenceNumber: number;
  executionAttempt: number;
  inputChars: number;
  outputChars: number;
  inputTokensEstimated: number;
  outputTokensEstimated: number;
  inputTokensActual: number | null;
  outputTokensActual: number | null;
  totalTokensActual: number | null;
  latencyMillis: number;
  decision: boolean | null;
  errorMessage: string | null;
  startedAt: string;
  finishedAt: string;
}

export interface UsageTotals {
  records: number; errorsRecorded: number; inputTokens: number | null;
  outputTokens: number | null; totalTokens: number | null;
  missingInput: number; missingOutput: number; missingTotal: number; modelMillis: number;
}
export interface RunUsage {
  runId: string; mode: string; status: string; task: number | null; contextType: number | null;
  modelName: string | null; provider: string | null; temperature: number | null; numCtx: number | null;
  selectedItems: number; savedItems: number; itemsFingerprint: string | null;
  recordSource: string; attemptCoverageKnown: boolean; wallTimeBasis: string; wallMillis: number | null;
  totals: UsageTotals; phases: {phase: string; usage: UsageTotals}[]; notices: string[];
}

export interface RunDefinition {
  runId: string; parserVersion: string | null; resumeSupported: boolean; request: RunExperimentRequest | null;
}

@Injectable({ providedIn: 'root' })
export class ExperimentApi {
  private readonly baseUrl = 'http://localhost:8080/api/experiments/context-crbench';

  constructor(private readonly http: HttpClient) {}

  runExperiment(request: RunExperimentRequest): Observable<RunExperimentResponse> {
    return this.http.post<RunExperimentResponse>(`${this.baseUrl}/run`, request);
  }

  runExperimentAsync(request: RunExperimentRequest): Observable<AsyncRunExperimentResponse> {
    return this.http.post<AsyncRunExperimentResponse>(`${this.baseUrl}/run-async`, request);
  }

  runExperimentAgentic(request: RunExperimentRequest): Observable<RunExperimentResponse> {
    return this.http.post<RunExperimentResponse>(`${this.baseUrl}/run-agentic`, request);
  }

  runExperimentAgenticAsync(request: RunExperimentRequest): Observable<AsyncRunExperimentResponse> {
    return this.http.post<AsyncRunExperimentResponse>(`${this.baseUrl}/run-async-agentic`, request);
  }

  getRunDefinition(runId: string): Observable<RunDefinition> {
    return this.http.get<RunDefinition>(`${this.baseUrl}/run-definition/${encodeURIComponent(runId)}`);
  }

  getRunUsage(runId: string): Observable<RunUsage> {
    return this.http.get<RunUsage>(`${this.baseUrl}/run-usage/${encodeURIComponent(runId)}`);
  }

  exportRunUsage(runId: string): Observable<Blob> {
    return this.http.get(`${this.baseUrl}/run-usage/${encodeURIComponent(runId)}/csv`, {responseType: 'blob'});
  }

  getAgentManifest(runId: string): Observable<AgentManifest> {
    return this.http.get<AgentManifest>(`${this.baseUrl}/agent-manifests/${encodeURIComponent(runId)}`);
  }

  getAgentCosts(runId: string): Observable<AgentPhaseCost[]> {
    return this.http.get<AgentPhaseCost[]>(`${this.baseUrl}/agent-costs`, {
      params: new HttpParams().set('runId', runId),
    });
  }

  getProgress(runId: string): Observable<ExperimentRunProgress> {
    return this.http.get<ExperimentRunProgress>(`${this.baseUrl}/progress/${runId}`);
  }

  getResults(filters: ResultFilters): Observable<ExperimentResult[]> {
    let params = new HttpParams();

    if (filters.task) {
      params = params.set('task', filters.task);
    }

    if (filters.contextType) {
      params = params.set('contextType', filters.contextType);
    }

    if (filters.modelKey?.trim()) {
      params = params.set('modelKey', filters.modelKey.trim());
    }

    if (filters.runId?.trim()) {
      params = params.set('runId', filters.runId.trim());
    }

    if (filters.limit) {
      params = params.set('limit', filters.limit);
    }

    return this.http.get<ExperimentResult[]>(`${this.baseUrl}/results`, { params });
  }

  getMetrics(task: number, runId?: string): Observable<TaskMetricsResponse[]> {
    let params = new HttpParams().set('task', task);
    if (runId?.trim()) {
      params = params.set('runId', runId.trim());
    }
    return this.http.get<TaskMetricsResponse[]>(`${this.baseUrl}/metrics`, { params });
  }

  getToolTraces(runId: string, datasetItemId?: string): Observable<ToolCallTraceResponse[]> {
    let params = new HttpParams().set('runId', runId);
    if (datasetItemId?.trim()) {
      params = params.set('datasetItemId', datasetItemId.trim());
    }
    return this.http.get<ToolCallTraceResponse[]>(`${this.baseUrl}/tool-traces`, { params });
  }

  getModelCallTraces(runId: string, datasetItemId?: string): Observable<ModelCallTraceResponse[]> {
    let params = new HttpParams().set('runId', runId);
    if (datasetItemId?.trim()) {
      params = params.set('datasetItemId', datasetItemId.trim());
    }
    return this.http.get<ModelCallTraceResponse[]>(`${this.baseUrl}/model-call-traces`, { params });
  }
}
