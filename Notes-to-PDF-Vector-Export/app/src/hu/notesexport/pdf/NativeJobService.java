package hu.notesexport.pdf;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.*;
import java.util.concurrent.*;
import java.io.*;

// The service owns the worker, not MainActivity. Resume is explicit after
// process death, from a complete staged input, not a partial PDF.
public final class NativeJobService extends Service {
    private static final String CHANNEL="native_conversion", CANCEL="native.cancel", START="native.start";
    private static final int ID=9802;
    static volatile boolean running,cancelRequested;
    static volatile int completedPages,totalPages;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    static void start(Context c,Uri uri){
        Intent i=new Intent(c,NativeJobService.class).setAction(START);
        if(uri!=null)i.setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        c.startForegroundService(i);
    }
    @Override public void onCreate(){
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"Native PDF conversion",NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&CANCEL.equals(intent.getAction())){
            cancelRequested=true;
            if(!running)stopSelf(startId);
            else publish("Cancelling after current native step");
            return START_NOT_STICKY;
        }
        if(running)return START_NOT_STICKY;
        Notification n=notification("Preparing native PDF");
        if(Build.VERSION.SDK_INT>=29)startForeground(ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);else startForeground(ID,n);
        completedPages=0;totalPages=0;running=true; // start() caller resets cancellation before enqueueing.
        final Uri source=intent==null?null:intent.getData();
        worker.execute(()->{
            try{
                if(cancelRequested)throw new IOException("Cancelled");
                if(NativeJobPolicy.mustCopy(NativeJob.state(this),NativeJob.completeInput(this))){
                    if(source==null||!"content".equals(source.getScheme()))throw new IOException("Missing source");
                    NativeJob.copy(this,source,()->cancelRequested||Thread.currentThread().isInterrupted());
                }
                if(!NativeJob.canRestart(this))throw new IOException("No complete input");
                if(cancelRequested)throw new IOException("Cancelled");
                String unsupported=NativeEligibility.unsupportedReason(NativeJob.input(this));
                if(!unsupported.isEmpty()){NativeJob.unsupported(this,unsupported);return;}
                NativeJob.partial(this).delete();
                NativeJob.set(this,NativeJob.RUNNING);publish("Native Rust rendering");
                int pages=NativeRenderer.checkpoint(NativeJob.input(this),NativeJob.partial(this),NativeJob.selection(this),NativeJob.checkpoints(this),workerCount(),(done,total)->{
                    completedPages=done;totalPages=total;publish("Native pages "+done+" / "+total,done,total);
                    return !cancelRequested&&!Thread.currentThread().isInterrupted();
                });
                if(cancelRequested)throw new IOException("Cancelled");
                NativeJob.complete(this,pages);
            }catch(IOException|RuntimeException|UnsatisfiedLinkError|OutOfMemoryError ex){
                NativeJob.partial(this).delete();
                try{NativeJob.set(this,cancelRequested?(NativeJob.completeInput(this)?NativeJob.READY:NativeJob.CANCELLED):NativeJob.FAILED);}catch(IOException ignored){}
            }finally{
                if(cancelRequested&&!NativeJob.completeInput(this)){NativeJob.input(this).delete();NativeJob.clearCheckpoints(this);}
                new Handler(Looper.getMainLooper()).post(()->{running=false;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();});
            }
        });
        return START_NOT_STICKY;
    }
    private int workerCount(){
        ActivityManager manager=getSystemService(ActivityManager.class);
        if(manager==null||manager.isLowRamDevice()||Runtime.getRuntime().availableProcessors()<4)return 1;
        ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo();manager.getMemoryInfo(info);
        return !info.lowMemory&&info.availMem>=1536L*1024*1024?2:1;
    }
    private void publish(String message){
        try{getSystemService(NotificationManager.class).notify(ID,notification(message));}catch(RuntimeException ignored){}
    }
    private void publish(String message,int done,int total){try{getSystemService(NotificationManager.class).notify(ID,notification(message,done,total));}catch(RuntimeException ignored){}}
    private Notification notification(String message){return notification(message,0,0);}
    private Notification notification(String message,int done,int total){
        PendingIntent open=PendingIntent.getActivity(this,2,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent cancel=PendingIntent.getService(this,3,new Intent(this,NativeJobService.class).setAction(CANCEL),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_upload).setContentTitle("Notes to PDF").setContentText(message)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).setProgress(Math.max(total,0),Math.max(done,0),total<=0)
            .addAction(new Notification.Action.Builder(null,"Cancel",cancel).build()).build();
    }
    @Override public void onTimeout(int startId,int type){cancelRequested=true;stopSelf(startId);}
    @Override public void onDestroy(){worker.shutdown();super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
