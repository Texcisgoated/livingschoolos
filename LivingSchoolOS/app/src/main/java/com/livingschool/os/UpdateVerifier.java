package com.livingschool.os;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.util.Base64;
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.signers.Ed25519Signer;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.util.Arrays;

final class UpdateVerifier {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final byte[] ED25519_PREFIX = {0x30,0x2a,0x30,0x05,0x06,0x03,0x2b,0x65,0x70,0x03,0x21,0x00};
    static final long MAX_APK_BYTES = 500L * 1024 * 1024;

    static final class Manifest {
        final int version;
        final long size;
        final String sha256;
        final String path;
        Manifest(int version, long size, String sha256, String path) {
            this.version=version; this.size=size; this.sha256=sha256; this.path=path;
        }
    }

    static Manifest verifyManifest(String envelope, byte[] publicKey, int installedVersion) throws Exception {
        JSONObject outer=new JSONObject(envelope);
        String signature=outer.getString("signature");
        if(!signature.matches("[A-Za-z0-9+/]{86}=="))throw new IOException("Invalid manifest signature");
        int start=envelope.indexOf("\"manifest\"");
        if(start<0 || envelope.indexOf("\"manifest\"",start+10)>=0)throw new IOException("Invalid manifest envelope");
        start=envelope.indexOf(':',start+10)+1;
        while(start<envelope.length() && Character.isWhitespace(envelope.charAt(start)))start++;
        if(start>=envelope.length() || envelope.charAt(start)!='{')throw new IOException("Missing manifest object");
        int end=objectEnd(envelope,start);
        byte[] signed=envelope.substring(start,end).getBytes(UTF8);
        if(publicKey.length!=32)throw new IOException("Invalid trusted public key");
        Ed25519Signer verifier=new Ed25519Signer();
        verifier.init(false,new Ed25519PublicKeyParameters(publicKey,0));
        verifier.update(signed,0,signed.length);
        if(!verifier.verifySignature(Base64.decode(signature,Base64.NO_WRAP)))throw new IOException("Manifest signature mismatch");
        JSONObject data=new JSONObject(new String(signed,UTF8));
        int version=data.getInt("version_code");
        long size=data.getLong("apk_size");
        String hash=data.getString("sha256");
        String path=data.getString("download_path");
        if(version<installedVersion)throw new IOException("Manifest version downgrade");
        if(size<=0 || size>MAX_APK_BYTES || !hash.matches("[0-9a-fA-F]{64}") || !"/updates/app-release.apk".equals(path))
            throw new IOException("Invalid update metadata");
        if(data.getInt("min_android_api")>android.os.Build.VERSION.SDK_INT)throw new IOException("Update requires newer Android");
        return new Manifest(version,size,hash,path);
    }

    private static int objectEnd(String s,int start)throws IOException {
        int depth=0; boolean quoted=false,escaped=false;
        for(int i=start;i<s.length();i++){
            char c=s.charAt(i);
            if(quoted){if(escaped)escaped=false;else if(c=='\\')escaped=true;else if(c=='"')quoted=false;}
            else if(c=='"')quoted=true;
            else if(c=='{')depth++;
            else if(c=='}' && --depth==0)return i+1;
        }
        throw new IOException("Incomplete manifest");
    }

    static byte[] readPublicKey(InputStream stream)throws IOException {
        byte[] bytes=new byte[256]; int length=0,n;
        while((n=stream.read(bytes,length,bytes.length-length))>0)length+=n;
        String pem=new String(bytes,0,length,UTF8).replace("-----BEGIN PUBLIC KEY-----","").replace("-----END PUBLIC KEY-----","").replaceAll("\\s","");
        byte[] der=Base64.decode(pem,Base64.DEFAULT);
        if(der.length!=44 || !Arrays.equals(Arrays.copyOf(der,12),ED25519_PREFIX))throw new IOException("Invalid trusted public key");
        return Arrays.copyOfRange(der,12,44);
    }

    static void verifyApk(Context context,File apk,Manifest manifest,int installedVersion)throws Exception {
        if(apk.length()!=manifest.size)throw new IOException("APK size mismatch");
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(apk)){
            byte[] buffer=new byte[65536]; int n;
            while((n=in.read(buffer))!=-1)digest.update(buffer,0,n);
        }
        StringBuilder hex=new StringBuilder();for(byte b:digest.digest())hex.append(String.format(java.util.Locale.US,"%02x",b&255));
        if(!hex.toString().equalsIgnoreCase(manifest.sha256))throw new IOException("APK checksum mismatch");
        PackageManager pm=context.getPackageManager();
        PackageInfo installed=pm.getPackageInfo(context.getPackageName(),PackageManager.GET_SIGNATURES);
        PackageInfo candidate=pm.getPackageArchiveInfo(apk.getAbsolutePath(),PackageManager.GET_SIGNATURES);
        if(candidate==null || candidate.signatures==null || installed.signatures==null)throw new IOException("APK package or signature missing");
        if(!context.getPackageName().equals(candidate.packageName))throw new IOException("APK package identity mismatch");
        if(candidate.versionCode!=manifest.version || candidate.versionCode<=installedVersion || candidate.versionCode<=installed.versionCode)
            throw new IOException("APK version mismatch or downgrade");
        if(candidate.signatures.length!=installed.signatures.length)throw new IOException("APK signing certificate mismatch");
        for(Signature signature:candidate.signatures){
            boolean matched=false;
            for(Signature original:installed.signatures)if(signature.equals(original)){matched=true;break;}
            if(!matched)throw new IOException("APK signing certificate mismatch");
        }
    }
}
