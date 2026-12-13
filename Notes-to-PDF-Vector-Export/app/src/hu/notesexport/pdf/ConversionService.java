package hu.notesexport.pdf;

import android.app.*;
import android.content.*;
import android.os.*;
import android.content.pm.ServiceInfo;

public final class ConversionService extends Service {
    static final String CHANNEL="conversion", CANCEL="hu.notesexport.pdf.CANCEL_CONVERSION";
    static volatile boolean cancelRequested;
    private static volatile ConversionService active;
    private static volatile boolean desired;
    private static final int ID=9801;
    private long lastUpdate;
    static void start(Context c){
        cancelRequested=false;desired=true;
        try{c.startForegroundService(new Intent(c,ConversionService.class));}catch(RuntimeException ignored){}
    }
    static void stop(Context c){
        desired=false;ConversionService s=active;if(s!=null)s.stopSelf();
    }
    static void update(String label,int done,int total){
        ConversionService s=active;if(s==null)return;
        long now=SystemClock.elapsedRealtime();
        if(now-s.lastUpdate<500&&done!=total)return;
        s.lastUpdate=now;
        try{s.getSystemService(NotificationManager.class).notify(ID,s.notification(label,done,total));}catch(RuntimeException ignored){}
    }
    @Override public void onCreate(){
        super.onCreate();
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL,"PDF conversion",NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&CANCEL.equals(intent.getAction())){
            cancelRequested=true;
            if(active==null){stopSelf();return START_NOT_STICKY;}
            update("Cancelling after current step",0,0);return START_NOT_STICKY;
        }
        active=this;
        Notification n=notification("Converting files",0,0);
        if(Build.VERSION.SDK_INT>=29)startForeground(ID,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(ID,n);
        if(!desired)stopSelf(startId);
        return START_NOT_STICKY;
    }
    private Notification notification(String label,int done,int total){
        Intent open=new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        Intent cancel=new Intent(this,ConversionService.class).setAction(CANCEL);
        PendingIntent action=PendingIntent.getService(this,1,cancel,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Notes to PDF").setContentText(label).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(content).setProgress(Math.max(total,0),Math.max(done,0),total<=0)
            .addAction(new Notification.Action.Builder(null,"Cancel",action).build()).build();
    }
    @Override public void onTimeout(int startId,int fgsType){cancelRequested=true;stopSelf(startId);}
    @Override public void onDestroy(){if(active==this)active=null;super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}
