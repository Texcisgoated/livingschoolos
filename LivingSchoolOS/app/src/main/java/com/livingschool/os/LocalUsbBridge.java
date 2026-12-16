package com.livingschool.os;

import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Loopback-only ADB-forwardable diagnostic endpoint. No network bind and no motors. */
public final class LocalUsbBridge {
    private final ArduinoUsbManager usb; private volatile boolean running; private ServerSocket server; private Thread thread;
    public LocalUsbBridge(ArduinoUsbManager m){usb=m;}
    public synchronized void start(){if(running)return;try{server=new ServerSocket(8765,8,InetAddress.getByName("127.0.0.1"));running=true;thread=new Thread(()->{while(running){try{Socket s=server.accept();handle(s);}catch(Exception ignored){}}},"usb-http");thread.start();}catch(Exception ignored){}}
    public synchronized void stop(){running=false;try{if(server!=null)server.close();}catch(Exception ignored){}}
    private void handle(Socket s){try(Socket x=s){BufferedReader r=new BufferedReader(new InputStreamReader(x.getInputStream(),StandardCharsets.US_ASCII));String request=r.readLine();if(request==null)return;String line;while((line=r.readLine())!=null&&!line.isEmpty()){}boolean accepted=false;if(request.startsWith("GET /query")){int q=request.indexOf("cmd=");if(q>=0){String v=request.substring(q+4).split("[ &]")[0];try{accepted=usb.diagnosticQuery(Integer.parseInt(v));}catch(Exception ignored){}}}JSONObject bodyJson=usb.snapshot();bodyJson.put("diagnostic_query_accepted",accepted);byte[] body=bodyJson.toString().getBytes(StandardCharsets.UTF_8);String h="HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n";x.getOutputStream().write(h.getBytes(StandardCharsets.US_ASCII));x.getOutputStream().write(body);x.getOutputStream().flush();}catch(Exception ignored){}}
}
