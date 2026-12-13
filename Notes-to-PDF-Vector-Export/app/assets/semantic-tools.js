// Data-only chunking and cosine ranking. The embedding callback is injectable
// for regression tests. No generated answers or hidden external inference.
export function chunkPages(pages){
 if(!Array.isArray(pages)||pages.length>1000)throw Error('Invalid indexed pages.');
 const chunks=[];
 for(const p of pages){
  if(typeof p.title!=='string'||typeof p.text!=='string'||!Number.isInteger(p.page)||p.page<0)throw Error('Invalid page record.');
  const words=p.text.trim().split(/\s+/).filter(Boolean);
  for(let i=0;i<words.length;){
   let end=i,text='';
   while(end<words.length&&end-i<75&&text.length+words[end].length+1<=420){text+=(text?' ':'')+words[end++];}
   if(end===i){end++;text=words[i].slice(0,420);}
   if(text.length>=12)chunks.push({title:p.title,page:p.page,text});
   if(chunks.length>160)throw Error('Semantic scan limit: more than 160 text chunks. Use a smaller local index or keyword search.');
   if(end===words.length)break;
   i=Math.max(i+1,end-12);
  }
 }
 if(!chunks.length)throw Error('No indexed source text.');
 return chunks;
}
function normalized(v){
 if(!v||v.length<1||v.length>4096)throw Error('Invalid embedding.');
 const length=Math.hypot(...v);if(!Number.isFinite(length)||length===0)throw Error('Invalid embedding norm.');
 return Array.from(v,n=>n/length);
}
// Bounded volatile passage cache. It never writes note contents or embeddings
// to disk, and invalidates on corpus change or an explicit index clear.
export function createPassageCache(){
 let identity=null,entries=new Map(),epoch=0;
 function clear(){identity=null;entries.clear();epoch++;}
 function begin(chunks){
  const key=JSON.stringify(chunks.map(c=>[c.title,c.page,c.text]));
  if(key!==identity){clear();identity=key;}
  return epoch;
 }
 return {clear,begin,get(text,token){return token===epoch?entries.get(text):undefined;},
  put(text,vector,token){if(token===epoch&&entries.size<160)entries.set(text,Object.freeze(Array.from(vector)));}};
}
export async function rankSemantic(query,pages,embed,progress=()=>{},cancelled=()=>false,cache=null){
 if(typeof query!=='string'||query.trim().length<2||query.length>300)throw Error('Invalid search query.');
 const chunks=chunkPages(pages),token=cache?.begin(chunks),q=normalized(await embed(query)),results=[];
 let reused=0;
 for(let i=0;i<chunks.length;i++){
  if(cancelled())throw Error('Cancelled.');
  const c=chunks[i];let v=cache?.get(c.text,token);
  if(v&&v.length===q.length)reused++;else{
   v=normalized(await embed(c.text));if(cancelled())throw Error('Cancelled.');
   if(v.length!==q.length)throw Error('Embedding dimension mismatch.');cache?.put(c.text,v,token);
  }
  const score=q.reduce((n,x,j)=>n+x*v[j],0);
  results.push({...c,score});progress(i+1,chunks.length);
 }
 results.sort((a,b)=>b.score-a.score);
 // Do not call similarity a probability or treat it as verified evidence.
 const selected=[],seen=new Set();
 for(const r of results){const key=r.title+'\u0000'+r.page;if(seen.has(key))continue;seen.add(key);selected.push(r);if(selected.length===5)break;}
 return {chunks:chunks.length,reused,results:selected};
}
