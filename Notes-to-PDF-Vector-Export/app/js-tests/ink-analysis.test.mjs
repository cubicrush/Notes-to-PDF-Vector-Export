import test from 'node:test';
import assert from 'node:assert/strict';
import {digitizePlot,skeletalMol,relabelMol,reactionRxn,labeledMol,neutralMoleculeProperties} from '../assets/ink-analysis.js';
const replay=lines=>({width:600,height:800,strokes:lines.map(points=>({geometry:{profile:'Pen'},stroke:{points:points.map(([x,y])=>({x,y}))}}))});
test('linear graph calibration maps source coordinates into data units',()=>{
 const r=digitizePlot(replay([[[50,450],[450,450]],[[50,450],[50,50]],[[50,450],[250,250],[450,50]]]),{xmin:0,xmax:10,ymin:0,ymax:20});
 assert.match(r.content,/1,5,10/);assert.match(r.content,/1,10,20/);
});
test('skeletal chain emits V2000 carbon graph and refuses disconnected drawings',()=>{
 const r=skeletalMol(replay([[[100,100],[150,70],[200,100]]]));
 assert.match(r.summary,/3 candidate carbon atoms, 2 single bonds/);
 assert.match(r.content,/  3  2/);assert.match(r.content,/M  END/);
 assert.throws(()=>skeletalMol(replay([[[100,100],[150,70]],[[300,300],[350,350]]])),/Disconnected/);
});
test('single-bond carbon ring closes into a cycle',()=>{
 const r=skeletalMol(replay([[[100,100],[150,70],[200,100],[200,160],[150,190],[100,160],[100,100]]]));
 assert.match(r.summary,/6 candidate carbon atoms, 6 single bonds/);
});

test('logarithmic axes map midpoint to geometric rather than arithmetic mean',()=>{
 const r=digitizePlot(replay([[[50,450],[450,450]],[[50,450],[50,50]],[[50,450],[250,250],[450,50]]]),{xmin:1,xmax:100,ymin:1,ymax:10000,xlog:true,ylog:true});
 assert.match(r.content,/1,10,100/);
 assert.throws(()=>digitizePlot(replay([]),{xmin:0,xmax:100,ymin:1,ymax:10,xlog:true}),/positive/);
});
test('manual page-percentage calibration works without drawn axes',()=>{
 const r=digitizePlot(replay([[[60,400],[300,240],[540,80]]]),{xmin:0,xmax:10,ymin:0,ymax:20,manual:[10,50,90,10]});
 assert.match(r.content,/1,5,10/);
});

test('optional parallel-bond recognition emits double and triple bond order',()=>{
 const double=replay([[[100,100],[200,100]],[[115,114],[185,114]]]);
 const d=skeletalMol(double,{multipleBonds:true});assert.match(d.summary,/2 candidate carbon atoms, 0 single, 1 double, 0 triple/);assert.match(d.content,/  1  2  2  0/);
 const triple=replay([[[100,100],[200,100]],[[115,114],[185,114]],[[115,86],[185,86]]]);
 assert.match(skeletalMol(triple,{multipleBonds:true}).summary,/0 single, 0 double, 1 triple/);
 assert.throws(()=>skeletalMol(double),/Disconnected/);
});
test('parallel heuristic refuses an invalid carbon valence',()=>{
 const r=replay([[[100,100],[200,100]],[[115,114],[185,114]],[[115,86],[185,86]],[[100,100],[70,50]],[[100,100],[60,150]]]);
 assert.throws(()=>skeletalMol(r,{multipleBonds:true}),/Invalid carbon valence/);
});

