package com.livingschool.os;

import android.os.Handler;
import android.os.Looper;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Single-owner TCP client patterned after the verified standalone diagnostic APK. */
public final class Esp32TcpLink {
  public interface Listener { void state(String s); void log(String s); }
  private final Listener listener; private final Object ioLock=new Object(); private final Handler retryHandler=new Handler(Looper.getMainLooper()); private final ExecutorService writer=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"esp32-tcp-writer");t.setDaemon(true);return t;});
  private volatile boolean requested; private volatile boolean connected; private volatile Socket socket; private volatile OutputStream out; private int generation; private long retryDelayMs=1000;
  public Esp32TcpLink(Listener l){listener=l;}
  public synchronized void connect(){if(requested)return;requested=true;new Thread(this::open,"esp32-tcp-connect").start();}
  private void open(){final int g;final Socket s;try{ synchronized(this){g=++generation;s=new Socket();socket=s;} listener.state("CONNECTING TCP 192.0.2.19:100");s.connect(new InetSocketAddress("192.0.2.19",100),4000);s.setSoTimeout(500);final OutputStream o=s.getOutputStream();synchronized(this){if(g!=generation||!requested){s.close();return;}out=o;connected=true;retryDelayMs=1000;}listener.state("TCP CONNECTED");new Thread(()->heartbeatLoop(o,g),"esp32-tcp-heartbeat").start();readLoop(s,o,g);}catch(Exception e){listener.state("TCP DISCONNECTED: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));fail(generation);}}
  private void heartbeatLoop(OutputStream o,int g){try{Thread.sleep(1500);write(o,g,"{\"N\":21,\"H\":\"android-diag-21\",\"D1\":2}",false);Thread.sleep(400);write(o,g,"{\"N\":22,\"H\":\"android-diag-22\",\"D1\":0}",false);Thread.sleep(400);write(o,g,"{\"N\":23,\"H\":\"android-diag-23\",\"D1\":0}",false);}catch(Exception ignored){}}
  private void readLoop(Socket s,OutputStream o,int g){try{InputStream in=s.getInputStream();byte[] b=new byte[256];StringBuilder frame=new StringBuilder();while(isCurrent(s,g)){try{int n=in.read(b);if(n<0)break;for(int i=0;i<n;i++){char c=(char)(b[i]&255);frame.append(c);if(c=='}'){String f=frame.toString();frame.setLength(0);listener.log("TCP RX "+f);if("{Heartbeat}".equals(f))write(o,g,"{Heartbeat}",true);}}}catch(java.net.SocketTimeoutException ignored){}}}catch(Exception e){listener.log("TCP RX ERROR "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));}finally{fail(g);}}
  private boolean isCurrent(Socket s,int g){return requested&&connected&&socket==s&&generation==g;}
  private boolean write(OutputStream o,int g,String frame,boolean heartbeat){byte[] p=frame.getBytes(StandardCharsets.UTF_8);synchronized(ioLock){try{if(!isCurrent(socket,g)||out!=o)return false;o.write(p);o.flush();listener.log(heartbeat?"TCP HEARTBEAT ECHO":"TCP TX "+p.length+" bytes "+frame);return true;}catch(Exception e){listener.log("TCP TX ERROR "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()));fail(g);return false;}}}
  public boolean send(String frame){final OutputStream o=out;final int g=generation;if(o==null||!connected)return false;try{writer.execute(()->write(o,g,frame,false));return true;}catch(Exception e){listener.log("TCP TX QUEUE ERROR "+e.getClass().getSimpleName());return false;}}
  private void fail(int g){Socket s=null;long delay;synchronized(this){if(g!=generation)return;connected=false;s=socket;socket=null;out=null;delay=retryDelayMs;retryDelayMs=Math.min(15000,retryDelayMs*2);}try{if(s!=null)s.close();}catch(Exception ignored){}listener.state("TCP DISCONNECTED");if(requested)retryHandler.postDelayed(()->{if(requested&&!connected)new Thread(this::open,"esp32-tcp-reconnect").start();},delay);}
  public synchronized void close(){requested=false;retryHandler.removeCallbacksAndMessages(null);generation++;connected=false;Socket s=socket;socket=null;out=null;try{if(s!=null)s.close();}catch(Exception ignored){}}
  public boolean connected(){return requested&&connected&&socket!=null&&!socket.isClosed();}
}
