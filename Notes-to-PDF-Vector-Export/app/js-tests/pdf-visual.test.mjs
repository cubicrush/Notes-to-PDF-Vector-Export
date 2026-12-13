import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,writeFileSync,readFileSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {execFileSync} from 'node:child_process';
import {PDFDocument,rgb} from '../assets/pdf-lib.js';
import {editPdf} from '../assets/pdf-tools.js';
test('page reordering preserves actual rendered pixels',async()=>{
 const folder=mkdtempSync(join(tmpdir(),'notes-visual-'));
 try{
  const doc=await PDFDocument.create();
  for(const color of [rgb(1,0,0),rgb(0,0,1)]){
   const page=doc.addPage([180,240]);
   page.drawRectangle({x:10,y:15,width:120,height:190,color});
   page.drawLine({start:{x:0,y:0},end:{x:175,y:235},thickness:2,color:rgb(0,0,0)});
  }
  const bytes=await doc.save(),edited=await editPdf(bytes,'2,1');
  const a=join(folder,'original.pdf'),b=join(folder,'edited.pdf');
  writeFileSync(a,bytes);writeFileSync(b,edited.bytes);
  const render=(pdf,n,name)=>{
   const prefix=join(folder,name);
   execFileSync('pdftoppm',['-f',String(n),'-l',String(n),'-r','96','-singlefile',pdf,prefix]);
   return readFileSync(prefix+'.ppm');
  };
  assert.deepEqual(render(a,2,'a2'),render(b,1,'b1'));
  assert.deepEqual(render(a,1,'a1'),render(b,2,'b2'));
 }finally{rmSync(folder,{recursive:true,force:true});}
});
