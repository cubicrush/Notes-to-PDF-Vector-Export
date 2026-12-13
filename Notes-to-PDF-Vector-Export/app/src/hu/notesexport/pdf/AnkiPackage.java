package hu.notesexport.pdf;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

// Legacy schema-11 deck package: new cards only, with actual image media.
// Never imports or executes HTML from external decks. No scheduler state export.
// Schema reference: https://github.com/ankitects/anki/blob/main/rslib/src/storage/schema11.sql
final class AnkiPackage {
    private static final long MODEL=1780000000123L,DECK=1780000000124L;
    private static final String[] SCHEMA={
        "CREATE TABLE col(id INTEGER PRIMARY KEY,crt INTEGER NOT NULL,mod INTEGER NOT NULL,scm INTEGER NOT NULL,ver INTEGER NOT NULL,dty INTEGER NOT NULL,usn INTEGER NOT NULL,ls INTEGER NOT NULL,conf TEXT NOT NULL,models TEXT NOT NULL,decks TEXT NOT NULL,dconf TEXT NOT NULL,tags TEXT NOT NULL)",
        "CREATE TABLE notes(id INTEGER PRIMARY KEY,guid TEXT NOT NULL,mid INTEGER NOT NULL,mod INTEGER NOT NULL,usn INTEGER NOT NULL,tags TEXT NOT NULL,flds TEXT NOT NULL,sfld INTEGER NOT NULL,csum INTEGER NOT NULL,flags INTEGER NOT NULL,data TEXT NOT NULL)",
        "CREATE TABLE cards(id INTEGER PRIMARY KEY,nid INTEGER NOT NULL,did INTEGER NOT NULL,ord INTEGER NOT NULL,mod INTEGER NOT NULL,usn INTEGER NOT NULL,type INTEGER NOT NULL,queue INTEGER NOT NULL,due INTEGER NOT NULL,ivl INTEGER NOT NULL,factor INTEGER NOT NULL,reps INTEGER NOT NULL,lapses INTEGER NOT NULL,left INTEGER NOT NULL,odue INTEGER NOT NULL,odid INTEGER NOT NULL,flags INTEGER NOT NULL,data TEXT NOT NULL)",
        "CREATE TABLE revlog(id INTEGER PRIMARY KEY,cid INTEGER NOT NULL,usn INTEGER NOT NULL,ease INTEGER NOT NULL,ivl INTEGER NOT NULL,lastIvl INTEGER NOT NULL,factor INTEGER NOT NULL,time INTEGER NOT NULL,type INTEGER NOT NULL)",
        "CREATE TABLE graves(usn INTEGER NOT NULL,oid INTEGER NOT NULL,type INTEGER NOT NULL)",
        "CREATE INDEX ix_notes_usn ON notes(usn)","CREATE INDEX ix_cards_usn ON cards(usn)","CREATE INDEX ix_revlog_usn ON revlog(usn)","CREATE INDEX ix_cards_nid ON cards(nid)","CREATE INDEX ix_cards_sched ON cards(did,queue,due)","CREATE INDEX ix_revlog_cid ON revlog(cid)","CREATE INDEX ix_notes_csum ON notes(csum)"
    };
    private static JSONObject field(String name,int i)throws JSONException{
        return new JSONObject().put("name",name).put("ord",i).put("sticky",false).put("rtl",false).put("font","Arial").put("size",20).put("media",new JSONArray());
    }
    private static JSONObject model(long sec)throws JSONException{
        JSONObject t=new JSONObject().put("name","Card 1").put("ord",0).put("qfmt","{{Front}}").put("afmt","{{Back}}").put("bqfmt","").put("bafmt","").put("did",JSONObject.NULL);
        return new JSONObject().put("id",MODEL).put("name","Notes to PDF Basic").put("type",0).put("mod",sec).put("usn",-1).put("sortf",0).put("did",DECK)
            .put("tmpls",new JSONArray().put(t)).put("flds",new JSONArray().put(field("Front",0)).put(field("Back",1)))
            .put("css",".card { font-family: Arial; font-size: 20px; text-align:center; } img { max-width:100%; height:auto; }")
            .put("latexPre","\\documentclass[12pt]{article}\n\\usepackage{amsmath,amssymb}\n\\begin{document}").put("latexPost","\\end{document}")
            .put("req",new JSONArray("[[0,\"all\",[0]]]")).put("tags",new JSONArray()).put("vers",new JSONArray());
    }
    private static JSONObject deck(long id,String title,long sec)throws JSONException{
        JSONObject d=new JSONObject().put("id",id).put("name",title).put("mod",sec).put("usn",-1).put("desc","").put("dyn",0).put("conf",1).put("collapsed",false).put("browserCollapsed",false).put("extendNew",0).put("extendRev",0);
        for(String k:new String[]{"newToday","revToday","lrnToday","timeToday"})d.put(k,new JSONArray("[0,0]"));
        return d;
    }
    private static String settings()throws JSONException{
        JSONObject c=new JSONObject().put("id",1).put("name","Default").put("mod",0).put("usn",0).put("maxTaken",60).put("autoplay",true).put("timer",0).put("replayq",true)
            .put("new",new JSONObject("{\"delays\":[1,10],\"ints\":[1,4,7],\"initialFactor\":2500,\"order\":1,\"perDay\":20,\"bury\":true}"))
            .put("rev",new JSONObject("{\"perDay\":200,\"ease4\":1.3,\"ivlFct\":1,\"maxIvl\":36500,\"bury\":true,\"hardFactor\":1.2}"))
            .put("lapse",new JSONObject("{\"delays\":[10],\"mult\":0,\"minInt\":1,\"leechFails\":8,\"leechAction\":0}"));
        return new JSONObject().put("1",c).toString();
    }
    private static void entry(ZipOutputStream zip,String name,InputStream in,long limit)throws IOException{
        zip.putNextEntry(new ZipEntry(name));byte[] buffer=new byte[32768];long total=0;int n;
        while((n=in.read(buffer))!=-1){total+=n;if(total>limit)throw new IOException("Package entry too large");zip.write(buffer,0,n);}zip.closeEntry();
    }
    private static void png(ZipOutputStream zip,String name,Bitmap image)throws IOException{
        zip.putNextEntry(new ZipEntry(name));if(!image.compress(Bitmap.CompressFormat.PNG,100,zip))throw new IOException("PNG encoding failed");zip.closeEntry();
    }
    static int write(Context ctx,File output,JSONArray cards)throws Exception{
        if(cards.length()<1||cards.length()>500)throw new IOException("No cards or deck limit");
        File dbFile=File.createTempFile("anki-export-",".db",ctx.getCacheDir());
        long now=System.currentTimeMillis(),sec=now/1000;int mediaNumber=0;
        JSONObject media=new JSONObject();
        boolean ok=false;
        try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(output))){
            try(SQLiteDatabase db=SQLiteDatabase.openOrCreateDatabase(dbFile,null)){
                db.disableWriteAheadLogging();
                db.beginTransaction();
                try{
                    for(String sql:SCHEMA)db.execSQL(sql);
                    JSONObject conf=new JSONObject().put("nextPos",cards.length()+1).put("curDeck",DECK).put("activeDecks",new JSONArray().put(DECK)).put("curModel",MODEL).put("newSpread",0).put("collapseTime",1200).put("sortType","noteFld").put("sortBackwards",false).put("dueCounts",true).put("estTimes",true).put("addToCur",true);
                    JSONObject decks=new JSONObject().put("1",deck(1,"Default",sec)).put(Long.toString(DECK),deck(DECK,"Notes to PDF",sec));
                    db.execSQL("INSERT INTO col VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",new Object[]{1,sec,now,now,11,0,0,0,conf.toString(),new JSONObject().put(Long.toString(MODEL),model(sec)).toString(),decks.toString(),settings(),"{}"});
                    for(int i=0;i<cards.length();i++){
                        JSONObject c=cards.getJSONObject(i);
                        String q=c.getString("front"),a=c.getString("back"),source=c.optString("source"),subject=StudyDeck.subject(c);
                        String front=AnkiFields.html(q),back=AnkiFields.html(q)+"<hr id=\"answer\">"+AnkiFields.html(a);
                        if(StudyDeck.hasImage(c)){
                            File sourceFile=StudyDeck.imageFile(ctx,c);
                            if(sourceFile.length()<8||sourceFile.length()>5000000)throw new IOException("Missing image card media");
                            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inMutable=true;
                            Bitmap image=BitmapFactory.decodeFile(sourceFile.getAbsolutePath(),opts);
                            if(image==null)throw new IOException("Invalid image");
                            try{
                                if((long)image.getWidth()*image.getHeight()>2000000)throw new IOException("Image limit");
                                String stem="notes_"+AnkiFields.guid(c.getString("id"));
                                String original=stem+"_answer.png",masked=stem+"_question.png";
                                try(InputStream in=new FileInputStream(sourceFile)){entry(zip,Integer.toString(mediaNumber),in,5000000);}
                                media.put(Integer.toString(mediaNumber++),original);
                                int[] r=OcclusionBounds.parse(c.getString("mask")).pixels(image.getWidth(),image.getHeight());
                                Paint paint=new Paint();paint.setColor(Color.rgb(38,72,65));new Canvas(image).drawRect(r[0],r[1],r[2],r[3],paint);
                                png(zip,Integer.toString(mediaNumber),image);media.put(Integer.toString(mediaNumber++),masked);
                                front+="<br><img src=\""+masked+"\">";
                                back=AnkiFields.html(q)+"<hr id=\"answer\"><img src=\""+original+"\">";
                            }finally{image.recycle();}
                        }
                        if(!source.isEmpty())back+="<br><small>"+AnkiFields.html(source)+"</small>";
                        if(!subject.isEmpty())back+="<br><small>"+AnkiFields.html(subject)+"</small>";
                        long nid=now+i*2L,cid=nid+1;
                        db.execSQL("INSERT INTO notes VALUES(?,?,?,?,?,?,?,?,?,?,?)",new Object[]{nid,AnkiFields.guid(c.getString("id")),MODEL,sec,-1,"",AnkiFields.join(front,back),q,AnkiFields.checksum(q),0,""});
                        db.execSQL("INSERT INTO cards VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",new Object[]{cid,nid,DECK,0,sec,-1,0,0,i+1,0,0,0,0,0,0,0,0,""});
                    }
                    db.setTransactionSuccessful();
                }finally{db.endTransaction();}
                try(android.database.Cursor cursor=db.rawQuery("PRAGMA integrity_check",null)){if(!cursor.moveToFirst()||!"ok".equals(cursor.getString(0)))throw new IOException("Collection integrity check failed");}
            }
            try(InputStream in=new FileInputStream(dbFile)){entry(zip,"collection.anki2",in,20000000);}
            try(InputStream in=new ByteArrayInputStream(media.toString().getBytes(StandardCharsets.UTF_8))){entry(zip,"media",in,1000000);}
            zip.finish();ok=true;
            return cards.length();
        }finally{
            SQLiteDatabase.deleteDatabase(dbFile);
            if(!ok)output.delete();
        }
    }
}
