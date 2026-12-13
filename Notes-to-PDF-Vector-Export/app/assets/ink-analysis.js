// Conservative offline geometry tools. Intended for isolated source pages
// containing only the drawing to analyze, not general scientific OCR.
const distance=(a,b)=>Math.hypot(a.x-b.x,a.y-b.y);
const cross=(a,b,c)=>(b.x-a.x)*(c.y-a.y)-(b.y-a.y)*(c.x-a.x);
const finite=p=>Number.isFinite(p?.x)&&Number.isFinite(p?.y);
function strokes(replay,{allowDots=false}={}){
 const out=[];
 for(const item of replay.strokes||[]){
  if(item.geometry?.top_layer||/marker|highlight|eraser/i.test(item.geometry?.profile||''))continue;
  const points=item.stroke?.points;
  if(!Array.isArray(points)||!points.every(finite)||points.length<(allowDots?1:2))continue;
  if(points.length>20000)throw Error('Stroke is too large.');
  out.push(points);
 }
 if(out.length>300||out.reduce((s,p)=>s+p.length,0)>60000)throw Error('Use an isolated, smaller drawing.');
 return out;
}
function straight(points,tol){
 const a=points[0],b=points.at(-1),length=distance(a,b);
 if(length<tol*3)return false;
 return points.every(p=>Math.abs(cross(a,b,p))/length<=tol);
}
function simplify(points,tol){
 if(points.length<3)return points;
 // iterative Douglas–Peucker; closed rings retain their intermediate corners
 const keep=new Set([0,points.length-1]),stack=[[0,points.length-1]];
 while(stack.length){
  const [a,b]=stack.pop(),p=points[a],q=points[b],len=distance(p,q);let max=0,k=-1;
  for(let i=a+1;i<b;i++){
   const d=len?Math.abs(cross(p,q,points[i]))/len:distance(p,points[i]);
   if(d>max){max=d;k=i;}
  }
  if(k>=0&&max>tol){keep.add(k);stack.push([a,k],[k,b]);}
 }
 return [...keep].sort((a,b)=>a-b).map(i=>points[i]);
}
export function digitizePlot(replay,calibration){
 const {xmin,xmax,ymin,ymax}=calibration;
 if(![xmin,xmax,ymin,ymax].every(Number.isFinite)||xmax===xmin||ymax===ymin)throw Error('Provide valid distinct axis limits.');
 const {xlog=false,ylog=false,manual,scatter=false}=calibration;
 if((xlog&&(xmin<=0||xmax<=0))||(ylog&&(ymin<=0||ymax<=0)))throw Error('Logarithmic limits must be positive.');
 if(!(replay.width>0&&replay.height>0))throw Error('Invalid source page dimensions.');
 const all=strokes(replay,{allowDots:scatter}),unit=Math.max(1,Math.min(replay.width,replay.height)*.006);
 const horizontal=[],vertical=[];
 for(const [i,p] of all.entries()){
  if(!straight(p,unit*2))continue;
  const a=p[0],b=p.at(-1);
  if(Math.abs(a.y-b.y)<=unit*2&&Math.abs(a.x-b.x)>unit*15)horizontal.push({i,a:a.x<b.x?a:b,b:a.x<b.x?b:a});
  if(Math.abs(a.x-b.x)<=unit*2&&Math.abs(a.y-b.y)>unit*15)vertical.push({i,a:a.y>b.y?a:b,b:a.y>b.y?b:a});
 }
 const candidates=[];
 for(const x of horizontal)for(const y of vertical)if(x.i!==y.i&&distance(x.a,y.a)<unit*4)
  candidates.push({x,y,area:distance(x.a,x.b)*distance(y.a,y.b)});
 candidates.sort((a,b)=>b.area-a.area);
 let ox,oy,right,top,axisIds=new Set();
 if(manual){
  if(!Array.isArray(manual)||manual.length!==4||!manual.every(n=>Number.isFinite(n)&&n>=0&&n<=100))throw Error('Manual axes require four page percentages from 0 to 100.');
  [ox,oy,right,top]=manual.map((n,i)=>n/100*(i%2===0?replay.width:replay.height));
  if(!(right>ox&&oy>top))throw Error('Manual axes must extend right and up.');
  for(const a of horizontal)if(Math.abs(a.a.y-oy)<=unit*3&&Math.abs(a.b.y-oy)<=unit*3&&a.a.x<=ox+unit*4&&a.b.x>=right-unit*4)axisIds.add(a.i);
  for(const a of vertical)if(Math.abs(a.a.x-ox)<=unit*3&&Math.abs(a.b.x-ox)<=unit*3&&a.a.y>=oy-unit*4&&a.b.y<=top+unit*4)axisIds.add(a.i);
 }else{
  if(!candidates.length)throw Error('No matching lower-left horizontal/vertical axis pair found.');
  if(candidates.length>1&&candidates[1].area>candidates[0].area*.8)throw Error('Ambiguous axis pair. Use an isolated chart or manual calibration.');
  const {x,y}=candidates[0];ox=(x.a.x+y.a.x)/2;oy=(x.a.y+y.a.y)/2;right=x.b.x;top=y.b.y;axisIds=new Set([x.i,y.i]);
 }
 const dx=right-ox,dy=oy-top;
 if(!(dx>unit*5&&dy>unit*5))throw Error('Invalid axis geometry.');
 const value=(t,min,max,log)=>log?Math.exp(Math.log(min)+t*(Math.log(max)-Math.log(min))):min+t*(max-min);
 const curves=[];
 for(const [i,p] of all.entries()){
  if(axisIds.has(i))continue;
  if(!p.every(q=>q.x>=ox-unit&&q.x<=right+unit&&q.y<=oy+unit&&q.y>=top-unit))continue;
  if(scatter){
   const sx=Math.max(...p.map(q=>q.x))-Math.min(...p.map(q=>q.x)),sy=Math.max(...p.map(q=>q.y))-Math.min(...p.map(q=>q.y));
   if(Math.hypot(sx,sy)>unit*4)continue; // only isolated small dots, not lines
   const center={x:p.reduce((s,q)=>s+q.x,0)/p.length,y:p.reduce((s,q)=>s+q.y,0)/p.length};
   // Discard tick marks near the chart boundary, where they are ambiguous.
   if(center.x<=ox+unit*2||center.x>=right-unit*2||center.y<=top+unit*2||center.y>=oy-unit*2)continue;
   const point={x:value((center.x-ox)/dx,xmin,xmax,xlog),y:value((oy-center.y)/dy,ymin,ymax,ylog)};
   if(!finite(point))throw Error('Axis conversion produced non-finite values.');
   curves.push([point]);continue;
  }
  if(p.length<2)continue;
  const span=Math.max(...p.map(q=>q.x))-Math.min(...p.map(q=>q.x));
  if(span<dx*.08)continue; // skip small ticks and labels; not full recognition
  const curve=p.map(q=>({x:value((q.x-ox)/dx,xmin,xmax,xlog),y:value((oy-q.y)/dy,ymin,ymax,ylog)}));
  if(!curve.every(finite))throw Error('Axis conversion produced non-finite values.');
  curves.push(curve);
 }
 if(!curves.length)throw Error(scatter?'No isolated candidate points within the axes.':'No candidate curve within the axes.');
 const csv=[scatter?'point,x,y':'stroke,x,y',...curves.flatMap((p,i)=>p.map(q=>[i+1,Number(q.x.toPrecision(10)),Number(q.y.toPrecision(10))].join(',')))].join('\n')+'\n';
 return {content:csv,summary:curves.length+(scatter?' candidate point(s), ':' candidate curve stroke(s), ')+curves.reduce((n,p)=>n+p.length,0)+' samples. '+(xlog||ylog?'Logarithmic':'Linear')+' axis calibration; verify against the original plot.'};
}
export function skeletalMol(replay,{multipleBonds=false}={}){
 const all=strokes(replay),unit=Math.max(1,Math.min(replay.width,replay.height)*.008);
 const nodes=[],edges=[],seen=new Set(),segments=[];
 const node=p=>{
  const hits=nodes.map((q,i)=>({i,d:distance(p,q)})).filter(q=>q.d<=unit*1.7);
  if(hits.length>1)throw Error('Ambiguous atom junction.');
  if(hits.length)return hits[0].i;
  nodes.push({...p});return nodes.length-1;
 };
 for(const p of all){
  const simple=simplify(p,unit*.7);
  if(simple.length<2||simple.length>24)throw Error('Drawing is not a simple skeletal line structure.');
  for(let i=1;i<simple.length;i++){
   const a=simple[i-1],b=simple[i],len=distance(a,b);
   if(len<unit*2)throw Error('Short or ambiguous bond.');
   segments.push({a,b,len,standalone:simple.length===2,order:1,secondary:false});
  }
 }
 // Optional multiple-bond heuristic: a separate straight, slightly shorter
 // parallel line must closely overlap exactly one primary segment. Reject
 // ambiguous assignments and connected secondary strokes.
 if(multipleBonds){
  const ranked=[...segments].sort((a,b)=>b.len-a.len);
  for(const s of ranked){
   if(s.secondary||!s.standalone)continue;
   const matches=[];
   for(const p of ranked){
    if(p===s||p.secondary||p.len<s.len*1.04||s.len<p.len*.55)continue;
    const ux=(p.b.x-p.a.x)/p.len,uy=(p.b.y-p.a.y)/p.len;
    const project=q=>({t:(q.x-p.a.x)*ux+(q.y-p.a.y)*uy,d:-(q.x-p.a.x)*uy+(q.y-p.a.y)*ux});
    const v=project(s.a),w=project(s.b),lo=Math.min(v.t,w.t),hi=Math.max(v.t,w.t),gap=(Math.abs(v.d)+Math.abs(w.d))/2;
    if(v.d*w.d<=0||Math.abs(v.d-w.d)>Math.max(unit*.6,s.len*.08))continue;
    if(gap<unit*1.8||gap>p.len*.22||lo< -p.len*.05||hi>p.len*1.05)continue;
    if(lo>p.len*.27||hi<p.len*.73)continue;
    // A stroke terminating at another skeletal vertex is not a bond decoration.
    const connected=segments.some(q=>q!==s&&q!==p&&[q.a,q.b].some(t=>distance(t,s.a)<=unit*1.7||distance(t,s.b)<=unit*1.7));
    if(!connected)matches.push(p);
   }
   if(matches.length>1)throw Error('Ambiguous parallel bond assignment.');
   if(matches.length===1){
    const p=matches[0];if(p.order>=3)throw Error('Too many parallel bond strokes.');
    p.order++;s.secondary=true;
   }
  }
 }
 for(const s of segments){
  if(s.secondary)continue;
  const a=node(s.a),b=node(s.b);
  if(a===b)throw Error('Collapsed bond.');
  const key=[a,b].sort((a,b)=>a-b).join(':');
  if(seen.has(key))throw Error('Repeated or ambiguous bond.');
  seen.add(key);edges.push([a,b,s.order]);
 }
 if(nodes.length<2||nodes.length>100||edges.length>120)throw Error('Use one small skeletal molecule.');
 // Refuse crossings: they are ambiguous without atom/bond recognition.
 for(let i=0;i<edges.length;i++)for(let j=i+1;j<edges.length;j++){
  const [a,b]=edges[i],[c,d]=edges[j];
  if(new Set([a,b,c,d]).size<4)continue;
  if(cross(nodes[a],nodes[b],nodes[c])*cross(nodes[a],nodes[b],nodes[d])<0 &&
     cross(nodes[c],nodes[d],nodes[a])*cross(nodes[c],nodes[d],nodes[b])<0)throw Error('Crossing bonds are ambiguous.');
 }
 const adjacent=nodes.map(()=>[]),valence=nodes.map(()=>0);
 for(const [a,b,order] of edges){adjacent[a].push(b);adjacent[b].push(a);valence[a]+=order;valence[b]+=order;}
 if(valence.some(n=>n>4))throw Error('Invalid carbon valence.');
 const visited=new Set([0]),queue=[0];for(let i=0;i<queue.length;i++)for(const n of adjacent[queue[i]])if(!visited.has(n)){visited.add(n);queue.push(n);}
 if(visited.size!==nodes.length)throw Error('Disconnected drawing; labels or multiple bonds are not supported.');
 const lengths=edges.map(([a,b])=>distance(nodes[a],nodes[b])).sort((a,b)=>a-b),scale=1.5/lengths[Math.floor(lengths.length/2)];
 const fixed=n=>n.toFixed(4).padStart(10),int=n=>String(n).padStart(3);
 const lines=['Experimental skeletal candidate','Notes to PDF','',int(nodes.length)+int(edges.length)+'  0  0  0  0            999 V2000'];
 for(const p of nodes)lines.push(fixed((p.x-nodes[0].x)*scale)+fixed((nodes[0].y-p.y)*scale)+fixed(0)+' C   0  0  0  0  0  0  0  0  0  0  0  0');
 for(const [a,b,order] of edges)lines.push(int(a+1)+int(b+1)+int(order)+'  0  0  0  0');
 lines.push('M  END','');
 const counts=[1,2,3].map(order=>edges.filter(e=>e[2]===order).length);
 const summary=multipleBonds?counts[0]+' single, '+counts[1]+' double, '+counts[2]+' triple bonds':edges.length+' single bonds';
 return {nodes:nodes.map((p,i)=>({...p,degree:adjacent[i].length})),medianBondLength:1.5/scale,content:lines.join('\n'),summary:nodes.length+' candidate carbon atoms, '+summary+'. Assumes an unlabeled carbon skeleton; NOT chemical OCR. Check every bond before use.'};
}

