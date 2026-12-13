package hu.notesexport.pdf;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import java.io.*;

// One authorized native export at a time. Input and output never leave private storage.
final class NativeJob {
    static final String NONE="", COPYING="copying", READY="ready", RUNNING="running", DONE="done", FAILED="failed", CANCELLED="cancelled", UNSUPPORTED="unsupported";
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("native_job_v1",Context.MODE_PRIVATE);}
    static String state(Context c){return prefs(c).getString("state",NONE);}
    static String name(Context c){return prefs(c).getString("name","Note-vector.pdf");}
    static String selection(Context c){return prefs(c).getString("selection","");}
    static String reason(Context c){return prefs(c).getString("reason","");}
    static boolean saved(Context c){return prefs(c).getBoolean("saved",false);}
    static synchronized void markSaved(Context c)throws IOException{if(!DONE.equals(state(c))||!prefs(c).edit().putBoolean("saved",true).commit())throw new IOException("Cannot store saved state");}
    static synchronized void unsupported(Context c,String reason)throws IOException{if(!prefs(c).edit().putString("state",UNSUPPORTED).putString("reason",reason).commit())throw new IOException("Cannot persist fallback");}
    static int pages(Context c){return prefs(c).getInt("pages",0);}
    static File input(Context c){return new File(c.getFilesDir(),"native-job.sdocx");}
    static File result(Context c){return new File(c.getFilesDir(),"native-job.pdf");}
    static File checkpoints(Context c){return new File(c.getFilesDir(),"native-job-pages");}
    static void clearCheckpoints(Context c){File dir=checkpoints(c);File[] files=dir.listFiles();if(files!=null)for(File f:files)if(f.isFile())f.delete();dir.delete();}
    static File partial(Context c){return new File(c.getFilesDir(),"native-job.part");}
    static boolean active(String s){return COPYING.equals(s)||READY.equals(s)||RUNNING.equals(s);}
    static synchronized void begin(Context c,String name,String selection)throws IOException{
        if(!NONE.equals(state(c)))throw new IOException("Previous native job exists");
        if(selection.length()>5000)throw new IOException("Invalid selection");
        input(c).delete();result(c).delete();partial(c).delete();clearCheckpoints(c);
        if(!prefs(c).edit().clear().putString("name",name).putString("selection",selection).putString("state",COPYING).commit())throw new IOException("Cannot store native job");
    }
    static synchronized void set(Context c,String state)throws IOException{
        if(!prefs(c).edit().putString("state",state).commit())throw new IOException("Cannot persist job status");
    }
    static synchronized void complete(Context c,int pages)throws IOException{
        if(pages<1||!partial(c).isFile()||!partial(c).renameTo(result(c)))throw new IOException("Cannot publish native PDF");
        if(!prefs(c).edit().putString("state",DONE).putInt("pages",pages).commit())throw new IOException("Cannot persist result");
        input(c).delete();clearCheckpoints(c);
    }
    static synchronized void clear(Context c){
        input(c).delete();partial(c).delete();result(c).delete();clearCheckpoints(c);prefs(c).edit().clear().commit();
    }
    static void copy(Context c,Uri uri,java.util.function.BooleanSupplier cancelled)throws IOException{
        try(InputStream in=c.getContentResolver().openInputStream(uri);FileOutputStream out=new FileOutputStream(partial(c))){
            if(in==null)throw new IOException("Source unavailable");
            byte[] buf=new byte[65536];long total=0;int n;
            while((n=in.read(buf))!=-1){
                if(cancelled.getAsBoolean())throw new IOException("Cancelled");
                total+=n;if(total>256L*1024*1024)throw new IOException("Source too large");
                out.write(buf,0,n);
            }
            if(total==0)throw new IOException("Empty input");
            out.getFD().sync();
        }
        if(cancelled.getAsBoolean()||!partial(c).renameTo(input(c)))throw new IOException("Input staging failed");
        set(c,READY);
    }
    // A completed input survives process death; a partial input never qualifies.
    static boolean completeInput(Context c){return input(c).isFile()&&input(c).length()>0&&input(c).length()<=256L*1024*1024;}
    static boolean canRestart(Context c){return NativeJobPolicy.canRestart(state(c),completeInput(c));}
}
