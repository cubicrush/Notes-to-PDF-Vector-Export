"""Exercise the actual local WebView modules in Chromium before Android packaging."""
import base64
import json
from PIL import Image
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
        ".wasm":"application/wasm",".onnx":"application/octet-stream"}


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
async ({mode, pixels}) => {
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
        // Ink is already in memory in the Android engine. The page has no
        // permission to load image URLs and the harness does not need it.
        const gray=Uint8ClampedArray.from(atob(pixels), c=>c.charCodeAt(0));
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
        pixels = ""
        if mode == "texteller-direct":
            with Image.open(root / "math-fixtures/ink-fraction.png") as image:
                assert image.size == (448,448)
                pixels = base64.b64encode(image.convert("L").tobytes()).decode("ascii")
        result = page.evaluate(smoke, {"mode": mode, "pixels": pixels})
        if mode == "texteller-direct":
            # Keep this separate from the strict held-out pixel fixture. It
            # exercises both the Android instrumentation and app crop paths.
            print("BROWSER_INK_PATHS",page.evaluate(r"""
async () => {
    const {formulaPixels}=await import('/math-ink.js');
    const {recognizeNeuralFormula}=await import('/math-neural.js');
    const {structuralLatex}=await import('/math-quality.js');
    const paths=[[[220,150],[233,139],[233,182]],[[183,202],[267,202]],[[212,223],[221,214],[235,215],[242,224],[239,234],[212,258],[244,258]]];
    const strokes=paths.map(points=>({stroke:{points:points.map(([x,y])=>({x,y}))}}));
    const canvas=document.createElement('canvas');canvas.width=canvas.height=448;
    const ctx=canvas.getContext('2d');ctx.fillStyle='white';ctx.fillRect(0,0,448,448);
    ctx.strokeStyle='black';ctx.lineWidth=5;
    for(const path of paths){
        ctx.beginPath();ctx.moveTo(...path[0]);
        for(const pt of path.slice(1))ctx.lineTo(...pt);
        ctx.stroke();
    }
    const test=async gray=>structuralLatex((await recognizeNeuralFormula(gray)).content);
    const rgba=ctx.getImageData(0,0,448,448).data;
    const drawn=Uint8ClampedArray.from({length:448*448},(_,i)=>rgba[4*i]);
    return {androidCanvas:await test(drawn),appCrop:await test(formulaPixels({strokes,width:448,height:448},[0,0,100,100]))};
}
"""))
        browser.close()
        if external:
            raise RuntimeError("Unexpected external requests: "+str(external))
        print("BROWSER_MODEL_PASS",json.dumps(result,ensure_ascii=False))
    finally:
        server.shutdown()
