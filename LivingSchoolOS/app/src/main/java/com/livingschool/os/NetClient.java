package com.livingschool.os;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import org.json.JSONObject;
import java.io.InputStream;
import java.net.Socket;
import java.net.InetAddress;
import java.net.Inet4Address;
import java.util.ArrayList;
import java.util.List;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.security.cert.X509Certificate;
import okhttp3.OkHttpClient;
import okhttp3.Dns;
import okhttp3.ConnectionSpec;
import okhttp3.TlsVersion;
import okhttp3.CipherSuite;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

public class NetClient {
    public interface Listener { void onState(String state, String mode); void onJson(JSONObject json); void onAudio(String id, byte[] wav); void onCamera(byte[] jpeg); }
    private final Context context;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebSocket socket;
    private OkHttpClient client;
    private boolean stopped, triedLocal, connected;
    private int attempts;
    private String mode="REMOTE";
    private String sessionToken;
    private long lastMessage;
    private Runnable heartbeat;
    NetClient(Context context, Listener listener) {this.context=context.getApplicationContext();this.listener=listener;}
    public synchronized void start() {stopped=false;attempts=0;triedLocal=false;SharedPreferences s=context.getSharedPreferences("settings",0);if(BuildConfig.ROS_DEV)s.edit().putString("connection","ROS").apply();String c=s.getString("connection",BuildConfig.ROS_DEV?"ROS":"AUTO");connect("LOCAL".equals(c)||"ROS".equals(c));}
    public synchronized void stop() {stopped=true;connected=false;sessionToken=null;if(socket!=null)socket.close(1000,"closed");if(client!=null)client.dispatcher().executorService().shutdown();main.removeCallbacksAndMessages(null);}
    public synchronized boolean isConnected(){return connected;}
    public synchronized String mode(){return mode;}
    public synchronized Request updateManifestRequest(){
        if(stopped||!connected||sessionToken==null||client==null)return null;
        SharedPreferences p=context.getSharedPreferences("settings",0);
        String host="LOCAL".equals(mode)?localHost(p):p.getString("server","aichat.laskify.com");
        return new Request.Builder().url("https://"+host+"/updates/manifest").header("Authorization","Session "+sessionToken).build();
    }
    public synchronized Request updateApkRequest(String path){
        if(!"/updates/app-release.apk".equals(path))throw new IllegalArgumentException("Invalid APK path");
        Request manifest=updateManifestRequest();
        return manifest==null?null:manifest.newBuilder().url(manifest.url().newBuilder().encodedPath(path).build()).build();
    }
    public synchronized OkHttpClient updateHttpClient(){return client;}
    private String localHost(SharedPreferences p){return p.getString("local","192.0.2.174")+":8443";}
    private String rosHost(SharedPreferences p){return p.getString("local","192.0.2.174")+(BuildConfig.XIAOZHI_DEV?":9555":":9444");}
    public synchronized boolean isUpdateSessionCurrent(Request request){
        return !stopped&&connected&&sessionToken!=null
            &&("Session "+sessionToken).equals(request.header("Authorization"));
    }
    private void emit(final String state) {main.post(()->listener.onState(state,mode));}
    private void connect(boolean local) {
        if(stopped)return;
        mode=local?"LOCAL":"REMOTE";emit("RECONNECTING");
        SharedPreferences p=context.getSharedPreferences("settings",0);
        String remote=p.getString("server","aichat.laskify.com");
        boolean ros="ROS".equals(p.getString("connection","AUTO"));
        String path=BuildConfig.XIAOZHI_DEV?"/xiaozhi/v1/":"/session";
        String url=local?"wss://"+(ros?rosHost(p):localHost(p))+path:"wss://"+remote+path;
        try {
            X509TrustManager trust=trustManager(local);
            SSLContext ssl=SSLContext.getInstance("TLSv1.2");ssl.init(null,new TrustManager[]{trust},null);
            Dns ipv4First=hostname->{List<InetAddress> all=Dns.SYSTEM.lookup(hostname),ordered=new ArrayList<>();for(InetAddress a:all)if(a instanceof Inet4Address)ordered.add(a);if(ordered.isEmpty())throw new java.net.UnknownHostException("No IPv4 address for "+hostname);return ordered;};
            ConnectionSpec tls12=new ConnectionSpec.Builder(ConnectionSpec.COMPATIBLE_TLS).tlsVersions(TlsVersion.TLS_1_2).cipherSuites(CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_CBC_SHA,CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_CBC_SHA,CipherSuite.TLS_RSA_WITH_AES_128_CBC_SHA).build();
            client=new OkHttpClient.Builder().dns(ipv4First).connectionSpecs(Arrays.asList(tls12)).sslSocketFactory(new Tls12Factory(ssl.getSocketFactory()),trust).connectTimeout(8,TimeUnit.SECONDS).readTimeout(0,TimeUnit.MILLISECONDS).pingInterval(20,TimeUnit.SECONDS).build();
            Request request=new Request.Builder().url(url).header("Authorization","Bearer "+BuildConfig.APP_CREDENTIAL).build();
            socket=client.newWebSocket(request,new WebSocketListener(){
                @Override public void onOpen(WebSocket ws,Response response){synchronized(NetClient.this){connected=true;attempts=0;triedLocal=local;lastMessage=System.currentTimeMillis();}emit("AUTHENTICATING");startHeartbeat();}
                @Override public void onMessage(WebSocket ws,String text){lastMessage=System.currentTimeMillis();try {JSONObject j=new JSONObject(text);if("session".equals(j.optString("type"))){synchronized(NetClient.this){sessionToken=j.optString("token",null);}emit("READY");}main.post(()->listener.onJson(j));}catch(Exception e){Log.w("LivingSchool","Invalid gateway message");}}
                @Override public void onMessage(WebSocket ws,ByteString bytes){lastMessage=System.currentTimeMillis();byte[] raw=bytes.toByteArray();byte[] cameraHeader="CAMERA_FRAME\n".getBytes();if(raw.length>=cameraHeader.length&&Arrays.equals(Arrays.copyOf(raw,cameraHeader.length),cameraHeader)){byte[] jpg=Arrays.copyOfRange(raw,cameraHeader.length,raw.length);main.post(()->listener.onCamera(jpg));}else if(raw.length>37&&raw[36]==10){String id=new String(raw,0,36);byte[] wav=Arrays.copyOfRange(raw,37,raw.length);main.post(()->listener.onAudio(id,wav));}}
                @Override public void onClosed(WebSocket ws,int code,String reason){lost(local);}
                @Override public void onFailure(WebSocket ws,Throwable error,Response response){Log.w("LivingSchool","Gateway connection failed: "+error.getClass().getSimpleName()+" "+error.getMessage());lost(local);}
            });
        }catch(Exception e){Log.w("LivingSchool","TLS setup failed: "+e.getClass().getSimpleName());lost(local);}
    }
    private synchronized void lost(boolean wasLocal){if(stopped)return;connected=false;sessionToken=null;emit("RECONNECTING");main.removeCallbacks(heartbeat==null?()->{}:heartbeat);SharedPreferences p=context.getSharedPreferences("settings",0);String pref=p.getString("connection","AUTO");if(!wasLocal && !"REMOTE".equals(pref) && !triedLocal){triedLocal=true;main.postDelayed(()->connect(true),500);return;}long delay=Math.min(30000,1000L<<Math.min(attempts++,5));main.postDelayed(()->{if("LOCAL".equals(pref))connect(true);else{triedLocal=false;connect(false);}},delay);}
    private void startHeartbeat(){heartbeat=new Runnable(){public void run(){if(!connected||stopped)return;if(System.currentTimeMillis()-lastMessage>65000){socket.cancel();return;}try{socket.send("{\"type\":\"ping\"}");}catch(Exception ignored){}main.postDelayed(this,20000);}};main.postDelayed(heartbeat,20000);}
    public String send(String type,String text){if(!isConnected())return null;String id=UUID.randomUUID().toString();try{JSONObject j=new JSONObject().put("type",type).put("id",id);if(text!=null)j.put("text",text);if("chat".equals(type))j.put("audio_stream",true);socket.send(j.toString());}catch(Exception ignored){}return id;}
    public String sendBinary(String type,byte[] data){String id=send(type,null);if(id==null)return null;byte[] head=(id+"\n").getBytes();byte[] bytes=new byte[head.length+data.length];System.arraycopy(head,0,bytes,0,head.length);System.arraycopy(data,0,bytes,head.length,data.length);socket.send(ByteString.of(bytes));return id;}
    public void cancel(String id){if(id==null||socket==null)return;try{socket.send(new JSONObject().put("type","cancel").put("id",id).toString());}catch(Exception ignored){}}
    public void subscribeCamera(boolean enabled){if(socket!=null)try{socket.send(new JSONObject().put("type","camera.subscribe").put("enabled",enabled).toString());}catch(Exception ignored){}}
    public void cameraConfig(boolean enabled,int fps,String resolution){if(socket!=null)try{socket.send(new JSONObject().put("type","camera.config").put("enabled",enabled).put("fps",fps).put("resolution",resolution).toString());}catch(Exception ignored){}}
    public String sendBinary(String type,byte[] data,String language){if(!isConnected())return null;String id=UUID.randomUUID().toString();try{socket.send(new JSONObject().put("type",type).put("id",id).put("language",language).put("audio_stream",true).toString());byte[] head=(id+"\n").getBytes();byte[] bytes=new byte[head.length+data.length];System.arraycopy(head,0,bytes,0,head.length);System.arraycopy(data,0,bytes,head.length,data.length);socket.send(ByteString.of(bytes));return id;}catch(Exception e){return null;}}
    public String startStream(String language){if(!isConnected())return null;String id=UUID.randomUUID().toString();try{socket.send(new JSONObject().put("type","voice.start").put("id",id).put("language",language).toString());return id;}catch(Exception e){return null;}}
    public boolean streamChunk(String id,byte[] pcm){if(!isConnected()||id==null)return false;byte[] head=(id+"\nPCM\n").getBytes();byte[] bytes=new byte[head.length+pcm.length];System.arraycopy(head,0,bytes,0,head.length);System.arraycopy(pcm,0,bytes,head.length,pcm.length);return socket.send(ByteString.of(bytes));}
    public boolean endStream(String id){if(!isConnected()||id==null)return false;try{return socket.send(new JSONObject().put("type","voice.end").put("id",id).toString());}catch(Exception e){return false;}}
    private X509TrustManager trustManager(boolean local)throws Exception{
        TrustManagerFactory defaultFactory=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());defaultFactory.init((KeyStore)null);X509TrustManager system=(X509TrustManager)defaultFactory.getTrustManagers()[0];
        CertificateFactory cf=CertificateFactory.getInstance("X.509");KeyStore store=KeyStore.getInstance(KeyStore.getDefaultType());store.load(null);
        String[] files=local?new String[]{"local-server.crt"}:new String[]{"isrg-root-x1.pem","isrg-root-x2.pem"};
        for(int i=0;i<files.length;i++){InputStream in=context.getAssets().open(files[i]);try{Certificate c=cf.generateCertificate(in);store.setCertificateEntry("root"+i,c);}finally{in.close();}}
        TrustManagerFactory extraFactory=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());extraFactory.init(store);X509TrustManager extra=(X509TrustManager)extraFactory.getTrustManagers()[0];
        if(local)return extra;
        return new X509TrustManager(){public X509Certificate[] getAcceptedIssuers(){X509Certificate[] a=system.getAcceptedIssuers(),b=extra.getAcceptedIssuers();X509Certificate[] all=Arrays.copyOf(a,a.length+b.length);System.arraycopy(b,0,all,a.length,b.length);return all;}public void checkClientTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{system.checkClientTrusted(c,a);}public void checkServerTrusted(X509Certificate[] c,String a)throws java.security.cert.CertificateException{try{system.checkServerTrusted(c,a);}catch(java.security.cert.CertificateException e){extra.checkServerTrusted(c,a);}}};
    }
    private static class Tls12Factory extends SSLSocketFactory {private final SSLSocketFactory base;Tls12Factory(SSLSocketFactory b){base=b;}private Socket set(Socket s){if(s instanceof SSLSocket)((SSLSocket)s).setEnabledProtocols(new String[]{"TLSv1.2"});return s;}public String[] getDefaultCipherSuites(){return base.getDefaultCipherSuites();}public String[] getSupportedCipherSuites(){return base.getSupportedCipherSuites();}public Socket createSocket(Socket s,String h,int p,boolean c)throws java.io.IOException{return set(base.createSocket(s,h,p,c));}public Socket createSocket(String h,int p)throws java.io.IOException{return set(base.createSocket(h,p));}public Socket createSocket(String h,int p,java.net.InetAddress l,int lp)throws java.io.IOException{return set(base.createSocket(h,p,l,lp));}public Socket createSocket(java.net.InetAddress a,int p)throws java.io.IOException{return set(base.createSocket(a,p));}public Socket createSocket(java.net.InetAddress a,int p,java.net.InetAddress l,int lp)throws java.io.IOException{return set(base.createSocket(a,p,l,lp));}}
}
