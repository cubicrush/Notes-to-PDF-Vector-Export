import {pipeline,env} from '@huggingface/transformers';
import {resolve} from 'node:path';
import {writeFileSync} from 'node:fs';
import {assistantPrompt,reviewedAnswer} from '../assets/assistant-tools.js';
const [root,report]=process.argv.slice(2);
env.allowRemoteModels=false;env.allowLocalModels=true;env.localModelPath=resolve(root)+'/';
const start=performance.now(),model=await pipeline('text-generation','onnx-community/Qwen2.5-0.5B-Instruct',{device:'cpu',dtype:'q8',local_files_only:true});
const examples=[
 {question:'What is the measured activation energy?',expected:/60\s*kJ/i,text:'The measured apparent activation energy was 60 kJ/mol.'},
 {question:'What is the reactor volume?',expected:/0[.,]25\s*m/i,text:'The maximum reactor volume is 0.25 m³.'},
 {question:'Mennyi a nyomás?',expected:/150\s*bar/i,text:'A reaktor nyomása 150 bar.'},
 {question:'What is the catalyst?',expected:null,text:'The reactor temperature is 350 degrees Celsius.'}
],results=[];
try{
 for(const item of examples){
  const {messages,sources}=assistantPrompt(item.question,[{title:'Synthetic example',page:1,text:item.text}]);
  const begin=performance.now(),out=await model(messages,{max_new_tokens:64,do_sample:false,return_full_text:false});
  const result=reviewedAnswer(out[0]?.generated_text,sources);
  const answer=result.content.split('# Source excerpts')[0];
  const passed=item.expected?result.valid&&item.expected.test(answer):!result.valid;
  results.push({question:item.question,raw:out[0]?.generated_text,accepted:result.valid,passed,ms:performance.now()-begin});
 }
 const passed=results.filter(x=>x.passed).length;
 writeFileSync(report,JSON.stringify({elapsedMs:performance.now()-start,peakRssKiB:process.resourceUsage().maxRSS,passed,total:results.length,results},null,2));
 if(passed!==results.length)process.exitCode=1;
}finally{await model.dispose();}
