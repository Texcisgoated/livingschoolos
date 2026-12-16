package com.livingschool.os;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import android.os.Build;
import androidx.annotation.Nullable;
import com.hoho.android.usbserial.driver.UsbSerialDriver;
import com.hoho.android.usbserial.driver.UsbSerialPort;
import com.hoho.android.usbserial.driver.UsbSerialProber;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Safe USB serial layer. It targets only the two declared Arduino VID/PIDs. */
public final class ArduinoUsbManager {
    public static final int MAIN_VID=0x2341, MAIN_PID=0x0043, ELEGOO_VID=0x1A86, ELEGOO_PID=0x7523;
    private static final String ACTION="com.livingschool.os.USB_PERMISSION";
    public enum Role { MAIN_SENSOR, ELEGOO_MOTOR }
    public interface Listener { void deviceState(Role role,String state); void line(Role role,String line,long receivedAt); void error(Role role,String error); }
    private final Context context; private final UsbManager usb; private final Listener listener; private final ExecutorService io=Executors.newCachedThreadPool();
    private final java.util.Map<Role,UsbSerialPort> ports=new java.util.EnumMap<>(Role.class);
    private final java.util.Map<Role,String> states=new java.util.EnumMap<>(Role.class), latestLines=new java.util.EnumMap<>(Role.class);
    private final java.util.Map<Role,Long> latestAt=new java.util.EnumMap<>(Role.class);
    private final java.util.Map<Role,UsbDeviceConnection> connections=new java.util.EnumMap<>(Role.class);
    private final BroadcastReceiver receiver=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){if(ACTION.equals(i.getAction())){UsbDevice d=(UsbDevice)i.getParcelableExtra(UsbManager.EXTRA_DEVICE);if(d!=null&&i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED,false))open(d);else if(d!=null)state(role(d),"PERMISSION_DENIED");}else if(UsbManager.ACTION_USB_DEVICE_DETACHED.equals(i.getAction())){UsbDevice d=(UsbDevice)i.getParcelableExtra(UsbManager.EXTRA_DEVICE);if(d!=null)close(role(d));}else if(UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(i.getAction())){UsbDevice d=(UsbDevice)i.getParcelableExtra(UsbManager.EXTRA_DEVICE);if(d!=null&&role(d)!=null)scan();}}};
    public ArduinoUsbManager(Context c,Listener l){context=c.getApplicationContext();usb=(UsbManager)context.getSystemService(Context.USB_SERVICE);listener=l;IntentFilter f=new IntentFilter(ACTION);f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);if(Build.VERSION.SDK_INT>=33)context.registerReceiver(receiver,f,Context.RECEIVER_NOT_EXPORTED);else context.registerReceiver(receiver,f);}
    public void closeAll(){for(Role r:Role.values())close(r);try{context.unregisterReceiver(receiver);}catch(Exception ignored){}io.shutdownNow();}
    public List<String> inventory(){List<String> out=new ArrayList<>();for(UsbDevice d:usb.getDeviceList().values())if(role(d)!=null)out.add(describe(d));return out;}
    public synchronized String sensorState(){return states.containsKey(Role.MAIN_SENSOR)?states.get(Role.MAIN_SENSOR):"DISCONNECTED";}
    public synchronized void scan(){for(UsbDevice d:usb.getDeviceList().values()){Role r=role(d);if(r==null||ports.containsKey(r)||"OPENING".equals(states.get(r))||"PERMISSION_REQUIRED".equals(states.get(r)))continue;if(usb.hasPermission(d))open(d);else{state(r,"PERMISSION_REQUIRED");PendingIntent p=PendingIntent.getBroadcast(context,Math.abs(d.getDeviceId()),new Intent(ACTION).setPackage(context.getPackageName()),Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);usb.requestPermission(d,p);}}}
    public boolean send(Role role,String line){UsbSerialPort p=ports.get(role);if(p==null)return false;try{p.write((line+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8),1000);return true;}catch(Exception e){error(role,e.getMessage());return false;}}
    /** Read-only official protocol queries. No motor-control command is accepted here. */
    public boolean diagnosticQuery(int command){if(command!=21&&command!=22&&command!=23)return false;int selector=command==21?2:0;return send(Role.ELEGOO_MOTOR,"{\"N\":"+command+",\"H\":\"diag-"+command+"\",\"D1\":"+selector+"}");}
    /** Sends only after the caller has explicitly enabled supervised physical output. */
    public boolean sendManualControl(org.json.JSONObject command,boolean physicalOutputEnabled){if(!physicalOutputEnabled)return false;if(command==null||command.optInt("N",-1)!=4)return false;int l=command.optInt("D1",-1),r=command.optInt("D2",-1);if(l<0||l>127||r<0||r>127)return false;return send(Role.ELEGOO_MOTOR,command.toString());}
    public boolean sendStopCommand(){return send(Role.ELEGOO_MOTOR,"{\"N\":100,\"H\":\"safety-stop\"}");}
    public synchronized org.json.JSONObject snapshot(){org.json.JSONObject all=new org.json.JSONObject();try{for(Role r:Role.values()){org.json.JSONObject j=new org.json.JSONObject();String line=latestLines.containsKey(r)?latestLines.get(r):"";boolean serial=ports.containsKey(r);boolean firmware=latestAt.containsKey(r)&&android.os.SystemClock.elapsedRealtime()-latestAt.get(r)<5000;j.put("state",states.containsKey(r)?states.get(r):"DISCONNECTED");j.put("usb_connection",serial?"OPEN":"CLOSED");j.put("serial_connection",serial?"OPEN":"CLOSED");j.put("firmware_communication",firmware?"ACTIVE":"NO_RECENT_TELEMETRY");j.put("motor_enablement",r==Role.ELEGOO_MOTOR?"DISABLED":"NOT_APPLICABLE");j.put("last_line",line);j.put("age_ms",latestAt.containsKey(r)?android.os.SystemClock.elapsedRealtime()-latestAt.get(r):-1);if(r==Role.MAIN_SENSOR){java.util.regex.Matcher m=java.util.regex.Pattern.compile("Front:\\s*([0-9.]+).*Back:\\s*([0-9.]+).*Left:\\s*([0-9.]+).*Right:\\s*([0-9.]+)",java.util.regex.Pattern.CASE_INSENSITIVE).matcher(line);if(m.find()){j.put("front_cm",Double.parseDouble(m.group(1)));j.put("rear_cm",Double.parseDouble(m.group(2)));j.put("left_cm",Double.parseDouble(m.group(3)));j.put("right_cm",Double.parseDouble(m.group(4)));}}if(r==Role.ELEGOO_MOTOR){try{org.json.JSONObject reported=new org.json.JSONObject(line);copyIfPresent(reported,j,"firmware_version","battery_v","battery_voltage","mpu6050_ax","mpu6050_ay","mpu6050_az","mpu6050_gx","mpu6050_gy","mpu6050_gz","ack");}catch(Exception ignored){}}all.put(r.name(),j);}}catch(Exception ignored){}return all;}
    private void copyIfPresent(org.json.JSONObject from,org.json.JSONObject to,String... keys)throws org.json.JSONException{for(String k:keys)if(from.has(k))to.put(k,from.get(k));}
    @Nullable private Role role(UsbDevice d){if(d==null)return null;if(d.getVendorId()==MAIN_VID&&d.getProductId()==MAIN_PID)return Role.MAIN_SENSOR;if(d.getVendorId()==ELEGOO_VID&&d.getProductId()==ELEGOO_PID)return Role.ELEGOO_MOTOR;return null;}
    private String describe(UsbDevice d){Role r=role(d);return r+" VID=0x"+Integer.toHexString(d.getVendorId())+" PID=0x"+Integer.toHexString(d.getProductId())+" device="+d.getDeviceName();}
    private synchronized void open(UsbDevice d){Role r=role(d);if(r==null||ports.containsKey(r)||"OPENING".equals(states.get(r)))return;state(r,"OPENING");io.execute(()->{try{UsbSerialDriver driver=UsbSerialProber.getDefaultProber().probeDevice(d);if(driver==null||driver.getPorts().isEmpty())throw new IOException("No supported serial driver");UsbDeviceConnection c=usb.openDevice(d);if(c==null)throw new IOException("USB open failed");UsbSerialPort p=driver.getPorts().get(0);p.open(c);int baud=9600;p.setParameters(baud,8,UsbSerialPort.STOPBITS_1,UsbSerialPort.PARITY_NONE);ports.put(r,p);connections.put(r,c);state(r,"ACTIVE baud="+baud+" "+describe(d));readLoop(r,p);}catch(Exception e){error(r,e.getMessage());close(r);}});}
    private void readLoop(Role r,UsbSerialPort p){state(r,"ACTIVE");StringBuilder line=new StringBuilder();byte[] b=new byte[256];try{while(ports.get(r)==p){int n=p.read(b,1000);for(int i=0;i<n;i++){if(b[i]=='\n'){String s=line.toString().trim();line.setLength(0);if(!s.isEmpty()){synchronized(this){latestLines.put(r,s);latestAt.put(r,android.os.SystemClock.elapsedRealtime());}listener.line(r,s,android.os.SystemClock.elapsedRealtime());}}else if(b[i]!='\r'&&line.length()<4096)line.append((char)b[i]);}}}catch(Exception e){if(ports.get(r)==p){error(r,e.getMessage());close(r);}}}
    private synchronized void close(Role r){UsbSerialPort p=ports.remove(r);connections.remove(r);if(p!=null)try{p.close();}catch(Exception ignored){}state(r,"DISCONNECTED");}
    private synchronized void state(Role r,String s){if(r!=null){states.put(r,s);listener.deviceState(r,s);}}
    private void error(Role r,String e){listener.error(r,e==null?"unknown":e);}
}
