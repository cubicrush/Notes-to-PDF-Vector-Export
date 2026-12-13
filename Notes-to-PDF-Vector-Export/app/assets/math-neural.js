import {prepareFormulaImage,checkLatexCandidate,editableMathCandidate} from './math-quality.js';
import {generationIds,decodeFormula} from './math-direct.js';
// Optional debug model build. No remote inference or remote model loading.
export async function recognizeNeuralFormula(pixels,onProgress=()=>{}){
 if(!(pixels instanceof Uint8ClampedArray)||pixels.length!==448*448)throw Error('Invalid grayscale formula crop.');
 const {AutoProcessor,AutoTokenizer,env,RawImage}=await import('/ml/transformers.web.min.js');
 const ort=await import('/ml/ort.wasm.min.mjs');
 const base=new URL('/ml/',location.origin),modelId='onnx-community/TexTeller3-ONNX',dir=new URL('models/'+modelId+'/',base);
 env.allowRemoteModels=false;env.allowLocalModels=true;
 env.localModelPath=new URL('models/',base).href;
 env.useBrowserCache=false;env.backends.onnx.wasm.numThreads=1;env.backends.onnx.wasm.proxy=false;
 env.backends.onnx.wasm.wasmPaths=base.href;
 ort.env.wasm.numThreads=1;ort.env.wasm.proxy=false;ort.env.wasm.wasmPaths=new URL('ort-direct/',base).href;
 let encoder,decoder,processed;
 try{
  onProgress('Loading local formula model');
  const json=async name=>{const r=await fetch(new URL(name,dir));if(!r.ok)throw Error('Missing local model config: '+name);return r.json();};
  const cfg=await json('config.json'),gen=await json('generation_config.json');
  const processor=await AutoProcessor.from_pretrained(modelId,{local_files_only:true}),tokenizer=await AutoTokenizer.from_pretrained(modelId,{local_files_only:true});
  const options={executionProviders:['wasm']};
  encoder=await ort.InferenceSession.create(new URL('onnx/encoder_model_quantized.onnx',dir).href,options);
  decoder=await ort.InferenceSession.create(new URL('onnx/decoder_model_quantized.onnx',dir).href,options);
  onProgress('Recognizing formula');
  processed=await processor(new RawImage(prepareFormulaImage(pixels,448,448),448,448,1));
  const {actual,ended}=await decodeFormula(ort,encoder,decoder,processed.pixel_values,tokenizer,generationIds(cfg,gen),onProgress);
  const content=String(actual||'').trim(),quality=checkLatexCandidate(content);
  if(!ended||!quality.valid)throw Error('No reliable model output: '+(ended?quality.reason:'Token limit reached'));
  const editable=editableMathCandidate(content);
  return {content:editable.content+'\n',summary:'Local TexTeller3 ONNX q8 candidate. Verify all symbols and structure; handwriting accuracy is not established.'+(editable.changed?' Simple text-box formatting was converted to mathematical notation. Raw model output: '+content:' Raw LaTeX, never executed.')};
 }finally{
  for(const tensor of Object.values(processed||{}))tensor?.dispose?.();
  if(decoder)await decoder.release();if(encoder)await encoder.release();
 }
}
