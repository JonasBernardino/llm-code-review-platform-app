import { TestBed } from '@angular/core/testing';
import { Type } from '@angular/core';
import { of, throwError } from 'rxjs';
import { ClassicExperimentComponent } from '../classic-experiment/classic-experiment.component';
import { AgenticExperimentComponent } from '../agentic-experiment/agentic-experiment.component';
import { ExperimentApi, ExperimentRunProgress } from '../experiment-api';

for (const component of [ClassicExperimentComponent, AgenticExperimentComponent]) {
 describe(`Retomada ${component.name}`, () => {
  const runId='fixture-run';
  const original={task:1,contextType:2,provider:'deepseek',modelName:'fixture',modelKey:'fixture-key',
    finalJsonDir:'fixture-path',limit:360,temperature:0,numCtx:0,datasetName:'fixture',repoContextMode:'',verifierEnabled:false};
  beforeEach(async()=>{
   localStorage.clear();
   await TestBed.configureTestingModule({imports:[component],providers:[{provide:ExperimentApi,useValue:{
    getResults:()=>of([]), getMetrics:()=>of([]), getToolTraces:()=>of([]),
    getRunUsage:()=>throwError(()=>new Error('test unavailable')),
    getAgentManifest:()=>throwError(()=>new Error('no manifest')),
    getRunDefinition:()=>of({runId,parserVersion:'single-object-v1',resumeSupported:true,request:original}),
   }}]}).compileComponents();
  });
  it('mostra Retomar apenas para pausa recuperável e restaura a configuração salva',()=>{
   const fixture=TestBed.createComponent(component as Type<ClassicExperimentComponent|AgenticExperimentComponent>);
   const app=fixture.componentInstance;
   // Keep initialization from making requests; this test exercises the resumed UI state.
   spyOn(app,'ngOnInit').and.stub();
   app.runIdFilter.set(runId);
   app.progress.set({runId,status:'PAUSED_RETRYABLE',savedItems:339,processedItems:339,totalItems:360} as ExperimentRunProgress);
   app.runDefinition.set({runId,parserVersion:'single-object-v1',resumeSupported:true,request:original});
   const start=spyOn(app,'runExperiment').and.stub();
   fixture.detectChanges();
   const button=Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('button')).find(b=>b.textContent?.includes('Retomar execução'));
   expect(button).toBeTruthy();button!.click();
   expect(start).toHaveBeenCalledTimes(1);
   expect(app.request().contextType).toBe(2);expect(app.request().modelName).toBe('fixture');
   expect(app.request().resumeRunId).toBe(runId);
   app.progress.update(p=>({...p!,status:'RUNNING'}));expect(app.canResume()).toBeFalse();
  });
  it('não permite retomar históricos com parser anterior',()=>{
   const fixture=TestBed.createComponent(component as Type<ClassicExperimentComponent|AgenticExperimentComponent>);
   const app=fixture.componentInstance;
   app.runIdFilter.set(runId);
   app.progress.set({runId,status:'PAUSED_RETRYABLE',savedItems:339,totalItems:360} as ExperimentRunProgress);
   app.runDefinition.set({runId,parserVersion:null,resumeSupported:false,request:null});
   expect(app.canResume()).toBeFalse();
  });
 });
}
