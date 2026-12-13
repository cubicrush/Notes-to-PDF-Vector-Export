package hu.notesexport.pdf;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.text.Html;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

// Restricted legacy collection import. No media extraction, no HTML execution,
// no imported scheduler history, no changes to source collection.
final class AnkiImport {
    static final long ARCHIVE_LIMIT=100L*1024*1024,DB_LIMIT=20L*1024*1024;
    private static void copy(InputStream in,OutputStream out,long limit)throws IOException{
        byte[] buffer=new byte[32768];long total=0;int n;
        while((n=in.read(buffer))!=-1){total+=n;if(total>limit)throw new IOException("Import size limit");out.write(buffer,0,n);}
    }
    static final class Result {
        final JSONArray cards=new JSONArray();int skipped;
    }
    private static void ordinaryTable(SQLiteDatabase db,String name)throws IOException{
        try(Cursor c=db.rawQuery("SELECT type,sql FROM sqlite_master WHERE name=?",new String[]{name})){
            if(!c.moveToFirst()||!"table".equals(c.getString(0))||c.getString(1)==null||
                !c.getString(1).trim().toUpperCase(Locale.ROOT).startsWith("CREATE TABLE"))throw new IOException("Unsupported collection schema");
        }
    }
    private static boolean basic(JSONObject model){
        if(model==null||model.optInt("type",-1)!=0)return false;
        JSONArray f=model.optJSONArray("flds"),t=model.optJSONArray("tmpls");
        if(f==null||f.length()!=2||t==null||t.length()!=1)return false;
        JSONObject a=f.optJSONObject(0),b=f.optJSONObject(1),template=t.optJSONObject(0);
        return a!=null&&b!=null&&template!=null&&"Front".equals(a.optString("name"))&&"Back".equals(b.optString("name"))&&
            "{{Front}}".equals(template.optString("qfmt").trim());
    }
    private static String text(String raw){
        String lower=raw.toLowerCase(Locale.ROOT);
        if(lower.contains("<img")||lower.contains("<audio")||lower.contains("<video")||lower.contains("<object")||
           lower.contains("<iframe")||lower.contains("<script")||lower.contains("<style")||lower.contains("[sound:")||
           lower.contains("{{c")||lower.contains("[latex]")||lower.contains("[$]"))return null;
        return Html.fromHtml(raw,Html.FROM_HTML_MODE_LEGACY).toString().trim();
    }
    static Result read(Context ctx,InputStream input)throws Exception{
        File archive=File.createTempFile("anki-import-",".apkg",ctx.getCacheDir());
        File dbFile=null;
        try{
            try(OutputStream out=new FileOutputStream(archive)){copy(input,out,ARCHIVE_LIMIT);}
            dbFile=File.createTempFile("anki-import-",".db",ctx.getCacheDir());
            try(ZipFile zip=new ZipFile(archive)){
                int entries=0,collections=0;ZipEntry db=null;
                Enumeration<? extends ZipEntry> it=zip.entries();
                while(it.hasMoreElements()){
                    ZipEntry e=it.nextElement();if(++entries>30000)throw new IOException("Too many entries");
                    if("collection.anki2".equals(e.getName())){db=e;collections++;}
                    if("collection.anki21b".equals(e.getName())||"collection.anki21".equals(e.getName()))throw new IOException("Modern Anki package; export legacy format instead");
                }
                if(collections!=1||db==null||db.isDirectory()||db.getSize()<16||db.getSize()>DB_LIMIT)throw new IOException("No supported collection");
                try(InputStream in=zip.getInputStream(db);OutputStream out=new FileOutputStream(dbFile)){copy(in,out,DB_LIMIT);}
            }
            try(SQLiteDatabase db=SQLiteDatabase.openDatabase(dbFile.getAbsolutePath(),null,SQLiteDatabase.OPEN_READONLY|SQLiteDatabase.NO_LOCALIZED_COLLATORS)){
                db.execSQL("PRAGMA query_only=ON");
                db.execSQL("PRAGMA trusted_schema=OFF");
                ordinaryTable(db,"col");ordinaryTable(db,"notes");
                JSONObject models;
                try(Cursor c=db.rawQuery("SELECT ver,CASE WHEN length(models)<=1000000 THEN models ELSE NULL END FROM col LIMIT 2",null)){
                    if(!c.moveToFirst()||c.getInt(0)!=11||c.isNull(1))throw new IOException("Unsupported Anki schema");
                    models=new JSONObject(c.getString(1));if(c.moveToNext())throw new IOException("Multiple collections");
                }
                Result result=new Result();
                try(Cursor c=db.rawQuery("SELECT mid,CASE WHEN length(flds)<=10000 THEN flds ELSE NULL END FROM notes LIMIT 501",null)){
                    int count=0;
                    while(c.moveToNext()){
                        if(++count>500)throw new IOException("Import at most 500 notes");
                        JSONObject model=models.optJSONObject(c.getString(0));
                        if(c.isNull(1)||!basic(model)){result.skipped++;continue;}
                        String[] fields=c.getString(1).split("\u001f",-1);
                        if(fields.length!=2){result.skipped++;continue;}
                        String answer=fields[1];
                        // Only remove the exact, known prefix of our own template.
                        // Other Anki notes may legitimately repeat the question.
                        String prefix=fields[0]+"<hr id=\"answer\">";
                        if("Notes to PDF Basic".equals(model.optString("name"))&&answer.startsWith(prefix))answer=answer.substring(prefix.length());
                        String q=text(fields[0]),a=text(answer);
                        if(q==null||a==null||q.length()<2||q.length()>300||a.isEmpty()||a.length()>500){result.skipped++;continue;}
                        if(a.isEmpty()){result.skipped++;continue;}
                        if(result.cards.length()>=100)throw new IOException("Import at most 100 compatible cards at once");
                        result.cards.put(new JSONObject().put("front",q).put("back",a).put("page",0));
                    }
                }
                if(result.cards.length()==0)throw new IOException("No supported basic text cards");
                return result;
            }
        }finally{
            archive.delete();if(dbFile!=null)SQLiteDatabase.deleteDatabase(dbFile);
        }
    }
}
