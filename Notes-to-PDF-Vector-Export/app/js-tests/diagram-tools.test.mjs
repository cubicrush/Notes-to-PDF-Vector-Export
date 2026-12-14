import test from 'node:test';
import assert from 'node:assert/strict';
import {diagramGraph,exportDrawio,suggestRegions} from '../assets/diagram-tools.js';
const stroke=(...xy)=>({stroke:{points:xy.map(([x,y])=>({x,y}))}});
const rect=(l,t,r,b)=>stroke([l,t],[r,t],[r,b],[l,b],[l,t]);
const replay=(...strokes)=>({width:400,height:300,strokes});
test('directed rectangular block graph has editable drawio edge',()=>{
 const r=replay(rect(20,80,100,150),rect(240,80,320,150),stroke([100,115],[240,115]),stroke([224,104],[240,115],[224,126]));
 const graph=diagramGraph(r);assert.equal(graph.nodes.length,2);assert.deepEqual(graph.edges,[{source:0,target:1}]);
 assert.match(exportDrawio(r).content,/source="n0" target="n1"/);
});
test('rejects line without arrowhead',()=>{
 assert.throws(()=>diagramGraph(replay(rect(20,80,100,150),rect(240,80,320,150),stroke([100,115],[240,115]))),/No unambiguous/);
});
test('regions separate distant ink and do not invent type',()=>{
 const r=JSON.parse(suggestRegions(replay(rect(20,20,100,100),stroke([280,220],[285,225]))).content);
 assert.equal(r.regions.length,2);assert.equal(r.regions[0].kind,'rectangular-object-candidate');assert.equal(r.regions[1].kind,'unclassified');
});

const plain={undirected:true};
const circle=(x,y,r)=>stroke(...Array.from({length:41},(_,k)=>[x+r*Math.cos(k*Math.PI/20),y+r*Math.sin(k*Math.PI/20)]));
test('crop before stroke budget, reject clipped blocks, filter invalid bounds',()=>{
 const r=replay(rect(20,80,100,150),rect(240,80,320,150),stroke([100,115],[240,115]),
   ...Array.from({length:510},()=>stroke([30,220],[45,235])));
 assert.throws(()=>diagramGraph(r,plain),/smaller/);
 const opts={undirected:true,bounds:[0,20,90,60]};
 const g=diagramGraph(r,opts);
 assert.deepEqual(g.edges,[{source:0,target:1,undirected:true}]);assert.equal(g.unassigned,0);
 assert.match(exportDrawio(r,opts).content,/startArrow=none;endArrow=none;/);
 assert.throws(()=>diagramGraph(r,{...opts,bounds:[10,20,90,60]}),/at least one block/);
 for(const bounds of [[0,0,100],[0,50,100,50],[0,0,NaN,100],[0,-1,100,99],[60,0,20,50],[0,0,101,100]]){
   assert.throws(()=>diagramGraph(r,{bounds}),/bounds/);
 }
});
test('crossed circle is editable, plain loop and stray diagonal do not imply a junction',()=>{
 const block=rect(200,40,300,120),line=stroke([80,80],[200,80]),ring=circle(50,80,30),
   up=stroke([30,100],[70,60]),down=stroke([30,60],[70,100]);
 for(const subset of [[],[up],[up,up]])assert.throws(()=>diagramGraph(replay(block,line,ring,...subset),plain));
 const r=replay(block,line,ring,up,down),g=diagramGraph(r,plain);
 assert.equal(g.nodes[1].shape,'crossed-circle');assert.equal(g.unassigned,0);
 assert.match(exportDrawio(r,plain).content,/value="×" style="ellipse;/);
});
test('separate elbow strokes and an output tap preserve an explicit feedback arrow',()=>{
 const r=replay(rect(40,40,100,90),rect(210,40,280,90),
   stroke([280,65],[380,65]),stroke([335,66],[335,200]),
   stroke([70,200],[335,200]),stroke([70,200],[70,90]),stroke([58,107],[70,90],[82,107]));
 const g=diagramGraph(r);
 assert.deepEqual(g.edges,[{source:1,target:0,points:[{x:335,y:65},{x:335,y:200},{x:70,y:200}]}]);
 assert.equal(g.unassigned,0);
 assert.match(exportDrawio(r).content,/<Array as="points"><mxPoint x="335" y="65"\/>/);
});
test('single bent stroke keeps its waypoints in the direction of the arrow',()=>{
 const r=replay(rect(20,40,80,90),rect(200,40,260,90),
   stroke([50,90],[50,210],[230,210],[230,90]),stroke([38,107],[50,90]),stroke([62,107],[50,90]));
 assert.deepEqual(diagramGraph(r).edges,[{source:1,target:0,points:[{x:230,y:210},{x:50,y:210}]}]);
});
test('no links through an intervening block, a crossing, a fork or a double-headed arrow',()=>{
 const a=rect(20,20,80,80),b=rect(260,20,320,80);
 const through=replay(a,b,rect(120,20,200,80),stroke([80,50],[260,50]));
 const crossing=replay(a,rect(150,160,210,210),stroke([80,50],[230,50]),stroke([180,160],[180,10]));
 const fork=replay(a,b,rect(150,160,210,210),stroke([80,50],[180,50]),stroke([180,50],[260,50]),stroke([180,160],[180,50]));
 const both=replay(a,b,stroke([80,50],[260,50]),stroke([94,38],[80,50],[94,62]),stroke([246,38],[260,50],[246,62]));
 for(const r of [through,crossing,fork,both])assert.throws(()=>diagramGraph(r,plain),/No unambiguous/);
});
test('isolated entries, annotations and open rectangle outlines remain unassigned',()=>{
 const r=replay(rect(20,80,100,150),rect(240,80,320,150),stroke([100,115],[240,115]),
    stroke([40,90],[60,100],[45,100]),stroke([240,250],[305,250],[305,195],[240,195],[240,220]),
    stroke([320,115],[395,115]),stroke([365,60],[365,180]));
 const g=diagramGraph(r,plain);
 assert.equal(g.nodes.length,2);assert.equal(g.edges.length,1);assert.equal(g.unassigned,4);
});
