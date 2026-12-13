import {prepareFormulaImage,checkLatexCandidate} from './math-quality.js';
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
  pipe=await pipeline('image-to-text','onnx-community/TexTeller3-ONNX',{device:'wasm',dtype:'q8',local_files_only:true});
  onProgress('Recognizing formula');
  const prediction=await pipe(new RawImage(prepareFormulaImage(pixels,448,448),448,448,1),{max_new_tokens:128,do_sample:false,num_beams:3,no_repeat_ngram_size:8});
  const content=String(prediction[0]?.generated_text||'').trim();
  const quality=checkLatexCandidate(content);if(!quality.valid)throw Error('No reliable model output: '+quality.reason);
  return {content:content+'\n',summary:'Local TexTeller3 ONNX q8 candidate. Editable raw LaTeX, never executed. Verify all symbols and structure; handwriting accuracy is not established.'};
 }finally{if(pipe)await pipe.dispose();}
}
