import {bestSourceSpan,originalSourceSpan} from './extractive-tools.js';
export const QA_MODEL='onnx-community/xlm-roberta-base-squad2-distilled-ONNX';
export async function createSourceQA({pipeline,device}){
 const pipe=await pipeline('question-answering',QA_MODEL,{device,dtype:'q8',local_files_only:true});
 return {
  async answer(question,context){
   // The inputs are short and independently bounded by chunkPages.
   if(question.length>300||context.length>420||/<\/?s>|<pad>|<mask>/.test(question+' '+context))return null;
   const inputs=pipe.tokenizer(question,{text_pair:context,truncation:true,max_length:384,padding:false});
   const ids=Array.from(inputs.input_ids.data,Number);
   const output=await pipe.model(inputs);
   try{
    const span=bestSourceSpan(ids,output.start_logits.data,output.end_logits.data);
    if(!span)return null;
    const answer=pipe.tokenizer.decode(ids.slice(span.a,span.b+1),{skip_special_tokens:true}).trim();
    const original=originalSourceSpan(context,answer);
    return original?{answer:original,margin:span.margin}:null;
   }finally{
    for(const tensor of Object.values(output))tensor?.dispose?.();
    for(const tensor of Object.values(inputs))tensor?.dispose?.();
   }
  },
  dispose:()=>pipe.dispose()
 };
}
