import {zipSync,strToU8} from './fflate.js';
// User-calibrated regular grid; no claim of automatic irregular-table detection.
export function gridStrokes(replay,config){
 const {rows,cols,bounds}=config;
 if(!Number.isInteger(rows)||!Number.isInteger(cols)||rows<1||cols<1||rows*cols>100||!Array.isArray(bounds)||bounds.length!==4||!bounds.every(x=>Number.isFinite(x)&&x>=0&&x<=100))throw Error('Use 1–100 cells and valid page-percent bounds.');
 const W=Number(replay.width),H=Number(replay.height);
 if(!(W>0&&H>0&&Number.isFinite(W)&&Number.isFinite(H)))throw Error('Invalid page size.');
 const [l,t,r,b]=bounds.map((x,i)=>x/100*(i%2===0?W:H)),cw=(r-l)/cols,ch=(b-t)/rows;
 if(!(cw>=5&&ch>=5))throw Error('Invalid grid bounds.');
 const cells=Array.from({length:rows*cols},()=>[]);let skipped=0,total=0;
 for(const item of replay.strokes||[]){
  if(item.geometry?.top_layer||/marker|highlight|eraser/i.test(JSON.stringify(item.geometry?.profile??'')))continue;
  const pts=item.stroke?.points;
  if(!Array.isArray(pts)||!pts.length||pts.length>20000||!pts.every(p=>Number.isFinite(p.x)&&Number.isFinite(p.y)))continue;
  let x0=Infinity,x1=-Infinity,y0=Infinity,y1=-Infinity;
  for(const p of pts){x0=Math.min(x0,p.x);x1=Math.max(x1,p.x);y0=Math.min(y0,p.y);y1=Math.max(y1,p.y);}
  if(x1<l||x0>r||y1<t||y0>b)continue;
  const col=Math.floor(((x0+x1)/2-l)/cw),row=Math.floor(((y0+y1)/2-t)/ch);
  if(col<0||col>=cols||row<0||row>=rows){skipped++;continue;}
  const cx=l+col*cw,cy=t+row*ch;
  // Skip grid lines and strokes crossing cell boundaries rather than split characters.
  if(x0<cx+cw*.015||x1>cx+cw*.985||y0<cy+ch*.015||y1>cy+ch*.985){skipped++;continue;}
  if(x1-x0>cw*.96||y1-y0>ch*.96){skipped++;continue;}
  total+=pts.length;if(total>100000)throw Error('Too many ink samples.');
  cells[row*cols+col].push(pts.map(p=>[p.x-cx,p.y-cy]));
 }
 return {cells,rows,cols,width:cw,height:ch,skipped};
}
export async function recognizeGrid(replay,config,recognize,cancelled=()=>false,onProgress=()=>{}){
 const {cells,rows,cols,width,height,skipped}=gridStrokes(replay,config);
 const values=Array.from({length:rows},()=>Array(cols).fill(''));let failed=0,recognized=0;
 for(const [i,strokes] of cells.entries()){
  if(cancelled())throw Error('Cancelled.');
  if(strokes.length){
   try{
    if(strokes.length>1000||strokes.reduce((n,s)=>n+s.length,0)>20000)throw Error('Cell too large.');
    const text=await recognize(strokes,width,height);
    if(typeof text==='string'&&text.trim()){values[Math.floor(i/cols)][i%cols]=text.trim().slice(0,2000);recognized++;}
    else failed++;
   }catch{failed++;}
  }
  onProgress(i+1,cells.length);
 }
 if(!recognized)throw Error('No cells recognized.');
 return {values,recognized,failed,skipped};
}
const esc=s=>String(s).replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f\ufffe\uffff]/g,'').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
function column(n){let out='';for(n++;n>0;n=Math.floor((n-1)/26))out=String.fromCharCode(65+(n-1)%26)+out;return out;}
export function spreadsheetBytes(values){
 if(!Array.isArray(values)||!values.length||values.length>100||!values.every(r=>Array.isArray(r)&&r.length>0&&r.length<=100))throw Error('Invalid worksheet.');
 const sheet=values.map((row,i)=>'<row r="'+(i+1)+'">'+row.map((raw,j)=>{
  const s=String(raw),ref=column(j)+(i+1);
  // Only canonical finite decimals become numbers. Preserve identifiers, formula-looking
  // text, comma-decimal strings and leading zeros as literal inline text.
  if(/^-?(?:0|[1-9]\d*)(?:\.\d+)?$/.test(s)&&Number.isFinite(Number(s))&&s.length<=15)return '<c r="'+ref+'"><v>'+Number(s)+'</v></c>';
  return '<c r="'+ref+'" t="inlineStr"><is><t xml:space="preserve">'+esc(s)+'</t></is></c>';
 }).join('')+'</row>').join('');
 const xml='<?xml version="1.0" encoding="UTF-8" standalone="yes"?>',ns='http://schemas.openxmlformats.org/spreadsheetml/2006/main',rels='http://schemas.openxmlformats.org/package/2006/relationships',office='http://schemas.openxmlformats.org/officeDocument/2006/relationships';
 const entries={
  '[Content_Types].xml':xml+'<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>',
  '_rels/.rels':xml+'<Relationships xmlns="'+rels+'"><Relationship Id="rId1" Type="'+office+'/officeDocument" Target="xl/workbook.xml"/></Relationships>',
  'xl/workbook.xml':xml+'<workbook xmlns="'+ns+'" xmlns:r="'+office+'"><sheets><sheet name="Recognized table" sheetId="1" r:id="rId1"/></sheets></workbook>',
  'xl/_rels/workbook.xml.rels':xml+'<Relationships xmlns="'+rels+'"><Relationship Id="rId1" Type="'+office+'/worksheet" Target="worksheets/sheet1.xml"/></Relationships>',
  'xl/worksheets/sheet1.xml':xml+'<worksheet xmlns="'+ns+'"><sheetData>'+sheet+'</sheetData></worksheet>'
 };
 return zipSync(Object.fromEntries(Object.entries(entries).map(([k,v])=>[k,strToU8(v)])),{level:6});
}
