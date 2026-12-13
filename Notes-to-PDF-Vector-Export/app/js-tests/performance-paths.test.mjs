import test from 'node:test';
import assert from 'node:assert/strict';
import {requiredMediaFiles} from '../assets/compose.js';
import {finishPdf} from '../assets/pdf-tools.js';
test('only media used by composition are selected for decompression',()=>{
 const info={metadata:{media_manifest:{entries:[{bind_id:1,file_name:'a.png'},{bind_id:2,file_name:'b.pdf'},{bind_id:3,file_name:'unused.jpg'},{bind_id:4,file_name:'thumbnail.png'}]}},note:{body:{object_spans:[{content:{Image:{media_id:1}}}]}}};
 const pages=[{background:{pdf_paper:[{media_id:2}]},webCards:[{thumbnail:4},{thumbnail:null}]}];
 assert.deepEqual([...requiredMediaFiles(info,pages)],['media/a.png','media/b.pdf','media/thumbnail.png']);
 assert.equal(requiredMediaFiles({metadata:{}},[]).size,0);
});
test('known trusted composed page count avoids a second PDF load on the unchanged path',async()=>{
 const bytes=new Uint8Array([1,2,3]);
 const r=await finishPdf(bytes,'',false,'',[],3);
 assert.equal(r.bytes,bytes);assert.deepEqual(r.indexes,[0,1,2]);
});
