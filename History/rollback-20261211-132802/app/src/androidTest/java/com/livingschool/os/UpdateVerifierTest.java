package com.livingschool.os;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import android.util.Base64;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import org.bouncycastle.crypto.signers.Ed25519Signer;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class UpdateVerifierTest {
    private interface Throwing { void run() throws Exception; }
    private void rejects(Throwing action) throws Exception {
        try { action.run(); fail("Expected rejection"); }
        catch (Exception expected) { /* rejected */ }
    }
    private String signed(String manifest,Ed25519PrivateKeyParameters key) {
        Ed25519Signer signer=new Ed25519Signer();signer.init(true,key);
        byte[] bytes=manifest.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        signer.update(bytes,0,bytes.length);
        return "{\"manifest\":"+manifest+",\"signature\":\""+Base64.encodeToString(signer.generateSignature(),Base64.NO_WRAP)+"\"}";
    }
    @Test public void signatureAndDowngradeChecks() throws Exception {
        byte[] seed=new byte[32];for(int i=0;i<seed.length;i++)seed[i]=(byte)(i+1);
        Ed25519PrivateKeyParameters privateKey=new Ed25519PrivateKeyParameters(seed,0);
        byte[] publicKey=privateKey.generatePublicKey().getEncoded();
        String manifest="{\"version_code\":2,\"apk_size\":100,\"sha256\":\""+repeat("a",64)+"\",\"download_path\":\"/updates/app-release.apk\",\"min_android_api\":19}";
        String valid=signed(manifest,privateKey);
        assertEquals(2,UpdateVerifier.verifyManifest(valid,publicKey,1).version);
        rejects(()->UpdateVerifier.verifyManifest(valid.replace("\"version_code\":2","\"version_code\":3"),publicKey,1));
        rejects(()->UpdateVerifier.verifyManifest("{\"manifest\":"+manifest+"}",publicKey,1));
        assertEquals(2,UpdateVerifier.verifyManifest(valid,publicKey,2).version);
        rejects(()->UpdateVerifier.verifyManifest(valid,publicKey,3));
        rejects(()->UpdateVerifier.verifyManifest(signed(manifest.replace("\"apk_size\":100","\"apk_size\":0"),privateKey),publicKey,1));
    }
    @Test public void corruptApkAndSizeAreRejected() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File apk=new File(context.getCacheDir(),"bad-update.apk");
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(FileInputStream in=new FileInputStream(context.getApplicationInfo().sourceDir);FileOutputStream out=new FileOutputStream(apk)){
            byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1){out.write(buffer,0,n);digest.update(buffer,0,n);}
        }
        byte[] hash=digest.digest();
        StringBuilder hex=new StringBuilder();for(byte b:hash)hex.append(String.format(java.util.Locale.US,"%02x",b&255));
        UpdateVerifier.Manifest wrongSize=new UpdateVerifier.Manifest(2,apk.length()+1,hex.toString(),"/updates/app-release.apk");
        UpdateVerifier.Manifest wrongHash=new UpdateVerifier.Manifest(2,apk.length(),repeat("0",64),"/updates/app-release.apk");
        try {
            rejects(()->UpdateVerifier.verifyApk(context,apk,wrongSize,1));
            rejects(()->UpdateVerifier.verifyApk(context,apk,wrongHash,1));
            UpdateVerifier.Manifest oldVersion=new UpdateVerifier.Manifest(2,apk.length(),hex.toString(),"/updates/app-release.apk");
            rejects(()->UpdateVerifier.verifyApk(context,apk,oldVersion,1));
            try(RandomAccessFile file=new RandomAccessFile(apk,"rw")){
                file.seek(100);int original=file.read();file.seek(100);file.write(original^1);
            }
            rejects(()->UpdateVerifier.verifyApk(context,apk,oldVersion,1));
        } finally {apk.delete();}
    }
    @Test public void installerCopiesAreRemovedAfterInstall() throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        File directory=UpdateManager.updateDirectory(context);
        File staged=new File(context.getCacheDir(),"verified-update.apk");
        File apk=new File(directory,"app-release.apk");
        File manifest=new File(directory,"manifest.json");
        File partial=new File(directory,"app-release.part.apk");
        int installed=context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionCode;
        try {
            try(FileOutputStream out=new FileOutputStream(staged)){out.write(1);}
            try(FileOutputStream out=new FileOutputStream(apk)){out.write(1);}
            try(FileOutputStream out=new FileOutputStream(partial)){out.write(1);}
            try(FileOutputStream out=new FileOutputStream(manifest)){
                out.write(("{\"manifest\":{\"version_code\":"+installed+"}}").getBytes("UTF-8"));
            }
            UpdateInstaller.cleanupAfterRestart(context);
            assertFalse(staged.exists());
            assertFalse(apk.exists());
            assertFalse(manifest.exists());
            assertFalse(partial.exists());
        } finally {staged.delete();apk.delete();manifest.delete();partial.delete();}
    }
    private static String repeat(String s,int n){StringBuilder b=new StringBuilder();for(int i=0;i<n;i++)b.append(s);return b.toString();}
}
