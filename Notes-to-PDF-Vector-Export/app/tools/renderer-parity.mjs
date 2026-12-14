import assert from 'node:assert/strict';
import {readFileSync,writeFileSync,mkdirSync,statSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
import {performance} from 'node:perf_hooks';
import {join} from 'node:path';
import init,{DocumentSession} from '../assets/sdocx.js';
import {convert} from '../assets/engine.js';
import {PDFDocument} from '../assets/pdf-lib.js';

const [nativePdf,fixture,output]=process.argv.slice(2);
if(!nativePdf||!fixture||!output)throw Error('Usage: renderer-parity.mjs native.pdf note.sdocx output-dir');
mkdirSync(output,{recursive:true});
await init({module_or_path:readFileSync(new URL('../assets/sdocx_bg.wasm',import.meta.url))});
const bytes=new Uint8Array(readFileSync(fixture));
let start=performance.now(),session=new DocumentSession(bytes),raw;
try{raw=session.render_pdf_pages(Uint32Array.from({length:session.page_count},(_,i)=>i),'auto');}
finally{session.free();}
const rawMs=performance.now()-start,wasm=join(output,'wasm.pdf');
writeFileSync(wasm,raw);
start=performance.now();
const progress=[];
const result=await convert(bytes,{
 fontBytes:new Uint8Array(readFileSync(new URL('../assets/Roboto-Regular.ttf',import.meta.url))),
 onProgress:(phase,n,total)=>{if(phase==='Writing PDF'||phase==='Finalizing PDF')progress.push([phase,n,total]);}
});
const composed=join(output,'composed.pdf');writeFileSync(composed,result.bytes);
const composeMs=performance.now()-start;
const count=async path=>(await PDFDocument.load(readFileSync(path))).getPageCount();
const n=await count(nativePdf),w=await count(wasm),c=await count(composed);
function compare(a,b,p,label){
 const render=(path,suffix)=>{
  const prefix=join(output,label+'-'+suffix+'-'+p);
  execFileSync('pdftoppm',['-f',String(p),'-l',String(p),'-r','96','-singlefile',path,prefix]);
  return readFileSync(prefix+'.ppm');
 };
 const x=render(a,'a'),y=render(b,'b');
 return {page:p,exact:x.equals(y),renderedBytes:[x.length,y.length]};
}
const rawComparison=Array.from({length:Math.min(n,w)},(_,i)=>compare(nativePdf,wasm,i+1,'native-wasm'));
const compositionComparison=Array.from({length:Math.min(n,c)},(_,i)=>compare(nativePdf,composed,i+1,'native-composed'));
const report={pages:{native:n,wasm:w,composed:c},bytes:{native:statSync(nativePdf).size,wasm:raw.length,composed:result.bytes.length},wasmRenderMs:rawMs,wasmWithCompositionMs:composeMs,nodePeakRssKiB:process.resourceUsage().maxRSS,rawComparison,compositionComparison};
writeFileSync(join(output,'report.json'),JSON.stringify(report,null,2));console.log(JSON.stringify(report));
if(n!==w||rawComparison.some(p=>!p.exact))throw Error('Native and raw WASM render differ; inspect comparison artifacts.');

// Exercise the generated WASM interface as well as native cancellation. The
// extra repeated page lets even a single-page fixture stop mid-document.
const check=new DocumentSession(bytes);
try{
 const expected=Array.from({length:check.page_count+1},(_,i)=>['Writing PDF',i,check.page_count]);
 expected.push(['Finalizing PDF',0,0]);
 assert.deepEqual(progress,expected);
 const pages=Uint32Array.of(0,0);
 const written=[];
 assert.throws(()=>check.render_pdf_cancellable(pages,true,p=>{
  if(p.stage==='writingPdf')written.push(p.completed);
 },()=>written.includes(1)),/Export cancelled/);
 assert.deepEqual(written,[0,1]);
 const retry=check.render_pdf_cancellable(pages,false,()=>{},()=>false);
 assert.equal((await PDFDocument.load(retry.bytes)).getPageCount(),2);
 console.log('WASM_CANCEL_RETRY=PASS');
}finally{check.free();}
