import {createSourceQA} from './extractive-model.js';
import {answerFromSources} from './extractive-tools.js';
import {retrieveLocalSemantics} from './semantic-neural.js';
import {assistantPrompt,reviewedAnswer} from './assistant-tools.js';
export async function answerLocalQuestion(query,pages,progress,cancelled){
 const result=await retrieveLocalSemantics(query,pages,(done,total)=>progress('Semantic indexing',done,total),cancelled);
 if(cancelled())throw Error('Cancelled.');
 const {pipeline,env}=await import('/ml/transformers.web.min.js');
 env.allowRemoteModels=false;env.allowLocalModels=true;
 // Prefer the non-generative source span model when installed. Qwen remains
 // experimental and separately gated by its own model quality tests.
 let response;
 try{response=await fetch('/ml/models/onnx-community/xlm-roberta-base-squad2-distilled-ONNX/config.json',{cache:'no-store'});}catch{}
 if(response?.ok){
  let qa;
  try{
   progress('Loading local assistant',0,0);
   qa=await createSourceQA({pipeline,device:'wasm'});
   const extracted=await answerFromSources(query,result.results,async(q,c)=>{if(cancelled())throw Error('Cancelled.');return qa.answer(q,c);});
   return {content:extracted.content,summary:'Local extractive neural assistant. The selected answer is verbatim from an indexed source. Verify relevance, units and context; no generated explanation.'};
  }finally{if(qa)await qa.dispose();}
 }
 const {messages,sources}=assistantPrompt(query,result.results);
 let model;
 try{
  progress('Loading local assistant',0,0);
  model=await pipeline('text-generation','onnx-community/Qwen2.5-0.5B-Instruct',{device:'wasm',dtype:'q8',local_files_only:true});
  progress('Generating source-based draft',0,0);
  const output=await model(messages,{max_new_tokens:80,do_sample:false,return_full_text:false});
  const result=reviewedAnswer(output[0]?.generated_text,sources);
  return {content:result.content,summary:'Experimental local model. Source IDs are checked, not factual correctness; the model may hallucinate. Compare every statement with the supplied excerpts.'};
 }finally{if(model)await model.dispose();}
}
