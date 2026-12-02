import { CommonModule } from '@angular/common';
import { Component, Input, OnChanges, OnDestroy, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { ExperimentApi, RunUsage } from '../experiment-api';

export function comparisonIssues(a: RunUsage, b: RunUsage): string[] {
  const issues: string[] = [];
  for (const [key, label] of [ ['task', 'Task'], ['contextType', 'nível Ck'], ['modelName', 'modelo'],
    ['provider', 'provedor'], ['temperature', 'temperatura'], ['numCtx', 'num ctx'], ['itemsFingerprint', 'conteúdo dos itens'] ] as const) {
    if (a[key] == null || b[key] == null || a[key] !== b[key]) issues.push(`${label}: diferente ou indisponível`);
  }
  if ([a,b].some(r => r.status !== 'COMPLETED' || r.savedItems !== r.selectedItems)) issues.push('Execução incompleta');
  if ([a,b].some(r => !r.attemptCoverageKnown || r.recordSource !== 'INVOCATIONS')) issues.push('Cobertura histórica de chamadas não confirmada');
  if ([a,b].some(r => r.totals.missingInput || r.totals.missingOutput || r.totals.missingTotal)) issues.push('Tokens parcialmente indisponíveis');
  if (a.wallTimeBasis !== b.wallTimeBasis) issues.push('Definições diferentes para o tempo total');
  return issues;
}

@Component({
  selector: 'app-run-usage', imports: [CommonModule, FormsModule],
  templateUrl: './run-usage.component.html', styleUrl: './run-usage.component.css',
})
export class RunUsageComponent implements OnChanges, OnDestroy {
  @Input() runId = '';
  @Input() refreshKey = '';
  private readonly api = inject(ExperimentApi);
  private mainRequest?: Subscription;
  private compareRequest?: Subscription;
  private exportRequest?: Subscription;
  private loadedId = '';
  readonly usage = signal<RunUsage | null>(null);
  readonly other = signal<RunUsage | null>(null);
  readonly error = signal('');
  readonly comparisonError = signal('');
  comparisonRunId = '';
  ngOnChanges(): void {
    this.mainRequest?.unsubscribe();
    if (this.loadedId !== this.runId) {
      this.compareRequest?.unsubscribe(); this.other.set(null); this.usage.set(null);
      this.comparisonRunId = ''; this.comparisonError.set(''); this.loadedId = this.runId;
    }
    this.error.set('');
    if (!this.runId.trim()) return;
    this.mainRequest = this.api.getRunUsage(this.runId.trim()).subscribe({
      next: r => this.usage.set(r), error: () => this.error.set('Consumo indisponível para esta execução.'),
    });
  }
  compare(): void {
    this.compareRequest?.unsubscribe(); this.other.set(null); this.comparisonError.set('');
    if (!this.comparisonRunId.trim()) return;
    this.compareRequest = this.api.getRunUsage(this.comparisonRunId.trim()).subscribe({
      next: r => this.other.set(r), error: () => this.comparisonError.set('Não foi possível carregar a outra execução.'),
    });
  }
  issues(a: RunUsage, b: RunUsage): string[] { return comparisonIssues(a,b); }
  number(value: number | null): string { return value == null ? 'Indisponível' : value.toLocaleString('pt-BR'); }
  seconds(value: number | null): string { return value == null ? 'Indisponível' : `${(value/1000).toLocaleString('pt-BR', {maximumFractionDigits: 2})} s`; }
  exportCsv(run: RunUsage): void {
    this.exportRequest?.unsubscribe();
    this.exportRequest = this.api.exportRunUsage(run.runId).subscribe({next: blob => {
      const url = URL.createObjectURL(blob); const link = document.createElement('a');
      link.href = url; link.download = `consumo-${run.runId.replace(/[^a-zA-Z0-9-]/g,'')}.csv`;
      link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
    }, error: () => this.error.set('Falha ao exportar o consumo.')});
  }
  ngOnDestroy(): void { this.mainRequest?.unsubscribe(); this.compareRequest?.unsubscribe(); this.exportRequest?.unsubscribe(); }
}
