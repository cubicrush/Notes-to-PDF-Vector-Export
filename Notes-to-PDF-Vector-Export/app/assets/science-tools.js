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
  try{const r=descriptiveStats(p.map(q=>q.y));lines.push('Y mean: '+fmt(r.mean),'Y sample SD: '+fmt(r.sd),'Y SEM (independence assumed): '+fmt(r.sem));}catch{}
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
 if(mode==='cards'){const cards=generateStudyCards(json);return {content:JSON.stringify(cards),summary:cards.length+' source-grounded candidate cards. Review before storing locally.'};}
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

// Extract source-grounded candidate cards, including explicit question/answer
// pairs and numerical cloze prompts. Never invent an answer or infer a definition.
export function generateStudyCards(json){
 if(typeof json!=='string'||json.length>2000000)throw Error('Invalid recognized text.');
 const pages=JSON.parse(json);if(!Array.isArray(pages))throw Error('Invalid recognized text.');
 const cards=[],seen=new Set();
 const add=(front,back,page,kind)=>{
  front=front.trim();back=back.trim();
  if(front.length<2||front.length>300||back.length<1||back.length>500||front===back)return;
  const key=(front+'\u0000'+back).normalize('NFC').toLowerCase();
  if(seen.has(key)||cards.length>=100)return;
  seen.add(key);cards.push({front,back,page,kind});
 };
 for(const p of pages){
  if(!Number.isInteger(p.page)||p.page<1||typeof p.text!=='string')continue;
  const lines=p.text.split(/[\r\n]+/).map(x=>x.trim().replace(/\s+/g,' ')).filter(Boolean);
  for(let i=0;i<lines.length&&cards.length<100;i++){
   const line=lines[i];if(line.length>500)continue;
   const q=line.match(/^(?:Q|Question|Kérdés|K)\s*:\s*(.+)$/iu);
   const answer=lines[i+1]?.match(/^(?:A|Answer|Válasz|V)\s*:\s*(.+)$/iu);
   if(q&&answer){add(q[1],answer[1],p.page,'qa');i++;continue;}
   if(line.endsWith('?')&&answer){add(line,answer[1],p.page,'qa');i++;continue;}
   if(/^(?:A|Answer|Válasz|V|Q|Question|Kérdés|K)\s*:/iu.test(line))continue;
   const d=line.match(/^(.{2,90}?)(?:\s*:\s*|\s+[–—=]\s+)(.{3,220})$/u);
   if(d){add(d[1],d[2],p.page,'definition');continue;}
   // Numeric cloze: preserve surrounding wording and exact source value.
   const n=line.match(/(?<![\p{L}\d.,])[-−]?\d+(?:[.,]\d+)?\s*(?:%|°C|kPa|MPa|bar|kJ\/mol|J\/mol|mol\/L|kg\/m³|mg\/L|mL\/min|L\/min|mmol\/L|K|s|min|h|kg|g|mL|L)(?![\p{L}\d])/u);
   if(n&&line.length>=20&&line.length<=300&&/\p{L}{3}/u.test(line)){
    add(line.slice(0,n.index)+'[…]'+line.slice(n.index+n[0].length),n[0].trim(),p.page,'cloze');
   }
  }
  if(cards.length>=100)break;
 }
 if(!cards.length)throw Error('No explicit definitions, question–answer pairs or numeric statements found.');
 return cards;
}

// Explicit SI temperature input. Do not silently interpret Celsius as Kelvin.
export function arrheniusFit(points,temperatureUnit){
 if(!['K','C'].includes(temperatureUnit))throw Error('Select K or C explicitly.');
 const p=points.map(({x,y})=>{const t=x+(temperatureUnit==='C'?273.15:0);if(!(t>0&&y>0&&Number.isFinite(t)&&Number.isFinite(y)))throw Error('Positive absolute temperatures and rate constants required.');return {x:1/t,y:Math.log(y)};});
 const fit=linearFit(p),activationEnergy=-8.31446261815324*fit.slope,preExponential=Math.exp(fit.intercept);
 if(!Number.isFinite(activationEnergy)||!(preExponential>0&&Number.isFinite(preExponential)))throw Error('Numerical overflow.');
 return {activationEnergy,preExponential,r2:fit.r2,n:fit.n};
}
export function arrheniusReport(csv,temperatureUnit){
 const groups=parsePlotCsv(csv),lines=['# Arrhenius fit','X = temperature ('+temperatureUnit+'); Y = rate constant in a consistent unit. Unweighted linear fit of ln(k) against 1/T.',''];
 for(const [id,p] of groups){
  lines.push('## Series '+id);
  try{const r=arrheniusFit(p,temperatureUnit);lines.push('Samples: '+r.n,'Apparent Ea [kJ/mol]: '+fmt(r.activationEnergy/1000),'A [same unit as k]: '+fmt(r.preExponential),'R² in log space: '+fmt(r.r2));if(r.activationEnergy<0)lines.push('Negative apparent Ea: check model and data.');}
  catch(e){lines.push('Fit unavailable: '+e.message);}
  lines.push('');
 }
 return {content:lines.join('\n'),summary:'Verify axis calibration, temperature units, kinetic model and data. Apparent activation energy is not an intrinsic barrier measurement.'};
}
export function descriptiveStats(values){
 if(!Array.isArray(values)||values.length<2||values.length>60000||!values.every(Number.isFinite))throw Error('At least two finite observations required.');
 let mean=0,m2=0,n=0;
 for(const x of values){n++;const delta=x-mean;mean+=delta/n;m2+=delta*(x-mean);}
 const variance=m2/(n-1);
 if(!Number.isFinite(mean)||!Number.isFinite(variance)||variance<0)throw Error('Numerical overflow.');
 return {n,mean,sd:Math.sqrt(variance),sem:Math.sqrt(variance/n)};
}
