import test from 'node:test';
import assert from 'node:assert/strict';
import {linearFit,integrate,analyzePlotCsv,studyNotes,parsePlotCsv,generateStudyCards} from '../assets/science-tools.js';
test('exact linear fit and trapezoid on unsorted samples',()=>{
 const p=[{x:2,y:5},{x:0,y:1},{x:1,y:3}];
 assert.deepEqual(linearFit(p),{n:3,slope:2,intercept:1,r2:1,rmse:0});
 assert.equal(integrate(p),6);
});
test('rejects repeated x for integration and constant x for fitting',()=>{
 const p=[{x:1,y:2},{x:1,y:3}];
 assert.throws(()=>integrate(p),/Repeated/);assert.throws(()=>linearFit(p),/Degenerate/);
});
test('scatter data form one series and exponential fit works',()=>{
 const csv='point,x,y\n1,0,2\n2,1,6\n3,2,18\n';
 assert.equal(parsePlotCsv(csv).size,1);assert.match(analyzePlotCsv(csv).content,/A = 2, k = 1.098612289/);
});
test('local study tools extract source text, do not invent definitions',()=>{
 const input=JSON.stringify([{page:2,text:'Enthalpy: energy state function\nSome ordinary text.'},{page:3,text:'Enthalpy: energy state function'}]);
 assert.equal(studyNotes(input,'tsv').content,'Enthalpy\tenergy state function (p. 2)\n');
 assert.match(studyNotes(input,'md').content,/\[p. 2\] Some ordinary text/);
 assert.throws(()=>studyNotes('[{"page":1,"text":"no term here"}]','tsv'),/No explicit/);
});

test('cards include explicit Q/A, definitions, numerical cloze and source page',()=>{
 const input=JSON.stringify([{page:7,text:'Kérdés: Mi a hőátadás?\nVálasz: Energiaátadás hőmérséklet-különbség miatt.\nKinetika: reakciósebességek tana\nA reaktor hőmérséklete 350 °C.\nKinetika: reakciósebességek tana'}]);
 const cards=generateStudyCards(input);
 assert.equal(cards.length,3);assert.equal(cards[0].kind,'qa');assert.equal(cards[0].page,7);
 assert.equal(cards[2].front,'A reaktor hőmérséklete […].');assert.equal(cards[2].back,'350 °C');
 assert.deepEqual(JSON.parse(studyNotes(input,'cards').content),cards);
});
test('does not make up missing explicit answers',()=>{
 assert.throws(()=>generateStudyCards('[{"page":1,"text":"Kérdés: Mi a reakciórend?"}]'),/No explicit/);
});
