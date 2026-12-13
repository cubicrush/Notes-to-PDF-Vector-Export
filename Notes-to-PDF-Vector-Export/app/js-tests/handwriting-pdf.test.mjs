import test from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync,writeFileSync,mkdtempSync,rmSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {execFileSync} from 'node:child_process';
import {PDFDocument} from '../assets/pdf-lib.js';
import fontkit from '../assets/fontkit.js';
import {appendHandwritingText} from '../assets/compose.js';

test('invisible Unicode text is searchable without changing page pixels',async()=>{
 const folder=mkdtempSync(join(tmpdir(),'ink-pdf-'));
 try{
  let doc=await PDFDocument.create();
  let p=doc.addPage([300,400]);
  p.drawLine({start:{x:20,y:340},end:{x:190,y:350},thickness:2});
  const base=join(folder,'base.pdf'),ink=join(folder,'ink.pdf');
  writeFileSync(base,await doc.save());
  // pdf-lib content streams can cache their compressed bytes after saving.
  doc=await PDFDocument.load(readFileSync(base));
  p=doc.getPage(0);
  doc.registerFontkit(fontkit);
  const bytes=readFileSync(new URL('../assets/Roboto-Regular.ttf',import.meta.url));
  const f=await doc.embedFont(bytes,{subset:true});
  assert.equal(appendHandwritingText(p,[{text:'árvíztűrő tükörfúrógép',x0:20,x1:190,y0:40,y1:60}],f,new Set(f.getCharacterSet()),1,400),1);
  writeFileSync(ink,await doc.save());
  const extracted=execFileSync('pdftotext',[ink,'-'],{encoding:'utf8'});
  assert.ok(extracted.includes('árvíztűrő tükörfúrógép'),extracted);
  for(const name of ['base','ink'])execFileSync('pdftoppm',['-r','100','-singlefile',join(folder,name+'.pdf'),join(folder,name)]);
  assert.deepEqual(readFileSync(join(folder,'base.ppm')),readFileSync(join(folder,'ink.ppm')));
 }finally{rmSync(folder,{recursive:true,force:true});}
});
