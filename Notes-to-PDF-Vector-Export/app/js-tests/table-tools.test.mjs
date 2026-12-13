import test from 'node:test';
import assert from 'node:assert/strict';
import {gridStrokes,recognizeGrid,spreadsheetBytes,detectRuledGrid} from '../assets/table-tools.js';
import {unzipSync,strFromU8} from '../assets/fflate.js';
const replay={width:100,height:100,strokes:[
 {stroke:{points:[{x:10,y:10},{x:20,y:20}]}},
 {stroke:{points:[{x:60,y:10},{x:70,y:20}]}},
 {stroke:{points:[{x:0,y:50},{x:100,y:50}]}},
 {stroke:{points:[{x:10,y:70},{x:20,y:80}]}}
]};
const config={rows:2,cols:2,bounds:[0,0,100,100]};
test('calibrated grid isolates cells and discards boundary line',()=>{
 const r=gridStrokes(replay,config);assert.deepEqual(r.cells.map(x=>x.length),[1,1,1,0]);assert.equal(r.skipped,1);
});
test('recognizes cell content independently with a deterministic test recognizer',async()=>{
 let n=0;const r=await recognizeGrid(replay,config,()=>String(++n));
 assert.deepEqual(r.values,[['1','2'],['3','']]);assert.equal(r.recognized,3);
});
test('XLSX package contains numeric cells, safe literal formula strings and escaped text',()=>{
 const files=unzipSync(spreadsheetBytes([['1.5','001','=2+2','árvíz & <']]));
 const xml=strFromU8(files['xl/worksheets/sheet1.xml']);
 assert.match(xml,/<c r="A1"><v>1.5<\/v><\/c>/);
 assert.match(xml,/<c r="B1" t="inlineStr">/);
 assert.match(xml,/=2\+2/);assert.doesNotMatch(xml,/<f>/);
 assert.match(xml,/árvíz &amp; &lt;/);
 assert.ok(files['xl/workbook.xml']);
});

const line=(x,y,u,v)=>({stroke:{points:[{x,y},{x:u,y:v}]}});
test('manual uneven grid assigns correct cell widths and heights',()=>{
 const r=gridStrokes({width:100,height:100,strokes:[line(8,10,12,20),line(55,70,60,80)]},{bounds:[0,0,100,100],xEdges:[0,20,100],yEdges:[0,40,100]});
 assert.deepEqual(r.cells.map(a=>a.length),[1,0,0,1]);assert.deepEqual(r.dimensions[3],{width:80,height:60});
});
test('detects unequal ruled cells and a merged top row',()=>{
 const replay={width:100,height:100,strokes:[
  line(0,0,100,0),line(0,35,100,35),line(0,100,100,100),
  line(0,0,0,100),line(100,0,100,100),line(30,35,30,100),
  line(40,8,50,18),line(10,55,18,65),line(60,55,70,65)
 ]};
 const r=gridStrokes(replay,{bounds:[0,0,100,100],auto:true});
 assert.equal(r.rows,2);assert.equal(r.cols,2);assert.deepEqual(r.merges,[{row:0,col:0,endRow:0,endCol:1}]);
 assert.deepEqual(r.cells.map(a=>a.length),[1,0,1,1]);
 assert.equal(r.dimensions[0].width,100);
});
test('XLSX preserves a rectangular merged range',()=>{
 const xml=strFromU8(unzipSync(spreadsheetBytes([['Header',''],['A','B']],[{row:0,col:0,endRow:0,endCol:1}]))['xl/worksheets/sheet1.xml']);
 assert.match(xml,/<mergeCell ref="A1:B1"\/>/);
});

test('borderless table detects strong empty gutters with unequal cells',()=>{
 const replay={width:100,height:100,strokes:[line(8,10,15,20),line(18,10,24,20),line(60,12,70,23),line(10,65,21,75),line(65,65,76,76)]};
 const r=gridStrokes(replay,{bounds:[0,0,100,100],rows:2,cols:2,borderless:true});
 assert.deepEqual(r.cells.map(a=>a.length),[2,1,1,1]);
 assert.equal(r.merges.length,0);
});
test('borderless table rejects ambiguous equally sized gaps',()=>{
 const replay={width:100,height:100,strokes:[line(10,10,20,20),line(40,10,50,20),line(70,10,80,20)]};
 assert.throws(()=>gridStrokes(replay,{bounds:[0,0,100,100],rows:1,cols:2,borderless:true}),/Ambiguous/);
});

test('borderless inference estimates dimensions from clear separation of gap sizes',()=>{
 const r={width:200,height:200,strokes:[line(8,10,14,20),line(18,10,24,20),line(90,10,96,20),line(100,10,106,20),line(8,65,14,70),line(18,65,24,70),line(90,65,96,70),line(100,65,106,70),line(8,75,14,80),line(18,75,24,80),line(90,75,96,80),line(100,75,106,80)]};
 const out=gridStrokes(r,{bounds:[0,0,100,100],rows:0,cols:0,borderless:true});
 assert.equal(out.rows,2);assert.equal(out.cols,2);
});
test('automatic count refuses an equally spaced ambiguous projection',()=>{
 const replay={width:100,height:100,strokes:[line(10,10,20,20),line(40,10,50,20),line(70,10,80,20)]};
 assert.throws(()=>gridStrokes(replay,{bounds:[0,0,100,100],rows:1,cols:0,borderless:true}),/Cannot infer/);
});
