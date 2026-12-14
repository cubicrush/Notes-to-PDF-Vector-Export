import init, { DocumentSession } from './sdocx.js';
import { compose, composeNative, decodeCard } from './compose.js';
import { unzipSync } from './fflate.js';
import { recognizePage } from './handwriting.js';
import { finishPdf, mergePdfs, editPdf } from './pdf-tools.js';
import { digitizePlot, skeletalMol, relabelMol, reactionRxn, labeledMol, neutralMoleculeProperties } from './ink-analysis.js';
import { analyzePlotCsv, studyNotes, arrheniusReport } from './science-tools.js';
import { extractStoredLatex, exportSourceSvg } from './source-exports.js';
import { recognizeGrid, spreadsheetBytes } from './table-tools.js';
import { recognizeMath,formulaPixels } from './math-ink.js';
import { exportDrawio,suggestRegions } from './diagram-tools.js';

const diagnosticFields = [
    'text_diagnostics', 'object_diagnostics', 'geometry_diagnostics',
    'background_diagnostics', 'paint_diagnostics',
];

export async function convert(bytes, {fontBytes,onRendered,recognizeInk,onInkProgress,onProgress,cancelled=()=>false} = {}) {
    if (!fontBytes) {const r=await fetch(new URL("./Roboto-Regular.ttf",import.meta.url));if(!r.ok)throw new Error("Could not load the font.");fontBytes=new Uint8Array(await r.arrayBuffer());}
    let session = new DocumentSession(bytes);
    try {
        const pages = Uint32Array.from({ length: session.page_count }, (_, index) => index);
        if (!pages.length) throw new Error('This note has no exportable pages.');
        const info=JSON.parse(session.debug('{"kind":"document"}'));
        const pageInfo=[];
        for(let i=0;i<pages.length;i++){
            if(cancelled())throw Error('Export cancelled.');
            const p=JSON.parse(session.debug(JSON.stringify({kind:'page',page:i,compositionOnly:true})));
            // Legacy WASM engines ignore the flag and still include strokes.
            p.semanticObjects=(p.semanticObjects||[]).filter(o=>o.content?.Element);
            pageInfo.push(p);
            onProgress?.('Inspecting pages',i+1,pages.length);
        }
        let inkCount=0,inkFailed=0;
        if(recognizeInk){
            for(let i=0;i<pageInfo.length;i++){
                try{
                    if(cancelled())throw Error('Export cancelled.');
                    onInkProgress?.(i,pageInfo.length);
                    const replay=JSON.parse(session.debug(JSON.stringify({kind:'replay',inkOnly:true,page:i})));
                    const recognized=await recognizePage(replay,(...args)=>{if(cancelled())return '';return recognizeInk(...args);});
                    pageInfo[i].handwriting=recognized.lines;
                    inkCount+=recognized.lines.length;inkFailed+=recognized.failed;
                    onInkProgress?.(i+1,pageInfo.length);
                }catch{inkFailed++;}
            }
        }
        if(cancelled())throw Error('Export cancelled.');
        onProgress?.('Rendering PDF',0,0);
        const issues=info.diagnostics.diagnostics.filter(d=>d.code==='UnsupportedObjectType'&&/Web \(type 13\)/.test(d.message));
        if(issues.length){const cardPages=new Set(issues.map(issue=>issue.archive_entry));
          const entries=unzipSync(bytes,{filter:f=>cardPages.has(f.name)&&f.name.endsWith('.page')});
          for(const issue of issues){const i=info.metadata.page_ids.indexOf(issue.archive_entry.replace(/\.page$/,''));const m=issue.message.match(/at 0x([0-9a-f]+)/i);if(i<0||!m)throw new Error('Unknown web card.');const obj=JSON.parse(session.debug(JSON.stringify({kind:'object',page:i,offset:parseInt(m[1],16)})));(pageInfo[i].webCards ||= []).push(decodeCard(entries[issue.archive_entry],obj));}}
        session.release_debug_source?.();
        const overlay=info.metadata.page_mode===0&&typeof session.render_pdf_overlay_with_progress==='function';
        const canStop=typeof session.render_pdf_cancellable==='function';
        let written=0;
        const reportProgress=p=>{
            if(!onProgress)return;
            // Each SVG scene also has its own preparation and finalization.
            // Report only document counters so the Android ETA does not reset
            // hundreds of times during a long export.
            if(canStop){
                if(p.stage==='writingPdf'){
                    written=p.completed;
                    onProgress('Writing PDF',written,pages.length);
                }else if(p.stage==='finalizing'&&written===pages.length){
                    onProgress('Finalizing PDF',0,0);
                }
                return;
            }
            const phase={preparing:'Preparing render',rendering:'Rendering PDF',writingPdf:'Writing PDF',finalizing:'Finalizing PDF'}[p.stage]||'Rendering PDF';
            const done=Number(p.completed),total=Number(p.total);
            onProgress(phase,Number.isSafeInteger(done)&&done>=0?Math.min(done,2147483647):0,Number.isSafeInteger(total)&&total>0?Math.min(total,2147483647):0);
        };
        const output=canStop?session.render_pdf_cancellable(pages,overlay,reportProgress,cancelled)
            :overlay?session.render_pdf_overlay_with_progress(pages,reportProgress)
            :onProgress&&typeof session.render_pdf_pages_detailed_with_progress==='function'
            ?session.render_pdf_pages_detailed_with_progress(pages,'auto',reportProgress)
            :session.render_pdf_pages_detailed(pages,'auto');
        if (!(output.bytes instanceof Uint8Array)) throw new Error('PDF generation failed.');
        const affected = output.pages.flatMap((page, index) =>
            diagnosticFields.some(field => page[field]?.length) ? [index + 1] : []);
        const { diagnostics } = info;
        const missingImages = diagnostics.diagnostics.some(issue => issue.code === 'UnresolvedImageMedia');
        if(onRendered)onRendered(output.bytes,info,pageInfo,{overlay});
        // serde-wasm-bindgen serialized bytes and page reports are JS-owned copies.
        session.free();session=null;
        if(cancelled())throw Error('Export cancelled.');
        onProgress?.('Composing PDF',0,0);
        let fixed;
        try{fixed=await compose(bytes,output.bytes,info,pageInfo,{fontBytes,overlay,cancelled,onProgress});}
        catch(error){
            // Preserve the Rust renderer's output rather than aborting on a known
            // optional JavaScript enhancement. Never suppress arbitrary errors.
            const message=String(error?.message||error);
            if(!/^(Multiple PDF backgrounds|The PDF background does not cover|Rotated PDF background|Rotated inline image|Invalid image crop|The image page could not be identified|Missing media:|The page background could not be identified safely)/.test(message))throw error;
            fixed=await composeNative(output.bytes,pageInfo,{fontBytes,overlay,cancelled,reason:message+' Native rendering used; some elements may differ.'});
        }
        if(cancelled())throw Error('Export cancelled.');
        return { bytes: fixed.bytes, pages: fixed.report.pages, affected, missingImages, textPages:pageInfo.slice(0,fixed.report.pages).map(p=>(p.handwriting||[]).map(l=>l.text).join('\n')), report:fixed.report, inkCount:fixed.report.handwritingLines||0, inkFailed:inkFailed+Math.max(0,inkCount-(fixed.report.handwritingLines||0)) };
    } finally {
        session?.free();
    }
}

