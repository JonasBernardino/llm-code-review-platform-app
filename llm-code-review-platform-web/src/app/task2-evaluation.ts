import { TaskMetricsResponse } from './experiment-api';

export function task2EvaluationNote(metric: TaskMetricsResponse | null | undefined): string {
  if (!metric || metric.task !== 2) return '';
  if (metric.evaluationProtocol === 'task2-paper-v1') {
    return `Protocolo do artigo: uma linha-alvo por item. Pass@k usa os ${metric.metricDenominator ?? metric.totalItems} itens processados; inválidos contam como não acertos. MRR e Exact Match são métricas adicionais.`;
  }
  return 'Execução anterior à correção: aceita qualquer linha de referência e calcula sobre os itens válidos. Não comparar diretamente com o protocolo task2-paper-v1.';
}

export function task3EvaluationNote(metric: TaskMetricsResponse | null | undefined): string {
  if (!metric || metric.task !== 3) return '';
  if (metric.evaluationProtocol === 'task3-paper-v1') {
    return `Protocolo do artigo: ROUGE-1, ROUGE-L e Edit Similarity usam os ${metric.metricDenominator ?? metric.totalItems} itens processados. JSON direto usa o campo comment; qualquer outro formato é avaliado como texto bruto, conforme o script original.`;
  }
  return 'Execução anterior à correção: métricas calculadas somente sobre respostas aceitas pelo parser estrito. Não comparar diretamente com o protocolo task3-paper-v1.';
}
