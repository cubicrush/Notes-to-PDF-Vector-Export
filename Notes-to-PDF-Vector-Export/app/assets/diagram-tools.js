// Conservative geometry candidates, no inferred equipment type or transfer function.
const dist=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y);
function ink(replay){
 const w=Number(replay.width),h=Number(replay.height);
 if(!(w>0&&h>0&&Number.isFinite(w)&&Number.isFinite(h)))throw Error('Invalid page size.');
 const out=[];let total=0;
 for(const item of replay.strokes||[]){
  if(item.geometry?.top_layer||/marker|highlight|eraser/i.test(JSON.stringify(item.geometry?.profile??'')))continue;
  const p=item.stroke?.points;if(!Array.isArray(p)||!p.length||p.length>20000||!p.every(q=>Number.isFinite(q.x)&&Number.isFinite(q.y)))continue;
  total+=p.length;if(total>100000||out.length>=500)throw Error('Select a smaller page.');
  let l=Infinity,r=-Infinity,t=Infinity,b=-Infinity;
  for(const q of p){l=Math.min(l,q.x);r=Math.max(r,q.x);t=Math.min(t,q.y);b=Math.max(b,q.y);}
  out.push({p,l,r,t,b});
 }
 return {out,w,h,u:Math.max(1,Math.min(w,h)*.006)};
}
function rectangle(s,u){
 const {p,l,r,t,b}=s;if(p.length<5||r-l<8*u||b-t<6*u||dist(p[0],p.at(-1))>2*u)return false;
 const corners=[{x:l,y:t},{x:r,y:t},{x:r,y:b},{x:l,y:b}];
 if(corners.some(c=>!p.some(q=>dist(c,q)<=2*u)))return false;
 // Every segment midpoint must remain close to the box edge: exclude diagonal zigzags.
 const edge=q=>Math.min(Math.abs(q.x-l),Math.abs(q.x-r),Math.abs(q.y-t),Math.abs(q.y-b))<=1.7*u;
 return p.every(edge)&&p.slice(1).every((q,i)=>edge({x:(q.x+p[i].x)/2,y:(q.y+p[i].y)/2}));
}
function straight(s,u){
 const a=s.p[0],b=s.p.at(-1),d=dist(a,b);if(d<5*u)return false;
 return s.p.every(q=>Math.abs((b.x-a.x)*(q.y-a.y)-(b.y-a.y)*(q.x-a.x))/d<=u);
}
function nearBox(q,b,u){
 if(q.x<b.l-u*4||q.x>b.r+u*4||q.y<b.t-u*4||q.y>b.b+u*4)return false;
 return Math.min(Math.abs(q.x-b.l),Math.abs(q.x-b.r),Math.abs(q.y-b.t),Math.abs(q.y-b.b))<=u*4;
}
function arrowTip(s,other,u){
 const a=s.p[0],b=s.p.at(-1),length=dist(a,b);
 const candidates=[];
 for(const [tip,tail] of [[a,b],[b,a]]){
  const ux=(tip.x-tail.x)/length,uy=(tip.y-tail.y)/length,arms=[];
  for(const h of other){
   if(h===s||h.p.length<2)continue;
   const p=h.p,near=p.findIndex(q=>dist(q,tip)<=u*2);
   if(near<0)continue;
   for(const q of [p[0],p.at(-1)]){
    const dx=tip.x-q.x,dy=tip.y-q.y,back=dx*ux+dy*uy,side=-dx*uy+dy*ux;
    if(back>=u&&back<=length*.4&&Math.abs(side)>=u&&Math.abs(side)<=length*.35)arms.push({side,h});
   }
  }
  if(arms.filter(x=>x.side>0).length===1&&arms.filter(x=>x.side<0).length===1)candidates.push({tip,tail,heads:arms.map(a=>a.h)});
 }
 return candidates.length===1?candidates[0]:null;
}
export function diagramGraph(replay){
 const {out,u}=ink(replay),boxes=out.filter(s=>rectangle(s,u));
 if(boxes.length<2||boxes.length>50)throw Error('Use 2–50 separated, closed rectangular blocks.');
 for(let i=0;i<boxes.length;i++)for(let j=i+1;j<boxes.length;j++){
  const a=boxes[i],b=boxes[j];if(Math.min(a.r,b.r)>Math.max(a.l,b.l)&&Math.min(a.b,b.b)>Math.max(a.t,b.t))throw Error('Overlapping blocks are ambiguous.');
 }
 const other=out.filter(s=>!boxes.includes(s)),edges=[],used=new Set();
 for(const s of other){
  if(!straight(s,u))continue;
  const dir=arrowTip(s,other,u);if(!dir)continue;
  const source=boxes.map((b,i)=>nearBox(dir.tail,b,u)?i:-1).filter(i=>i>=0),target=boxes.map((b,i)=>nearBox(dir.tip,b,u)?i:-1).filter(i=>i>=0);
  if(source.length!==1||target.length!==1||source[0]===target[0])continue;
  if(edges.some(e=>e.source===source[0]&&e.target===target[0]))continue;
  edges.push({source:source[0],target:target[0]});used.add(s);dir.heads.forEach(h=>used.add(h));
 }
 if(!edges.length)throw Error('No unambiguous straight arrow between rectangular blocks.');
 return {nodes:boxes.map((b,i)=>({id:i,x:b.l,y:b.t,width:b.r-b.l,height:b.b-b.t,label:'Block '+(i+1)})),edges,unassigned:other.length-used.size};
}
export function exportDrawio(replay){
 const g=diagramGraph(replay),n=g.nodes;
 const root=['<mxCell id="0"/>','<mxCell id="1" parent="0"/>'];
 for(const b of n)root.push('<mxCell id="n'+b.id+'" value="'+b.label+'" style="rounded=0;whiteSpace=wrap;html=0;" vertex="1" parent="1"><mxGeometry x="'+b.x+'" y="'+b.y+'" width="'+b.width+'" height="'+b.height+'" as="geometry"/></mxCell>');
 for(const [i,e] of g.edges.entries())root.push('<mxCell id="e'+i+'" style="endArrow=block;html=0;" edge="1" parent="1" source="n'+e.source+'" target="n'+e.target+'"><mxGeometry relative="1" as="geometry"/></mxCell>');
 return {content:'<mxfile><diagram name="Candidate"><mxGraphModel><root>'+root.join('')+'</root></mxGraphModel></diagram></mxfile>',summary:n.length+' rectangular blocks, '+g.edges.length+' directed edges, '+g.unassigned+' unassigned strokes. Editable Draw.io geometry only; names and engineering semantics require manual review.'};
}
// Group by bounding-box proximity, then label only unmistakable rectangular
// and arrow-containing clusters. All remaining ink stays unclassified.
export function suggestRegions(replay){
 const {out,w,h,u}=ink(replay);if(!out.length)throw Error('No ink.');
 const parents=out.map((_,i)=>i),find=i=>{while(parents[i]!==i){parents[i]=parents[parents[i]];i=parents[i];}return i;};
 const gap=(a,b)=>Math.hypot(Math.max(0,a.l-b.r,b.l-a.r),Math.max(0,a.t-b.b,b.t-a.b));
 for(let i=0;i<out.length;i++)for(let j=i+1;j<out.length;j++)if(gap(out[i],out[j])<=u*5)parents[find(j)]=find(i);
 const groups=new Map();
 out.forEach((s,i)=>{const k=find(i);if(!groups.has(k))groups.set(k,[]);groups.get(k).push(s);});
 const regions=[];
 for(const g of groups.values()){
  const l=Math.min(...g.map(s=>s.l)),r=Math.max(...g.map(s=>s.r)),t=Math.min(...g.map(s=>s.t)),b=Math.max(...g.map(s=>s.b));
  let kind='unclassified';
  if(g.filter(s=>rectangle(s,u)).length>=2){try{diagramGraph({width:w,height:h,strokes:g.map(s=>({stroke:{points:s.p}}))});kind='block-diagram-candidate';}catch{}}
  else if(g.some(s=>rectangle(s,u)))kind='rectangular-object-candidate';
  regions.push({kind,strokes:g.length,bounds:[l/w*100,t/h*100,r/w*100,b/h*100].map(v=>Math.max(0,Math.min(100,Math.round(v*100)/100)))});
 }
 regions.sort((a,b)=>a.bounds[1]-b.bounds[1]||a.bounds[0]-b.bounds[0]);
 return {content:JSON.stringify({regions},null,2),summary:regions.length+' spatial ink clusters; only conservative rectangular/diagram candidates labeled. Not general scientific object classification.'};
}
