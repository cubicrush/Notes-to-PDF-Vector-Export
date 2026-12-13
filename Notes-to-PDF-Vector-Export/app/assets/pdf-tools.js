import {PDFDocument,PDFName,PDFHexString} from './pdf-lib.js';
const N=PDFName.of;
export function selectPages(spec,count){
 if(!Number.isInteger(count)||count<1)throw Error('Empty PDF.');
 if(!spec?.trim())return Array.from({length:count},(_,i)=>i);
 if(spec.length>5000)throw Error('Page selection too long.');
 const selected=new Set();
 for(const part of spec.trim().split(',')){
  const m=part.trim().match(/^(\d+)(?:\s*-\s*(\d+))?$/);
  if(!m)throw Error('Use page numbers or ranges, for example 1-3, 5.');
  const a=Number(m[1]),b=Number(m[2]??m[1]);
  if(!Number.isSafeInteger(a)||!Number.isSafeInteger(b)||a<1||b<a||b>count)throw Error('Page selection outside 1-'+count+'.');
  for(let i=a;i<=b;i++)selected.add(i-1);
 }
 return [...selected].sort((a,b)=>a-b);
}
export function addBookmarks(doc,titles){
 if(titles.length!==doc.getPageCount()||!titles.length)return;
 const ctx=doc.context,root=ctx.obj({Type:'Outlines',Count:titles.length});
 const rootRef=ctx.register(root);
 const items=titles.map((title,i)=>ctx.obj({Title:PDFHexString.fromText(title),Parent:rootRef,Dest:[doc.getPage(i).ref,'Fit']}));
 const refs=items.map(x=>ctx.register(x));
 items.forEach((item,i)=>{if(i)item.set(N('Prev'),refs[i-1]);if(i+1<items.length)item.set(N('Next'),refs[i+1]);});
 root.set(N('First'),refs[0]);root.set(N('Last'),refs.at(-1));
 doc.catalog.set(N('Outlines'),rootRef);
}
export async function finishPdf(bytes,spec,bookmarks){
 const original=await PDFDocument.load(bytes);
 const indexes=selectPages(spec,original.getPageCount());
 if(!spec?.trim()&&!bookmarks)return {bytes,indexes};
 let doc=original;
 if(indexes.length!==original.getPageCount()){
  doc=await PDFDocument.create();
  const pages=await doc.copyPages(original,indexes);
  for(const p of pages)doc.addPage(p);
 }
 if(bookmarks)addBookmarks(doc,indexes.map(i=>'Page '+(i+1)));
 return {bytes:await doc.save(),indexes};
}
export async function mergePdfs(inputs,bookmarks=true,onProgress=()=>{},cancelled=()=>false){
 if(!Number.isInteger(inputs)||inputs<2||inputs>30)throw Error('Select 2–30 PDFs.');
 const doc=await PDFDocument.create(),titles=[];
 for(let i=0;i<inputs;i++){
  if(cancelled())throw Error('Export cancelled.');
  const r=await fetch('/merge/'+i,{cache:'no-store'});
  if(!r.ok)throw Error('Could not read PDF '+(i+1));
  const src=await PDFDocument.load(await r.arrayBuffer());
  if(!src.getPageCount())throw Error('Empty PDF.');
  const pages=await doc.copyPages(src,src.getPageIndices());
  for(const [j,p] of pages.entries()){doc.addPage(p);titles.push('Document '+(i+1)+' · Page '+(j+1));}
  onProgress(i+1,inputs);
 }
 if(cancelled())throw Error('Export cancelled.');
 if(bookmarks)addBookmarks(doc,titles);
 return {bytes:await doc.save(),pages:doc.getPageCount()};
}
