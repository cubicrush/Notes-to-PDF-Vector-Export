import {pipeline,env} from '@huggingface/transformers';
import {resolve} from 'node:path';
import {writeFileSync} from 'node:fs';
import {createSourceQA} from '../assets/extractive-model.js';
import {answerFromSources} from '../assets/extractive-tools.js';
const [root,report]=process.argv.slice(2);
env.allowRemoteModels=false;env.allowLocalModels=true;env.localModelPath=resolve(root)+'/';
const start=performance.now(),qa=await createSourceQA({pipeline,device:'cpu'});
const examples=[
 {question:'What is the measured activation energy?',expected:/^60\s*kJ\s*\/\s*mol$/i,text:'The measured apparent activation energy was 60 kJ/mol.'},
 {question:'What is the reactor volume?',expected:/^0[.,]25\s*m³$/i,text:'The maximum reactor volume is 0.25 m³.'},
 {question:'Mennyi a nyomás?',expected:/^150\s*bar$/i,text:'A reaktor nyomása 150 bar.'},
 {question:'What is the catalyst?',expected:null,text:'The reactor temperature is 350 degrees Celsius.'}
],results=[];
if(process.env.QA_CHALLENGE==='1')examples.push(
 {question:'Mennyi a hőmérséklet-változás?',expected:/^[−-]12[.,]5\s*°C$/i,text:'A mért hőmérséklet-változás −12,5 °C.'},
 {question:'What is the volumetric flow rate?',expected:/^2[.,]5\s*mL\s*\/\s*min$/i,text:'The volumetric flow rate was 2.5 mL/min at 150 bar.'},
 {question:'What is the measured activation energy?',expected:/^16[.,]5\s*kJ\s*\/\s*mol$/i,text:'The literature value is 73.59 kJ/mol. Our measured activation energy was 16.5 kJ/mol.'},
 {question:'Mennyi az aktiválási energia?',expected:null,text:'A kísérlet nyomása 150 bar. A reaktor hőmérséklete 350 °C.'}
);
try{
 for(const item of examples){
  const begin=performance.now(),r=await answerFromSources(item.question,[{title:'Synthetic example',page:1,text:item.text}],(q,c)=>qa.answer(q,c));
  results.push({question:item.question,actual:r.best?.answer||null,margin:r.best?.margin??null,passed:item.expected?item.expected.test(r.best?.answer||''):!r.best,ms:performance.now()-begin});
 }
 const passed=results.filter(x=>x.passed).length;
 writeFileSync(report,JSON.stringify({elapsedMs:performance.now()-start,peakRssKiB:process.resourceUsage().maxRSS,passed,total:results.length,results},null,2));
 if(passed!==results.length)process.exitCode=1;
}finally{await qa.dispose();}