// Relabel only a MOL candidate generated by this app. No atom-label OCR.
// Neutral, conventional valences only: charges and stereochemistry are not inferred.
const valences=Object.freeze({C:[4],N:[3],O:[2],S:[2,4,6],P:[3,5],B:[3],F:[1],Cl:[1],Br:[1],I:[1]});
export function relabelMol(content,spec){
 if(typeof content!=='string'||content.length>100000||typeof spec!=='string'||spec.length>2000)throw Error('Invalid candidate or label list.');
 const lines=content.split(/\r?\n/);
 if(lines[0]!=='Experimental skeletal candidate'||!lines[3]?.endsWith('V2000'))throw Error('Expected an app-generated MOL candidate.');
 const n=Number(lines[3].slice(0,3)),m=Number(lines[3].slice(3,6));
 if(!Number.isInteger(n)||n<2||n>100||!Number.isInteger(m)||m<1||m>120||lines[4+n+m]!=='M  END')throw Error('Invalid MOL counts.');
 const symbols=[],orders=new Array(n).fill(0);
 for(let i=0;i<n;i++){
  const line=lines[4+i],symbol=line?.slice(31,34).trim();
  if(!Object.hasOwn(valences,symbol)||line.length<34||![0,10,20].every(k=>Number.isFinite(Number(line.slice(k,k+10)))))throw Error('Invalid atom record.');
  symbols.push(symbol);
 }
 for(let i=0;i<m;i++){
  const line=lines[4+n+i],a=Number(line.slice(0,3))-1,b=Number(line.slice(3,6))-1,order=Number(line.slice(6,9));
  if(![a,b,order].every(Number.isInteger)||a<0||b<0||a>=n||b>=n||a===b||order<1||order>3)throw Error('Invalid bond record.');
  orders[a]+=order;orders[b]+=order;
 }
 const assigned=new Set();
 for(const part of spec.split(/[,;\n]/)){
  if(!part.trim())continue;
  const match=part.match(/^\s*(\d+)\s*:\s*([A-Za-z]{1,2})\s*$/);
  if(!match)throw Error('Use atom number: element, for example 2: O, 4: N.');
  const i=Number(match[1])-1,symbol=match[2][0].toUpperCase()+match[2].slice(1).toLowerCase();
  if(!Number.isSafeInteger(i)||i<0||i>=n||assigned.has(i)||!Object.hasOwn(valences,symbol))throw Error('Invalid or duplicate atom label.');
  symbols[i]=symbol;assigned.add(i);
 }
 for(let i=0;i<n;i++){
  const symbol=symbols[i];
  if(!valences[symbol].some(v=>orders[i]<=v))throw Error('Atom '+(i+1)+' ('+symbol+'): bond order sum '+orders[i]+' exceeds supported neutral valence.');
  const at=4+i;lines[at]=lines[at].slice(0,31)+symbol.padEnd(3)+lines[at].slice(34);
 }
 return {content:lines.join('\n'),summary:n+' atoms, '+m+' bonds; manually assigned atom labels. Neutral valence bounds checked; verify hydrogen counts, charges and stereochemistry separately.'};
}

