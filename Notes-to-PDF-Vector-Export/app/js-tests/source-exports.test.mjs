import test from 'node:test';
import assert from 'node:assert/strict';
import {extractStoredLatex,exportSourceSvg} from '../assets/source-exports.js';
test('walks stored object tree and extracts formula metadata without execution',()=>{
 const r=extractStoredLatex(q=>{
  if(q.kind==='page')return {layers:[{index:0}]};
  if(q.kind==='layer')return {objects:[{type:'Group',offset:1,children:1},{type:'Stroke',offset:9,children:0}]};
  if(q.offset===1)return {objects:[{type:'Formula',offset:2,children:0}]};
  if(q.offset===2)return {metadata:{latex:['x^2','\\frac{a}{b}','x^2']},objects:[]};
  throw Error('unexpected object');
 },0);
 assert.equal(r.content,'x^2\n\n\\frac{a}{b}\n');assert.match(r.summary,/2 stored/);
});
test('does not pretend to recognize ordinary handwriting',()=>{
 assert.throws(()=>extractStoredLatex(q=>q.kind==='page'?{layers:[{index:0}]}:{objects:[{type:'Stroke',offset:1,children:0}]},0),/No stored Formula/);
});
test('native SVG export preserves source vector data',()=>{
 const s='<svg xmlns="http://www.w3.org/2000/svg"><path d="M0 0 L1 1"/></svg>';
 assert.equal(exportSourceSvg(()=>({svg:s}),0).content,s);
 assert.throws(()=>exportSourceSvg(()=>({svg:'invalid'}),0),/SVG unavailable/);
});
