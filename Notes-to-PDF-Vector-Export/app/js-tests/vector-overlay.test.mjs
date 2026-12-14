import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,writeFileSync,mkdtempSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {execFileSync} from 'node:child_process';
import {PDFDocument,PDFName,rgb} from '../assets/pdf-lib.js';
import {zipSync} from '../assets/fflate.js';
import {compose,composeNative} from '../assets/compose.js';

const color={r:252,g:252,b:252};
const page=()=>({header:{width:600,height:400},layers:[{objects:1}],backgroundColor:color,background:{}});
const info={metadata:{page_mode:0,media_manifest:{entries:[{bind_id:5,file_name:'paper.pdf'}]}}};
const note=new Uint8Array();
const render=bytes=>{
 const dir=mkdtempSync(join(tmpdir(),'notes-layer-'));
 try{
  writeFileSync(join(dir,'input.pdf'),bytes);
  execFileSync('pdftoppm',['-r','72','-singlefile',join(dir,'input.pdf'),join(dir,'result')]);
  return readFileSync(join(dir,'result.ppm'));
 }finally{rmSync(dir,{recursive:true,force:true});}
};
async function vectors(withCanvas,blank=false){
 const doc=await PDFDocument.create();
 const p=doc.addPage([600,400]);
 const bg='q 1 0 0 -1 0 400 cm 0.9882353 g 0 0 m 600 0 l 600 400 l 0 400 l\nh\nf\nQ\n';
 if(!blank){
  const ink='q 0 0 1 rg 200 15 100 380 re f Q\n';
  const ref=doc.context.register(doc.context.flateStream((withCanvas?bg:'')+ink));
  p.node.set(PDFName.of('Contents'),doc.context.obj([ref]));
 }
 return doc.save();
}
test('transparent vector layer and legacy canvas repair produce identical page pixels',async()=>{
 const original=await compose(note,await vectors(true),info,[page()]);
 const events=[];
 const layered=await compose(note,await vectors(false),info,[page()],{overlay:true,onProgress:(...args)=>events.push(args)});
 assert.deepEqual(events,[['Composing PDF',1,1]]);
 assert.deepEqual(render(layered.bytes),render(original.bytes));
 const fallback=await composeNative(await vectors(false),[page()],{overlay:true});
 assert.deepEqual(render(fallback.bytes),render(original.bytes));
});
test('embedded vector paper is visible below ink, including an empty overlay',async()=>{
 const src=await PDFDocument.create(),paper=src.addPage([600,400]);
 paper.drawRectangle({x:0,y:0,width:600,height:400,color:rgb(1,0,0)});
 const zip=zipSync({'media/paper.pdf':await src.save()});
 const p=page();p.background.pdf_paper=[{rectangle:{full:[0,0,600,400]},media_id:5,page_index:0}];
 for(const blank of [false,true]){
  const r=await compose(zip,await vectors(false,blank),info,[p],{overlay:true});
  assert.deepEqual(r.report.pdfBackgrounds,[1]);
  const pixels=render(r.bytes).subarray(-600*400*3);
  const at=x=>[...pixels.subarray(3*(200*600+x),3*(200*600+x)+3)];
  assert.deepEqual(at(40),[255,0,0]);
  assert.deepEqual(at(240),blank?[255,0,0]:[0,0,255]);
 }
});
test('composition cancellation stops before writing even on the last page',async()=>{
 let stop=false;
 await assert.rejects(compose(note,await vectors(false),info,[page()],{
  overlay:true,cancelled:()=>stop,onProgress:()=>{stop=true;}
 }),/cancelled/);
});
