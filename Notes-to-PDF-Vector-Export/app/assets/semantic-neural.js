import {rankSemantic,createPassageCache} from './semantic-tools.js';
const passageCache=createPassageCache();
export function clearSemanticCache(){passageCache.clear();}
export async function retrieveLocalSemantics(query,pages,progress,cancelled){
 const {pipeline,env}=await import('/ml/transformers.web.min.js');
 env.allowRemoteModels=false;env.allowLocalModels=true;
 env.localModelPath=new URL('/ml/models/',location.origin).href;
 env.useBrowserCache=false;env.backends.onnx.wasm.numThreads=1;env.backends.onnx.wasm.proxy=false;
 env.backends.onnx.wasm.wasmPaths=new URL('/ml/',location.origin).href;
 let model;
 try{
  model=await pipeline('feature-extraction','Xenova/paraphrase-multilingual-MiniLM-L12-v2',{device:'wasm',dtype:'q8',local_files_only:true});
  return await rankSemantic(query,pages,async text=>(await model(text,{pooling:'mean',normalize:true})).data,progress,cancelled,passageCache);
 }finally{if(model)await model.dispose();}
}

export async function searchLocalSemantics(query,pages,progress,cancelled){
 const result=await retrieveLocalSemantics(query,pages,progress,cancelled);
 const content=result.results.map(r=>'['+r.title+(r.page?' · p. '+r.page:'')+']\nCosine similarity: '+r.score.toFixed(3)+'\n'+r.text).join('\n\n');
 return {content,summary:result.chunks+' local source chunks ('+result.reused+' reused embeddings), top distinct pages. Similarity is not confidence; verify excerpts. This is retrieval, not a generated answer.'};
}
