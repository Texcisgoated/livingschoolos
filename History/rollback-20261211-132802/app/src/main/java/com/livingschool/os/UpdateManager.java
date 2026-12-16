package com.livingschool.os;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.io.File;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public final class UpdateManager {
    private static final AtomicBoolean BUSY=new AtomicBoolean();
    public interface Listener {
        void onProgress(int percentage);
        void onResult(boolean downloaded, int installedVersion, int latestVersion, String error);
    }
    private final Context context;
    private final NetClient net;
    private final Handler main=new Handler(Looper.getMainLooper());
    public UpdateManager(Context context,NetClient net){this.context=context.getApplicationContext();this.net=net;}

    public void check(Listener listener){
        if(!BUSY.compareAndSet(false,true)){
            main.post(()->listener.onResult(false,0,0,"Update check already in progress"));
            return;
        }
        final Request request;
        try{request=net.updateManifestRequest();}
        catch(IllegalArgumentException e){result(listener,false,0,0,"Invalid server address");return;}
        if(request==null){result(listener,false,0,0,"Connect to the server first");return;}
        OkHttpClient client=net.updateHttpClient();
        if(client==null){result(listener,false,0,0,"Update connection unavailable");return;}
        http(client).newCall(request).enqueue(new Callback(){
            @Override public void onFailure(Call call,IOException e){result(listener,false,0,0,"Could not reach the update server");}
            @Override public void onResponse(Call call,Response response){
                int installed=0;
                try(Response r=response){
                    if(!r.isSuccessful()||r.body()==null)throw new IOException(httpError(r.code()));
                    if(r.body().contentLength()>65536)throw new IOException("Manifest too large");
                    installed=context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionCode;
                    byte[] key;
                    try(InputStream stream=context.getAssets().open("update-signing.pub")){key=UpdateVerifier.readPublicKey(stream);}
                    ByteArrayOutputStream buffer=new ByteArrayOutputStream();
                    try(InputStream stream=r.body().byteStream()){
                        byte[] chunk=new byte[4096];int n;
                        while((n=stream.read(chunk))!=-1){
                            if(buffer.size()+n>65536)throw new IOException("Manifest too large");
                            buffer.write(chunk,0,n);
                        }
                    }
                    String envelope=buffer.toString("UTF-8");
                    UpdateVerifier.Manifest manifest=UpdateVerifier.verifyManifest(envelope,key,installed);
                    if(manifest.version==installed){result(listener,false,installed,installed,null);return;}
                    download(client,manifest,envelope,installed,listener);
                }catch(Exception e){result(listener,false,installed,0,e.getMessage());}
            }
        });
    }

    static File updateDirectory(Context context){File directory=new File(context.getFilesDir(),"updates");if(!directory.exists()&&!directory.mkdirs())throw new IllegalStateException("Cannot create private update directory");return directory;}
    private void download(OkHttpClient client,UpdateVerifier.Manifest manifest,String envelope,int installed,Listener listener){
        final Request request;
        try{request=net.updateApkRequest(manifest.path);}
        catch(IllegalArgumentException e){result(listener,false,installed,manifest.version,e.getMessage());return;}
        if(request==null){result(listener,false,installed,manifest.version,"Update session expired");return;}
        http(client).newCall(request).enqueue(new Callback(){
            @Override public void onFailure(Call call,IOException e){new File(updateDirectory(context),"app-release.part.apk").delete();result(listener,false,installed,manifest.version,"Download interrupted: "+e.getMessage());}
            @Override public void onResponse(Call call,Response response){
                File directory=updateDirectory(context);
                File partial=new File(directory,"app-release.part.apk");
                File verified=new File(directory,"app-release.apk");
                File verifiedManifest=new File(directory,"manifest.json");
                try(Response r=response){
                    if(!r.isSuccessful()||r.body()==null)throw new IOException(httpError(r.code()));
                    if(r.body().contentLength()>manifest.size)throw new IOException("APK size mismatch");
                    if(partial.exists()&&!partial.delete())throw new IOException("Cannot clear interrupted download");
                    long total=0;int last=-1;
                    try(InputStream in=r.body().byteStream();FileOutputStream out=new FileOutputStream(partial)){
                        byte[] buffer=new byte[65536];int n;
                        while((n=in.read(buffer))!=-1){
                            if(!net.isUpdateSessionCurrent(request))throw new IOException("Update session disconnected");
                            total+=n;if(total>manifest.size)throw new IOException("APK size mismatch");
                            out.write(buffer,0,n);
                            int percent=(int)(100*total/manifest.size);
                            if(percent!=last){last=percent;progress(listener,percent);}
                        }
                        out.getFD().sync();
                    }
                    UpdateVerifier.verifyApk(context,partial,manifest,installed);
                    if(verified.exists()&&!verified.delete())throw new IOException("Cannot replace old update");
                    if(!partial.renameTo(verified))throw new IOException("Cannot store verified update");
                    try(FileOutputStream out=new FileOutputStream(verifiedManifest)){
                        out.write(envelope.getBytes("UTF-8"));out.getFD().sync();
                    }
                    result(listener,true,installed,manifest.version,null);
                }catch(Exception e){partial.delete();verified.delete();verifiedManifest.delete();result(listener,false,installed,manifest.version,e.getMessage());}
            }
        });
    }
    private OkHttpClient http(OkHttpClient client){return client.newBuilder().followRedirects(false).followSslRedirects(false).readTimeout(30,TimeUnit.SECONDS).build();}
    private static String httpError(int code){return code==404||code==401||code==403?"Update session expired or unauthorized":"Update server returned HTTP "+code;}
    private void progress(Listener listener,int value){main.post(()->listener.onProgress(value));}
    private void result(Listener listener,boolean downloaded,int installed,int latest,String error){BUSY.set(false);main.post(()->listener.onResult(downloaded,installed,latest,error));}
}
