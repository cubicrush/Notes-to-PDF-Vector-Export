import test from 'node:test';
import assert from 'node:assert/strict';
import {chunkPages,rankSemantic} from '../assets/semantic-tools.js';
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
