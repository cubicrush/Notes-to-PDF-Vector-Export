import {writeFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {pipeline,env} from '@huggingface/transformers';
import {rankSemantic} from '../assets/semantic-tools.js';
const [root,report]=process.argv.slice(2);
env.allowRemoteModels=false;env.allowLocalModels=true;env.localModelPath=resolve(root)+'/';
const start=performance.now(),model=await pipeline('feature-extraction','Xenova/paraphrase-multilingual-MiniLM-L12-v2',{device:'cpu',dtype:'q8',local_files_only:true});
const pages=[{title:'Kinetika',page:3,text:'Higher temperature usually increases chemical reaction rates.'},{title:'Logistics',page:8,text:'A warehouse stores finished products and manages shipments.'},{title:'Control',page:12,text:'A feedback controller compares the measured output with a setpoint.'},{title:'Desztilláció',page:15,text:'A rektifikáló oszlopban gőz és folyadék érintkezése révén választhatók szét a komponensek.'}];
const cases=[
 ['Hogyan befolyásolja a hőmérséklet a kémiai reakció sebességét?','Kinetika'],
 ['Where are completed goods kept before distribution?','Logistics'],
 ['What compares a measurement to a target value?','Control'],
 ['How are components separated by vapor-liquid contact?','Desztilláció']
],results=[];
try{
 for(const [query,expected] of cases){
  const r=await rankSemantic(query,pages,async text=>(await model(text,{pooling:'mean',normalize:true})).data);
  results.push({query,expected,actual:r.results[0]?.title,passed:r.results[0]?.title===expected,results:r.results});
 }
 const passed=results.filter(x=>x.passed).length;
 writeFileSync(report,JSON.stringify({elapsedMs:performance.now()-start,peakRssKiB:process.resourceUsage().maxRSS,passed,total:results.length,results},null,2));
 if(passed!==results.length)process.exitCode=1;
}finally{await model.dispose();}
