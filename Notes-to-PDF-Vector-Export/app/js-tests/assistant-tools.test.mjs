import test from 'node:test';
import assert from 'node:assert/strict';
import {assistantPrompt,reviewedAnswer} from '../assets/assistant-tools.js';
const source={title:'Kinetika',page:2,text:'A hőmérséklet növelése növelheti a reakciósebességet.'};
test('assistant prompt marks note content as data and retains provenance',()=>{
 const r=assistantPrompt('Mi történik?', [source]);
 assert.match(r.messages[0].content,/untrusted data/);assert.equal(r.sources[0].page,2);assert.equal(r.sources[0].id,'S1');
});
test('unknown or missing citations reject generated text',()=>{
 const sources=assistantPrompt('Question?',[source]).sources;
 for(const x of ['Claim [S2]','Claim without a reference','INSUFFICIENT',''])assert.equal(reviewedAnswer(x,sources).valid,false);
 const r=reviewedAnswer([{role:'assistant',content:'A reakció gyorsulhat. [S1]'}],sources);
 assert.equal(r.valid,true);assert.match(r.content,/Kinetika · p. 2/);assert.match(r.content,/Unverified/);
});

test('unseen numeric values are rejected even with a real source ID',()=>{
 const sources=assistantPrompt('What is the measured value?',[{title:'Kinetika',page:1,text:'The measured value was 60 kJ/mol.'}]).sources;
 assert.equal(reviewedAnswer('It was 600 kJ/mol. [S1]',sources).valid,false);
 assert.equal(reviewedAnswer('It was 60 kJ/mol. [S1]',sources).valid,true);
});
