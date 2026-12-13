// Diagnostic CPU-only encoder + non-cached decoder inference. This bypasses
// the Transformers.js merged-decoder requirement; no weights or note upload.
import {readFileSync,writeFileSync} from 'node:fs';
import {resolve,dirname} from 'node:path';
import {AutoProcessor,AutoTokenizer,RawImage,env} from '@huggingface/transformers';
import * as ort from 'onnxruntime-node';
import {prepareFormulaImage,checkLatexCandidate,comparableLatex,structuralLatex,editableMathCandidate} from '../assets/math-quality.js';
import {generationIds,decodeFormula} from '../assets/math-direct.js';
const [root,manifest,report,mode]=process.argv.slice(2);
const modelId=mode==='nougat'?'onnx-community/nougat-latex-base-ONNX':'onnx-community/TexTeller3-ONNX';
const dir=resolve(root,modelId),cfg=JSON.parse(readFileSync(resolve(dir,'config.json'),'utf8')),gen=JSON.parse(readFileSync(resolve(dir,'generation_config.json'),'utf8'));
env.allowRemoteModels=false;env.allowLocalModels=true;env.localModelPath=resolve(root)+'/';
const options={executionProviders:['cpu'],intraOpNumThreads:2,interOpNumThreads:1};
const time=performance.now(),processor=await AutoProcessor.from_pretrained(modelId,{local_files_only:true}),tokenizer=await AutoTokenizer.from_pretrained(modelId,{local_files_only:true});
const encoder=await ort.InferenceSession.create(resolve(dir,'onnx/encoder_model_quantized.onnx'),options);
const decoder=await ort.InferenceSession.create(resolve(dir,'onnx/decoder_model_quantized.onnx'),options);
const special=generationIds(cfg,gen);
const inputs={encoder:encoder.inputNames,decoder:decoder.inputNames},results=[],loadMs=performance.now()-time;
console.log(JSON.stringify({modelId,...special,inputs}));
try{
 for(const item of JSON.parse(readFileSync(manifest,'utf8'))){
  const begin=performance.now();
  const raw=await RawImage.read(resolve(dirname(manifest),item.image));
  let image=raw.rgb();
  if(mode!=='nougat'){const gray=raw.grayscale();image=new RawImage(prepareFormulaImage(gray.data,gray.width,gray.height),448,448,1);}
  const processed=await processor(image),pixels=processed.pixel_values;
  const {actual,ended}=await decodeFormula(ort,encoder,decoder,pixels,tokenizer,special);
  const valid=ended&&checkLatexCandidate(actual).valid;
  const editable=editableMathCandidate(actual);
  results.push({image:item.image,expected:item.expected,actual,ended,exact:valid&&comparableLatex(actual)===comparableLatex(item.expected),structural:valid&&structuralLatex(actual)===structuralLatex(item.expected),editable:editable.content,formattingChanged:editable.changed,editableStructural:valid&&structuralLatex(editable.content)===structuralLatex(item.expected),ms:performance.now()-begin});
  for(const tensor of Object.values(processed))tensor?.dispose?.();
 }
}finally{await encoder.release();await decoder.release();}
writeFileSync(report,JSON.stringify({modelId,inputs,loadMs,peakRssKiB:process.resourceUsage().maxRSS,exact:results.filter(x=>x.exact).length,structural:results.filter(x=>x.structural).length,editableStructural:results.filter(x=>x.editableStructural).length,total:results.length,results},null,2));
