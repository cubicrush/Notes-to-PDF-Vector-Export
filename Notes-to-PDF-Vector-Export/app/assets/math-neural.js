// Optional debug model build. No remote inference or remote model loading.
export async function recognizeNeuralFormula(pixels,onProgress=()=>{}){
 if(!(pixels instanceof Uint8ClampedArray)||pixels.length!==448*448)throw Error('Invalid grayscale formula crop.');
 const {pipeline,env,RawImage}=await import('/ml/transformers.web.min.js');
 env.allowRemoteModels=false;env.allowLocalModels=true;
 env.localModelPath=new URL('/ml/models/',location.origin).href;
 env.useBrowserCache=false;env.backends.onnx.wasm.numThreads=1;
 env.backends.onnx.wasm.proxy=false;
 env.backends.onnx.wasm.wasmPaths=new URL('/ml/',location.origin).href;
 let pipe;
 try{
  onProgress('Loading local formula model');
  pipe=await pipeline('image-to-text','onnx-community/TexTeller3-ONNX',{device:'wasm',dtype:'q4',local_files_only:true});
  onProgress('Recognizing formula');
  const prediction=await pipe(new RawImage(pixels,448,448,1),{max_new_tokens:192,do_sample:false});
  const content=String(prediction[0]?.generated_text||'').trim();
  if(!content||content.length>10000||/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/.test(content))throw Error('No usable model output.');
  return {content:content+'\n',summary:'Local TexTeller3 ONNX q4 candidate. Editable raw LaTeX, never executed. Verify all symbols and structure; handwriting accuracy is not established.'};
 }finally{if(pipe)await pipe.dispose();}
}
