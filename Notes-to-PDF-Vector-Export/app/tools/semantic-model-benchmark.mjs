import {writeFileSync} from 'node:fs';
import {resolve} from 'node:path';
import {pipeline,env} from '@huggingface/transformers';
import {rankSemantic} from '../assets/semantic-tools.js';
const [root,report]=process.argv.slice(2);
env.allowRemoteModels=false;env.allowLocalModels=true;env.localModelPath=resolve(root)+'/';
const start=performance.now(),model=await pipeline('feature-extraction','Xenova/paraphrase-multilingual-MiniLM-L12-v2',{device:'cpu',dtype:'q8',local_files_only:true});
const pages=[{title:'Kinetika',page:3,text:'Higher temperature usually increases chemical reaction rates.'},{title:'Logistics',page:8,text:'A warehouse stores finished products and manages shipments.'},{title:'Control',page:12,text:'A feedback controller compares the measured output with a setpoint.'}];
try{
 const r=await rankSemantic('Hogyan befolyásolja a hőmérséklet a kémiai reakció sebességét?',pages,async text=>(await model(text,{pooling:'mean',normalize:true})).data);
 writeFileSync(report,JSON.stringify({elapsedMs:performance.now()-start,peakRssKiB:process.resourceUsage().maxRSS,...r},null,2));
 if(r.results[0]?.title!=='Kinetika')process.exitCode=1;
}finally{await model.dispose();}
