import test from 'node:test';
import assert from 'node:assert/strict';
import {PDFDocument} from '../assets/pdf-lib.js';
import {composeNative,compose} from '../assets/compose.js';
test('continuous note path retains native pages and normalizes aspect ratio',async()=>{
 const src=await PDFDocument.create();src.addPage([300,900]);src.addPage([300,600]);
 const result=await compose(new Uint8Array(),await src.save(),{metadata:{page_mode:1}},[]);
 const doc=await PDFDocument.load(result.bytes);
 assert.deepEqual(doc.getPages().map(p=>p.getSize()),[{width:600,height:1800},{width:600,height:1200}]);
 assert.match(result.report.nativeFallback,/Continuous/);
});
test('extremely tall native page is scaled uniformly within PDF size limit',async()=>{
 const src=await PDFDocument.create();src.addPage([300,20000]);
 const r=await composeNative(await src.save(),[]);
 const p=(await PDFDocument.load(r.bytes)).getPage(0);
 assert.equal(p.getHeight(),14400);assert.ok(Math.abs(p.getWidth()-216)<1e-8);
});
