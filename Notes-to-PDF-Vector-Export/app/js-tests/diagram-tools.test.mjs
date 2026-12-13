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
