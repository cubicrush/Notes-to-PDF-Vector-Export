import test from 'node:test';
import assert from 'node:assert/strict';
import {bestSourceSpan,answerFromSources} from '../assets/extractive-tools.js';
test('span selector ignores question tokens and compares to no-answer CLS',()=>{
 const ids=[0,5,2,2,10,11,12,2],s=[1,100,0,0,5,1,1,0],e=[1,100,0,0,1,5,1,0];
 assert.deepEqual(bestSourceSpan(ids,s,e),{a:4,b:5,margin:8});
 s[0]=10;e[0]=10;assert.equal(bestSourceSpan(ids,s,e),null);
 assert.throws(()=>bestSourceSpan([0,5,2,10,11,12,13,2],s,e),/ambiguous/);
});
test('source answer must be a verbatim substring with evidence',async()=>{
 const p=[{title:'Kinetika',page:2,text:'The apparent activation energy was 60 kJ/mol.'}];
 const a=await answerFromSources('Activation energy?',p,async()=>({answer:'60 kJ/mol',margin:5}));
 assert.equal(a.best.answer,'60 kJ/mol');assert.match(a.content,/Kinetika · p. 2/);
 for(const wrong of [{answer:'600 kJ/mol',margin:5},{answer:'60 kJ/mol',margin:0}]){
  assert.equal((await answerFromSources('Activation energy?',p,async()=>wrong)).best,null);
 }
});
