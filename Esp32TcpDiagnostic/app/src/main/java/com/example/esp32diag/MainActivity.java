package com.example.esp32diag;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class MainActivity extends Activity {
  private final String host="10.141.62.19"; private final int port=100;
  private TextView log; private Socket socket; private OutputStream out; private InputStream in; private volatile boolean running;
  private final Object lock=new Object();
  public void onCreate(Bundle b){super.onCreate(b); LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(12,12,12,12);
    TextView title=new TextView(this); title.setText("ESP32 TCP / UART2 READ-ONLY DIAGNOSTIC"); title.setTextSize(18); title.setTextColor(Color.DKGRAY); root.addView(title);
    LinearLayout row=new LinearLayout(this);
    row.addView(btn("CONNECT",v->connect())); row.addView(btn("HEARTBEAT",v->send("{Heartbeat}")));
    row.addView(btn("N=21 D1=2",v->send("{\"N\":21,\"H\":\"diag-21\",\"D1\":2}")));
    row.addView(btn("N=22 D1=0",v->send("{\"N\":22,\"H\":\"diag-22\",\"D1\":0}")));
    row.addView(btn("N=23 D1=0",v->send("{\"N\":23,\"H\":\"diag-23\",\"D1\":0}"))); root.addView(row);
    log=new TextView(this); log.setTextSize(12); log.setTextColor(Color.BLACK); ScrollView scroll=new ScrollView(this); scroll.addView(log); root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); setContentView(root);
  }
  Button btn(String s,View.OnClickListener l){Button b=new Button(this);b.setText(s);b.setOnClickListener(l);return b;}
  void write(String s){runOnUiThread(()->{log.append(s+"\n");});}
  String hex(byte[] a){StringBuilder x=new StringBuilder();for(byte v:a)x.append(String.format(Locale.US,"%02X ",v&255));return x.toString().trim();}
  void connect(){new Thread(()->{try{socket=new Socket();socket.connect(new InetSocketAddress(host,port),4000);socket.setSoTimeout(500);out=socket.getOutputStream();in=socket.getInputStream();running=true;write("CONNECTED "+host+":"+port);new Thread(this::reader,"esp32-reader").start();}catch(Exception e){write("CONNECT ERROR "+e);}}).start();}
  void send(String text){new Thread(()->{try{byte[] p=text.getBytes(StandardCharsets.UTF_8);synchronized(lock){if(out==null)throw new IOException("not connected");out.write(p);out.flush();}write("TX "+p.length+" bytes: "+text);write("TX HEX: "+hex(p));}catch(Exception e){write("TX ERROR "+e);}}).start();}
  void reader(){byte[] b=new byte[256];while(running){try{int n=in.read(b);if(n>0){byte[] c=new byte[n];System.arraycopy(b,0,c,0,n);String s=new String(c,StandardCharsets.UTF_8);write("RX "+n+" bytes: "+s);write("RX HEX: "+hex(c));if(s.indexOf("{Heartbeat}")>=0) send("{Heartbeat}");}}catch(SocketTimeoutException e){}catch(Exception e){write("RX END "+e);running=false;}}}
  protected void onDestroy(){running=false;try{if(socket!=null)socket.close();}catch(Exception ignored){}super.onDestroy();}
}
