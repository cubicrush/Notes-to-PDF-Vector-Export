import test from 'node:test';
import assert from 'node:assert/strict';
import {PDFDocument,PDFName} from '../assets/pdf-lib.js';
import {selectPages,finishPdf,mergePdfs,editPdf,parseEditPlan} from '../assets/pdf-tools.js';
test('page range parser sorts and de-duplicates and rejects invalid input',()=>{
 assert.deepEqual(selectPages('5, 1-3, 3',6),[0,1,2,4]);
 assert.deepEqual(selectPages('',2),[0,1]);
 for(const x of ['0','5-3','7','1,','a','1.2','1-99999'])assert.throws(()=>selectPages(x,6));
});
test('selected PDF contains only requested pages and valid outline',async()=>{
 const src=await PDFDocument.create();
 for(const width of [100,200,300,400])src.addPage([width,500]);
 const r=await finishPdf(await src.save(),'2,4',true);
 const doc=await PDFDocument.load(r.bytes);
 assert.deepEqual(doc.getPages().map(p=>p.getWidth()),[200,400]);
 const outline=doc.catalog.lookup(PDFName.of('Outlines'));
 assert.equal(outline.lookup(PDFName.of('Count')).asNumber(),2);
 const first=outline.lookup(PDFName.of('First'));
 assert.equal(first.lookup(PDFName.of('Title')).decodeText(),'Page 2');
 assert.equal(first.lookup(PDFName.of('Dest')).get(0).toString(),doc.getPage(0).ref.toString());
});
test('merge keeps selected document order',async()=>{
 const docs=[];
 for(const width of [100,200]){const d=await PDFDocument.create();d.addPage([width,400]);docs.push(await d.save());}
 const original=globalThis.fetch;
 try{
  globalThis.fetch=async url=>new Response(docs[Number(url.split('/').at(-1))]);
  const r=await mergePdfs(2,true);
  const doc=await PDFDocument.load(r.bytes);
  assert.deepEqual(doc.getPages().map(p=>p.getWidth()),[100,200]);
 }finally{globalThis.fetch=original;}
});

test('manual chapter labels follow retained original pages after filtering',async()=>{
 const src=await PDFDocument.create();for(let i=0;i<5;i++)src.addPage();
 const r=await finishPdf(await src.save(),'2,4',true,'1: Intro\n2: Áttekintés\n4: Kinetika');
 const doc=await PDFDocument.load(r.bytes);
 const outline=doc.catalog.lookup(PDFName.of('Outlines'));
 const first=outline.lookup(PDFName.of('First')),next=first.lookup(PDFName.of('Next'));
 assert.equal(first.lookup(PDFName.of('Title')).decodeText(),'Áttekintés');
 assert.equal(next.lookup(PDFName.of('Title')).decodeText(),'Kinetika');
 assert.equal(next.lookup(PDFName.of('Dest')).get(0).toString(),doc.getPage(1).ref.toString());
});
test('invalid manual chapter references fail instead of silently pointing elsewhere',async()=>{
 const src=await PDFDocument.create();src.addPage();const bytes=await src.save();
 await assert.rejects(finishPdf(bytes,'',true,'2: Missing'),/Invalid/);
 await assert.rejects(finishPdf(bytes,'',true,'1: A\n1: B'),/duplicate/);
});

test('hierarchical chapter outline links child destinations and parents',async()=>{
 const src=await PDFDocument.create();for(let i=0;i<4;i++)src.addPage();
 const r=await finishPdf(await src.save(),'1-4',true,'1: # Chapter\n2: ## Subsection\n3: ### Detail\n4: # Next chapter');
 const doc=await PDFDocument.load(r.bytes),N=PDFName.of;
 const outline=doc.catalog.lookup(N('Outlines'));
 const first=outline.lookup(N('First')),child=first.lookup(N('First')),detail=child.lookup(N('First'));
 assert.equal(outline.lookup(N('Count')).asNumber(),4);
 assert.equal(first.lookup(N('Title')).decodeText(),'Chapter');
 assert.equal(first.lookup(N('Count')).asNumber(),2);
 assert.equal(child.lookup(N('Title')).decodeText(),'Subsection');
 assert.equal(detail.lookup(N('Dest')).get(0).toString(),doc.getPage(2).ref.toString());
 assert.equal(child.get(N('Parent')).toString(),outline.get(N('First')).toString());
});
test('auto headings require an explicit numeric prefix and skip prose',async()=>{
 const src=await PDFDocument.create();for(let i=0;i<3;i++)src.addPage();
 const r=await finishPdf(await src.save(),'',true,'@auto',['1. Introduction\nbody','1.1 Methods','ordinary prose']);
 const doc=await PDFDocument.load(r.bytes),N=PDFName.of;
 const first=doc.catalog.lookup(N('Outlines')).lookup(N('First'));
 assert.equal(first.lookup(N('Title')).decodeText(),'1. Introduction');
 assert.equal(first.lookup(N('First')).lookup(N('Title')).decodeText(),'1.1 Methods');
 assert.equal(first.lookup(N('Next')).lookup(N('Title')).decodeText(),'Page 3');
});

test('PDF edit plan preserves explicit order, repetition and rotations',()=>{
 assert.deepEqual(parseEditPlan('3,1-2@90,3@270',3),[{index:2,rotation:0},{index:0,rotation:90},{index:1,rotation:90},{index:2,rotation:270}]);
 for(const x of ['0','5','3-1','1@45','1,'])assert.throws(()=>parseEditPlan(x,3));
});
test('editing actual PDF preserves sizes, order and independent duplicate rotation',async()=>{
 const src=await PDFDocument.create();for(const w of [100,200,300])src.addPage([w,500]);
 const r=await editPdf(await src.save(),'3,1@90,3@180',true);
 const doc=await PDFDocument.load(r.bytes);
 assert.deepEqual(doc.getPages().map(p=>p.getWidth()),[300,100,300]);
 assert.deepEqual(doc.getPages().map(p=>p.getRotation().angle),[0,90,180]);
});
