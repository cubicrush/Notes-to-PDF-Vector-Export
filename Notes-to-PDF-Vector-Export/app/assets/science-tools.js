// Local deterministic analysis; never evaluate user text as executable code.
export function parsePlotCsv(csv){
 const rows=String(csv).trim().split(/\r?\n/);
 if(!/^(stroke|point),x,y$/.test(rows.shift()||'')||rows.length>60000)throw Error('Expected chart CSV.');
 const groups=new Map();
 for(const row of rows){
  const fields=row.split(',');
  if(fields.length!==3||fields.some(s=>!s.trim()))throw Error('Invalid CSV row.');
  const [id,x,y]=fields.map(Number);
  if(!Number.isSafeInteger(id)||id<1||!Number.isFinite(x)||!Number.isFinite(y))throw Error('Invalid chart sample.');
  // A scatter plot is a single series, not one regression per point.
  const key=csv.startsWith('point,')?1:id;
  if(!groups.has(key))groups.set(key,[]);
  groups.get(key).push({x,y});
 }
 return groups;
}
export function linearFit(points){
 if(points.length<2)throw Error('At least two samples required.');
 const n=points.length,mx=points.reduce((s,p)=>s+p.x,0)/n,my=points.reduce((s,p)=>s+p.y,0)/n;
 let xx=0,xy=0,yy=0;
 for(const p of points){xx+=(p.x-mx)**2;xy+=(p.x-mx)*(p.y-my);yy+=(p.y-my)**2;}
 if(!(xx>0)||![xx,xy,yy,mx,my].every(Number.isFinite))throw Error('Degenerate or out-of-range data.');
 const slope=xy/xx,intercept=my-slope*mx;
 const rss=points.reduce((s,p)=>s+(p.y-(my+slope*(p.x-mx)))**2,0);
 const r2=yy>0?1-rss/yy:null;
 if(![slope,intercept,rss].every(Number.isFinite))throw Error('Numerical overflow.');
 return {n,slope,intercept,r2,rmse:Math.sqrt(rss/n)};
}
export function integrate(points){
 if(points.length<2)throw Error('At least two samples required.');
 const p=[...points].sort((a,b)=>a.x-b.x);let area=0;
 for(let i=1;i<p.length;i++){
  const dx=p[i].x-p[i-1].x;if(!(dx>0))throw Error('Repeated X coordinates: integration is ambiguous.');
  area+=dx*(p[i].y+p[i-1].y)/2;
 }
 if(!Number.isFinite(area))throw Error('Numerical overflow.');
 return area;
}
const fmt=n=>n===null?'undefined':Number(n.toPrecision(10)).toString();
export function analyzePlotCsv(csv){
 const groups=parsePlotCsv(csv),lines=['# Chart analysis','Linear least squares; trapezoidal integration on sorted, distinct X samples.',''];
 for(const [id,p] of groups){
  lines.push('## Series '+id,'Samples: '+p.length);
  try{const r=linearFit(p);lines.push('Slope: '+fmt(r.slope),'Intercept: '+fmt(r.intercept),'R²: '+fmt(r.r2),'RMSE: '+fmt(r.rmse));}catch(e){lines.push('Fit unavailable: '+e.message);}
  try{lines.push('Trapezoidal integral: '+fmt(integrate(p)));}catch(e){lines.push('Integral unavailable: '+e.message);}
  if(p.every(q=>q.y>0)){
   try{const r=linearFit(p.map(q=>({x:q.x,y:Math.log(q.y)}))),a=Math.exp(r.intercept);
    if(Number.isFinite(a))lines.push('Exponential fit y = A exp(k x): A = '+fmt(a)+', k = '+fmt(r.slope)+', log-space R² = '+fmt(r.r2));
   }catch{}
  }
  lines.push('');
 }
 return {content:lines.join('\n'),summary:'Numerical results from candidate chart data. Verify calibration and curve selection before use.'};
}
export function studyNotes(json,mode){
 const pages=JSON.parse(json);
 if(!Array.isArray(pages)||json.length>2000000)throw Error('Invalid recognized text.');
 const lines=[],seen=new Set();
 for(const p of pages){
  if(!Number.isInteger(p.page)||typeof p.text!=='string')continue;
  for(const raw of p.text.split(/[\r\n]+/)){
   const t=raw.trim().replace(/\s+/g,' ');
   if(t.length<8||t.length>400||seen.has(t))continue;
   seen.add(t);lines.push({page:p.page,t});
   if(lines.length>=4000)break;
  }
  if(lines.length>=4000)break;
 }
 if(mode==='tsv'){
  const cards=[];
  for(const {page,t} of lines){
   const m=t.match(/^(.{2,90}?)(?:\s*:\s*|\s+[–—=]\s+)(.{3,220})$/u);
   if(m)cards.push(m[1]+'\t'+m[2]+' (p. '+page+')');
   if(cards.length>=100)break;
  }
  if(!cards.length)throw Error('No explicit term–definition pairs found.');
  return {content:cards.join('\n')+'\n',summary:cards.length+' candidate flashcards, extracted verbatim. Review before importing into Anki.'};
 }
 // Extractive, source-grounded overview: first distinct lines per page.
 const selected=[],counts=new Map();
 for(const l of lines){const n=counts.get(l.page)||0;if(n>=3)continue;counts.set(l.page,n+1);selected.push('- [p. '+l.page+'] '+l.t);if(selected.length>=40)break;}
 if(!selected.length)throw Error('No recognized text.');
 return {content:'# Extractive note overview\n\n'+selected.join('\n')+'\n',summary:'Extracted first distinct lines, not a generative or semantic summary.'};
}
