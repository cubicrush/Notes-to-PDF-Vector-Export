// Shared, deterministic grayscale preprocessing for the host and Android.
export function prepareFormulaImage(gray,w,h){
 if(!Number.isInteger(w)||!Number.isInteger(h)||w<1||h<1||w*h>16000000||gray.length!==w*h)throw Error('Invalid grayscale image.');
 let l=w,r=-1,t=h,b=-1;
 for(let y=0;y<h;y++)for(let x=0;x<w;x++)if(gray[y*w+x]<240){l=Math.min(l,x);r=Math.max(r,x);t=Math.min(t,y);b=Math.max(b,y);}
 if(r<l||b<t)throw Error('Empty formula crop.');
 // TexTeller upstream: resize the trimmed image to at most 448 on its long side,
 // then pad at right/bottom with zero *after normalization*. In byte space
 // 0.9545467 * 255 = 243.409, so 243 approximates normalized zero.
 const cw=r-l+1,ch=b-t+1,s=Math.min(448/cw,448/ch),dw=Math.max(1,Math.floor(cw*s)),dh=Math.max(1,Math.floor(ch*s)),ox=0,oy=0;
 const out=new Uint8ClampedArray(448*448).fill(243);
 // Bilinear interpolation rather than stretching text to a square.
 for(let y=0;y<dh;y++)for(let x=0;x<dw;x++){
  const sx=Math.max(0,Math.min(cw-1,(x+.5)*cw/dw-.5)),sy=Math.max(0,Math.min(ch-1,(y+.5)*ch/dh-.5));
  const ix=Math.floor(sx),iy=Math.floor(sy),fx=sx-ix,fy=sy-iy,jx=Math.min(cw-1,ix+1),jy=Math.min(ch-1,iy+1);
  out[(y+oy)*448+x+ox]=(1-fy)*((1-fx)*gray[(t+iy)*w+l+ix]+fx*gray[(t+iy)*w+l+jx])+fy*((1-fx)*gray[(t+jy)*w+l+ix]+fx*gray[(t+jy)*w+l+jx]);
 }
 return out;
}
export function comparableLatex(value){
 // Only presentation delimiters and whitespace are ignored. Do not repair
 // a duplicated variable, omitted symbol, unmatched braces or wrong number.
 return String(value).trim().replace(/^\\\[([\s\S]*)\\\]$/,'$1').replace(/^\\\(([\s\S]*)\\\)$/,'$1').replace(/^\$\$([\s\S]*)\$\$$/,'$1').replace(/^\$([^$]*)\$$/,'$1').replace(/\s+/g,'');
}
export function checkLatexCandidate(value){
 const t=String(value||'').trim();
 if(!t||t.length>4000||/[\u0000-\u001f]/.test(t.replace(/\n|\t|\r/g,'')))return {valid:false,reason:'Empty or invalid output'};
 let depth=0;
 for(let i=0;i<t.length;i++){if(t[i]==='\\'&&/[{}]/.test(t[i+1]||'')){i++;continue;}if(t[i]==='{')depth++;if(t[i]==='}'&&--depth<0)return {valid:false,reason:'Unbalanced braces'};}
 if(depth!==0)return {valid:false,reason:'Unbalanced braces'};
 const tokens=t.match(/\\[a-zA-Z]+|[^\s]/g)||[];
 if(/(.{3,48})\1{5}/.test(t.replace(/\s+/g,''))||tokens.some((x,i)=>i>=11&&tokens.slice(i-11,i+1).every(v=>v===x)))return {valid:false,reason:'Repetitive decoder output'};
 return {valid:true,reason:''};
}

// Narrow structural comparison: only redundant groups around a single
// ASCII atom after an ordinary atom/operator, immediately before a script.
// Do not rewrite macro arguments, script arguments, or mathematical values.
export function structuralLatex(value){
 const t=comparableLatex(value);
 return t.replace(/\{([A-Za-z0-9])\}(?=[_^])/g,(group,atom,offset)=>{
  const prefix=t.slice(0,offset);
  if(!prefix||(/[A-Za-z0-9=+*/()-]$/.test(prefix)&&!/\\[A-Za-z]+$/.test(prefix)))return atom;
  return group;
 });
}

// Separate editable candidate: preserve raw OCR and only unwrap clearly
// algebraic text boxes in equations. Do not repair recognition errors.
export function editableMathCandidate(raw){
 const value=String(raw).trim();
 if(!checkLatexCandidate(value).valid||value.length>600||!/=/.test(value))return {content:value,changed:false};
 const body=comparableLatex(value),re=/\\(?:text|mbox|textrm)\{([^{}\\]*)\}/g;
 const matches=[...value.matchAll(re)];
 if(!matches.length)return {content:value,changed:false};
 for(const m of matches){
  const inner=m[1].trim();
  if(!inner||!/^[A-Za-z0-9\s=+\-*/().,]+$/.test(inner)||/[A-Za-z]{3,}/.test(inner)||/[A-Za-z0-9]\s+[A-Za-z0-9]/.test(inner)||!/[=+\-*/]/.test(inner))return {content:value,changed:false};
  const after=value.slice(m.index+m[0].length).trimStart();
  if(/^[_^]/.test(after)&&!/(?:^|[=+\-*/(])\s*[A-Za-z0-9]$/.test(inner))return {content:value,changed:false};
 }
 if(/\\(?:text|mbox|textrm)\b/.test(value.replace(re,''))||/\\(?:mathrm|operatorname|unit|SI)\b/.test(body))return {content:value,changed:false};
 const content=value.replace(re,(_,inner,offset)=>{
  const prefix=value.slice(0,offset),clean=inner.replace(/\s+/g,'');
  return /\\[A-Za-z]+$/.test(prefix)&&/^[A-Za-z]/.test(clean)?' '+clean:clean;
 });
 return checkLatexCandidate(content).valid?{content,changed:content!==value}:{content:value,changed:false};
}
