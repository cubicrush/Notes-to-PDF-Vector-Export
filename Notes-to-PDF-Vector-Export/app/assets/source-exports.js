// Read already-recognized formulas from the stored Samsung object metadata.
// No inference from arbitrary handwritten strokes, and no LaTeX execution.
export function extractStoredLatex(request,page){
 const meta=request({kind:'page',page}),visited=new Set(),out=[];
 let scanned=0,failed=0,chars=0;
 function add(value){
  if(typeof value!=='string')return;
  const s=value.trim();
  if(!s||s.length>16000||out.includes(s))return;
  chars+=s.length;if(chars>300000)throw Error('Formula export too large.');
  out.push(s);
 }
 function visit(nodes,depth=0){
  if(depth>32)throw Error('Object nesting limit.');
  for(const node of nodes||[]){
   if(!Number.isSafeInteger(node.offset)||node.offset<0||visited.has(node.offset))continue;
   visited.add(node.offset);if(++scanned>15000)throw Error('Object scan limit.');
   const kind=String(node.type).toLowerCase();
   if(kind==='formula'||Number(node.children)>0){
    let object;try{object=request({kind:'object',page,offset:node.offset});}catch{failed++;continue;}
    if(kind==='formula'){
     const data=object.metadata;
     if(!data||data.error)failed++;
     else for(const s of Array.isArray(data.latex)?data.latex:[])add(s);
    }
    visit(object.objects,depth+1);
   }
  }
 }
 for(const layer of meta.layers||[]){
  const data=request({kind:'layer',page,layer:layer.index});visit(data.objects);
 }
 if(!out.length)throw Error('No stored Formula LaTeX found. Ordinary handwritten equations are not recognized by this tool.');
 return {content:out.join('\n\n')+'\n',summary:out.length+' stored LaTeX expression(s), '+failed+' unreadable object(s). Raw source only; review before compiling.'};
}
export function exportSourceSvg(request,page){
 const r=request({kind:'replay-svg',page});
 const svg=r?.svg;
 if(typeof svg!=='string'||svg.length>1500000||!/^(\s*<\?xml[^>]*\?>)?\s*<svg(?:\s|>)/.test(svg))throw Error('SVG unavailable or too large.');
 return {content:svg,summary:'Native vector page SVG. PDF-compositor-specific repairs and some note elements may differ; verify against the PDF.'};
}
