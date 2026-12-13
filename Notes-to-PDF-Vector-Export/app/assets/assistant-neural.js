import {retrieveLocalSemantics} from './semantic-neural.js';
import {assistantPrompt,reviewedAnswer} from './assistant-tools.js';
export async function answerLocalQuestion(query,pages,progress,cancelled){
 const result=await retrieveLocalSemantics(query,pages,(done,total)=>progress('Semantic indexing',done,total),cancelled);
 if(cancelled())throw Error('Cancelled.');
 const {pipeline,env}=await import('/ml/transformers.web.min.js');
 env.allowRemoteModels=false;env.allowLocalModels=true;
 const {messages,sources}=assistantPrompt(query,result.results);
 let model;
 try{
  progress('Loading local assistant',0,0);
  model=await pipeline('text-generation','onnx-community/Qwen2.5-0.5B-Instruct',{device:'wasm',dtype:'q8',local_files_only:true});
  progress('Generating source-based draft',0,0);
  const output=await model(messages,{max_new_tokens:128,do_sample:false,return_full_text:false});
  const result=reviewedAnswer(output[0]?.generated_text,sources);
  return {content:result.content,summary:'Experimental local model. Source IDs are checked, not factual correctness; the model may hallucinate. Compare every statement with the supplied excerpts.'};
 }finally{if(model)await model.dispose();}
}
