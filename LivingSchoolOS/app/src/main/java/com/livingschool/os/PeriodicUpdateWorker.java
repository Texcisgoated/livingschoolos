package com.livingschool.os;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.PeriodicWorkRequest;
import androidx.work.Worker;
import androidx.work.WorkerParameters;
import androidx.work.WorkManager;
import org.json.JSONObject;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

public final class PeriodicUpdateWorker extends Worker implements NetClient.Listener {
    private final CountDownLatch done=new CountDownLatch(1);
    private NetClient net;
    private volatile boolean retry;
    private volatile boolean checking;

    public PeriodicUpdateWorker(@NonNull Context context,@NonNull WorkerParameters parameters){super(context,parameters);}

    static void schedule(Context context){
        Constraints constraints=new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
        PeriodicWorkRequest request=new PeriodicWorkRequest.Builder(PeriodicUpdateWorker.class,6,TimeUnit.HOURS)
            .setInitialDelay(6,TimeUnit.HOURS).setConstraints(constraints).build();
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("authenticated-update-check",ExistingPeriodicWorkPolicy.KEEP,request);
    }

    @NonNull @Override public Result doWork(){
        net=new NetClient(getApplicationContext(),this);
        net.start();
        try {if(!done.await(120,TimeUnit.SECONDS))retry=true;}
        catch(InterruptedException e){Thread.currentThread().interrupt();retry=true;}
        finally{net.stop();}
        return retry?Result.retry():Result.success();
    }

    @Override public void onJson(JSONObject json){
        if(!"session".equals(json.optString("type"))||checking)return;
        checking=true;
        new UpdateManager(getApplicationContext(),net).check(new UpdateManager.Listener(){
            @Override public void onProgress(int percentage){}
            @Override public void onResult(boolean downloaded,int installed,int latest,String error){
                if(downloaded)notifyReady(latest);
                retry=error!=null && (error.contains("session")||error.contains("reach")||error.contains("interrupted"));
                done.countDown();
            }
        });
    }
    @Override public void onState(String state,String mode){}
    @Override public void onAudio(String id,byte[] wav){}
    @Override public void onCamera(byte[] jpeg){}

    private void notifyReady(int version){
        Context context=getApplicationContext();
        NotificationManager manager=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
        if(Build.VERSION.SDK_INT>=26)manager.createNotificationChannel(new NotificationChannel("updates","App updates",NotificationManager.IMPORTANCE_DEFAULT));
        Intent open=new Intent(context,MainActivity.class).putExtra("update_ready",true);
        int flags=PendingIntent.FLAG_UPDATE_CURRENT;
        if(Build.VERSION.SDK_INT>=23)flags|=PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pending=PendingIntent.getActivity(context,0,open,flags);
        Notification.Builder builder=Build.VERSION.SDK_INT>=26?new Notification.Builder(context,"updates"):new Notification.Builder(context);
        Notification notification=builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Living School OS update ready")
            .setContentText("Version "+version+" is verified. Tap to install.")
            .setContentIntent(pending).setAutoCancel(true).build();
        manager.notify(4102,notification);
    }
}
