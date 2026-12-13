// Diagnostic CPU-only encoder + non-cached decoder inference. This bypasses
// the Transformers.js merged-decoder requirement; no weights or note upload.
import {readFileSync,writeFileSync} from 'node:fs';
import {resolve,dirname} from 'node:path';
import {AutoProcessor,AutoTokenizer,RawImage,env} from '@huggingface/transformers';
import * as ort from 'onnxruntime-node';
import {prepareFormulaImage,checkLatexCandidate,comparableLatex} from '../assets/math-quality.js';
const [root,manifest,report,mode]=process.argv.slice(2);
const modelId=mode==='nougat'?'onnx-community/nougat-latex-base-ONNX':'onnx-community/TexTeller3-ONNX';
const dir=resolve(root,modelId),cfg=JSON.parse(readFileSync(resolve(dir,'config.json'),'utf8')),gen=JSON.parse(readFileSync(resolve(dir,'generation_config.json'),'utf8'));
env.allowRemoteModels=false;env.allowLocalModels=true;env.localModelPath=resolve(root)+'/';
const options={executionProviders:['cpu'],intraOpNumThreads:2,interOpNumThreads:1};
const time=performance.now(),processor=await AutoProcessor.from_pretrained(modelId,{local_files_only:true}),tokenizer=await AutoTokenizer.from_pretrained(modelId,{local_files_only:true});
const encoder=await ort.InferenceSession.create(resolve(dir,'onnx/encoder_model_quantized.onnx'),options);
const decoder=await ort.InferenceSession.create(resolve(dir,'onnx/decoder_model_quantized.onnx'),options);
const startToken=gen.decoder_start_token_id??cfg.decoder_start_token_id??gen.bos_token_id??cfg.decoder?.bos_token_id;
const eos=gen.eos_token_id??cfg.eos_token_id??cfg.decoder?.eos_token_id,pad=gen.pad_token_id??cfg.pad_token_id??cfg.decoder?.pad_token_id;
if(!Number.isInteger(startToken)||!Number.isInteger(eos)||!Number.isInteger(pad))throw Error('Missing generation token IDs.');
const inputs={encoder:encoder.inputNames,decoder:decoder.inputNames},results=[],loadMs=performance.now()-time;
console.log(JSON.stringify({modelId,startToken,eos,pad,inputs}));
function ids(values){return new ort.Tensor('int64',BigInt64Array.from(values,BigInt),[1,values.length]);}
try{
 for(const item of JSON.parse(readFileSync(manifest,'utf8'))){
  const begin=performance.now();
  const raw=await RawImage.read(resolve(dirname(manifest),item.image));
  let image=raw.rgb();
  if(mode!=='nougat'){const gray=raw.grayscale();image=new RawImage(prepareFormulaImage(gray.data,gray.width,gray.height),448,448,1);}
  const processed=await processor(image),pixels=processed.pixel_values;
  if(!pixels||encoder.inputNames.length!==1||encoder.inputNames[0]!=='pixel_values')throw Error('Unsupported encoder inputs.');
  const encoded=await encoder.run({pixel_values:new ort.Tensor('float32',pixels.data,pixels.dims)});
  const hidden=encoded.last_hidden_state;
  if(!hidden||hidden.dims.length!==3)throw Error('Missing encoder hidden state.');
  const generated=[startToken];let ended=false;
  for(let step=0;step<128;step++){
   const feed={};
   for(const name of decoder.inputNames){
    if(name==='input_ids'||name==='decoder_input_ids')feed[name]=ids(generated);
    else if(name==='encoder_hidden_states')feed[name]=hidden;
    else if(name==='encoder_attention_mask')feed[name]=ids(Array(hidden.dims[1]).fill(1));
    else if(name==='attention_mask'||name==='decoder_attention_mask')feed[name]=ids(Array(generated.length).fill(1));
    else throw Error('Unsupported uncached decoder input '+name);
   }
   const out=await decoder.run(feed),logits=out.logits;
   if(!logits||logits.dims.length!==3)throw Error('Missing decoder logits.');
   const vocab=logits.dims[2],offset=(logits.dims[1]-1)*vocab;let best=-1,value=-Infinity;
   for(let i=0;i<vocab;i++){if(i===pad||i===startToken&&i!==eos)continue;const v=logits.data[offset+i];if(v>value){best=i;value=v;}}
   for(const tensor of Object.values(out))tensor?.dispose?.();
   if(best<0)throw Error('Invalid logits.');
   if(best===eos){ended=true;break;}
   generated.push(best);
  }
  const actual=tokenizer.decode(generated,{skip_special_tokens:true}),valid=ended&&checkLatexCandidate(actual).valid;
  results.push({image:item.image,expected:item.expected,actual,ended,exact:valid&&comparableLatex(actual)===comparableLatex(item.expected),ms:performance.now()-begin});
  for(const tensor of Object.values(encoded))tensor?.dispose?.();
  for(const tensor of Object.values(processed))tensor?.dispose?.();
 }
}finally{await encoder.release();await decoder.release();}
writeFileSync(report,JSON.stringify({modelId,inputs,loadMs,peakRssKiB:process.resourceUsage().maxRSS,exact:results.filter(x=>x.exact).length,total:results.length,results},null,2));