// Separate skeletons only at isolated, explicit '+' signs made from two strokes.
// No automatic splitting of a disconnected molecule, labels, or coefficients.
function reactionComponents(side,unit){
 const bounds=side.map(p=>({p,l:Math.min(...p.map(q=>q.x)),r:Math.max(...p.map(q=>q.x)),t:Math.min(...p.map(q=>q.y)),b:Math.max(...p.map(q=>q.y))}));
 const candidates=[];
 for(let i=0;i<bounds.length;i++){
  const h=bounds[i],w=h.r-h.l;
  if(w<unit*2||w>unit*15||h.b-h.t>unit||!straight(h.p,unit))continue;
  for(let j=0;j<bounds.length;j++){
   if(i===j)continue;
   const v=bounds[j],height=v.b-v.t;
   if(height<unit*2||height>unit*15||v.r-v.l>unit||!straight(v.p,unit))continue;
   if(height/w<.55||height/w>1.8)continue;
   const x=(v.l+v.r)/2,y=(h.t+h.b)/2;
   if(Math.abs(x-(h.l+h.r)/2)>w*.18||Math.abs(y-(v.t+v.b)/2)>height*.18)continue;
   const l=Math.min(h.l,v.l),r=Math.max(h.r,v.r),t=Math.min(h.t,v.t),b=Math.max(h.b,v.b);
   // A plus must be separated from *all* neighboring ink in x, not a bond crossing.
   if(bounds.some((s,k)=>k!==i&&k!==j&&s.r>=l-unit&&s.l<=r+unit))continue;
   candidates.push({i,j,l,r,x});
  }
 }
 if(!candidates.length)return [side];
 if(candidates.length>7)throw Error('Too many reaction components.');
 const used=new Set();
 candidates.sort((a,b)=>a.x-b.x);
 for(const c of candidates){if(used.has(c.i)||used.has(c.j))throw Error('Ambiguous component separator.');used.add(c.i);used.add(c.j);}
 const groups=Array.from({length:candidates.length+1},()=>[]);
 bounds.forEach((s,i)=>{
  if(used.has(i))return;
  let k=0;
  while(k<candidates.length&&s.l>candidates[k].r+unit)k++;
  if(k<candidates.length&&s.r>=candidates[k].l-unit)throw Error('Ink overlaps reaction separator.');
  groups[k].push(s.p);
 });
 if(groups.some(g=>!g.length))throw Error('Missing reaction component.');
 return groups;
}
// One clearly drawn horizontal arrow and optional isolated plus separators.
// Labels, reagents, charges and atom mapping are not inferred.
export function reactionRxn(replay,{multipleBonds=false}={}){
 const all=strokes(replay),unit=Math.max(1,Math.min(replay.width,replay.height)*.006);
 const candidates=[];
 for(let i=0;i<all.length;i++){
  const shaft=all[i];if(!straight(shaft,unit))continue;
  const a=shaft[0],b=shaft.at(-1),length=distance(a,b);
  if(length<unit*12||Math.abs(a.y-b.y)>unit*2)continue;
  for(const [tip,tail] of [[a,b],[b,a]]){
   const direction=Math.sign(tip.x-tail.x);if(!direction)continue;
   const heads=[];
   for(let j=0;j<all.length;j++){
    if(i===j)continue;const p=simplify(all[j],unit*.65);
    const arms=[];
    if(p.length===2){
     const close=distance(p[0],tip)<=unit*2?p[1]:distance(p[1],tip)<=unit*2?p[0]:null;
     if(close)arms.push(close);
    }else if(p.length===3&&distance(p[1],tip)<=unit*2)arms.push(p[0],p[2]);
    for(const q of arms){
     const back=(tip.x-q.x)*direction,vertical=q.y-tip.y;
     if(back>=unit*2&&back<=length*.4&&Math.abs(vertical)>=unit*1.5&&Math.abs(vertical)<=length*.35)heads.push({j,sign:Math.sign(vertical)});
    }
   }
   const up=heads.filter(h=>h.sign<0),down=heads.filter(h=>h.sign>0);
   if(up.length===1&&down.length===1)candidates.push({i,head:[up[0].j,down[0].j],tip,tail,direction});
  }
 }
 if(candidates.length!==1)throw Error('Expected exactly one unambiguous horizontal reaction arrow.');
 const c=candidates[0],l=Math.min(c.tip.x,c.tail.x),r=Math.max(c.tip.x,c.tail.x),ignore=new Set([c.i,...c.head]),left=[],right=[];
 for(let i=0;i<all.length;i++){
  if(ignore.has(i))continue;
  const p=all[i],min=Math.min(...p.map(q=>q.x)),max=Math.max(...p.map(q=>q.x));
  if(max<l-unit)left.push(p);
  else if(min>r+unit)right.push(p);
  else throw Error('Unassigned ink near reaction arrow; remove labels and isolate the two skeletons.');
 }
 if(!left.length||!right.length)throw Error('A molecule is required on both sides.');
 const mol=ss=>skeletalMol({width:replay.width,height:replay.height,strokes:ss.map(points=>({stroke:{points}}))},{multipleBonds}).content.trimEnd();
 const reactants=reactionComponents(c.direction>0?left:right,unit).map(mol);
 const products=reactionComponents(c.direction>0?right:left,unit).map(mol);
 const count=n=>String(n).padStart(3);
 const lines=['$RXN','Experimental reaction candidate','Notes to PDF','',count(reactants.length)+count(products.length)];
 for(const molecule of [...reactants,...products])lines.push('$MOL',molecule);
 lines.push('');
 return {content:lines.join('\n'),summary:reactants.length+' reactant(s), '+products.length+' product(s), inferred arrow direction and explicit plus separators. Unlabeled carbon skeletons only. No reagent, atom mapping, stoichiometry or charge recognition; review every structure.'};
}

