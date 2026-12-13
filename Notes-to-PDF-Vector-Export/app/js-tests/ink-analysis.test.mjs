import test from 'node:test';
import assert from 'node:assert/strict';
import {digitizePlot,skeletalMol} from '../assets/ink-analysis.js';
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
