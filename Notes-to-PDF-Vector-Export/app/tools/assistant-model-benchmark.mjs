import {pipeline,env} from '@huggingface/transformers';
import {resolve} from 'node:path';
import {writeFileSync} from 'node:fs';
import {assistantPrompt,reviewedAnswer} from '../assets/assistant-tools.js';
const [root,report]=process.argv.slice(2);
env.allowRemoteModels=false;env.allowLocalModels=true;env.localModelPath=resolve(root)+'/';
const start=performance.now(),model=await pipeline('text-generation','onnx-community/Qwen2.5-0.5B-Instruct',{device:'cpu',dtype:'q8',local_files_only:true});
try{
 const {messages,sources}=assistantPrompt('What is the measured activation energy?',[{title:'Synthetic kinetics example',page:1,text:'The measured apparent activation energy was 60 kJ/mol.'}]);
 const out=await model(messages,{max_new_tokens:64,do_sample:false,return_full_text:false});
 const result=reviewedAnswer(out[0]?.generated_text,sources);
 writeFileSync(report,JSON.stringify({elapsedMs:performance.now()-start,peakRssKiB:process.resourceUsage().maxRSS,raw:out[0]?.generated_text,...result},null,2));
 console.log(JSON.stringify({raw:out[0]?.generated_text,valid:result.valid},null,2));
 if(!result.valid||!/60\s*kJ/i.test(result.content.split('# Source excerpts')[0]))process.exitCode=1;
}finally{await model.dispose();}
