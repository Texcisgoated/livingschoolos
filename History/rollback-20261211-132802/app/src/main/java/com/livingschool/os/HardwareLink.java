package com.livingschool.os;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.Set;
import java.util.UUID;

public class HardwareLink {
    public interface Listener {void state(String value);void ack(JSONObject data);void telemetry(JSONObject data);}
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private BluetoothSocket socket;
    private OutputStream output;
    private volatile boolean authorized,stopped;
    private String address;
    private int backoff=1;
    private final UUID spp=UUID.fromString("00001101-0000-1000-8000-00805f9b34fb");
    public HardwareLink(Listener l){listener=l;}
    public BluetoothDevice[] paired(){BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter();if(a==null)return new BluetoothDevice[0];Set<BluetoothDevice> s=a.getBondedDevices();return s.toArray(new BluetoothDevice[0]);}
    public void connect(String deviceAddress){address=deviceAddress;stopped=false;open();}
    public void close(){stopped=true;authorized=false;try{if(socket!=null)socket.close();}catch(Exception ignored){}state("DISCONNECTED");}
    public boolean ready(){return authorized;}
    private void state(String s){main.post(()->listener.state(s));}
    private void open(){if(stopped||address==null)return;state("CONNECTING");new Thread(()->{try{BluetoothAdapter a=BluetoothAdapter.getDefaultAdapter();if(a==null)throw new Exception("Bluetooth unavailable");a.cancelDiscovery();BluetoothDevice d=a.getRemoteDevice(address);socket=d.createRfcommSocketToServiceRecord(spp);socket.connect();output=socket.getOutputStream();sendRaw(new JSONObject().put("type","auth").put("token",BuildConfig.HARDWARE_CREDENTIAL));BufferedReader in=new BufferedReader(new InputStreamReader(socket.getInputStream(),"UTF-8"));long last=System.currentTimeMillis();String line;while(!stopped&&(line=in.readLine())!=null){if(line.length()>2048)continue;JSONObject j=new JSONObject(line);String type=j.optString("type");if("auth_ack".equals(type)&&j.optBoolean("ok")){authorized=true;backoff=1;state("AUTHENTICATED");}else if("ack".equals(type)&&authorized){main.post(()->listener.ack(j));}else if("telemetry".equals(type)&&authorized){last=System.currentTimeMillis();main.post(()->listener.telemetry(j));}if(authorized&&System.currentTimeMillis()-last>15000)sendRaw(new JSONObject().put("type","ping"));}throw new Exception("Disconnected");}catch(Exception e){authorized=false;state("DISCONNECTED");try{if(socket!=null)socket.close();}catch(Exception ignored){}if(!stopped){int delay=Math.min(30000,backoff*1000);backoff=Math.min(30,backoff*2);main.postDelayed(this::open,delay);}}},"spp").start();}
    private synchronized void sendRaw(JSONObject j)throws Exception {if(output==null)throw new Exception("Not connected");output.write((j.toString()+"\n").getBytes("UTF-8"));output.flush();}
    public boolean command(String action,int value){if(!authorized)return false;if(!("door_open".equals(action)||"door_close".equals(action)||"stop".equals(action)||"servo".equals(action)||"led".equals(action)||"idle".equals(action)))return false;if("servo".equals(action)&&(value<0||value>180))return false;try{sendRaw(new JSONObject().put("type","command").put("id",UUID.randomUUID().toString()).put("action",action).put("value",value));return true;}catch(Exception e){return false;}}
}
