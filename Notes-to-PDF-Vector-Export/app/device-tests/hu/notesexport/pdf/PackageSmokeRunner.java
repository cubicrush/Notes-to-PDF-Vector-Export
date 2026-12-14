package hu.notesexport.pdf;

import android.app.Activity;
import android.app.Instrumentation;
import android.os.Bundle;
import android.graphics.*;
import android.database.sqlite.SQLiteDatabase;
import android.database.Cursor;
import org.json.*;
import java.io.*;
import java.util.zip.*;

// Standalone Android instrumentation; no user files or network required.
public final class PackageSmokeRunner extends Instrumentation {
    private String modelMode="";
    @Override public void onCreate(Bundle args){super.onCreate(args);modelMode=args==null?"":args.getString("model","");start();}
    private static void require(boolean value,String what){if(!value)throw new AssertionError(what);}
    private static byte[] read(ZipFile zip,String name,int limit)throws IOException{
        ZipEntry entry=zip.getEntry(name);if(entry==null)throw new IOException("Missing "+name);
        try(InputStream in=zip.getInputStream(entry);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){if(out.size()+n>limit)throw new IOException("Too large");out.write(buf,0,n);}return out.toByteArray();
        }
    }
    private void runSmoke()throws Exception{
        // Instrumentation executes with the target UID. Use unique temporary files
        // only; never read, clear or mutate the target's stored deck.
        android.content.Context ctx=getTargetContext();
        File apkg=File.createTempFile("smoke-",".apkg",ctx.getCacheDir());
        File dbFile=File.createTempFile("smoke-",".db",ctx.getCacheDir());
        File image=null;
        try{
            JSONObject text=new JSONObject().put("id","smoke-text").put("front","Q < &").put("back","A\nB").put("subject","Science");
            String id=java.util.UUID.randomUUID().toString();
            JSONObject picture=new JSONObject().put("id",id).put("front","Hidden?").put("back","Reveal")
                .put("image",id+".png").put("mask","25,25,75,75");
            image=StudyDeck.imageFile(ctx,picture);File dir=image.getParentFile();
            require(dir.isDirectory()||dir.mkdirs(),"create media directory");
            Bitmap white=Bitmap.createBitmap(100,100,Bitmap.Config.ARGB_8888);
            try{white.eraseColor(Color.WHITE);try(FileOutputStream out=new FileOutputStream(image)){require(white.compress(Bitmap.CompressFormat.PNG,100,out),"encode source image");}}
            finally{white.recycle();}
            require(AnkiPackage.write(ctx,apkg,new JSONArray().put(text).put(picture))==2,"card count");
            try(ZipFile zip=new ZipFile(apkg)){
                JSONObject media=new JSONObject(new String(read(zip,"media",1000000),java.nio.charset.StandardCharsets.UTF_8));
                require(media.length()==2,"media count");
                String original=null,masked=null;
                for(int i=0;i<2;i++){String key=Integer.toString(i),name=media.getString(key);if(name.endsWith("_answer.png"))original=key;else if(name.endsWith("_question.png"))masked=key;}
                require(original!=null&&masked!=null,"media filenames");
                byte[] raw=read(zip,original,5000000),hide=read(zip,masked,5000000);
                Bitmap a=BitmapFactory.decodeByteArray(raw,0,raw.length),b=BitmapFactory.decodeByteArray(hide,0,hide.length);
                require(a!=null&&b!=null,"decode media");
                try{
                    require(a.getPixel(50,50)==Color.WHITE,"original unchanged");
                    require(b.getPixel(50,50)==Color.rgb(38,72,65),"mask present");
                    require(b.getPixel(5,5)==Color.WHITE,"unmasked pixels unchanged");
                }finally{a.recycle();b.recycle();}
                try(FileOutputStream out=new FileOutputStream(dbFile)){out.write(read(zip,"collection.anki2",20000000));}
                try(SQLiteDatabase db=SQLiteDatabase.openDatabase(dbFile.getAbsolutePath(),null,SQLiteDatabase.OPEN_READONLY)){
                    try(Cursor c=db.rawQuery("PRAGMA integrity_check",null)){require(c.moveToFirst()&&"ok".equals(c.getString(0)),"sqlite integrity");}
                    try(Cursor c=db.rawQuery("SELECT count(*) FROM notes JOIN cards ON notes.id=cards.nid WHERE cards.queue=0",null)){require(c.moveToFirst()&&c.getInt(0)==2,"new cards joined");}
                    try(Cursor c=db.rawQuery("SELECT flds FROM notes ORDER BY id",null)){
                        require(c.moveToFirst(),"text note");String[] fields=c.getString(0).split("\u001f",-1);require(fields.length==2&&fields[0].equals("Q &lt; &amp;"),"escaped fields");
                        require(c.moveToNext(),"image note");fields=c.getString(0).split("\u001f",-1);
                        require(fields.length==2&&fields[0].contains(media.getString(masked))&&fields[1].contains(media.getString(original)),"image references");
                    }
                }
            }
            try(InputStream in=new FileInputStream(apkg)){
                AnkiImport.Result imported=AnkiImport.read(ctx,in);
                require(imported.cards.length()==1&&imported.skipped==1,"text import and media exclusion");
                JSONObject card=imported.cards.getJSONObject(0);
                require("Q < &".equals(card.getString("front")),"text HTML entities decoded");
                require(card.getString("back").startsWith("A\nB"),"answer text preserved");
            }
        }finally{apkg.delete();dbFile.delete();if(image!=null)image.delete();}
    }
    private void runNativeSmoke()throws Exception{
        android.content.Context ctx=getTargetContext();
        require(NativeRenderer.available(),"native library loaded");
        File input=File.createTempFile("native-smoke-",".sdocx",ctx.getCacheDir());
        File output=File.createTempFile("native-smoke-",".pdf",ctx.getCacheDir());
        File dir=new File(ctx.getCacheDir(),"smoke-checkpoint-"+java.util.UUID.randomUUID());
        try{
            try(InputStream in=getContext().getAssets().open("native_body_table.sdocx");OutputStream out=new FileOutputStream(input)){
                byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            }
            boolean paused=false;
            try{NativeRenderer.checkpoint(input,output,"1",dir,1,(done,total)->done==0);}
            catch(IOException expected){paused=true;}
            require(paused,"native progress callback pauses");
            File checkpoint=new File(dir,"page-00000.pdf");
            require(checkpoint.length()>8,"completed page retained");
            long stamp=checkpoint.lastModified();
            require(NativeRenderer.checkpoint(input,output,"1",dir,1,(done,total)->true)==1,"resume page count");
            require(checkpoint.lastModified()==stamp,"checkpoint not rewritten");
            try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(output,android.os.ParcelFileDescriptor.MODE_READ_ONLY);
                android.graphics.pdf.PdfRenderer renderer=new android.graphics.pdf.PdfRenderer(fd)){
                require(renderer.getPageCount()==1,"Android opens generated PDF");
                try(android.graphics.pdf.PdfRenderer.Page page=renderer.openPage(0)){
                    require(Math.abs(page.getWidth()-600)<=1&&page.getHeight()>0,"Samsung-style page dimensions");
                    Bitmap image=Bitmap.createBitmap(128,128,Bitmap.Config.ARGB_8888);
                    try{image.eraseColor(Color.WHITE);page.render(image,null,null,android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);}
                    finally{image.recycle();}
                }
            }
        }finally{
            input.delete();output.delete();
            File[] files=dir.listFiles();if(files!=null)for(File file:files)file.delete();dir.delete();
        }
    }
    private Object field(MainActivity activity,String name)throws Exception{
        java.lang.reflect.Field f=MainActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);
    }
    private String evaluate(android.webkit.WebView web,String script)throws Exception{
        java.util.concurrent.CountDownLatch latch=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicReference<String> result=new java.util.concurrent.atomic.AtomicReference<>();
        runOnMainSync(()->web.evaluateJavascript(script,value->{result.set(value);latch.countDown();}));
        require(latch.await(20,java.util.concurrent.TimeUnit.SECONDS),"WebView callback");
        return result.get();
    }
    private void runModelSmoke(String mode)throws Exception{
        require(java.util.Arrays.asList("semantic","extractive","texteller-direct","modules","all-in-one").contains(mode),"known model mode");
        android.content.Intent intent=new android.content.Intent(getTargetContext(),MainActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity activity=(MainActivity)startActivitySync(intent);
        try{
            android.webkit.WebView web=null;
            long deadline=android.os.SystemClock.elapsedRealtime()+45000;
            while(android.os.SystemClock.elapsedRealtime()<deadline){
                java.util.concurrent.atomic.AtomicReference<android.webkit.WebView> current=new java.util.concurrent.atomic.AtomicReference<>();
                runOnMainSync(()->{try{if((Boolean)field(activity,"ready"))current.set((android.webkit.WebView)field(activity,"engine"));}catch(Exception e){throw new RuntimeException(e);}});
                web=current.get();if(web!=null)break;Thread.sleep(250);
            }
            require(web!=null,"real app engine ready");
            // Exercise the existing application's navigation, not a mock UI.
            runOnMainSync(()->{
                try{
                    android.widget.Button[] tabs=(android.widget.Button[])field(activity,"workspaceButtons");
                    android.widget.LinearLayout[] panels=(android.widget.LinearLayout[])field(activity,"workspaces");
                    require(tabs.length==5&&panels.length==5,"five workspaces");
                    for(int i=0;i<tabs.length;i++){
                        tabs[i].performClick();
                        for(int j=0;j<panels.length;j++)require(panels[j].getVisibility()==(j==i?android.view.View.VISIBLE:android.view.View.GONE),"workspace visibility");
                    }
                    tabs[0].performClick();
                }catch(Exception e){throw new RuntimeException(e);}
            });
            if("all-in-one".equals(mode)){
                // Exercise each model in this same activity and WebView, including
                // a return to search after using both of the larger models.
                for(String gate:new String[]{"semanticModelAvailable","assistantModelAvailable","neuralModelAvailable"}){
                    java.lang.reflect.Method method=MainActivity.class.getDeclaredMethod(gate);
                    method.setAccessible(true);
                    require(Boolean.TRUE.equals(method.invoke(activity)),gate+" disabled on the test device");
                }
                for(String entry:new String[]{"modules","semantic","extractive","texteller-direct","semantic"}){
                    exerciseModel(web,entry);
                }
            }else exerciseModel(web,mode);
        }finally{runOnMainSync(activity::finish);}
    }
    private void exerciseModel(android.webkit.WebView web,String mode)throws Exception{
        String js;
        // Exercise the same fixed module loaders the UI uses. Injected scripts
        // have no reliable module base URL in Android WebView.
        if("modules".equals(mode)){
            js="(async()=>{const m=globalThis.notesModelModules;"+
               "const [f,q,a,s]=await Promise.all([m.formula(),m.quality(),m.assistant(),m.semantic()]);"+
               "return {ok:[f.recognizeNeuralFormula,q.structuralLatex,a.answerLocalQuestion,s.retrieveLocalSemantics].every(x=>typeof x==='function')};})()";
        }else if("texteller-direct".equals(mode)){
            js="(async()=>{const {recognizeNeuralFormula}=await globalThis.notesModelModules.formula();const {structuralLatex}=await globalThis.notesModelModules.quality();"+
               "const c=document.createElement('canvas');c.width=c.height=448;const x=c.getContext('2d');x.fillStyle='white';x.fillRect(0,0,448,448);x.strokeStyle='black';x.lineWidth=5;"+
               "for(const p of [[[220,150],[233,139],[233,182]],[[183,202],[267,202]],[[212,223],[221,214],[235,215],[242,224],[239,234],[212,258],[244,258]]]){x.beginPath();x.moveTo(...p[0]);for(const q of p.slice(1))x.lineTo(...q);x.stroke();}"+
               "const rgba=x.getImageData(0,0,448,448).data,gray=new Uint8ClampedArray(448*448);for(let i=0;i<gray.length;i++)gray[i]=rgba[4*i];"+
               "const r=await recognizeNeuralFormula(gray);return {ok:structuralLatex(r.content)==='\\\\frac{1}{2}',answer:r.content};})()";
        }else if("extractive".equals(mode)){
            js="(async()=>{const {answerLocalQuestion}=await globalThis.notesModelModules.assistant();const p=[{title:'Synthetic kinetics',page:2,text:'The measured apparent activation energy was 60 kJ/mol.'}];"+
               "const r=await answerLocalQuestion('What is the measured activation energy?',p,()=>{},()=>false);return {ok:r.content.includes('60 kJ/mol')&&r.content.includes('Source: Synthetic kinetics')&&r.content.startsWith('# Extracted answer candidate'),answer:r.content};})()";
        }else{
            js="(async()=>{const {retrieveLocalSemantics}=await globalThis.notesModelModules.semantic();const p=[{title:'Kinetika',page:3,text:'Higher temperature usually increases chemical reaction rates.'},{title:'Logistics',page:8,text:'A warehouse stores finished products and manages shipments.'}];"+
               "const r=await retrieveLocalSemantics('Hogyan befolyásolja a hőmérséklet a kémiai reakció sebességét?',p,()=>{},()=>false);return {ok:r.results[0]?.title==='Kinetika',answer:r.results[0]?.title};})()";
        }
        long started=android.os.SystemClock.elapsedRealtime();
        evaluate(web,"globalThis.__deviceModelSmoke=null;"+js+".then(r=>globalThis.__deviceModelSmoke=r).catch(e=>globalThis.__deviceModelSmoke={ok:false,error:String(e),trace:String(e?.stack||'').slice(0,1600)});void 0");
        long deadline=android.os.SystemClock.elapsedRealtime()+360000;
        while(android.os.SystemClock.elapsedRealtime()<deadline){
            String raw=evaluate(web,"JSON.stringify(globalThis.__deviceModelSmoke||null)");
            Object decoded=new JSONTokener(raw).nextValue();
            if(decoded instanceof String&&!"null".equals(decoded)){
                JSONObject r=new JSONObject((String)decoded);
                require(r.optBoolean("ok"),"WebView inference: "+r);
                Bundle metrics=new Bundle();
                metrics.putString("stream","\nMODEL_WEBVIEW_MS="+mode+":"+(android.os.SystemClock.elapsedRealtime()-started)+"\n");
                sendStatus(0,metrics);return;
            }
            Thread.sleep(1000);
        }
        throw new AssertionError("WebView inference timeout for "+mode);
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            if("all-in-one".equals(modelMode)){
                runSmoke();
                runNativeSmoke();
                runModelSmoke(modelMode);
                result.putString("stream","\nAPKG_DEVICE_SMOKE=PASS\nNATIVE_DEVICE_SMOKE=PASS\nMODEL_IMPORTS=PASS\nMODEL_WEBVIEW_SMOKE=PASS:all-in-one\n");
            }else if(!modelMode.isEmpty()){runModelSmoke(modelMode);result.putString("stream","\nMODEL_WEBVIEW_SMOKE=PASS:"+modelMode+"\n");}
            else{runSmoke();runNativeSmoke();runModelSmoke("modules");result.putString("stream","\nMODEL_IMPORTS=PASS\nAPKG_DEVICE_SMOKE=PASS\nNATIVE_DEVICE_SMOKE=PASS\n");}
            finish(Activity.RESULT_OK,result);
        }
        catch(Throwable ex){result.putString("stream","\nDEVICE_SMOKE=FAIL\n"+android.util.Log.getStackTraceString(ex));finish(Activity.RESULT_CANCELED,result);}
    }
}