export async function labeledMol(replay,regions,recognize,{multipleBonds=false}={}){
 const w=Number(replay.width),h=Number(replay.height);
 if(!(w>0&&h>0&&Number.isFinite(w)&&Number.isFinite(h))||!Array.isArray(regions)||!regions.length||regions.length>12)throw Error('Select 1–12 atom-label regions.');
 const boxes=regions.map(r=>{
  if(!Array.isArray(r)||r.length!==4||!r.every(x=>Number.isFinite(x)&&x>=0&&x<=100)||r[2]<=r[0]||r[3]<=r[1])throw Error('Invalid atom-label region.');
  return {l:r[0]*w/100,t:r[1]*h/100,r:r[2]*w/100,b:r[3]*h/100,strokes:[]};
 });
 const overlap=(a,b)=>a.l<=b.r&&a.r>=b.l&&a.t<=b.b&&a.b>=b.t;
 for(let i=0;i<boxes.length;i++)for(let j=i+1;j<boxes.length;j++)if(overlap(boxes[i],boxes[j]))throw Error('Atom-label regions overlap.');
 const bonds=[];
 for(const p of strokes(replay,{allowDots:true})){
  const s={l:Infinity,t:Infinity,r:-Infinity,b:-Infinity};
  for(const q of p){s.l=Math.min(s.l,q.x);s.r=Math.max(s.r,q.x);s.t=Math.min(s.t,q.y);s.b=Math.max(s.b,q.y);}
  const hits=boxes.filter(b=>overlap(s,b));
  if(!hits.length){bonds.push(p);continue;}
  if(hits.length!==1||s.l<hits[0].l||s.r>hits[0].r||s.t<hits[0].t||s.b>hits[0].b)throw Error('Ink crosses an atom-label region.');
  hits[0].strokes.push(p);
 }
 const raw=skeletalMol({width:w,height:h,strokes:bonds.map(points=>({stroke:{points}}))},{multipleBonds});
 const assigned=new Set(),labels=[];
 for(const box of boxes){
  if(!box.strokes.length)throw Error('Empty atom-label region.');
  const point={x:(box.l+box.r)/2,y:(box.t+box.b)/2};
  const dist=raw.nodes.map((n,i)=>({i,degree:n.degree,d:distance(n,point)})).sort((a,b)=>a.d-b.d);
  const a=dist[0],b=dist[1];
  if(a.degree!==1||a.d>raw.medianBondLength*.65||b.d<a.d*1.6+raw.medianBondLength*.08||assigned.has(a.i))throw Error('No unique nearby terminal atom.');
  const local=box.strokes.map(p=>p.map(q=>[q.x-box.l,q.y-box.t]));
  const label=String(await recognize(local,Math.max(1,box.r-box.l),Math.max(1,box.b-box.t))).trim();
  if(!Object.hasOwn(valences,label))throw Error('Uncertain or unsupported atom label: '+label);
  assigned.add(a.i);labels.push((a.i+1)+': '+label);
 }
 const result=relabelMol(raw.content,labels.join(','));
 return {content:result.content,summary:labels.length+' terminal atom label(s): '+labels.join(', ')+'. Confirm every symbol and bond. Charges and stereochemistry are not inferred.'};
}
const atomicMass=Object.freeze({H:1.008,C:12.011,N:14.007,O:15.999,B:10.81,F:18.998403163,Cl:35.45,Br:79.904,I:126.90447});
export function neutralMoleculeProperties(content){
 const validated=relabelMol(content,''),lines=validated.content.split(/\r?\n/);
 const n=Number(lines[3].slice(0,3)),m=Number(lines[3].slice(3,6)),orders=new Array(n).fill(0),counts={};
 for(let i=0;i<m;i++){const b=lines[4+n+i],order=Number(b.slice(6,9));orders[Number(b.slice(0,3))-1]+=order;orders[Number(b.slice(3,6))-1]+=order;}
 let hydrogen=0;
 for(let i=0;i<n;i++){
  const s=lines[4+i].slice(31,34).trim();
  if(!Object.hasOwn(atomicMass,s)||valences[s].length!==1)throw Error('Implicit hydrogens ambiguous for '+s+'.');
  counts[s]=(counts[s]||0)+1;hydrogen+=valences[s][0]-orders[i];
 }
 if(hydrogen)counts.H=hydrogen;
 const keys=Object.keys(counts).sort();
 const order=counts.C?['C',...(counts.H?['H']:[]),...keys.filter(x=>x!=='C'&&x!=='H')]:keys;
 const formula=order.map(s=>s+(counts[s]===1?'':counts[s])).join('');
 return {formula,mass:order.reduce((n,s)=>n+counts[s]*atomicMass[s],0),counts};
}
