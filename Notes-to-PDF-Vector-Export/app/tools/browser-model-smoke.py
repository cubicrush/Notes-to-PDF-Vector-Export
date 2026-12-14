"""Exercise the actual local WebView modules in Chromium before Android packaging."""
import json
import shutil
import sys
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parent.parent
assets = root / "assets"
ml = root / "src/debug/assets/ml"
mode = sys.argv[1]
assert mode in ("semantic", "extractive", "texteller-direct")
mime = {".js":"text/javascript",".mjs":"text/javascript",".json":"application/json",
        ".wasm":"application/wasm",".onnx":"application/octet-stream",".png":"image/png"}


class Files(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def do_GET(self):
        path = urlsplit(self.path).path
        if path == "/":
            # Use the same CSP as the engine, but no Android bridge or export session.
            self.send_response(200)
            self.send_header("Content-Type","text/html; charset=utf-8")
            self.end_headers()
            self.wfile.write((assets / "engine.html").read_bytes().split(b"<script")[0])
            return
        if path == "/ink.png":
            target = root / "math-fixtures/ink-fraction.png"
        else:
            base = ml if path.startswith("/ml/") else assets
            target = (base / (path[4:] if base == ml else path[1:])).resolve()
            if not target.is_relative_to(base):
                self.send_error(404)
                return
        if not target.is_file() or target.suffix not in mime:
            self.send_error(404)
            return
        self.send_response(200)
        self.send_header("Content-Type",mime[target.suffix])
        self.send_header("Content-Length",str(target.stat().st_size))
        self.end_headers()
        with target.open("rb") as stream:
            shutil.copyfileobj(stream,self.wfile)


smoke = r"""
async mode => {
    const start=performance.now();
    const kinetics={title:'Kinetika',page:3,text:'Higher temperature usually increases chemical reaction rates.'};
    const storage={title:'Logistics',page:8,text:'A warehouse stores finished products and manages shipments.'};
    let answer;
    if(mode==='semantic'){
        const {retrieveLocalSemantics}=await import('/semantic-neural.js');
        const run=()=>retrieveLocalSemantics('Hogyan befolyásolja a hőmérséklet a kémiai reakció sebességét?',[storage,kinetics],()=>{},()=>false);
        const first=await run(),second=await run();
        if(first.results[0].page!==3||second.results[0].page!==3||second.reused!==2)throw Error('Incorrect retrieval or cache reuse');
        answer=first.results[0].title;
    }else if(mode==='extractive'){
        const {answerLocalQuestion}=await import('/assistant-neural.js');
        const pages=[{title:'Synthetic kinetics',page:2,text:'The measured apparent activation energy was 60 kJ/mol.'}];
        const r=await answerLocalQuestion('What is the measured activation energy?',pages,()=>{},()=>false);
        answer=r.content.split('# Source excerpts')[0];
        if(!answer.includes('60 kJ/mol')||!answer.includes('Source: Synthetic kinetics'))throw Error(answer);
    }else{
        const {recognizeNeuralFormula}=await import('/math-neural.js');
        const {structuralLatex}=await import('/math-quality.js');
        const img=new Image();img.src='/ink.png';await img.decode();
        const canvas=document.createElement('canvas');canvas.width=canvas.height=448;
        const ctx=canvas.getContext('2d');ctx.drawImage(img,0,0);
        const rgba=ctx.getImageData(0,0,448,448).data;
        const gray=new Uint8ClampedArray(448*448);
        for(let i=0;i<gray.length;i++)gray[i]=rgba[4*i];
        const r=await recognizeNeuralFormula(gray);
        answer=structuralLatex(r.content);
        if(answer!=='\\frac{1}{2}')throw Error('Unexpected formula '+answer);
    }
    return {mode,answer,elapsedMs:Math.round(performance.now()-start)};
}
"""
with ThreadingHTTPServer(("127.0.0.1",0),Files) as server, sync_playwright() as pw:
    origin = "http://127.0.0.1:%s/" % server.server_port
    threading.Thread(target=server.serve_forever,daemon=True).start()
    try:
        chrome = shutil.which("google-chrome") or shutil.which("chromium")
        browser = pw.chromium.launch(executable_path=chrome)
        page = browser.new_page(service_workers="block")
        external = []
        def check(route):
            if route.request.url.startswith(origin):
                route.continue_()
            else:
                external.append(urlsplit(route.request.url).netloc)
                route.abort()
        page.route("**/*",check)
        page.on("console",lambda msg:print(msg.text[:600]) if msg.type=="error" else None)
        page.goto(origin)
        result = page.evaluate(smoke, mode)
        browser.close()
        if external:
            raise RuntimeError("Unexpected external requests: "+str(external))
        print("BROWSER_MODEL_PASS",json.dumps(result,ensure_ascii=False))
    finally:
        server.shutdown()
