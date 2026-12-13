import test from 'node:test';
import assert from 'node:assert/strict';
import {inkLines,recognizePage} from '../assets/handwriting.js';
const stroke=(x,y,profile='Pen')=>({geometry:{profile},stroke:{points:[{x,y},{x:x+10,y:y+15},{x:x+20,y}]}});
const replay={width:600,height:800,strokes:[stroke(10,30),stroke(35,30),stroke(10,90),stroke(35,90),stroke(10,30,'Highlighter')]};
test('separates lines and ignores highlighters',()=>{
 const lines=inkLines(replay);
 assert.equal(lines.length,2);
 assert.equal(lines[0].strokes.length,2);
 assert.equal(lines[1].y0,90);
});
test('recognition failure keeps other lines',async()=>{
 let i=0;
 const r=await recognizePage(replay,()=>{if(i++===0)throw Error('offline');return 'árvíztűrő';});
 assert.equal(r.failed,1);
 assert.equal(r.lines[0].text,'árvíztűrő');
});
test('blank/invalid notes do not invoke recognizer',async()=>{
 const r=await recognizePage({width:0,height:0,strokes:[]},()=>{throw Error('unexpected');});
 assert.deepEqual(r,{lines:[],failed:0});
});