export async function start(bridge) {
    try {
        await init();
    } catch (error) {
        if (typeof bridge.startupFailed === 'function') bridge.startupFailed();
        else bridge.error('Could not start the PDF engine. Update Android System WebView.', String(error));
        return;
    }

    // WebView can give evaluateJavascript an about:blank base. Resolve only
    // these fixed module paths here, in the engine's own ES module context.
    const models=Object.freeze({
        formula:()=>import('./math-neural.js'),
        quality:()=>import('./math-quality.js'),
        assistant:()=>import('./assistant-neural.js'),
        semantic:()=>import('./semantic-neural.js')
    });
    globalThis.notesModelModules=models;
    const cancelled=()=>bridge.isCancelled();
    const onProgress=(phase,done,total)=>bridge.workProgress(phase,done,total);
    function write(bytes){
        if(cancelled())throw Error('Export cancelled.');
        if(!bridge.begin())throw Error('Could not open the temporary PDF.');
        const chunkSize=24*1024;
        for(let offset=0;offset<bytes.length;offset+=chunkSize){
            if(cancelled())throw Error('Export cancelled.');
            if(!bridge.chunk(btoa(String.fromCharCode(...bytes.subarray(offset,offset+chunkSize)))))throw Error('Could not write temporary PDF.');
        }
    }
    globalThis.exportNote = async (language='',spec='',bookmarks=false,chapters='') => {
        try {
            const response=await fetch('/note',{cache:'no-store'});
            if(!response.ok)throw Error('The selected file could not be read.');
            const noteBytes=new Uint8Array(await response.arrayBuffer());
            const enabled=!!language&&bridge.prepareInk(language);
            const result=await convert(noteBytes,{
                cancelled,onProgress,
                ...(enabled?{recognizeInk:(strokes,width,height)=>bridge.recognizeInk(JSON.stringify(strokes),width,height),
                onInkProgress:(page,total)=>onProgress('Recognizing handwriting',page,total)}:{})
            });
            const selected=await finishPdf(result.bytes,spec,bookmarks,chapters,result.textPages,result.pages);
            const inkReport=[result.report.nativeFallback,!language?'':!enabled?'Handwriting model unavailable; normal PDF created.':'Handwriting: '+result.inkCount+' text regions in PDF, '+result.inkFailed+' skipped or failed. Recognition may contain errors.'].filter(Boolean).join('\n');
            const selectedText=selected.indexes.map(i=>({page:i+1,text:result.textPages[i]||''})).filter(p=>p.text.trim());
            const encoded=JSON.stringify(selectedText);
            if(encoded.length<=2000000)bridge.setRecognizedText(encoded);
            else onProgress('Recognized text exceeds export limit',0,0);
            write(selected.bytes);
            const affected=selected.indexes.flatMap((original,output)=>result.affected.includes(original+1)?[output+1]:[]).slice(0,15).join(', ');
            bridge.finish(selected.indexes.length,affected,result.missingImages,inkReport);
        }catch(error){bridge.error('Could not convert the note.',String(error));}
    };
    globalThis.mergeSelectedPdfs=async (count,bookmarks)=>{
        try{
            const r=await mergePdfs(count,bookmarks,(done,total)=>onProgress('Merging PDFs',done,total),cancelled);
            write(r.bytes);
            bridge.finish(r.pages,'',false,'');
        }catch(error){bridge.error('Could not merge PDFs.',String(error));}
    };
    globalThis.editSelectedPdf=async (spec,bookmarks)=>{
        try{
            const response=await fetch('/merge/0',{cache:'no-store'});
            if(!response.ok)throw Error('Could not read PDF.');
            const r=await editPdf(await response.arrayBuffer(),spec,bookmarks);
            write(r.bytes);bridge.finish(r.pages,'',false,'');
        }catch(error){bridge.error('Could not edit PDF.',String(error));}
    };
    globalThis.localAssistant=async query=>{
        try{
            const pages=JSON.parse(bridge.semanticPages());
            const {answerLocalQuestion}=await models.assistant();
            const r=await answerLocalQuestion(query,pages,onProgress,()=>bridge.isCancelled());
            bridge.analysisResult('md',r.content,r.summary);
        }catch(error){bridge.analysisResult('md','',String(error));}
    };
    globalThis.clearSemanticCache=async()=>{const {clearSemanticCache}=await models.semantic();clearSemanticCache();};
    globalThis.semanticSearch=async query=>{
        try{
            const pages=JSON.parse(bridge.semanticPages());
            const {searchLocalSemantics}=await models.semantic();
            const r=await searchLocalSemantics(query,pages,(done,total)=>onProgress('Semantic indexing',done,total),()=>bridge.isCancelled());
            bridge.analysisResult('md',r.content,r.summary);
        }catch(error){bridge.analysisResult('md','',String(error));}
    };
    globalThis.analyzeArrhenius=(csv,unit)=>{
        try{const r=arrheniusReport(csv,unit);bridge.analysisResult('md',r.content,r.summary);}catch(error){bridge.analysisResult('md','',String(error));}
    };
    globalThis.analyzePlotData=(csv)=>{
        try{const r=analyzePlotCsv(csv);bridge.analysisResult('md',r.content,r.summary);}
        catch(error){bridge.analysisResult('md','',String(error));}
    };
    globalThis.studyText=(json,kind)=>{
        try{const r=studyNotes(json,kind);bridge.analysisResult(kind,r.content,r.summary);}
        catch(error){bridge.analysisResult(kind,'',String(error));}
    };
    globalThis.analyzeInk=async (kind,page,calibration)=>{
        let session;
        try{
            const response=await fetch('/note',{cache:'no-store'});
            if(!response.ok)throw Error('Could not read note.');
            session=new DocumentSession(new Uint8Array(await response.arrayBuffer()));
            if(!Number.isInteger(page)||page<1||page>session.page_count)throw Error('Source page out of range.');
            const request=query=>JSON.parse(session.debug(JSON.stringify(query)));
            let result;
            if(kind==='tex')result=extractStoredLatex(request,page-1);
            else if(kind==='svg')result=exportSourceSvg(request,page-1);
            else if(kind==='texneural'){
                const gray=formulaPixels(request({kind:'replay',inkOnly:true,page:page-1}),calibration.bounds);
                session.free();session=undefined;
                const {recognizeNeuralFormula}=await models.formula();
                result=await recognizeNeuralFormula(gray,phase=>onProgress(phase,0,0));
            }
            else if(kind==='texink'){
                if(!bridge.prepareInk('en-US'))throw Error('English handwriting model unavailable.');
                result=await recognizeMath(request({kind:'replay',inkOnly:true,page:page-1}),calibration.bounds,(strokes,w,h)=>bridge.recognizeInk(JSON.stringify(strokes),w,h));
            }
            else if(kind==='mollabel'){
                if(!bridge.prepareInk('en-US'))throw Error('English handwriting model unavailable.');
                result=await labeledMol(request({kind:'replay',inkOnly:true,page:page-1}),calibration.labelRegions,(s,w,h)=>bridge.recognizeInk(JSON.stringify(s),w,h),{multipleBonds:calibration.multipleBonds===true});
            }
            else if(kind==='xlsx'){
                if(!calibration.language||!bridge.prepareInk(calibration.language))throw Error('Handwriting model unavailable.');
                const grid=await recognizeGrid(request({kind:'replay',inkOnly:true,page:page-1}),calibration,(strokes,w,h)=>bridge.recognizeInk(JSON.stringify(strokes),w,h),()=>false,(done,total)=>onProgress('Recognizing table cells',done,total));
                const bytes=spreadsheetBytes(grid.values,grid.merges);let binary='';
                for(let at=0;at<bytes.length;at+=16384)binary+=String.fromCharCode(...bytes.subarray(at,at+16384));
                const preview=grid.values.slice(0,8).map(row=>row.map(s=>s.slice(0,70)).join(' | ')).join('\n');
                result={content:btoa(binary),summary:grid.recognized+' recognized cells; '+grid.merges.length+' merged regions; '+grid.failed+' failed, '+grid.skipped+' boundary/grid strokes skipped. Review the XLSX before use.\n\n'+preview};
            }
            else {
                const replay=request({kind:'replay',inkOnly:true,page:page-1});
                result=kind==='drawio'?exportDrawio(replay,calibration??{}):kind==='json'?suggestRegions(replay):kind==='csv'?digitizePlot(replay,calibration):kind==='rxn'?reactionRxn(replay,{multipleBonds:calibration?.multipleBonds===true}):skeletalMol(replay,{multipleBonds:calibration?.multipleBonds===true});
            }
            bridge.analysisResult((kind==='texink'||kind==='texneural')?'tex':kind==='mollabel'?'mol':kind,result.content,result.summary);
        }catch(error){bridge.analysisResult((kind==='texink'||kind==='texneural')?'tex':kind==='mollabel'?'mol':kind,'',String(error));}
        finally{session?.free();}
    };
    globalThis.moleculeProperties=(content)=>{
        try{const r=neutralMoleculeProperties(content);bridge.analysisResult('md','# Neutral molecule candidate\n\nFormula: '+r.formula+'\nMolar mass: '+r.mass.toFixed(3)+' g/mol\n','Assumes conventional neutral valences and implicit hydrogen atoms; verify structure, charge and stereochemistry.');}
        catch(error){bridge.analysisResult('md','',String(error));}
    };
    globalThis.relabelCandidate=(content,labels)=>{
        try{const r=relabelMol(content,labels);bridge.analysisResult('mol',r.content,r.summary);}
        catch(error){bridge.relabelError(String(error));}
    };
    bridge.ready();
}

if (globalThis.NotesApp) void start(globalThis.NotesApp);
