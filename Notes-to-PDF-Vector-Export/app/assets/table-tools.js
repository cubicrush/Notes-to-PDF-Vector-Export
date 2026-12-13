import {zipSync,strToU8} from './fflate.js';
// Unequal rectangular cells, with optional automatic ruled-grid detection.
function boundsFor(replay,bounds){
 const W=Number(replay.width),H=Number(replay.height);
 if(!(W>0&&H>0&&Number.isFinite(W)&&Number.isFinite(H)))throw Error('Invalid page size.');
 if(!Array.isArray(bounds)||bounds.length!==4||!bounds.every(x=>Number.isFinite(x)&&x>=0&&x<=100))throw Error('Invalid table bounds.');
 const [l,t,r,b]=bounds.map((x,i)=>x/100*(i%2===0?W:H));
 if(r-l<10||b-t<10)throw Error('Invalid grid bounds.');
 return [l,t,r,b];
}
function collect(replay){
 const out=[];let total=0;
 for(const item of replay.strokes||[]){
  if(item.geometry?.top_layer||/marker|highlight|eraser/i.test(JSON.stringify(item.geometry?.profile??'')))continue;
  const pts=item.stroke?.points;
  if(!Array.isArray(pts)||!pts.length||pts.length>20000||!pts.every(p=>Number.isFinite(p.x)&&Number.isFinite(p.y)))continue;
  let x0=Infinity,x1=-Infinity,y0=Infinity,y1=-Infinity;
  for(const p of pts){x0=Math.min(x0,p.x);x1=Math.max(x1,p.x);y0=Math.min(y0,p.y);y1=Math.max(y1,p.y);}
  total+=pts.length;if(total>200000||out.length>=5000)throw Error('Use a smaller table region.');
  out.push({pts,x0,x1,y0,y1});
 }
 return out;
}
function groupLines(lines,tol){
 const groups=[];
 for(const line of [...lines].sort((a,b)=>a.at-b.at)){
  const last=groups.at(-1);
  if(last&&Math.abs(line.at-last.at)<=tol){last.parts.push(line);last.at=last.parts.reduce((n,x)=>n+x.at,0)/last.parts.length;}
  else groups.push({at:line.at,parts:[line]});
 }
 return groups;
}
function coverage(group,lo,hi,tol){
 if(!group)return 0;
 const ranges=group.parts.map(p=>[Math.max(lo,p.lo-tol),Math.min(hi,p.hi+tol)]).filter(([a,b])=>b>a).sort((a,b)=>a[0]-b[0]);
 let end=lo,total=0;
 for(const [a,b] of ranges){if(b<=end)continue;total+=b-Math.max(a,end);end=b;}
 return total/(hi-lo);
}
export function detectRuledGrid(replay,bounds,ink=collect(replay)){
 const [l,t,r,b]=boundsFor(replay,bounds),w=r-l,h=b-t,tol=Math.max(1,Math.min(w,h)*.007);
 const horizontal=[],vertical=[];
 for(const s of ink){
  if(s.x0<l-tol*2||s.x1>r+tol*2||s.y0<t-tol*2||s.y1>b+tol*2)continue;
  const dx=s.x1-s.x0,dy=s.y1-s.y0;
  if(dx>=Math.max(tol*6,w*.12)&&dy<=tol*1.5)horizontal.push({at:(s.y0+s.y1)/2,lo:s.x0,hi:s.x1});
  if(dy>=Math.max(tol*6,h*.12)&&dx<=tol*1.5)vertical.push({at:(s.x0+s.x1)/2,lo:s.y0,hi:s.y1});
 }
 const X=groupLines(vertical,tol*2),Y=groupLines(horizontal,tol*2);
 // Outer borders must be long, mutually consistent and near the selected region.
 const xl=X.filter(g=>coverage(g,t,b,tol)>=.7),yl=Y.filter(g=>coverage(g,l,r,tol)>=.7);
 if(xl.length<2||yl.length<2)throw Error('No reliable closed ruled table. Enter manual boundaries.');
 const left=xl[0].at,right=xl.at(-1).at,top=yl[0].at,bottom=yl.at(-1).at;
 if(right-left<w*.55||bottom-top<h*.55)throw Error('Select a tighter table region.');
 const xs=X.filter(g=>g.at>=left-tol&&g.at<=right+tol&&coverage(g,top,bottom,tol)>=.10);
 const ys=Y.filter(g=>g.at>=top-tol&&g.at<=bottom+tol&&coverage(g,left,right,tol)>=.10);
 const rows=ys.length-1,cols=xs.length-1;
 if(rows<1||cols<1||rows*cols>100||xs.some((g,i)=>i&&g.at-xs[i-1].at<tol*5)||ys.some((g,i)=>i&&g.at-ys[i-1].at<tol*5))throw Error('Ambiguous or oversized detected grid.');
 // Each interior edge must be either substantially present or absent.
 // Adjacent cells across absent edges are merged only if the resulting region is rectangular.
 const parent=Array.from({length:rows*cols},(_,i)=>i);
 const find=i=>{while(parent[i]!==i){parent[i]=parent[parent[i]];i=parent[i];}return i;};
 const join=(i,j)=>{parent[find(j)]=find(i);};
 function edge(c,outer=false){
  if(c>=.82)return true;
  if(!outer&&c<=.18)return false;
  throw Error('Broken or ambiguous table border; use manual boundaries.');
 }
 for(let y=0;y<rows;y++)for(let x=0;x<cols;x++){
  const i=y*cols+x;
  const v=(j,outer)=>edge(coverage(xs[j],ys[y].at,ys[y+1].at,tol),outer);
  const hh=(j,outer)=>edge(coverage(ys[j],xs[x].at,xs[x+1].at,tol),outer);
  if(x===0)v(0,true);
  if(x===cols-1)v(cols,true);else if(!v(x+1,false))join(i,i+1);
  if(y===0)hh(0,true);
  if(y===rows-1)hh(rows,true);else if(!hh(y+1,false))join(i,i+cols);
 }
 const groups=new Map();
 for(let i=0;i<rows*cols;i++){const k=find(i);if(!groups.has(k))groups.set(k,[]);groups.get(k).push(i);}
 const merges=[];
 for(const cells of groups.values()){
  if(cells.length===1)continue;
  const rr=cells.map(i=>Math.floor(i/cols)),cc=cells.map(i=>i%cols);
  const row=Math.min(...rr),col=Math.min(...cc),endRow=Math.max(...rr),endCol=Math.max(...cc);
  if((endRow-row+1)*(endCol-col+1)!==cells.length)throw Error('Nonrectangular merge; grid is ambiguous.');
  merges.push({row,col,endRow,endCol});
 }
 return {x:xs.map(g=>g.at),y:ys.map(g=>g.at),merges};
}
// Borderless mode: find the strongest globally empty gutters, with a user
// supplied expected row/column count. Reject overlapping or ambiguous layouts.
export function detectBorderlessGrid(replay,config,ink=collect(replay)){
 const [l,t,r,b]=boundsFor(replay,config.bounds),{rows,cols}=config;
 if(!Number.isInteger(rows)||!Number.isInteger(cols)||rows<0||cols<0||rows*cols>100||rows>100||cols>100)throw Error('Use 0 for automatic dimension detection, or 1–100 cells.');
 const inside=ink.filter(s=>s.x1>=l&&s.x0<=r&&s.y1>=t&&s.y0<=b);
 if(!inside.length||inside.some(s=>s.x0<l||s.x1>r||s.y0<t||s.y1>b))throw Error('Select a complete borderless table region.');
 function edges(lo,hi,count,axis){
  if(count===1)return [lo,hi];
  const ranges=inside.map(s=>axis==='x'?[s.x0,s.x1]:[s.y0,s.y1]).sort((a,b)=>a[0]-b[0]);
  const merged=[];
  for(const [a,b] of ranges){
   const last=merged.at(-1);
   if(last&&a<=last[1])last[1]=Math.max(last[1],b);
   else merged.push([a,b]);
  }
  const candidates=[];
  for(let i=1;i<merged.length;i++){const gap=merged[i][0]-merged[i-1][1];if(gap>=Math.max(3,(hi-lo)*.012))candidates.push({gap,at:(merged[i][0]+merged[i-1][1])/2});}
  candidates.sort((a,b)=>b.gap-a.gap);
  if(count===0){
   // Find a conspicuous separation between inter-cell and intra-word gaps.
   // If all gaps look alike, refuse to guess the number of columns/rows.
   let split=0,best=2.2;
   for(let i=0;i<candidates.length-1;i++){
    const ratio=candidates[i].gap/candidates[i+1].gap;
    if(ratio>best){best=ratio;split=i+1;}
   }
   if(!split)throw Error('Cannot infer dimensions reliably; enter expected row and column counts.');
   count=split+1;
  }
  if(candidates.length<count-1)throw Error('Not enough clear empty gutters. Enter manual boundaries.');
  if(candidates.length>=count&&candidates[count-2].gap<1.4*candidates[count-1].gap)throw Error('Ambiguous empty gutters. Enter manual boundaries.');
  return [lo,...candidates.slice(0,count-1).map(s=>s.at).sort((a,b)=>a-b),hi];
 }
 return {x:edges(l,r,cols,'x'),y:edges(t,b,rows,'y'),merges:[]};
}
export function gridStrokes(replay,config){
 const ink=collect(replay),[l,t,r,b]=boundsFor(replay,config.bounds);
 let x,y,merges=[];
 if(config.borderless){({x,y,merges}=detectBorderlessGrid(replay,config,ink));}
 else if(config.auto){({x,y,merges}=detectRuledGrid(replay,config.bounds,ink));}
 else if(config.xEdges||config.yEdges){
  const valid=a=>Array.isArray(a)&&a.length>=2&&a.every((v,i)=>Number.isFinite(v)&&v>=0&&v<=100&&(!i||v>a[i-1]));
  if(!valid(config.xEdges)||!valid(config.yEdges)||config.xEdges[0]!==0||config.yEdges[0]!==0||config.xEdges.at(-1)!==100||config.yEdges.at(-1)!==100)throw Error('Manual edges must increase from 0 to 100.');
  x=config.xEdges.map(v=>l+v/100*(r-l));y=config.yEdges.map(v=>t+v/100*(b-t));
 }else{
  const {rows,cols}=config;
  if(!Number.isInteger(rows)||!Number.isInteger(cols)||rows<1||cols<1||rows*cols>100)throw Error('Use 1–100 cells.');
  x=Array.from({length:cols+1},(_,i)=>l+i*(r-l)/cols);y=Array.from({length:rows+1},(_,i)=>t+i*(b-t)/rows);
 }
 const rows=y.length-1,cols=x.length-1;
 if(rows*cols>100||x.some((v,i)=>i&&v-x[i-1]<5)||y.some((v,i)=>i&&v-y[i-1]<5))throw Error('Invalid or oversized grid.');
 const cells=Array.from({length:rows*cols},()=>[]),regions=cells.map((_,i)=>({row:Math.floor(i/cols),col:i%cols,endRow:Math.floor(i/cols),endCol:i%cols})),owners=regions.map((_,i)=>i);
 for(const m of merges){
  const owner=m.row*cols+m.col;regions[owner]=m;
  for(let row=m.row;row<=m.endRow;row++)for(let col=m.col;col<=m.endCol;col++)owners[row*cols+col]=owner;
 }
 const dimensions=regions.map(g=>({width:x[g.endCol+1]-x[g.col],height:y[g.endRow+1]-y[g.row]}));
 let skipped=0,total=0;
 for(const s of ink){
  const {x0,x1,y0,y1,pts}=s;
  if(x1<x[0]||x0>x.at(-1)||y1<y[0]||y0>y.at(-1))continue;
  const cx=(x0+x1)/2,cy=(y0+y1)/2;
  const col=x.findIndex((v,i)=>i<cols&&cx>=v&&cx<x[i+1]),row=y.findIndex((v,i)=>i<rows&&cy>=v&&cy<y[i+1]);
  if(col<0||row<0){skipped++;continue;}
  const i=owners[row*cols+col],g=regions[i],{width:cw,height:ch}=dimensions[i],left=x[g.col],top=y[g.row];
  if(x0<left+cw*.015||x1>left+cw*.985||y0<top+ch*.015||y1>top+ch*.985||x1-x0>cw*.96||y1-y0>ch*.96){skipped++;continue;}
  total+=pts.length;if(total>100000)throw Error('Too many ink samples.');
  cells[i].push(pts.map(p=>[p.x-left,p.y-top]));
 }
 return {cells,rows,cols,dimensions,merges,skipped};
}
export async function recognizeGrid(replay,config,recognize,cancelled=()=>false,onProgress=()=>{}){
 const {cells,rows,cols,dimensions,merges,skipped}=gridStrokes(replay,config);
 const values=Array.from({length:rows},()=>Array(cols).fill(''));let failed=0,recognized=0;
 for(const [i,strokes] of cells.entries()){
  if(cancelled())throw Error('Cancelled.');
  if(strokes.length){
   try{
    if(strokes.length>1000||strokes.reduce((n,s)=>n+s.length,0)>20000)throw Error('Cell too large.');
    const text=await recognize(strokes,dimensions[i].width,dimensions[i].height);
    if(typeof text==='string'&&text.trim()){values[Math.floor(i/cols)][i%cols]=text.trim().slice(0,2000);recognized++;}
    else failed++;
   }catch{failed++;}
  }
  onProgress(i+1,cells.length);
 }
 if(!recognized)throw Error('No cells recognized.');
 return {values,merges,recognized,failed,skipped};
}
const esc=s=>String(s).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\ufffe\uffff]/g,'').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
function column(n){let out='';for(n++;n>0;n=Math.floor((n-1)/26))out=String.fromCharCode(65+(n-1)%26)+out;return out;}
export function spreadsheetBytes(values,merges=[]){
 if(!Array.isArray(values)||!values.length||values.length>100||!values.every(r=>Array.isArray(r)&&r.length>0&&r.length<=100))throw Error('Invalid worksheet.');
 const sheet=values.map((row,i)=>'<row r="'+(i+1)+'">'+row.map((raw,j)=>{
  const s=String(raw),ref=column(j)+(i+1);
  // Only canonical finite decimals become numbers. Preserve identifiers, formula-looking
  // text, comma-decimal strings and leading zeros as literal inline text.
  if(/^-?(?:0|[1-9]\d*)(?:\.\d+)?$/.test(s)&&Number.isFinite(Number(s))&&s.length<=15)return '<c r="'+ref+'"><v>'+Number(s)+'</v></c>';
  return '<c r="'+ref+'" t="inlineStr"><is><t xml:space="preserve">'+esc(s)+'</t></is></c>';
 }).join('')+'</row>').join('');
 const mergeRefs=merges.map(m=>{
  if(![m.row,m.col,m.endRow,m.endCol].every(Number.isInteger)||m.row<0||m.col<0||m.endRow>=values.length||m.endCol>=values[m.row].length||m.endRow<m.row||m.endCol<m.col)throw Error('Invalid merged cell.');
  return '<mergeCell ref="'+column(m.col)+(m.row+1)+':'+column(m.endCol)+(m.endRow+1)+'"/>';
 });
 const merged=mergeRefs.length?'<mergeCells count="'+mergeRefs.length+'">'+mergeRefs.join('')+'</mergeCells>':'';
 const xml='<?xml version="1.0" encoding="UTF-8" standalone="yes"?>',ns='http://schemas.openxmlformats.org/spreadsheetml/2006/main',rels='http://schemas.openxmlformats.org/package/2006/relationships',office='http://schemas.openxmlformats.org/officeDocument/2006/relationships';
 const entries={
  '[Content_Types].xml':xml+'<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>',
  '_rels/.rels':xml+'<Relationships xmlns="'+rels+'"><Relationship Id="rId1" Type="'+office+'/officeDocument" Target="xl/workbook.xml"/></Relationships>',
  'xl/workbook.xml':xml+'<workbook xmlns="'+ns+'" xmlns:r="'+office+'"><sheets><sheet name="Recognized table" sheetId="1" r:id="rId1"/></sheets></workbook>',
  'xl/_rels/workbook.xml.rels':xml+'<Relationships xmlns="'+rels+'"><Relationship Id="rId1" Type="'+office+'/worksheet" Target="worksheets/sheet1.xml"/></Relationships>',
  'xl/worksheets/sheet1.xml':xml+'<worksheet xmlns="'+ns+'"><sheetData>'+sheet+'</sheetData>'+merged+'</worksheet>'
 };
 return zipSync(Object.fromEntries(Object.entries(entries).map(([k,v])=>[k,strToU8(v)])),{level:6});
}
