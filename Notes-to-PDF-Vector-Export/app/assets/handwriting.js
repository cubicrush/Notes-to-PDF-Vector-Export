// Experimental line segmentation for left-to-right handwritten notes.
export function inkLines(replay) {
 const W=Number(replay.width), H=Number(replay.height);
 if(!(W>0&&H>0))return [];
 const all=[];
 for(const item of replay.strokes||[]){
  const s=item.stroke, profile=JSON.stringify(item.geometry?.profile??'');
  if(!s||item.geometry?.top_layer||/marker|highlight|eraser/i.test(profile)||!Array.isArray(s.points))continue;
  const pts=s.points.filter(p=>Number.isFinite(p.x)&&Number.isFinite(p.y));
  if(!pts.length||pts.length>20000)continue;
  let x0=Infinity,y0=Infinity,x1=-Infinity,y1=-Infinity;
  for(const p of pts){x0=Math.min(x0,p.x);x1=Math.max(x1,p.x);y0=Math.min(y0,p.y);y1=Math.max(y1,p.y);}
  if(x0<0||y0<0||x1>W||y1>H)continue;
  const ts=s.timestamps;
  const times=item.milliseconds&&pts.length===s.points.length&&Array.isArray(ts)&&ts.length===pts.length&&ts.every((t,i)=>Number.isFinite(t)&&(!i||t>=ts[i-1]))?ts.map(t=>t-ts[0]):null;
  all.push({x0,y0,x1,y1,cy:(y0+y1)/2,pts,times,order:all.length});
 }
 const heights=all.map(s=>s.y1-s.y0).filter(h=>h>W*.003&&h<W*.09).sort((a,b)=>a-b);
 if(!heights.length)return [];
 const typical=heights[Math.floor(heights.length/2)];
 const rows=[];
 // Seed rows with normal-sized strokes; attach accents and dots afterwards.
 const candidates=all.filter(s=>s.y1-s.y0<=3.5*typical&&s.x1-s.x0<=Math.min(W*.85,25*typical));
 candidates.sort((a,b)=>((b.y1-b.y0)>=typical*.45)-((a.y1-a.y0)>=typical*.45)||a.cy-b.cy);
 for(const s of candidates){
  let best=null, dist=Infinity;
  for(const r of rows){const d=Math.abs(s.cy-r.cy);if(d<=typical*(s.y1-s.y0<typical*.45?1.35:.85)&&d<dist){
    const near=r.strokes.some(t=>s.x0<=t.x1+typical*1.5&&s.x1>=t.x0-typical*1.5);
    if(s.y1-s.y0>=typical*.45||near){best=r;dist=d;}
   }}
  if(!best){if(s.y1-s.y0<typical*.2)continue;best={cy:s.cy,n:0,strokes:[]};rows.push(best);}
  if(s.y1-s.y0>=typical*.45){best.cy=(best.cy*best.n+s.cy)/(best.n+1);best.n++;}
  best.strokes.push(s);
 }
 const out=[];
 for(const r of rows.sort((a,b)=>a.cy-b.cy)){
  const sorted=r.strokes.sort((a,b)=>a.x0-b.x0);
  let group=[],right=-Infinity;
  const flush=()=>{
   if(!group.length)return;
   const box={x0:Math.min(...group.map(s=>s.x0)),y0:Math.min(...group.map(s=>s.y0)),x1:Math.max(...group.map(s=>s.x1)),y1:Math.max(...group.map(s=>s.y1))};
   // Don't feed isolated diagram fragments or enormous arrays to the recognizer.
   if(box.x1-box.x0>=typical*.7&&group.length<=1000&&group.reduce((n,s)=>n+s.pts.length,0)<=20000){
    let cursor=0;
    const strokes=group.sort((a,b)=>a.order-b.order).map(s=>{
     const pts=s.pts.map((p,i)=>s.times?[p.x-box.x0,p.y-box.y0,Math.round(cursor+s.times[i])]:[p.x-box.x0,p.y-box.y0]);
     cursor+=(s.times?s.times.at(-1):s.pts.length*16)+150;
     return pts;
    });
    out.push({...box,strokes});
   }
   group=[];right=-Infinity;
  };
  for(const s of sorted){if(s.x0-right>typical*5)flush();group.push(s);right=Math.max(right,s.x1);}
  flush();
 }
 return out;
}

export async function recognizePage(replay, recognize) {
 const lines=inkLines(replay), results=[];
 let failed=0;
 for(const line of lines){
  try{
   const value=await recognize(line.strokes,Math.max(1,line.x1-line.x0),Math.max(1,line.y1-line.y0));
   if(typeof value==='string'&&value.trim())results.push({...line,strokes:undefined,text:value.trim()});
   else failed++;
  }catch{failed++;}
 }
 return {lines:results,failed};
}
