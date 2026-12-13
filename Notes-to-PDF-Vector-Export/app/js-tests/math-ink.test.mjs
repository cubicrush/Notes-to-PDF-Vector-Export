import test from 'node:test';
import assert from 'node:assert/strict';
import {recognizeMath,linearLatex} from '../assets/math-ink.js';
const stroke=(...xy)=>({stroke:{points:xy.map(([x,y])=>({x,y}))}});
const replay=(...strokes)=>({width:200,height:200,strokes});
test('linear Unicode operators and Greek characters become safe LaTeX',()=>{
 assert.equal(linearLatex('α×x²=π'),'\\alpha \\times x^{2}=\\pi');
 assert.throws(()=>linearLatex('\\input'),/Unsupported/);
});
test('spatial fraction invokes recognizer separately for numerator and denominator',async()=>{
 const r=replay(stroke([50,20],[60,35]),stroke([25,60],[100,60]),stroke([55,82],[65,100]));
 const answers=['a','b'];const o=await recognizeMath(r,[0,0,100,100],()=>answers.shift());
 assert.equal(o.content,'\\frac{a}{b}\n');assert.match(o.summary,/1 spatial/);
});
test('right-hand superscript and subscript are separated from taller base',async()=>{
 const r=replay(stroke([20,50],[30,100]),stroke([35,35],[42,50]),stroke([35,100],[42,113]));
 const answers=['x','i','2'];const o=await recognizeMath(r,[0,0,100,100],()=>answers.shift());
 assert.equal(o.content,'x_{i}^{2}\n');
});
test('refuses clipped strokes rather than silently dropping a symbol',async()=>{
 await assert.rejects(recognizeMath(replay(stroke([20,20],[150,100])),[0,0,50,100],()=> 'x'),/crosses/);
});
