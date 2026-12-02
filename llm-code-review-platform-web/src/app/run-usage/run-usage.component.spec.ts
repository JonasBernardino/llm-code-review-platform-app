import { comparisonIssues } from './run-usage.component';
import { RunUsage } from '../experiment-api';
function run(): RunUsage {
  return {runId:'test',mode:'STATIC',status:'COMPLETED',task:1,contextType:8,modelName:'fixture',provider:'ollama',temperature:0,numCtx:0,
    selectedItems:30,savedItems:30,itemsFingerprint:'same',recordSource:'INVOCATIONS',attemptCoverageKnown:true,
    wallTimeBasis:'REQUEST_START_INCLUDES_PREPARATION',wallMillis:2000,
    totals:{records:30,errorsRecorded:0,inputTokens:100,outputTokens:10,totalTokens:110,missingInput:0,missingOutput:0,missingTotal:0,modelMillis:1000},phases:[],notices:[]};
}
describe('Comparação de consumo',()=>{
  it('permite comparar os modos quando as condições coincidem',()=>{
    expect(comparisonIssues(run(),{...run(),mode:'AGENT'})).toEqual([]);
  });
  it('sinaliza contexto, amostra e cobertura incomparáveis',()=>{
    const other={...run(),contextType:7,itemsFingerprint:'different',attemptCoverageKnown:false};
    expect(comparisonIssues(run(),other).length).toBe(3);
  });
  it('não trata tokens ausentes ou execução incompleta como comparação plena',()=>{
    const other={...run(),savedItems:29,totals:{...run().totals,missingTotal:1,totalTokens:null}};
    expect(comparisonIssues(run(),other).length).toBe(2);
  });
});
