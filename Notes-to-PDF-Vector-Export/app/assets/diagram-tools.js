// Conservative geometry candidates, no inferred equipment type or transfer function.
const dist=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y);
function ink(replay,bounds){
 const w=Number(replay.width),h=Number(replay.height);
 if(!(w>0&&h>0&&Number.isFinite(w)&&Number.isFinite(h)))throw Error('Invalid page size.');
 if(bounds!==undefined&&(!Array.isArray(bounds)||bounds.length!==4||bounds.some(v=>!Number.isFinite(v)||v<0||v>100)||bounds[0]>=bounds[2]||bounds[1]>=bounds[3]))throw Error('Invalid diagram bounds.');
 const out=[];let total=0;
 for(const item of replay.strokes||[]){
  if(item.geometry?.top_layer||/marker|highlight|eraser/i.test(JSON.stringify(item.geometry?.profile??'')))continue;
  const p=item.stroke?.points;if(!Array.isArray(p)||!p.length||p.length>20000||!p.every(q=>Number.isFinite(q.x)&&Number.isFinite(q.y)))continue;
  let l=Infinity,r=-Infinity,t=Infinity,b=-Infinity;
  for(const q of p){l=Math.min(l,q.x);r=Math.max(r,q.x);t=Math.min(t,q.y);b=Math.max(b,q.y);}
  // Keep whole strokes only. A clipped outline must never turn into a connector.
  if(bounds&&(l<w*bounds[0]/100||t<h*bounds[1]/100||r>w*bounds[2]/100||b>h*bounds[3]/100))continue;
  total+=p.length;if(total>100000||out.length>=500)throw Error('Select a smaller region.');
  out.push({p,l,r,t,b});
 }
 return {out,w,h,u:Math.max(1,Math.min(w,h)*.006)};
}
function rectangle(s,u){
 const {p,l,r,t,b}=s,side=Math.min(r-l,b-t);
 if(p.length<5||r-l<8*u||b-t<6*u||dist(p[0],p.at(-1))>Math.min(3*u,.35*side))return false;
 if(dist(p[0],p.at(-1))>2*u&&pathLength(p)<1.98*(r-l+b-t))return false;
 const corners=[{x:l,y:t},{x:r,y:t},{x:r,y:b},{x:l,y:b}];
 if(corners.some(c=>!p.some(q=>dist(c,q)<=Math.min(2*u,.17*side))))return false;
 // Every segment midpoint must remain close to the box edge: exclude diagonal zigzags.
 const edge=q=>Math.min(Math.abs(q.x-l),Math.abs(q.x-r),Math.abs(q.y-t),Math.abs(q.y-b))<=Math.min(1.7*u,.13*side);
 return p.every(edge)&&p.slice(1).every((q,i)=>edge({x:(q.x+p[i].x)/2,y:(q.y+p[i].y)/2}));
}
function pathLength(p){
 let d=0;
 for(let i=1;i<p.length;i++)d+=dist(p[i-1],p[i]);
 return d;
}
function segmentDistance(q,a,b){
 const dx=b.x-a.x,dy=b.y-a.y;
 const t=Math.max(0,Math.min(1,((q.x-a.x)*dx+(q.y-a.y)*dy)/(dx*dx+dy*dy||1)));
 return Math.hypot(q.x-a.x-t*dx,q.y-a.y-t*dy);
}
// Accept a round outline only together with two independent, crossing diagonals.
// Small +/- annotations, a lone loop and the letter O are not summing symbols.
function crossing(s,other,u){
 const {l,r,t,b,p}=s,rx=(r-l)/2,ry=(b-t)/2,c={x:l+rx,y:t+ry};
 if(p.length<8||Math.min(rx,ry)<3*u||Math.abs(rx-ry)>.22*Math.max(rx,ry)||dist(p[0],p.at(-1))>2*u)return;
 const norm=q=>Math.hypot((q.x-c.x)/rx,(q.y-c.y)/ry);
 if(p.some(q=>Math.abs(norm(q)-1)>.19)||Math.abs(pathLength(p)/(Math.PI*(rx+ry))-1)>.18)return;
 const arms=other.filter(k=>{
  if(k===s||k.l<l-u||k.r>r+u||k.t<t-u||k.b>b+u||k.r-k.l<.75*rx||k.b-k.t<.75*ry)return false;
  const a=k.p[0],z=k.p.at(-1);
  return norm(a)>.42&&norm(z)>.42&&(a.x-c.x)*(z.x-c.x)<0&&(a.y-c.y)*(z.y-c.y)<0
    &&segmentDistance(c,a,z)<.31*Math.min(rx,ry)&&pathLength(k.p)<1.55*dist(a,z)
    &&k.p.every(q=>segmentDistance(q,a,z)<.35*Math.min(rx,ry));
 });
 const sign=k=>Math.sign((k.p[0].x-k.p.at(-1).x)*(k.p[0].y-k.p.at(-1).y));
 if(arms.length===2&&sign(arms[0])*sign(arms[1])===-1)return arms;
}
// Bounded polyline simplification. Reject freehand text and non-orthogonal bends.
function route(s,u){
 const p=s.p;
 if(Math.max(s.r-s.l,s.b-s.t)<4*u)return;
 const path=[p[0]];
 function trace(i,j,depth){
  let k=-1,d=1.35*u;
  for(let n=i+1;n<j;n++){
   const error=segmentDistance(p[n],p[i],p[j]);
   if(error>d){k=n;d=error;}
  }
  if(k!==-1)return depth<4&&trace(i,k,depth+1)&&trace(k,j,depth+1);
  if(dist(p[i],p[j])<4*u||path.length>=6)return false;
  path.push(p[j]);return true;
 }
 if(!trace(0,p.length-1,0)||pathLength(p)>pathLength(path)*1.3+u)return;
 if(path.length>2){
  let last;
  for(let i=1;i<path.length;i++){
   const dx=Math.abs(path[i].x-path[i-1].x),dy=Math.abs(path[i].y-path[i-1].y);
   if(Math.min(dx,dy)>.24*Math.max(dx,dy)||last===(dx>dy))return;
   last=dx>dy;
  }
 }
 return path;
}
function anchor(q,boxes,u){
 const near=boxes.filter(b=>{
  if(b.cross)return Math.hypot(q.x-(b.l+b.r)/2,q.y-(b.t+b.b)/2)<=Math.max(b.r-b.l,b.b-b.t)/2+2.7*u;
  const dx=Math.max(b.l-q.x,0,q.x-b.r),dy=Math.max(b.t-q.y,0,q.y-b.b);
  return Math.hypot(dx,dy)<=2.7*u&&Math.min(Math.abs(q.x-b.l),Math.abs(q.x-b.r),Math.abs(q.y-b.t),Math.abs(q.y-b.b))<=2.7*u;
 });
 return near.length===1?boxes.indexOf(near[0]):near.length?-2:-1;
}
function cutsBlock(a,b,box,u){
 if(box.cross){
  const c={x:(box.l+box.r)/2,y:(box.t+box.b)/2};
  return segmentDistance(c,a,b)<Math.min(box.r-box.l,box.b-box.t)/2-u;
 }
 // Clip the segment against a slightly inset rectangle.
 let lo=0,hi=1;
 for(const [x,dx,l,r] of [[a.x,b.x-a.x,box.l+u,box.r-u],[a.y,b.y-a.y,box.t+u,box.b-u]]){
  if(dx===0){if(x<l||x>r)return false;continue;}
  const t=(l-x)/dx,z=(r-x)/dx;
  lo=Math.max(lo,Math.min(t,z));hi=Math.min(hi,Math.max(t,z));
 }
 return lo<hi;
}
// Pair free ends only when the choice is unique in both directions. Never turn
// two crossing lines into a joint. A branch may terminate on an output stroke
// whose other end has no destination; keep the bend at the point of contact.
function connectors(other,boxes,u){
 const ends=[],routes=[];
 for(const s of other){
  const p=route(s,u);if(!p)continue;
  const r={s,p};
  r.ends=[p[0],p.at(-1)].map((q,i)=>{
   const a=p[i?p.length-2:1],d=dist(q,a);
   return {r,i,q,a,dx:(q.x-a.x)/d,dy:(q.y-a.y)/d,box:anchor(q,boxes,u),joins:[]};
  });
  routes.push(r);
  ends.push(...r.ends.filter(e=>e.box===-1));
 }
 const match=(a,b,q)=>{
  a.joins.push({end:b,q});b.joins.push({end:a,q});
 };
 for(let i=0;i<ends.length;i++)for(let j=i+1;j<ends.length;j++){
  const a=ends[i],b=ends[j];if(a.r===b.r)continue;
  const cosine=a.dx*b.dx+a.dy*b.dy;
  if(Math.abs(cosine)>.32&&cosine>-.94)continue;
  if(dist(a.q,b.q)<=2.9*u)match(a,b,{x:(a.q.x+b.q.x)/2,y:(a.q.y+b.q.y)/2});
  else if(Math.abs(cosine)<=.2){
   for(const [trunk,branch] of [[a,b],[b,a]]){
    if(trunk.r.p.length!==2||trunk.r.ends[1-trunk.i].box<0)continue;
    const d=(branch.q.x-trunk.a.x)*trunk.dx+(branch.q.y-trunk.a.y)*trunk.dy;
    const point={x:trunk.a.x+d*trunk.dx,y:trunk.a.y+d*trunk.dy};
    if(d>=4*u&&d<dist(trunk.a,trunk.q)&&dist(branch.q,point)<=1.25*u)match(trunk,branch,point);
   }
  }
 }
 const results=[];
 for(const r of routes)for(const start of r.ends){
  if(start.box<0)continue;
  let e=start;const parts=[],points=[start.q];
  while(parts.length<8&&!parts.includes(e.r.s)){
   parts.push(e.r.s);
   const inner=e.r.p.slice(1,-1);
   points.push(...(e.i?inner.reverse():inner));
   const last=e.r.ends[1-e.i];
   if(last.box>=0){
    // Visit each unique chain once, regardless of original pen direction.
    if(last.box<=start.box)break;
    points.push(last.q);
    const bends=points.filter((q,i)=>!i||i===points.length-1||segmentDistance(q,points[i-1],points[i+1])>1.5*u);
    if(bends.slice(1).some((q,i)=>boxes.some((box,k)=>{
     if(i===0&&k===start.box||i===bends.length-2&&k===last.box)return false;
     return cutsBlock(bends[i],q,box,u);
    })))break;
    results.push({parts,path:bends,source:start.box,target:last.box});break;
   }
   if(last.joins.length!==1||last.joins[0].end.joins.length!==1)break;
   points.push(last.joins[0].q);e=last.joins[0].end;
  }
 }
 return results;
}
function arrowArms(tip,tail,other,u){
 const length=dist(tip,tail),ux=(tip.x-tail.x)/length,uy=(tip.y-tail.y)/length,arms=[];
 for(const h of other){
  if(h.p.length<2||Math.max(h.r-h.l,h.b-h.t)>Math.min(14*u,length*.8))continue;
  if(!h.p.some(q=>dist(q,tip)<=u*2))continue;
  for(const q of [h.p[0],h.p.at(-1)]){
   const dx=tip.x-q.x,dy=tip.y-q.y,back=dx*ux+dy*uy,side=-dx*uy+dy*ux;
   if(back>=.8*u&&back<=length*.45&&Math.abs(side)>=u&&Math.abs(side)<=length*.35)arms.push({side,h});
  }
 }
 return arms.length===2&&arms[0].side*arms[1].side<0?arms.map(a=>a.h):[];
}
export function diagramGraph(replay,options={}){
 const {out,u}=ink(replay,options.bounds),boxes=out.filter(s=>rectangle(s,u));
 const used=new Set(boxes);
 for(const s of out){
  if(used.has(s))continue;
  const arms=crossing(s,out,u);
  if(!arms||arms.some(h=>used.has(h)))continue;
  s.cross=true;boxes.push(s);used.add(s);arms.forEach(h=>used.add(h));
 }
 if(boxes.length<2||boxes.length>50||boxes.every(b=>b.cross))throw Error('Use 2–50 separated rectangular blocks or crossed circles, including at least one block.');
 for(let i=0;i<boxes.length;i++)for(let j=i+1;j<boxes.length;j++){
  const a=boxes[i],b=boxes[j];if(Math.min(a.r,b.r)>Math.max(a.l,b.l)&&Math.min(a.b,b.b)>Math.max(a.t,b.t))throw Error('Overlapping blocks are ambiguous.');
 }
 const other=out.filter(s=>!used.has(s)),edges=[];
 for(const {source,target,parts,path} of connectors(other,boxes,u)){
  const remaining=other.filter(s=>!parts.includes(s));
  const first=arrowArms(path[0],path[1],remaining,u),last=arrowArms(path.at(-1),path.at(-2),remaining,u);
  if(first.length&&last.length)continue;
  const edge=first.length?{source:target,target:source}:{source,target};
  if(!first.length&&!last.length){
   if(options.undirected!==true)continue;
   edge.undirected=true;
  }
  if(edges.some(e=>e.source===edge.source&&e.target===edge.target||(e.undirected||edge.undirected)&&e.source===edge.target&&e.target===edge.source))continue;
  if(path.length>2)edge.points=first.length?path.slice(1,-1).reverse():path.slice(1,-1);
  edges.push(edge);[...parts,...first,...last].forEach(h=>used.add(h));
 }
 if(!edges.length)throw Error('No unambiguous connectors. Check the region and whether lines without arrows are allowed.');
 return {nodes:boxes.map((b,i)=>({id:i,x:b.l,y:b.t,width:b.r-b.l,height:b.b-b.t,...(b.cross?{shape:'crossed-circle',label:'×'}:{label:'Block '+(i+1)})})),edges,unassigned:out.length-used.size};
}
export function exportDrawio(replay,options={}){
 const g=diagramGraph(replay,options),n=g.nodes;
 const root=['<mxCell id="0"/>','<mxCell id="1" parent="0"/>'];
 for(const b of n){
  const style=b.shape==='crossed-circle'?'ellipse;perimeter=ellipsePerimeter;fontSize='+Math.round(.85*b.height)+';':'rounded=0;';
  root.push('<mxCell id="n'+b.id+'" value="'+b.label+'" style="'+style+'whiteSpace=wrap;html=0;" vertex="1" parent="1"><mxGeometry x="'+b.x+'" y="'+b.y+'" width="'+b.width+'" height="'+b.height+'" as="geometry"/></mxCell>');
 }
 for(const [i,e] of g.edges.entries()){
  const bends=e.points?'<Array as="points">'+e.points.map(q=>'<mxPoint x="'+q.x+'" y="'+q.y+'"/>').join('')+'</Array>':'';
  const arrow=e.undirected?'startArrow=none;endArrow=none;':'endArrow=block;';
  root.push('<mxCell id="e'+i+'" style="'+arrow+'html=0;" edge="1" parent="1" source="n'+e.source+'" target="n'+e.target+'"><mxGeometry relative="1" as="geometry">'+bends+'</mxGeometry></mxCell>');
 }
 const circles=n.filter(b=>b.shape==='crossed-circle').length,plain=g.edges.filter(e=>e.undirected).length;
 return {content:'<mxfile><diagram name="Candidate"><mxGraphModel><root>'+root.join('')+'</root></mxGraphModel></diagram></mxfile>',summary:(n.length-circles)+' blocks, '+circles+' crossed circles, '+(g.edges.length-plain)+' arrows, '+plain+' undirected lines, '+g.unassigned+' unassigned strokes. Check the connections and add signs, names and transfer functions.'};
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
