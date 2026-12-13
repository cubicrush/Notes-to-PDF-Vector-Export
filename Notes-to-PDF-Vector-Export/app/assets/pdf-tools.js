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
// Entries have a zero-based output page, title and optional 1-based level.
export function addOutline(doc,entries){
 if(!entries.length)return;
 const ctx=doc.context,root=ctx.obj({Type:'Outlines'}),rootRef=ctx.register(root);
 const tree={dict:root,ref:rootRef,children:[]},stack=[tree];
 for(const item of entries){
  if(!Number.isInteger(item.page)||item.page<0||item.page>=doc.getPageCount())throw Error('Invalid bookmark destination.');
  const level=Math.min(Math.max(1,item.level||1),stack.length,4);
  stack.length=level;
  const parent=stack[level-1],dict=ctx.obj({Title:PDFHexString.fromText(item.title),Parent:parent.ref,Dest:[doc.getPage(item.page).ref,'Fit']});
  const node={dict,ref:ctx.register(dict),children:[]};
  parent.children.push(node);stack.push(node);
 }
 function link(parent){
  const children=parent.children;
  if(!children.length)return 0;
  parent.dict.set(N('First'),children[0].ref);parent.dict.set(N('Last'),children.at(-1).ref);
  let count=0;
  children.forEach((node,i)=>{
   if(i)node.dict.set(N('Prev'),children[i-1].ref);
   if(i+1<children.length)node.dict.set(N('Next'),children[i+1].ref);
   count+=1+link(node);
  });
  parent.dict.set(N('Count'),ctx.obj(count));return count;
 }
 link(tree);doc.catalog.set(N('Outlines'),rootRef);
}
export function addBookmarks(doc,titles){
 if(titles.length!==doc.getPageCount())return;
 addOutline(doc,titles.map((title,page)=>({page,title,level:1})));
}
// Manual chapter labels reference the full, pre-selection output page numbers.
export function parseChapterTitles(spec,count){
 const titles=new Map();
 if(!spec?.trim())return titles;
 if(spec.length>12000)throw Error('Chapter list is too long.');
 for(const line of spec.split(/\r?\n/)){
  if(!line.trim())continue;
  const m=line.match(/^\s*(\d+)\s*:\s*(\S.*?)\s*$/);
  if(!m)throw Error('Use one chapter per line: page: title.');
  const page=Number(m[1]),title=m[2].replace(/[\u0000-\u001f\u007f]/g,' ').trim();
  if(!Number.isSafeInteger(page)||page<1||page>count||titles.has(page)||!title||title.length>160)throw Error('Invalid or duplicate chapter page/title.');
  titles.set(page,title);
 }
 return titles;
}
// Only explicit numbered headings are candidates; ordinary prose is not
// promoted based on font size or guessed semantics.
export function suggestChapterTitles(textPages){
 const entries=[];
 for(const [i,text] of textPages.entries()){
  const line=String(text||'').split(/\r?\n/).map(s=>s.trim()).find(Boolean);
  if(!line||line.length>120)continue;
  const m=line.match(/^(\d{1,2}(?:\.\d{1,2}){0,2})\.?\s+(\p{L}[\p{L}\p{N}\s,;:()–—/-]{2,100})$/u);
  if(!m)continue;
  const level=m[1].split('.').length;
  entries.push((i+1)+': '+'#'.repeat(level)+' '+line);
 }
 return entries.join('\n');
}
export async function finishPdf(bytes,spec,bookmarks,chapters='',textPages=[],knownCount){
 // Internal caller already validated and counted the composed PDF.
 if(!spec?.trim()&&!bookmarks&&Number.isInteger(knownCount)&&knownCount>0)return {bytes,indexes:selectPages('',knownCount)};
 const original=await PDFDocument.load(bytes,{updateMetadata:false});
 const indexes=selectPages(spec,original.getPageCount());
 const chapterText=chapters==='@auto'?suggestChapterTitles(textPages.slice(0,original.getPageCount())):chapters;
 const titles=bookmarks?parseChapterTitles(chapterText,original.getPageCount()):new Map();
 if(!spec?.trim()&&!bookmarks)return {bytes,indexes};
 let doc=original;
 if(indexes.length!==original.getPageCount()){
  doc=await PDFDocument.create();
  const pages=await doc.copyPages(original,indexes);
  for(const p of pages)doc.addPage(p);
 }
 if(bookmarks){
  const entries=indexes.map((i,page)=>{
   const label=titles.get(i+1)||'Page '+(i+1);
   const match=label.match(/^(#{1,3})\s+(\S.*)$/u);
   return {page,title:match?match[2]:label,level:match?match[1].length:1};
  });
  addOutline(doc,entries);
 }
 return {bytes:await doc.save(),indexes};
}
export async function mergePdfs(inputs,bookmarks=true,onProgress=()=>{},cancelled=()=>false){
 if(!Number.isInteger(inputs)||inputs<2||inputs>30)throw Error('Select 2–30 PDFs.');
 const doc=await PDFDocument.create(),entries=[];
 for(let i=0;i<inputs;i++){
  if(cancelled())throw Error('Export cancelled.');
  const r=await fetch('/merge/'+i,{cache:'no-store'});
  if(!r.ok)throw Error('Could not read PDF '+(i+1));
  const src=await PDFDocument.load(await r.arrayBuffer());
  if(!src.getPageCount())throw Error('Empty PDF.');
  const pages=await doc.copyPages(src,src.getPageIndices());
  const first=doc.getPageCount();
  entries.push({page:first,title:'Document '+(i+1),level:1});
  for(const [j,p] of pages.entries()){doc.addPage(p);entries.push({page:first+j,title:'Page '+(j+1),level:2});}
  onProgress(i+1,inputs);
 }
 if(cancelled())throw Error('Export cancelled.');
 if(bookmarks)addOutline(doc,entries);
 return {bytes:await doc.save(),pages:doc.getPageCount()};
}

// Explicit order (including duplicates), ranges and per-page rotation.
// This operation is not secure redaction and does not preserve complex forms.
export function parseEditPlan(spec,count){
 if(!Number.isInteger(count)||count<1)throw Error('Empty PDF.');
 if(!spec?.trim())return Array.from({length:count},(_,index)=>({index,rotation:0}));
 if(spec.length>5000)throw Error('Edit plan too long.');
 const result=[];
 for(const part of spec.split(',')){
  const m=part.trim().match(/^(\d+)(?:\s*-\s*(\d+))?(?:\s*@\s*(0|90|180|270))?$/);
  if(!m)throw Error('Use 3, 1-2, 5@90.');
  const a=Number(m[1]),b=Number(m[2]??m[1]),rotation=Number(m[3]||0);
  if(!Number.isSafeInteger(a)||!Number.isSafeInteger(b)||a<1||b<a||b>count)throw Error('Invalid page number.');
  if(result.length+b-a+1>2000)throw Error('Too many output pages.');
  for(let i=a;i<=b;i++)result.push({index:i-1,rotation});
 }
 return result;
}
export async function editPdf(bytes,spec,bookmarks=false){
 const original=await PDFDocument.load(bytes,{updateMetadata:false}),plan=parseEditPlan(spec,original.getPageCount());
 const output=await PDFDocument.create();
 // copyPages returns separate page objects, including repeated source pages.
 const pages=await output.copyPages(original,plan.map(p=>p.index));
 for(const [i,page] of pages.entries()){
  const angle=(page.getRotation().angle+plan[i].rotation)%360;
  page.setRotation({type:'degrees',angle});output.addPage(page);
 }
 if(bookmarks)addBookmarks(output,plan.map(p=>'Source page '+(p.index+1)));
 return {bytes:await output.save({useObjectStreams:true,addDefaultPage:false,updateFieldAppearances:false}),pages:plan.length};
}
