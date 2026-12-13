// Conservative spatial math candidate parser using the existing text recognizer.
// No external models, no evaluation or execution of LaTeX.
const symbols={
 '−':'-','×':'\\times ','÷':'\\div ','·':'\\cdot ','±':'\\pm ','∓':'\\mp ','≤':'\\le ','≥':'\\ge ','≠':'\\ne ','≈':'\\approx ','∞':'\\infty ','∫':'\\int ','∑':'\\sum ','∏':'\\prod ','∂':'\\partial ','∇':'\\nabla ','→':'\\to ','↔':'\\leftrightarrow ',
 'α':'\\alpha ','β':'\\beta ','γ':'\\gamma ','δ':'\\delta ','ε':'\\epsilon ','θ':'\\theta ','λ':'\\lambda ','μ':'\\mu ','ν':'\\nu ','π':'\\pi ','ρ':'\\rho ','σ':'\\sigma ','τ':'\\tau ','φ':'\\phi ','ω':'\\omega ','Δ':'\\Delta ','Σ':'\\Sigma ','Ω':'\\Omega ',
 '²':'^{2}','³':'^{3}','⁰':'^{0}','¹':'^{1}','₀':'_{0}','₁':'_{1}','₂':'_{2}','₃':'_{3}'
};
// Conservative single-stroke radical: downstroke, tall rising stem, long roof.
// Check the actual polyline, not just its bounding box.
function radicalGeometry(s){
 if(s.pts.length<4||s.w<12||s.h<6)return null;
 const p=s.pts,tol=Math.max(1,s.h*.12);
 if(p[0].x>s.l+s.w*.3||p.at(-1).x<s.r-s.w*.12)return null;
 let trough=0;
 for(let i=1;i<p.length;i++)if(p[i].y>p[trough].y)trough=i;
 if(trough===0||trough>=p.length-2||p[trough].x>s.l+s.w*.4||
    p[trough].y-p[0].y<s.h*.2)return null;
 let roof=-1;
 for(let i=trough+1;i<p.length-1;i++){
  if(p[i].y<=s.t+tol&&p[i].x>p[trough].x&&p[i].x<=s.l+s.w*.55){roof=i;break;}
 }
 if(roof<0)return null;
 if(p[trough].y-p[roof].y<s.h*.72||s.r-p[roof].x<s.w*.4)return null;
 for(let i=roof+1;i<p.length;i++){
  if(Math.abs(p[i].y-p[roof].y)>tol||p[i].x<p[i-1].x-tol)return null;
 }
 return {left:p[roof].x,top:p[roof].y,right:s.r,bottom:s.b};
}
export function linearLatex(value){
 if(typeof value!=='string'||value.trim().length===0||value.length>500)throw Error('No reliable math text.');
 let out='';
 for(const ch of value.trim()){
  if(Object.hasOwn(symbols,ch))out+=symbols[ch];
  else if(/^[A-Za-z0-9+\-*/=(),.\[\]<>|:! ]$/.test(ch))out+=ch;
  else throw Error('Unsupported or ambiguous recognized symbol: '+ch);
 }
 return out.trim();
}
function box(points){
 let l=Infinity,r=-Infinity,t=Infinity,b=-Infinity;
 for(const p of points){l=Math.min(l,p.x);r=Math.max(r,p.x);t=Math.min(t,p.y);b=Math.max(b,p.y);}
 return {l,r,t,b,w:r-l,h:b-t,cx:(l+r)/2,cy:(t+b)/2};
}
function union(strokes){return {l:Math.min(...strokes.map(s=>s.l)),r:Math.max(...strokes.map(s=>s.r)),t:Math.min(...strokes.map(s=>s.t)),b:Math.max(...strokes.map(s=>s.b))};}
// Detect a single-stroke rectangular bracket, in either drawing direction.
// The long vertical edge and both short horizontal caps must be present.
function squareBracket(s,side){
 if(s.pts.length<4||s.h<20||s.w<3||s.w>s.h*.35)return false;
 const vertical=side==='left'?s.l:s.r,open=side==='left'?s.r:s.l;
 const tol=Math.max(.6,s.w*.15),p=s.pts;
 const near=(q,x,y)=>Math.abs(q.x-x)<=tol&&Math.abs(q.y-y)<=tol;
 if(!(near(p[0],open,s.t)&&near(p.at(-1),open,s.b)||near(p[0],open,s.b)&&near(p.at(-1),open,s.t)))return false;
 if(!p.some(q=>near(q,vertical,s.t))||!p.some(q=>near(q,vertical,s.b)))return false;
 const edge=q=>Math.abs(q.x-vertical)<=tol||Math.abs(q.y-s.t)<=tol||Math.abs(q.y-s.b)<=tol;
 return p.every(edge)&&p.slice(1).every((q,i)=>edge({x:(q.x+p[i].x)/2,y:(q.y+p[i].y)/2}));
}
// A conservative matrix candidate must have globally clear row/column gutters,
// at least two rows and columns, and ink in every cell.
function matrixGrid(ss){
 const left=ss.filter(s=>squareBracket(s,'left')),right=ss.filter(s=>squareBracket(s,'right'));
 if(left.length!==1||right.length!==1)return null;
 const a=left[0],b=right[0],height=Math.min(a.h,b.h);
 if(a.r>=b.l||Math.abs(a.t-b.t)>height*.12||Math.abs(a.b-b.b)>height*.12)return null;
 const inner=ss.filter(s=>s!==a&&s!==b);
 if(!inner.length||inner.some(s=>s.l<a.r||s.r>b.l||s.t<Math.min(a.t,b.t)||s.b>Math.max(a.b,b.b)))return null;
 const heights=inner.map(s=>s.h).filter(h=>h>1).sort((a,b)=>a-b);
 const scale=heights[Math.floor(heights.length/2)]||height*.15;
 function bands(axis,gap){
  const intervals=inner.map(s=>axis==='x'?[s.l,s.r]:[s.t,s.b]).sort((a,b)=>a[0]-b[0]);
  const result=[];
  for(const [lo,hi] of intervals){
   const last=result.at(-1);
   if(last&&lo-last[1]<=gap)last[1]=Math.max(last[1],hi);
   else result.push([lo,hi]);
  }
  return result;
 }
 const rows=bands('y',Math.max(3,scale*.65)),cols=bands('x',Math.max(3,scale*.75));
 if(rows.length<2)return null; // ordinary bracketed expression
 if(cols.length<2||rows.length*cols.length>25)throw Error('Ambiguous matrix grid; select a simpler complete matrix.');
 const cells=rows.map(()=>cols.map(()=>[]));
 for(const s of inner){
  const row=rows.findIndex(([l,r])=>s.t>=l&&s.b<=r),col=cols.findIndex(([l,r])=>s.l>=l&&s.r<=r);
  if(row<0||col<0)throw Error('Ambiguous matrix cell.');
  cells[row][col].push(s);
 }
 if(cells.some(row=>row.some(cell=>!cell.length)))throw Error('Incomplete or ambiguous matrix grid.');
 return cells;
}
function collect(replay,bounds){
 const W=Number(replay.width),H=Number(replay.height);
 if(!(W>0&&H>0&&Number.isFinite(W)&&Number.isFinite(H))||!Array.isArray(bounds)||bounds.length!==4||!bounds.every(n=>Number.isFinite(n)&&n>=0&&n<=100))throw Error('Invalid formula region.');
 const [l,t,r,b]=bounds.map((n,i)=>n/100*(i%2===0?W:H));
 if(!(r>l&&b>t))throw Error('Invalid formula bounds.');
 const out=[];let total=0;
 for(const item of replay.strokes||[]){
  if(item.geometry?.top_layer||/marker|highlight|eraser/i.test(JSON.stringify(item.geometry?.profile??'')))continue;
  const pts=item.stroke?.points;if(!Array.isArray(pts)||!pts.length||pts.length>20000||!pts.every(p=>Number.isFinite(p.x)&&Number.isFinite(p.y)))continue;
  const s=box(pts);
  if(s.r<l||s.l>r||s.b<t||s.t>b)continue;
  if(s.l<l||s.r>r||s.t<t||s.b>b)throw Error('Ink crosses formula region. Select a complete isolated expression.');
  total+=pts.length;if(total>30000||out.length>=200)throw Error('Formula region too large.');
  out.push({...s,pts});
 }
 if(!out.length)throw Error('No formula strokes in region.');
 return out;
}
// Isolated pen-stroke crop, preserving aspect ratio on white.
export function formulaPixels(replay,bounds){
 const ss=collect(replay,bounds),q=union(ss),w=Math.max(1,q.r-q.l),h=Math.max(1,q.b-q.t);
 const canvas=document.createElement('canvas');canvas.width=448;canvas.height=448;
 const ctx=canvas.getContext('2d',{willReadFrequently:true});if(!ctx)throw Error('Canvas unavailable.');
 ctx.fillStyle='white';ctx.fillRect(0,0,448,448);
 const scale=Math.min(400/w,400/h),ox=(448-w*scale)/2,oy=(448-h*scale)/2;
 ctx.strokeStyle='black';ctx.fillStyle='black';ctx.lineWidth=2.8;ctx.lineCap='round';ctx.lineJoin='round';
 for(const s of ss){
  const p=s.pts.map(p=>[ox+(p.x-q.l)*scale,oy+(p.y-q.t)*scale]);
  ctx.beginPath();ctx.moveTo(...p[0]);
  if(p.length===1){ctx.arc(p[0][0],p[0][1],1.4,0,Math.PI*2);ctx.fill();}
  else{for(const pt of p.slice(1))ctx.lineTo(...pt);ctx.stroke();}
 }
 const rgba=ctx.getImageData(0,0,448,448).data,gray=new Uint8ClampedArray(448*448);
 for(let i=0;i<gray.length;i++)gray[i]=rgba[4*i];
 return gray;
}
export async function recognizeMath(replay,bounds,recognize){
 const strokes=collect(replay,bounds);let reads=0,structures=0;
 async function read(ss){
  if(++reads>40)throw Error('Expression too complex for this recognizer.');
  const q=union(ss);
  const local=ss.map(s=>s.pts.map(p=>[p.x-q.l,p.y-q.t]));
  return linearLatex(await recognize(local,Math.max(1,q.r-q.l),Math.max(1,q.b-q.t)));
 }
 async function parse(ss,depth=0){
  if(!ss.length||depth>5)throw Error('Ambiguous or deeply nested formula.');
  const q=union(ss),w=q.r-q.l,h=q.b-q.t,tol=Math.max(.5,Math.min(w,h)*.025);
  const grid=matrixGrid(ss);
  if(grid){
   structures++;
   const rows=[];
   for(const row of grid){
    const values=[];
    for(const cell of row)values.push(await parse(cell,depth+1));
    rows.push(values.join(' & '));
   }
   return '\\begin{bmatrix}'+rows.join(' \\\\ ')+'\\end{bmatrix}';
  }
  // Radical detection precedes fraction detection, so a fraction inside a
  // radical is recursively parsed. Never treat a lone tick as a root.
  for(const sign of ss){
   const g=radicalGeometry(sign);if(!g)continue;
   const body=[],left=[],right=[];let ambiguous=false;
   for(const s of ss){
    if(s===sign)continue;
    if(s.r<sign.l-tol){left.push(s);continue;}
    if(s.l>sign.r+tol){right.push(s);continue;}
    if(s.l>=g.left-tol&&s.r<=g.right+tol&&s.t>=g.top-tol&&s.b<=g.bottom+sign.h*.35){
     body.push(s);continue;
    }
    ambiguous=true;break;
   }
   if(ambiguous||!body.length)continue;
   structures++;
   const prefix=left.length?await parse(left,depth+1):'';
   const radicand=await parse(body,depth+1);
   const suffix=right.length?await parse(right,depth+1):'';
   return prefix+'\\sqrt{'+radicand+'}'+suffix;
  }
  // Long horizontal fraction bar, with both a complete numerator and denominator.
  const bars=ss.filter(s=>s.w>=Math.max(6,w*.2)&&s.h<=Math.max(tol,s.w*.045)).sort((a,b)=>b.w-a.w);
  for(const bar of bars){
   const above=[],below=[],left=[],right=[];let ambiguous=false;
   for(const s of ss){
    if(s===bar)continue;
    if(s.r<bar.l-tol){left.push(s);continue;}
    if(s.l>bar.r+tol){right.push(s);continue;}
    if(s.l<bar.l-tol*2||s.r>bar.r+tol*2){ambiguous=true;break;}
    if(s.b<bar.cy-tol){above.push(s);continue;}
    if(s.t>bar.cy+tol){below.push(s);continue;}
    ambiguous=true;break;
   }
   if(ambiguous||!above.length||!below.length)continue;
   // Refuse the common equals-sign case (parallel short bars with no ink above/below).
   if(above.every(s=>s.h<tol)&&below.every(s=>s.h<tol))continue;
   structures++;
   const prefix=left.length?await parse(left,depth+1):'';
   const numerator=await parse(above,depth+1),denominator=await parse(below,depth+1);
   const suffix=right.length?await parse(right,depth+1):'';
   return prefix+'\\frac{'+numerator+'}{'+denominator+'}'+suffix;
  }
  // For a small isolated right-hand script, require a clearly taller base and
  // separate, non-overlapping horizontal extent. Otherwise leave as a text candidate.
  const tall=ss.filter(s=>s.h>=Math.max(3,h*.48));
  if(tall.length){
   const base=union(tall),height=base.b-base.t,mid=(base.t+base.b)/2;
   const scripts=ss.filter(s=>s.h<=height*.64&&s.l>=base.r-tol&&s.cx>base.r&&Math.abs(s.cy-mid)>height*.31);
   const rest=ss.filter(s=>!scripts.includes(s));
   if(scripts.length&&rest.length&&scripts.length<ss.length){
    const upper=scripts.filter(s=>s.cy<mid),lower=scripts.filter(s=>s.cy>mid);
    if((!upper.length||upper.every(s=>s.b<=mid+tol))&&(!lower.length||lower.every(s=>s.t>=mid-tol))){
     structures++;
     let value=await read(rest);
     if(lower.length)value+='_{'+await read(lower)+'}';
     if(upper.length)value+='^{'+await read(upper)+'}';
     return value;
    }
   }
  }
  return read(ss);
 }
 const content=await parse(strokes);
 return {content:content+'\n',summary:'Experimental handwritten math candidate; '+structures+' spatial fraction/script/root/matrix group(s). Text recognition may confuse symbols; verify and edit before use. Only clearly separated bracketed matrices are supported; complex layouts remain unreliable.'};
}
