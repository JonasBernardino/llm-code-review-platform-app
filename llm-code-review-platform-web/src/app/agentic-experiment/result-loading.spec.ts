import { of, Subject, throwError } from 'rxjs';
import { AgenticExperimentComponent } from './agentic-experiment.component';
import { ExperimentApi, RunDefinition, ToolCallTraceResponse } from '../experiment-api';

describe('Carregamento dos resultados do agente', () => {
  beforeEach(() => localStorage.clear());
  afterEach(() => localStorage.clear());

  it('não consulta o histórico antes de selecionar uma execução', () => {
    const api = jasmine.createSpyObj('api', ['getResults']);
    const app = new AgenticExperimentComponent(api);
    app.ngOnInit();
    expect(api.getResults).not.toHaveBeenCalled();
  });

  it('aguarda a configuração do servidor antes de carregar a execução restaurada', () => {
    const definition = new Subject<RunDefinition>();
    const api = { getRunDefinition: () => definition } as unknown as ExperimentApi;
    const app = new AgenticExperimentComponent(api);
    const load = spyOn(app, 'loadResults');
    spyOn(app, 'pollProgress');
    localStorage.setItem('crbench:agentic:last-run', JSON.stringify({ runId: 'saved-run' }));
    app.ngOnInit();
    expect(load).not.toHaveBeenCalled();
    definition.next({ runId: 'saved-run', parserVersion: 'single-object-v2', resumeSupported: true,
      request: { ...app.request(), task: 2, contextType: 8 } });
    expect(load).toHaveBeenCalledOnceWith('saved-run');
    expect(app.request().task).toBe(2);
    expect(app.request().contextType).toBe(8);
  });

  it('só anuncia ausência de rastros após uma consulta bem-sucedida', () => {
    const traces = new Subject<ToolCallTraceResponse[]>();
    const api = { getToolTraces: () => traces } as unknown as ExperimentApi;
    const app = new AgenticExperimentComponent(api);
    app.runIdFilter.set('run');
    expect(app.noToolTraceMessage()).toBe('');
    app.loadToolTraces();
    expect(app.noToolTraceMessage()).toBe('');
    traces.next([]);
    expect(app.noToolTraceMessage()).toContain('não encontrou rastros');
    app.runIdFilter.set('other-run');
    expect(app.noToolTraceMessage()).toBe('');
  });

  it('distingue falha HTTP de ausência de ferramentas e permite tentar novamente', () => {
    const api = jasmine.createSpyObj('api', ['getToolTraces']);
    api.getToolTraces.and.returnValue(throwError(() => new Error('HTTP 500')));
    const app = new AgenticExperimentComponent(api);
    app.runIdFilter.set('run');
    app.loadToolTraces();
    expect(app.noToolTraceMessage()).toContain('Não foi possível carregar');
    expect(app.toolTracesLoadedRunId()).toBeNull();
    api.getToolTraces.and.returnValue(of([]));
    app.loadToolTraces();
    expect(app.noToolTraceMessage()).toContain('não encontrou rastros');
  });
});
