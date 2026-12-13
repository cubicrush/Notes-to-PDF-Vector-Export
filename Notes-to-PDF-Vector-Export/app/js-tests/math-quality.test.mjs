import test from 'node:test';
import assert from 'node:assert/strict';
import {prepareFormulaImage,comparableLatex,checkLatexCandidate,structuralLatex,editableMathCandidate} from '../assets/math-quality.js';
test('ink is cropped, scaled proportionately and padded in normalized mean',()=>{
 const pixels=new Uint8Array(100*100).fill(255);
 for(let y=45;y<55;y++)for(let x=30;x<70;x++)pixels[y*100+x]=0;
 const a=prepareFormulaImage(pixels,100,100);
 assert.equal(a.length,448*448);assert.equal(a[50*448+224],0);assert.equal(a[224*448+224],243);assert.equal(a[0],0);
 assert.throws(()=>prepareFormulaImage(new Uint8Array(4).fill(255),2,2),/Empty/);
});
test('math normalization never erases a duplicated variable or wrong value',()=>{
 assert.equal(comparableLatex('\\[ x+1=2 \\]'),'x+1=2');
 assert.notEqual(comparableLatex('\\[aa+b=c\\]'),'a+b=c');
 assert.notEqual(comparableLatex('x+1=3'),'x+1=2');
});
test('rejects broken and looping decodes, preserves valid fractions',()=>{
 assert.equal(checkLatexCandidate('\\frac{a}{b}').valid,true);
 assert.equal(checkLatexCandidate('\\frac{a}{b').valid,false);
 assert.equal(checkLatexCandidate('}x').valid,false);
 assert.equal(checkLatexCandidate('\\mathtt{x}'.repeat(20)).valid,false);
});

test('structural comparison preserves scripts, macro arguments and wrong symbols',()=>{
 assert.equal(structuralLatex('E=m{c}^{2}'),structuralLatex('E=mc^{2}'));
 assert.notEqual(structuralLatex('E=m{c}^{3}'),structuralLatex('E=mc^{2}'));
 assert.notEqual(structuralLatex('x_{c}^{2}'),structuralLatex('xc^{2}'));
 assert.equal(structuralLatex('\\mathrm{c}^{2}'),'\\mathrm{c}^{2}');
 assert.notEqual(structuralLatex('x_{2}'),structuralLatex('x^{2}'));
});

test('simple equation typography is cleaned without changing mathematical characters',()=>{
 assert.deepEqual(editableMathCandidate('\\[\\mbox{dC/dt = -kC}\\]'),{content:'\\[dC/dt=-kC\\]',changed:true});
 assert.equal(editableMathCandidate('\\[\\Delta\\text{T = T}_{2}\\text{ - T}_{1}\\]').content,'\\[\\Delta T=T_{2}-T_{1}\\]');
});
test('prose, standalone units and ambiguous script groups are left unchanged',()=>{
 for(const raw of ['x=\\text{heat transfer}','\\text{kg/mol}','x=\\text{AB+CD}_{2}','x=\\text{a b+c}','x=\\text{a+\\frac{b}{c}}','x=\\mathrm{kg}\\text{/s}'])assert.equal(editableMathCandidate(raw).changed,false);
});
