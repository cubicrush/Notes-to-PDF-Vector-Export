// Optional offline developer benchmark. Requires @huggingface/transformers
// and a manually downloaded TexTeller3 ONNX snapshot in the local model folder.
// No automatic downloads, external inference, or note upload.
import {readFileSync,writeFileSync} from 'node:fs';
import {resolve,dirname} from 'node:path';
import {performance} from 'node:perf_hooks';
const [localRoot,manifestPath,reportPath]=process.argv.slice(2);
if(!localRoot||!manifestPath||!reportPath)throw Error('Usage: node math-model-benchmark.mjs LOCAL_MODELS manifest.json report.json');
const {pipeline,env,RawImage}=await import('@huggingface/transformers');
import {prepareFormulaImage,checkLatexCandidate,comparableLatex} from '../assets/math-quality.js';
env.allowRemoteModels=false;env.allowLocalModels=true;env.localModelPath=resolve(localRoot)+'/';
const items=JSON.parse(readFileSync(manifestPath,'utf8'));
if(!Array.isArray(items)||!items.length||items.length>200)throw Error('Invalid manifest');
const normalized=comparableLatex;
const start=performance.now();
const pipe=await pipeline('image-to-text','onnx-community/TexTeller3-ONNX',{device:'cpu',dtype:process.env.MATH_DTYPE==='fp32'?'fp32':'q8',local_files_only:true});
const loadMs=performance.now()-start,results=[];
try{
 for(const item of items){
  if(typeof item.image!=='string'||typeof item.expected!=='string')throw Error('Invalid sample');
  const begin=performance.now();
  // Local image path only, no URI input.
  if(/^[a-z]+:/i.test(item.image))throw Error('Local images only');
  const source=(await RawImage.read(resolve(dirname(manifestPath),item.image))).grayscale();
  const crop=prepareFormulaImage(source.data,source.width,source.height);
  const prediction=await pipe(new RawImage(crop,448,448,1),{max_new_tokens:128,do_sample:false,num_beams:3,no_repeat_ngram_size:8});
  const actual=String(prediction[0]?.generated_text||'');
  results.push({image:item.image,expected:item.expected,actual,exact:checkLatexCandidate(actual).valid&&normalized(actual)===normalized(item.expected),ms:performance.now()-begin});
 }
}finally{await pipe.dispose();}
writeFileSync(reportPath,JSON.stringify({loadMs,peakRssKiB:process.resourceUsage().maxRSS,exact:results.filter(x=>x.exact).length,total:results.length,results},null,2));
