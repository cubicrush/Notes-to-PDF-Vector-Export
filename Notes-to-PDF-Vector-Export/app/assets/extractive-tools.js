// XLM-RoBERTa pair layout: <s> question </s></s> context </s>.
// Select spans only in the second segment; compare to the CLS null score.
export function bestSourceSpan(ids,start,end,maxTokens=32,minMargin=1){
 const n=ids.length;
 if(n<6||n>384||start.length!==n||end.length!==n||Number(ids[0])!==0||!Array.from(start).every(Number.isFinite)||!Array.from(end).every(Number.isFinite))throw Error('Invalid QA logits.');
 const sep=Array.from(ids,Number).map((id,i)=>id===2?i:-1).filter(i=>i>=0);
 if(sep.length!==3||sep[1]!==sep[0]+1||sep[2]!==n-1)throw Error('Unsupported or ambiguous token layout.');
 const nullScore=start[0]+end[0];let best=null;
 for(let a=sep[1]+1;a<sep[2];a++)for(let b=a;b<Math.min(sep[2],a+maxTokens);b++){
  const score=start[a]+end[b],margin=score-nullScore;
  if(!best||margin>best.margin)best={a,b,margin};
 }
 return best&&best.margin>=minMargin?best:null;
}
export async function answerFromSources(query,results,qa){
 if(typeof query!=='string'||query.trim().length<2||query.length>300||!Array.isArray(results)||!results.length)throw Error('Missing question or sources.');
 const candidates=[];
 for(const r of results.slice(0,3)){
  if(typeof r.title!=='string'||typeof r.text!=='string'||!Number.isInteger(r.page))throw Error('Invalid source.');
  const result=await qa(query,r.text);
  const answer=String(result?.answer||'').trim();
  if(answer&&answer.length<=300&&r.text.includes(answer)&&Number.isFinite(result.margin)&&result.margin>=1)candidates.push({...r,answer,margin:result.margin});
 }
 candidates.sort((a,b)=>b.margin-a.margin);
 const best=candidates[0]||null;
 const excerpts=results.slice(0,3).map((r,i)=>'['+(i+1)+'] '+r.title+(r.page?' · p. '+r.page:'')+'\n'+r.text).join('\n\n');
 return {best,content:(best?'# Extracted answer candidate\n\n'+best.answer+'\n\nSource: '+best.title+(best.page?' · p. '+best.page:''):'# No sufficiently supported answer found.')+'\n\n# Source excerpts\n\n'+excerpts};
}
