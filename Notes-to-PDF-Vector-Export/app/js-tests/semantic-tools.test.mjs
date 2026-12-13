import test from 'node:test';
import assert from 'node:assert/strict';
import {chunkPages,rankSemantic,createPassageCache} from '../assets/semantic-tools.js';
test('semantic ranking preserves original source and uses cosine, not magnitude',async()=>{
 const p=[{title:'Kinetika',page:3,text:'Temperature changes reaction rate.'},{title:'Logisztika',page:8,text:'Storage capacity is restricted.'}];
 const embed=async t=>t.startsWith('Storage')?[0,100]:[1,0];
 const r=await rankSemantic('Mi az aktiválási energia?',p,embed);
 assert.equal(r.results[0].title,'Kinetika');assert.equal(r.results[0].page,3);assert.equal(r.results[0].score,1);
 assert.equal(r.results[0].text,p[0].text);
});
test('chunker bounds output and preserves page reference',()=>{
 const r=chunkPages([{title:'A',page:2,text:'a mérési eredmények alapján '.repeat(60)}]);
 assert.ok(r.length>1);assert.ok(r.every(x=>x.text.length<=420&&x.page===2));
 assert.throws(()=>chunkPages([{title:'A',page:1,text:'word '.repeat(20000)}]),/limit/);
});
test('cancellation and invalid vectors reject rather than invent results',async()=>{
 const p=[{title:'A',page:1,text:'A sufficiently long sentence.'}];
 await assert.rejects(rankSemantic('query',p,async()=>[0,0]),/norm/);
 await assert.rejects(rankSemantic('query',p,async()=>[1,0],()=>{},()=>true),/Cancelled/);
});

test('repeat query reuses passage vectors, corpus change and clear invalidate cache',async()=>{
 const cache=createPassageCache(),p=[{title:'A',page:1,text:'A sufficiently long sentence.'},{title:'B',page:2,text:'A different long sentence.'}];
 let calls=0;const embed=async()=>{calls++;return [1,2];};
 let r=await rankSemantic('query',p,embed,()=>{},()=>false,cache);
 assert.equal(calls,3);assert.equal(r.reused,0);
 r=await rankSemantic('other query',p,embed,()=>{},()=>false,cache);
 assert.equal(calls,4);assert.equal(r.reused,2);
 r=await rankSemantic('query',[{...p[0],text:'A modified sentence.'},p[1]],embed,()=>{},()=>false,cache);
 assert.equal(calls,7);assert.equal(r.reused,0);
 cache.clear();r=await rankSemantic('query',p,embed,()=>{},()=>false,cache);
 assert.equal(calls,10);assert.equal(r.reused,0);
});
test('cache does not publish an embedding after cancellation or clearing',async()=>{
 const cache=createPassageCache(),p=[{title:'A',page:1,text:'A sufficiently long sentence.'}];
 let cancelled=false,calls=0;
 await assert.rejects(rankSemantic('query',p,async()=>{if(++calls===2)cancelled=true;return [1,0];},()=>{},()=>cancelled,cache),/Cancelled/);
 cancelled=false;
 let r=await rankSemantic('query',p,async()=>[1,0],()=>{},()=>false,cache);
 assert.equal(r.reused,0);
 const token=cache.begin(chunkPages(p));cache.clear();cache.put(p[0].text,[1,0],token);assert.equal(cache.get(p[0].text,token),undefined);
});
