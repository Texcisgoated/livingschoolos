package com.livingschool.os;

import android.app.Activity;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;

final class UpdateInstaller {
    interface Listener { void onError(String message); }

    static void launch(Activity activity,Listener listener){
        new Thread(()->{
            try {
                File directory=UpdateManager.updateDirectory(activity);
                File apk=new File(directory,"app-release.apk");
                File signedManifest=new File(directory,"manifest.json");
                if(!apk.isFile()||!signedManifest.isFile())throw new Exception("No verified update is available");
                byte[] key;
                try(InputStream stream=activity.getAssets().open("update-signing.pub")){key=UpdateVerifier.readPublicKey(stream);}
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                try(InputStream stream=new FileInputStream(signedManifest)){
                    byte[] buffer=new byte[4096];int n;
                    while((n=stream.read(buffer))!=-1){if(bytes.size()+n>65536)throw new Exception("Stored manifest too large");bytes.write(buffer,0,n);}
                }
                int installed=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionCode;
                UpdateVerifier.Manifest manifest=UpdateVerifier.verifyManifest(bytes.toString("UTF-8"),key,installed);
                UpdateVerifier.verifyApk(activity,apk,manifest,installed);
                final File installFile;
                if(Build.VERSION.SDK_INT<24){
                    installFile=new File(activity.getCacheDir(),"verified-update.apk");
                    if(installFile.exists()&&!installFile.delete())throw new Exception("Cannot clear previous installer copy");
                    try {
                        try(InputStream in=new FileInputStream(apk);FileOutputStream out=new FileOutputStream(installFile)){
                            byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                            out.getFD().sync();
                        }
                        UpdateVerifier.verifyApk(activity,installFile,manifest,installed);
                        if(!installFile.setReadable(true,false))throw new Exception("Cannot share APK with Android installer");
                    }catch(Exception e){installFile.delete();throw e;}
                }else installFile=apk;
                activity.runOnUiThread(()->{
                    try {
                        if(Build.VERSION.SDK_INT>=26&&!activity.getPackageManager().canRequestPackageInstalls()){
                            Intent settings=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:"+activity.getPackageName()));
                            activity.startActivity(settings);
                            listener.onError("Allow installs from this app, then tap Install Update again");
                            return;
                        }
                        Uri uri=Build.VERSION.SDK_INT<24?Uri.fromFile(installFile):
                            FileProvider.getUriForFile(activity,activity.getPackageName()+".updates",installFile);
                        Intent install=new Intent(Build.VERSION.SDK_INT<24?Intent.ACTION_VIEW:Intent.ACTION_INSTALL_PACKAGE);
                        install.setDataAndType(uri,"application/vnd.android.package-archive");
                        install.setClipData(ClipData.newRawUri("update",uri));
                        install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        try {activity.startActivity(install);}
                        catch(ActivityNotFoundException e){
                            Intent legacy=new Intent(Intent.ACTION_VIEW);
                            legacy.setDataAndType(uri,"application/vnd.android.package-archive");
                            legacy.setClipData(ClipData.newRawUri("update",uri));
                            legacy.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            activity.startActivity(legacy);
                        }
                    }catch(Exception e){clearStaged(activity);listener.onError("Could not open Android installer: "+e.getMessage());}
                });
            }catch(Exception e){activity.runOnUiThread(()->listener.onError("Update verification failed: "+e.getMessage()));}
        },"update-install-check").start();
    }
    static void clearStaged(Context context){
        new File(context.getCacheDir(),"verified-update.apk").delete();
        File directory=new File(context.getFilesDir(),"updates");
        File signedManifest=new File(directory,"manifest.json");
        if(!signedManifest.isFile())return;
        try(InputStream in=new FileInputStream(signedManifest)){
            byte[] data=new byte[65536];int length=in.read(data);
            if(length<=0)return;
            JSONObject envelope=new JSONObject(new String(data,0,length,"UTF-8"));
            int installed=context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionCode;
            if(envelope.getJSONObject("manifest").getInt("version_code")<=installed){
                new File(directory,"app-release.apk").delete();
                signedManifest.delete();
            }
        }catch(Exception ignored){}
    }
    static void cleanupAfterRestart(Context context){
        clearStaged(context);
        new File(new File(context.getFilesDir(),"updates"),"app-release.part.apk").delete();
    }
}
