import test from 'node:test';
import assert from 'node:assert/strict';
import {gridStrokes,recognizeGrid,spreadsheetBytes} from '../assets/table-tools.js';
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