test('scatter plot exports isolated point centroids and ignores curves and boundary ticks',()=>{
 const r=digitizePlot(replay([[[50,450],[450,450]],[[50,450],[50,50]],[[250,250]],[[348,150],[352,150]],[[50,350],[55,350]],[[100,400],[200,300],[300,200]]]),{xmin:0,xmax:10,ymin:0,ymax:20,scatter:true});
 assert.match(r.content,/^point,x,y\n1,5,10\n2,7.5,15\n$/);
});
test('manual neutral heteroatom relabeling preserves bonds and MOL columns',()=>{
 const original=skeletalMol(replay([[[100,100],[150,70],[200,100]]]));
 const r=relabelMol(original.content,'2: O, 3: Cl');
 const lines=r.content.split('\n'),before=original.content.split('\n');
 assert.equal(lines[5].slice(31,34).trim(),'O');
 assert.equal(lines[6].slice(31,34).trim(),'Cl');
 assert.deepEqual(lines.slice(7),before.slice(7));
 assert.throws(()=>relabelMol(original.content,'2: F'),/exceeds supported neutral valence/);
 assert.throws(()=>relabelMol(original.content,'2: O, 2: N'),/duplicate/);
 assert.throws(()=>relabelMol(original.content,'0: O'),/Invalid/);
});
test('a neutral oxygen cannot be assigned to a triple bond',()=>{
 const original=skeletalMol(replay([[[100,100],[200,100]],[[115,114],[185,114]],[[115,86],[185,86]]]),{multipleBonds:true});
 assert.throws(()=>relabelMol(original.content,'1: O'),/exceeds supported neutral valence/);
 assert.match(relabelMol(original.content,'1: N').content,/ N /);
});

test('reaction candidate detects arrow direction and exports two MOL blocks',()=>{
 const r=replay([[[30,150],[75,120],[110,150]],[[180,150],[320,150]],[[292,125],[320,150],[292,175]],[[380,150],[440,150]]]);
 const result=reactionRxn(r);
 assert.match(result.content,/^\$RXN\n/);assert.match(result.content,/\n  1  1\n/);
 assert.equal(result.content.split('$MOL').length,3);
 assert.match(result.content.split('$MOL')[1],/\n  3  2/);
});
test('reaction arrow pointing left reverses reactant and product',()=>{
 const r=replay([[[30,150],[75,120],[110,150]],[[180,150],[320,150]],[[208,125],[180,150],[208,175]],[[380,150],[440,150]]]);
 assert.match(reactionRxn(r).content.split('$MOL')[1],/\n  2  1/);
});
test('reaction refuses a shaft without arrowhead',()=>{
 assert.throws(()=>reactionRxn(replay([[[30,150],[75,120]],[[180,150],[320,150]],[[380,150],[440,150]]])),/unambiguous/);
});

test('explicit isolated plus signs separate multiple reactants and products',()=>{
 const r=replay([[[12,150],[45,128]],[[75,142],[75,158]],[[67,150],[83,150]],[[105,150],[142,122]],
 [[180,150],[320,150]],[[292,125],[320,150],[292,175]],
 [[350,150],[385,125]],[[415,142],[415,158]],[[407,150],[423,150]],[[455,150],[490,130]]]);
 const result=reactionRxn(r);
 assert.match(result.content,/\n  2  2\n/);assert.equal(result.content.split('$MOL').length,5);
});
test('disconnected skeletons without a plus sign are still rejected',()=>{
 const r=replay([[[12,150],[45,128]],[[105,150],[142,122]],
 [[180,150],[320,150]],[[292,125],[320,150],[292,175]],[[380,150],[440,150]]]);
 assert.throws(()=>reactionRxn(r),/Disconnected/);
});

test('selected terminal atom label is OCRed and attached to unique endpoint',async()=>{
 const r=replay([[[100,100],[180,100]],[[192,92],[202,92],[202,108],[192,108],[192,92]]]);
 const result=await labeledMol(r,[[31.5,11,35,14]],()=> 'O');
 assert.equal(result.content.split('\n')[5].slice(31,34).trim(),'O');
 assert.match(result.summary,/1 terminal atom label/);
});
test('label region crossing a bond is rejected',async()=>{
 const r=replay([[[100,100],[180,100]],[[192,92],[202,92],[202,108],[192,108],[192,92]]]);
 await assert.rejects(labeledMol(r,[[25,10,35,15]],()=> 'O'),/crosses/);
});
test('neutral formula and molar mass are calculated after correction',()=>{
 const raw=skeletalMol(replay([[[100,100],[150,70],[200,100]]]));
 const result=neutralMoleculeProperties(relabelMol(raw.content,'3: O').content);
 assert.equal(result.formula,'C2H6O');assert.ok(Math.abs(result.mass-46.069)<.001);
 assert.throws(()=>neutralMoleculeProperties(relabelMol(raw.content,'3: S').content),/ambiguous/);
});
