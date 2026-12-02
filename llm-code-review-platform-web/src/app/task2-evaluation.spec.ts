import { task2EvaluationNote, task3EvaluationNote } from './task2-evaluation';
import { TaskMetricsResponse } from './experiment-api';

describe('Protocolo de avaliação da Task 2', () => {
  it('explica o denominador e os inválidos no protocolo novo', () => {
    const metric = { task: 2, evaluationProtocol: 'task2-paper-v1', metricDenominator: 360 } as TaskMetricsResponse;
    expect(task2EvaluationNote(metric)).toContain('360 itens');
    expect(task2EvaluationNote(metric)).toContain('inválidos contam como não acertos');
  });
  it('identifica execuções antigas e não muda a Task 1', () => {
    expect(task2EvaluationNote({ task: 2 } as TaskMetricsResponse)).toContain('Execução anterior');
    expect(task2EvaluationNote({ task: 1 } as TaskMetricsResponse)).toBe('');
    expect(task2EvaluationNote(null)).toBe('');
  });
});

describe('Protocolo de avaliação da Task 3', () => {
  it('explica as métricas primárias e o denominador do artigo', () => {
    const metric = { task: 3, evaluationProtocol: 'task3-paper-v1', metricDenominator: 360 } as TaskMetricsResponse;
    expect(task3EvaluationNote(metric)).toContain('ROUGE-1, ROUGE-L e Edit Similarity');
    expect(task3EvaluationNote(metric)).toContain('360 itens');
    expect(task3EvaluationNote(metric)).toContain('texto bruto');
  });

  it('identifica execuções antigas e ignora outras tasks', () => {
    expect(task3EvaluationNote({ task: 3 } as TaskMetricsResponse)).toContain('Execução anterior');
    expect(task3EvaluationNote({ task: 2 } as TaskMetricsResponse)).toBe('');
    expect(task3EvaluationNote(null)).toBe('');
  });
});
