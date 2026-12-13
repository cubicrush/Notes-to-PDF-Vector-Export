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

test('continuous radical with roof recognizes enclosed operand',async()=>{
 const r=replay(stroke([15,40],[25,62],[38,20],[100,20]),stroke([50,30],[65,48]));
 const o=await recognizeMath(r,[0,0,100,100],()=> 'x');
 assert.equal(o.content,'\\sqrt{x}\n');
});
test('radical containing a fraction recursively recognizes both operands',async()=>{
 const r=replay(stroke([10,55],[20,110],[32,10],[150,10]),stroke([60,25],[70,42]),stroke([45,55],[130,55]),stroke([65,72],[75,90]));
 const answers=['a','b'];const o=await recognizeMath(r,[0,0,100,100],()=>answers.shift());
 assert.equal(o.content,'\\sqrt{\\frac{a}{b}}\n');
});
test('tick without roof and operand is not invented as a radical',async()=>{
 const r=replay(stroke([10,30],[20,55],[40,10],[45,5]));
 const o=await recognizeMath(r,[0,0,100,100],()=> 'v');
 assert.equal(o.content,'v\n');
});
test('nested fractions are retained as separate spatial structures',async()=>{
 const r=replay(stroke([50,20],[60,33]),stroke([20,50],[150,50]),stroke([75,66],[85,79]),stroke([55,90],[110,90]),stroke([78,105],[88,120]));
 const answers=['a','b','c'];const o=await recognizeMath(r,[0,0,100,100],()=>answers.shift());
 assert.equal(o.content,'\\frac{a}{\\frac{b}{c}}\n');
});

test('isolated square-bracketed matrix reads cells in row-major order',async()=>{
 const r=replay(stroke([22,20],[10,20],[10,140],[22,140]),stroke([140,20],[152,20],[152,140],[140,140]),
  stroke([45,42],[54,59]),stroke([100,42],[109,59]),stroke([45,98],[54,115]),stroke([100,98],[109,115]));
 const answers=['1','2','3','4'];const o=await recognizeMath(r,[0,0,100,100],()=>answers.shift());
 assert.equal(o.content,'\\begin{bmatrix}1 & 2 \\\\ 3 & 4\\end{bmatrix}\n');assert.equal(answers.length,0);
});
test('matrix missing a cell refuses to silently invent an entry',async()=>{
 const r=replay(stroke([22,20],[10,20],[10,140],[22,140]),stroke([140,140],[152,140],[152,20],[140,20]),
  stroke([45,42],[54,59]),stroke([100,42],[109,59]),stroke([45,98],[54,115]));
 await assert.rejects(recognizeMath(r,[0,0,100,100],()=> '1'),/Incomplete or ambiguous matrix/);
});
