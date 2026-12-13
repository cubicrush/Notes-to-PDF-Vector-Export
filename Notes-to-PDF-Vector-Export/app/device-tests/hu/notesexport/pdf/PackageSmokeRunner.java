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
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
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
        }finally{apkg.delete();dbFile.delete();if(image!=null)image.delete();}
    }
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{runSmoke();result.putString("stream","\nAPKG_DEVICE_SMOKE=PASS\n");finish(Activity.RESULT_OK,result);}
        catch(Throwable ex){result.putString("stream","\nAPKG_DEVICE_SMOKE=FAIL\n"+android.util.Log.getStackTraceString(ex));finish(Activity.RESULT_CANCELED,result);}
    }
}
