package com.livingschool.os;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.speech.tts.TextToSpeech;
import android.speech.SpeechRecognizer;
import android.speech.RecognizerIntent;
import android.speech.RecognitionListener;
import android.os.Bundle;
import android.hardware.input.InputManager;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements NetClient.Listener, AudioEngine.Listener, HardwareLink.Listener, InputManager.InputDeviceListener {
    private final int BG=Color.rgb(8,13,11),PANEL=Color.rgb(17,26,21),CYAN=Color.rgb(57,255,136),TEAL=Color.rgb(0,200,83),TEXT=Color.rgb(244,255,248),MUTED=Color.rgb(143,168,154);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private LinearLayout sidebar,controlLayer;private FrameLayout content,robotLayer;private TextView title,badge,chatLog,diagnostics,overviewStats,visionStatus,hardwareStatus,robotStatus;private ImageView preview;private android.view.TextureView followPreview;private HumanSkeletonOverlay followSkeleton;private LocalMapView localMapView;private final Runnable chatFollowUpFallback=this::followUp;private FaceView face;private RobotEyesView robotEyes;private CameraFaceTracker cameraTracker;private EditText input;private NetClient net;private AudioEngine audio;private HardwareLink hardwareLink;
    private final List<String> conversation=new ArrayList<>(),events=new ArrayList<>();
    private String page="FACE",state="RECONNECTING",mode="REMOTE",lastRequest,lastTranscript="",lastAnswer="",btState="DISCONNECTED",cameraState="OFFLINE",huskyState="OFFLINE",demoExpression="",faceMode="ROBOT";
    private Button conversationButton; private TextView stageTime,stageBattery; private TextView wakeIndicator; private String wakeRequest; private boolean foreground=true;
    private boolean nextAudioSegment,nextAudioFinal,streamedAudioForRequest;private long lastSpeechActivity; private boolean presenceSearching; private boolean presenceSleeping; private long lastDetection; private float latestGazeX,latestGazeY; private boolean latestFace;
    private boolean startupUpdateChecked;private TextView labStatus;private TextView subtitle;private String streamId;private long micStartedAt;private long micBytes;private boolean labFollowup;private int labTimeoutSeconds=10;private final java.util.Random labRandom=new java.util.Random();private long lastLatency;private JSONObject serverStats;private byte[] latestFrame;private boolean simulation;private long lastTouch=System.currentTimeMillis();private boolean voiceSession;private long voiceEpoch;private long absentSince;private boolean presenceSleep=true;
    private ArduinoUsbManager usbSerial; private LocalUsbBridge usbBridge; private Esp32TcpLink esp32Tcp; private Esp32WebControl esp32Web; private TabletVision tabletVision; private volatile TabletVision.PersonPose latestPersonPose; private final FollowNavigator followNavigator=new FollowNavigator(); private TextToSpeech greetingTts; private TextView usbDiagnostics; private TextView mainModeStatus; private TextView controllerDiagnostics; private TextView logicalCommandStatus; private TextView autonomyStatus; private Button motorArmButton; private InputManager inputManager; private VoiceMovement voiceMovement; private boolean voiceCommandCapturing; private String voiceCommandRequest; private SpeechRecognizer speechRecognizer; private boolean speechRecognitionRunning,speechWakeMode,handsFreeSystemSpeech=false,offlineUnavailable,systemSpeechTried; private int speechFailures,offlineMisses; private final Runnable voiceCommandTimeout=this::handleVoiceCommandTimeout; private final DualSenseInput dualSenseInput=new DualSenseInput(); private final ElegooCommandInterface simulatedElegoo=new ElegooCommandInterface(); private final ElegooManualControl manualControl=new ElegooManualControl(); private final RobotTelemetry robotTelemetry=new RobotTelemetry(); private final AutonomousNavigator autonomousNavigator=new AutonomousNavigator(); private final List<TabletVision.Label> aiLabels=new ArrayList<>(); private boolean dualSenseConnected; private float dualR2,dualL2,dualSteer; private boolean physicalActuatorsEnabled; private long lastTcpCommandAt,lastVisionAt,lastAiGreetingAt,lastAiObservationAt,aiForwardSince,lastSafetyStopAt; private int lastTcpLeft=-1,lastTcpRight=-1,lastRawR2=-1,lastRawL2=-1,lastRawSteer=2000; private String aiObservationRequest; private float lastAiLeft=Float.NaN,lastAiRight=Float.NaN; private String lastAiReason="";
    private RobotOperatingMode operatingMode=RobotOperatingMode.STANDBY;
    private void handleVoiceCommandTimeout(){if(voiceCommandRequest!=null){net.cancel(voiceCommandRequest);voiceCommandRequest=null;if(autonomyStatus!=null)autonomyStatus.setText("Voice transcription timed out · retrying");if(physicalActuatorsEnabled&&operatingMode==RobotOperatingMode.VOICE)ui.postDelayed(this::listenForVoiceCommand,400);}}
    private final String[] pages={"FACE","OVERVIEW","CONVERSATION","VISION","HARDWARE","DIAGNOSTICS","LAB","SETTINGS"};
    @Override public void onCreate(Bundle b){super.onCreate(b);UpdateInstaller.cleanupAfterRestart(this);immersive();setContentView(R.layout.activity_main);sidebar=findViewById(R.id.sidebar);content=findViewById(R.id.content);robotLayer=findViewById(R.id.robotLayer);controlLayer=findViewById(R.id.controlLayer);title=findViewById(R.id.pageTitle);badge=findViewById(R.id.connectionBadge);faceMode=getPreferences(0).getString("presentation_mode","ROBOT");if(!"ROBOT".equals(faceMode)&&!"CHARACTER".equals(faceMode))faceMode="ROBOT";operatingMode=RobotOperatingMode.parse(getPreferences(0).getString("robot_operating_mode","STANDBY"));physicalActuatorsEnabled=false;simulation=getPreferences(0).getBoolean("simulation",false);audio=new AudioEngine(this,this);hardwareLink=new HardwareLink(this);esp32Tcp=new Esp32TcpLink(new Esp32TcpLink.Listener(){public void state(String s){android.util.Log.i("MadHatterTCP",s);ui.post(()->{updateDualSenseStatus();});}public void log(String s){android.util.Log.i("MadHatterTCP",s);}});net=new NetClient(this,this);esp32Web=new Esp32WebControl((m,c)->{android.util.Log.i("MadHatterHTTP",m);if(!c&&physicalActuatorsEnabled)disarmMotors("ESP HTTP link lost");});show("FACE");net.start();esp32Tcp.connect();esp32Web.check();PeriodicUpdateWorker.schedule(this);if(getIntent().getBooleanExtra("update_ready",false))ui.post(this::showInstallDialog);if(!simulation){String saved=getPreferences(0).getString("esp32_address",null);if(saved!=null)hardwareLink.connect(saved);}ui.postDelayed(poll,2000);if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);if(getPreferences(0).getBoolean("camera_gaze_enabled",false)&&Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)ui.postDelayed(this::startCameraGaze,350);}
    private void immersive(){getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);}
    @Override public void onWindowFocusChanged(boolean hasFocus){super.onWindowFocusChanged(hasFocus);if(hasFocus)immersive();}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(intent.getBooleanExtra("update_ready",false))showInstallDialog();}
    @Override protected void onResume(){super.onResume();physicalActuatorsEnabled=false;UpdateInstaller.clearStaged(this);foreground=true;ui.removeCallbacks(stageStatusTick);ui.post(stageStatusTick);if((operatingMode==RobotOperatingMode.AI||operatingMode==RobotOperatingMode.FOLLOW)&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startTabletVision(operatingMode==RobotOperatingMode.FOLLOW);ui.postDelayed(this::startWakeListening,500);}
    @Override protected void onStart(){super.onStart();if(inputManager==null){inputManager=(InputManager)getSystemService(INPUT_SERVICE);if(inputManager!=null)inputManager.registerInputDeviceListener(this,ui);}refreshDualSense();if(greetingTts==null)greetingTts=new TextToSpeech(this,status->ui.post(()->{if(status==TextToSpeech.SUCCESS&&greetingTts!=null)greetingTts.setLanguage(Locale.getDefault());}));if(usbSerial==null){usbSerial=new ArduinoUsbManager(this,new ArduinoUsbManager.Listener(){public void deviceState(ArduinoUsbManager.Role r,String s){android.util.Log.i("MadHatterUSB",r+" "+s);if(r==ArduinoUsbManager.Role.MAIN_SENSOR&&s.equals("DISCONNECTED"))robotTelemetry.clear();if(r==ArduinoUsbManager.Role.MAIN_SENSOR&&s.equals("DISCONNECTED")&&physicalActuatorsEnabled)ui.post(()->disarmMotors("range sensor USB disconnected"));}public void line(ArduinoUsbManager.Role r,String s,long t){android.util.Log.i("MadHatterUSB",r+" telemetry="+s+" age=0");if(r==ArduinoUsbManager.Role.MAIN_SENSOR){robotTelemetry.accept(s,t);ui.post(MainActivity.this::updateAutonomyStatus);}}public void error(ArduinoUsbManager.Role r,String e){android.util.Log.e("MadHatterUSB",r+" "+e);if(r==ArduinoUsbManager.Role.MAIN_SENSOR&&physicalActuatorsEnabled)ui.post(()->disarmMotors("range sensor serial error"));}});usbBridge=new LocalUsbBridge(usbSerial);usbBridge.start();}usbSerial.scan();}
    @Override protected void onPause(){foreground=false;stopPhysicalMotors();stopTabletVision();endVoiceSession();super.onPause();}
    @Override protected void onDestroy(){stopPhysicalMotors();stopTabletVision();if(greetingTts!=null){greetingTts.stop();greetingTts.shutdown();greetingTts=null;}if(inputManager!=null)try{inputManager.unregisterInputDeviceListener(this);}catch(Exception ignored){}if(cameraTracker!=null)cameraTracker.stop();endVoiceSession();if(usbBridge!=null)usbBridge.stop();if(usbSerial!=null)usbSerial.closeAll();if(esp32Tcp!=null)esp32Tcp.close();if(esp32Web!=null)esp32Web.close();net.stop();audio.stop();hardwareLink.close();offlineCommands.close();if(speechRecognizer!=null){speechRecognizer.destroy();speechRecognizer=null;}ui.removeCallbacksAndMessages(null);super.onDestroy();}
    private boolean isDualSense(InputDevice d){return d!=null&&((d.getSources()&(InputDevice.SOURCE_GAMEPAD|InputDevice.SOURCE_JOYSTICK))!=0)&&d.getVendorId()==0x054c&&d.getProductId()==0x0ce6;}
    private void refreshDualSense(){boolean found=false;if(inputManager!=null)for(int id:inputManager.getInputDeviceIds()){InputDevice d=inputManager.getInputDevice(id);if(isDualSense(d)){found=true;break;}}if(dualSenseConnected&&!found)disarmMotors("DualSense disconnected");dualSenseConnected=found;if(!found){dualR2=dualL2=dualSteer=0;}updateDualSenseStatus();}
    private void sendTcpStop(){if(esp32Web!=null)esp32Web.send(0,0);android.util.Log.i("MadHatterControl","HTTP SAFETY STOP queued");if(usbSerial!=null)usbSerial.sendStopCommand();}
    private void updateDualSenseStatus(){String safety=physicalActuatorsEnabled?"ARMED":"DISARMED";if(mainModeStatus!=null){String c=dualSenseConnected?"CONNECTED":"DISCONNECTED";mainModeStatus.setText(String.format(Locale.US,"DualSense: %s  R2 %.0f%%  L2 %.0f%%  STEER %.0f%%  ?  %s",c,dualR2*100f,dualL2*100f,dualSteer*100f,safety));mainModeStatus.setContentDescription("DualSense "+c+", R2 "+Math.round(dualR2*100)+" percent, L2 "+Math.round(dualL2*100)+" percent, steering "+Math.round(dualSteer*100)+" percent. Motor output "+safety+".");}if(controllerDiagnostics!=null)controllerDiagnostics.setText(String.format(Locale.US,"DualSense: %s\nR2 %.1f%%  L2 %.1f%%  Left stick X %.1f%%\nCalculated motor output: left %.1f%%  right %.1f%%\nPhysical motors: %s",dualSenseConnected?"CONNECTED":"DISCONNECTED",dualR2*100f,dualL2*100f,dualSteer*100f,Math.max(-1f,Math.min(1f,(dualR2-dualL2)+dualSteer*.5f))*100f,Math.max(-1f,Math.min(1f,(dualR2-dualL2)-dualSteer*.5f))*100f,safety));}
    @Override public void onInputDeviceAdded(int id){refreshDualSense();}
    @Override public void onInputDeviceRemoved(int id){refreshDualSense();}
    @Override public void onInputDeviceChanged(int id){refreshDualSense();}
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e){InputDevice d=e.getDevice();if(isDualSense(d)&&(e.getSource()&InputDevice.SOURCE_JOYSTICK)!=0){if(e.getAction()==MotionEvent.ACTION_MOVE){dualSenseConnected=true;float r=Math.max(0f,Math.min(1f,e.getAxisValue(MotionEvent.AXIS_RTRIGGER)));float l=Math.max(0f,Math.min(1f,e.getAxisValue(MotionEvent.AXIS_LTRIGGER)));float s=Math.max(-1f,Math.min(1f,e.getAxisValue(MotionEvent.AXIS_X)));dualR2=r;dualL2=l;dualSteer=s;int rr=Math.round(r*1000),ll=Math.round(l*1000),ss=Math.round(s*1000);long now=android.os.SystemClock.elapsedRealtime();boolean changed=rr!=lastRawR2||ll!=lastRawL2||ss!=lastRawSteer;boolean due=now-lastTcpCommandAt>=75;boolean sent=false;if(physicalActuatorsEnabled&&operatingMode==RobotOperatingMode.DUALSENSE&&changed&&(due||(rr==0&&ll==0&&Math.abs(ss)<150))){if(esp32Web!=null){esp32Web.sendGamepad(r,l,s);sent=true;}if(sent){lastTcpCommandAt=now;lastRawR2=rr;lastRawL2=ll;lastRawSteer=ss;}}updateDualSenseStatus();}else if(e.getAction()==MotionEvent.ACTION_CANCEL){disarmMotors("controller cancelled");}}return super.dispatchGenericMotionEvent(e);}
    private void armMotors(){if(!BuildConfig.PHYSICAL_OUTPUT){Toast.makeText(this,"This build has physical output disabled",Toast.LENGTH_LONG).show();return;}if(esp32Web==null||!esp32Web.connected()){Toast.makeText(this,"ESP32 web control link is not connected",Toast.LENGTH_SHORT).show();return;}long now=android.os.SystemClock.elapsedRealtime();if(operatingMode==RobotOperatingMode.DUALSENSE&&!dualSenseConnected){Toast.makeText(this,"Connect the DualSense controller first",Toast.LENGTH_SHORT).show();return;}if(operatingMode==RobotOperatingMode.AI||operatingMode==RobotOperatingMode.FOLLOW){if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},43);return;}
        startTabletVision(operatingMode==RobotOperatingMode.FOLLOW);
        usbSerial.scan();
        waitingUntil=now+12000;
        aiForwardSince=0;
        }if(operatingMode==RobotOperatingMode.VOICE){if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},44);Toast.makeText(this,"Allow microphone access, then tap Start Voice Control again",Toast.LENGTH_LONG).show();return;}if(getPreferences(0).getBoolean("mic_muted",false)){Toast.makeText(this,"Unmute the microphone first",Toast.LENGTH_LONG).show();return;}endVoiceSession();}else if(operatingMode!=RobotOperatingMode.DUALSENSE&&operatingMode!=RobotOperatingMode.AI&&operatingMode!=RobotOperatingMode.FOLLOW){Toast.makeText(this,"Select DualSense, AI, Follow, or Voice Control mode before starting",Toast.LENGTH_SHORT).show();return;}physicalActuatorsEnabled=true;autonomousNavigator.reset();if(operatingMode==RobotOperatingMode.FOLLOW)followNavigator.start();lastTcpLeft=lastTcpRight=-1;updateMotorArmButton();updateDualSenseStatus();if(operatingMode==RobotOperatingMode.AI)ui.post(aiControlTick);if(operatingMode==RobotOperatingMode.FOLLOW)ui.post(followControlTick);if(operatingMode==RobotOperatingMode.VOICE)startVoiceControl();android.util.Log.w("MadHatterControl","MOTORS ARMED by explicit user action; mode="+operatingMode);}
    private void disarmMotors(String reason){waitingUntil=0;boolean wasArmed=physicalActuatorsEnabled;physicalActuatorsEnabled=false;autonomousNavigator.reset();followNavigator.reset();latestPersonPose=null;ui.removeCallbacks(aiControlTick);ui.removeCallbacks(followControlTick);stopVoiceControl(reason);sendTcpStop();lastTcpLeft=lastTcpRight=0;updateMotorArmButton();updateDualSenseStatus();if(wasArmed)android.util.Log.w("MadHatterControl","MOTORS DISARMED: "+reason);}
    private void toggleMotorArm(){if(physicalActuatorsEnabled)disarmMotors("emergency stop button");else armMotors();}
    private void updateMotorArmButton(){if(motorArmButton!=null){motorArmButton.setText(physicalActuatorsEnabled?"EMERGENCY STOP":operatingMode==RobotOperatingMode.AI?"START AI":operatingMode==RobotOperatingMode.FOLLOW?"START FOLLOW":operatingMode==RobotOperatingMode.VOICE?"START VOICE CONTROL":"START MOTORS");motorArmButton.setContentDescription(physicalActuatorsEnabled?"Emergency stop and disarm motors":operatingMode==RobotOperatingMode.AI?"Start supervised AI mode":operatingMode==RobotOperatingMode.FOLLOW?"Start person following":"Start voice control");motorArmButton.setBackground(bg(physicalActuatorsEnabled?0xff8d1e2c:0xff176b50,12));}}
    private void stopPhysicalMotors(){disarmMotors("activity not active");}
    private long waitingUntil;
    private boolean waitingForInput(long now,RobotTelemetry.Sample sample,Runnable tick){
        boolean vision=tabletVision!=null&&tabletVision.fresh(now);
        boolean ranges=sample!=null&&sample.fresh(now);
        if(vision&&ranges){waitingUntil=0;return false;}
        String why=!ranges?sensorHint(sample):"Waiting for tablet front camera";
        if(now>=waitingUntil){
            disarmMotors(why);
            autonomyStatus.setText("Stopped - "+why+"\nTap Start when ready");
        }else{
            autonomyStatus.setText("Starting in standby - "+why+"\nAuto-start when ready within "+((waitingUntil-now+999)/1000)+" s");
            ui.postDelayed(tick,200);
        }
        return true;
    }
    private String sensorHint(RobotTelemetry.Sample sample){
        String usb=usbSerial==null?"DISCONNECTED":usbSerial.sensorState();
        if(usb.startsWith("ACTIVE"))return sample==null?"USB open - waiting for a complete range line":"Range stream stalled";
        if(usb.startsWith("PERMISSION"))return "Allow USB access for LivingSchoolOS";
        return "Connect the sensor USB cable ("+usb+")";
    }
    private final Runnable aiControlTick=new Runnable(){public void run(){if(!physicalActuatorsEnabled||operatingMode!=RobotOperatingMode.AI)return;long now=android.os.SystemClock.elapsedRealtime();RobotTelemetry.Sample sample=robotTelemetry.latest();if(esp32Web==null||!esp32Web.connected()){disarmMotors("ESP HTTP link lost");if(autonomyStatus!=null)autonomyStatus.setText("STOPPED: ESP connection lost");return;}if(waitingForInput(now,sample,this))return;boolean person=hasPersonLabel();boolean visualStuck=aiForwardSince>0&&now-aiForwardSince>=1500&&tabletVision.sceneStaticFor(now,1500);AutonomousNavigator.Output output=autonomousNavigator.update(sample,now,false,visualStuck);if(person)greetHuman(now);if(!aiLabels.isEmpty()&&aiLabels.get(0).confidence>=.55f)autonomousNavigator.map().stampCameraObject(aiLabels.get(0).text,sample.frontCm,sample.frontEcho,now);LocalEnvironmentMap.Snapshot mapSnap=autonomousNavigator.map().snapshot();if(localMapView!=null)localMapView.setSnapshot(mapSnap);if(autonomyStatus!=null)autonomyStatus.setText("AI "+(output.stopped()?"STOP":"RUN")+" · "+output.reason+"\n"+sample.summary(now)+"\n"+mapSnap.summary()+" · Cam: "+labelSummary());sendAutonomousOutput(output);ui.postDelayed(this,250);}};
    private final Runnable followControlTick=new Runnable(){public void run(){if(!physicalActuatorsEnabled||operatingMode!=RobotOperatingMode.FOLLOW)return;long now=android.os.SystemClock.elapsedRealtime();if(esp32Web==null||!esp32Web.connected()){disarmMotors("ESP HTTP link lost");return;}RobotTelemetry.Sample sample=robotTelemetry.latest();if(waitingForInput(now,sample,this))return;TabletVision.PersonPose pose=latestPersonPose;FollowNavigator.Output output=followNavigator.update(sample,pose,now);if(autonomyStatus!=null)autonomyStatus.setText("FOLLOW - "+output.reason+"\n"+(sample==null?"Sensors unavailable":sample.summary(now))+"\nCamera: "+(tabletVision!=null&&tabletVision.fresh(now)?"active":"waiting"));FollowNavigator.Output powered=FollowNavigator.atConfiguredPower(output);esp32Web.send(powered.left,powered.right);ui.postDelayed(this,200);}};
    private void sendAutonomousOutput(AutonomousNavigator.Output output){long now=android.os.SystemClock.elapsedRealtime();int left=Math.round(output.left*1000),right=Math.round(output.right*1000);if(output.left>0&&output.right>0){if(aiForwardSince==0)aiForwardSince=now;}else aiForwardSince=0;float peak=Math.max(Math.abs(output.left),Math.abs(output.right));boolean turning=peak>0f&&Math.abs(output.left-output.right)>.02f;float target=turning?.70f:.40f;float scale=peak==0f?0f:target/peak;float aiLeft=output.left*scale,aiRight=output.right*scale;autonomousNavigator.noteAppliedCommand(aiLeft,aiRight,now);if(left==lastTcpLeft&&right==lastTcpRight&&now-lastTcpCommandAt<200)return;if(esp32Web!=null)esp32Web.send(aiLeft,aiRight);lastTcpLeft=left;lastTcpRight=right;lastTcpCommandAt=now;android.util.Log.i("MadHatterAI","command normalized left="+aiLeft+" right="+aiRight+" fixed_speed_percent="+(peak==0f?0:Math.round(target*100))+" reason="+output.reason);}
    private void startTabletVision(){startTabletVision(false);}
    private void startTabletVision(boolean trackPerson){if(tabletVision!=null&&tabletVision.running())return;if(cameraTracker!=null){cameraTracker.stop();cameraTracker=null;}tabletVision=new TabletVision(this,new TabletVision.Listener(){public void status(String message,boolean ready){ui.post(()->{if(autonomyStatus!=null)autonomyStatus.setText(message);});}public void labels(List<TabletVision.Label> labels,long at){ui.post(()->{aiLabels.clear();aiLabels.addAll(labels);lastVisionAt=at;updateAutonomyStatus();});}public void person(TabletVision.PersonPose pose,long at){if(tabletVision!=null&&tabletVision.running()){latestPersonPose=pose;ui.post(()->{if(followSkeleton!=null&&operatingMode==RobotOperatingMode.FOLLOW)followSkeleton.setPose(pose);updateAutonomyStatus();});}}});tabletVision.start(trackPerson);if(trackPerson&&followPreview!=null&&followPreview.isAvailable())tabletVision.setPreviewSurface(followPreview.getSurfaceTexture());}

    private void startVoiceControl(){if(!physicalActuatorsEnabled||operatingMode!=RobotOperatingMode.VOICE)return;getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);handsFreeSystemSpeech=false;offlineUnavailable=false;systemSpeechTried=false;speechFailures=0;offlineMisses=0;voiceMovement=new VoiceMovement(esp32Web,new VoiceMovement.Listener(){public void status(String text){if(autonomyStatus!=null)autonomyStatus.setText(text);}public void finished(){if(physicalActuatorsEnabled&&operatingMode==RobotOperatingMode.VOICE){if(autonomyStatus!=null)autonomyStatus.setText("Ready · say Turn Left/Right/Around/360, Forward, Back, or Stop");ui.postDelayed(MainActivity.this::listenForVoiceCommand,250);}}});if(autonomyStatus!=null)autonomyStatus.setText("Voice armed · offline command recognition\nSay Turn Left, Turn Right, Turn Around, Turn 360, Move Forward, Move Back, or Stop");listenForVoiceCommand();}
    /** Uses offline Vosk command grammar first (instant, no internet); falls back to Android speech if needed. */
    private void listenForVoiceCommand(){if(!physicalActuatorsEnabled||operatingMode!=RobotOperatingMode.VOICE||voiceMovement==null||speechRecognitionRunning)return;audio.stop();startDeviceSpeechRecognition(true);}
    private void handleVoiceCommandTranscript(String heard){if(!physicalActuatorsEnabled||operatingMode!=RobotOperatingMode.VOICE)return;String parsed=VoicePhrase.parse(heard);android.util.Log.i("RobotSpeech","command transcript="+heard+" action="+parsed+" esp="+(esp32Web!=null&&esp32Web.connected()));if("stop".equals(parsed)){disarmMotors("spoken stop");return;}if(!parsed.isEmpty()&&voiceMovement!=null&&voiceMovement.start(heard)){offlineMisses=0;speechFailures=0;return;}if(!heard.isEmpty()&&handsFreeSystemSpeech&&!offlineUnavailable){handsFreeSystemSpeech=false;if(autonomyStatus!=null)autonomyStatus.setText("Command unclear from Android speech - switching to offline recognition");ui.postDelayed(this::listenForVoiceCommand,300);return;}if(autonomyStatus!=null)autonomyStatus.setText("Command not recognized: "+heard+"\nTry Turn Left/Right/Around/360 or Move Forward/Back");ui.postDelayed(this::listenForVoiceCommand,300);}
    private void stopVoiceControl(String reason){boolean voiceMode=operatingMode==RobotOperatingMode.VOICE;if(voiceMode)getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);voiceCommandCapturing=false;stopDeviceSpeechRecognition();ui.removeCallbacks(voiceCommandTimeout);if(voiceCommandRequest!=null){net.cancel(voiceCommandRequest);voiceCommandRequest=null;}if(voiceMovement!=null){voiceMovement.stop("Voice control stopped: "+reason);voiceMovement=null;}if(voiceMode)audio.stop();if(autonomyStatus!=null&&voiceMode)autonomyStatus.setText("Voice control disarmed");}
    private void stopTabletVision(){latestPersonPose=null;if(tabletVision!=null){tabletVision.stop();tabletVision=null;}}
    private boolean hasPersonLabel(){for(TabletVision.Label l:aiLabels){String n=l.text.toLowerCase(Locale.US);if(l.confidence>=.55f&&(n.contains("person")||n.contains("human")||n.equals("man")||n.equals("woman")||n.equals("people")))return true;}return false;}
    private String labelSummary(){if(aiLabels.isEmpty())return "no confident labels";StringBuilder s=new StringBuilder();for(TabletVision.Label l:aiLabels){if(s.length()>0)s.append(", ");s.append(l.text).append(" ").append(Math.round(l.confidence*100)).append('%');if(s.length()>100)break;}return s.toString();}
    private void greetHuman(long now){if(now-lastAiGreetingAt<30000)return;lastAiGreetingAt=now;if(greetingTts!=null)greetingTts.speak("Hi, how are you?",TextToSpeech.QUEUE_FLUSH,null,"robot-greeting");}
    private void updateAutonomyStatus(){
        if(autonomyStatus==null||physicalActuatorsEnabled||operatingMode==RobotOperatingMode.VOICE)return;long now=android.os.SystemClock.elapsedRealtime();RobotTelemetry.Sample sample=robotTelemetry.latest();if(operatingMode==RobotOperatingMode.AI&&localMapView!=null&&sample!=null&&sample.fresh(now)){autonomousNavigator.map().integrateSonar(sample,now);localMapView.setSnapshot(autonomousNavigator.map().snapshot());}String modeStatus=operatingMode==RobotOperatingMode.FOLLOW?"Follow mode · first person in view is target":operatingMode==RobotOperatingMode.VOICE?"Voice control":"AI mode";autonomyStatus.setText(modeStatus+" · motors "+(physicalActuatorsEnabled?"armed":"disarmed")+"\nSensors: "+(sample==null||!sample.fresh(now)?sensorHint(sample):sample.summary(now))+"\nCamera: "+(tabletVision!=null&&tabletVision.fresh(now)?(operatingMode==RobotOperatingMode.FOLLOW?(latestPersonPose==null?"front camera - show your body":"front camera - body detected"):labelSummary()):"waiting for camera")+"\nESP: "+(esp32Web!=null&&esp32Web.connected()?"connected":"disconnected"));}
    @Override public boolean dispatchKeyEvent(KeyEvent e){if(isDualSense(e.getDevice())){dualSenseConnected=true;updateDualSenseStatus();}return super.dispatchKeyEvent(e);}
    @Override public boolean dispatchTouchEvent(MotionEvent e){lastTouch=System.currentTimeMillis();return super.dispatchTouchEvent(e);}
    private final Runnable poll=new Runnable(){public void run(){if("FACE".equals(page))updateStageStatus();if(net.isConnected()){net.send("stats",null);if("VISION".equals(page)||"OVERVIEW".equals(page))net.subscribeCamera(true);}if(simulation)simulateFrame();if(getPreferences(0).getBoolean("face_auto",true)&&!"FACE".equals(page)&&System.currentTimeMillis()-lastTouch>60000)show("FACE");ui.postDelayed(this,5000);}};
    private int d(float v){return (int)(getResources().getDisplayMetrics().density*v+.5f);}private GradientDrawable bg(int color,int radius){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(d(radius));g.setStroke(d(1),0xffdfe3e8);return g;}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);return l;}
    private LinearLayout.LayoutParams lp(int w,int h){return new LinearLayout.LayoutParams(w<0?w:d(w),h<0?h:d(h));}

    private void buildSidebar(){
        sidebar.removeAllViews();
        TextView brand=text("LIVING SCHOOL",15,TEXT,true);
        sidebar.addView(brand,lp(-1,58));
        TextView subtitle=text("ROBOT OPERATING SYSTEM",9,MUTED,true);
        sidebar.addView(subtitle,lp(-1,34));
        View line=new View(this);line.setBackgroundColor(0xff273334);
        LinearLayout.LayoutParams lineP=lp(-1,1);lineP.bottomMargin=d(16);sidebar.addView(line,lineP);
        for(String p:pages){
            TextView item=text(label(p),13,p.equals(page)?CYAN:MUTED,p.equals(page));
            item.setPadding(d(12),0,0,0);item.setGravity(Gravity.CENTER_VERTICAL);
            item.setBackgroundColor(p.equals(page)?0xff1a292a:Color.TRANSPARENT);
            LinearLayout.LayoutParams a=lp(-1,48);a.bottomMargin=d(3);
            sidebar.addView(item,a);item.setOnClickListener(v->show(p));
        }
        sidebar.addView(new View(this),new LinearLayout.LayoutParams(1,0,1));
        TextView foot=text(state+"  /  "+mode+(simulation?"  /  SIM":""),10,MUTED,false);
        sidebar.addView(foot,lp(-1,42));
    }
    private String label(String p){
        switch(p){
            case "FACE":return "Robot mode";
            case "OVERVIEW":return "System";
            case "CONVERSATION":return "Conversation";
            case "VISION":return "Camera + vision";
            case "HARDWARE":return "Bluetooth + ESP32";
            case "DIAGNOSTICS":return "Voice + diagnostics";
            case "LAB":return "Robot interaction lab";
            default:return "Settings + updates";
        }
    }
    private void show(String p){
        if(!"FACE".equals(p)&&physicalActuatorsEnabled)disarmMotors("left robot screen");page=p;immersive();
        if("FACE".equals(p)){
            controlLayer.setVisibility(View.GONE);robotLayer.setVisibility(View.VISIBLE);
            robotScreen();net.subscribeCamera(false);return;
        }
        robotLayer.setVisibility(View.GONE);controlLayer.setVisibility(View.VISIBLE);
        title.setText(label(p));badge.setText(state+"  /  "+mode);buildSidebar();
        content.removeAllViews();chatLog=null;diagnostics=null;overviewStats=null;
        visionStatus=null;hardwareStatus=null;preview=null;
        switch(p){case "OVERVIEW":overview();break;case "CONVERSATION":conversation();break;
            case "VISION":vision();break;case "HARDWARE":hardware();break;
            case "DIAGNOSTICS":diagnostics();break;case "LAB":lab();break;case "SETTINGS":settings();break;}
        if(net!=null)net.subscribeCamera("VISION".equals(p));
    }
    private void robotScreen(){
        robotLayer.removeAllViews();followPreview=null;followSkeleton=null;localMapView=null;
        face=null;robotEyes=null;
        if("ROBOT".equals(faceMode)){ robotEyes=new RobotEyesView(this); applyAlignment(); robotEyes.setCameraTracking(cameraTracker!=null);robotEyes.setSearching(presenceSearching);robotEyes.setSleeping(presenceSleeping); robotEyes.setColor(resolveEyeColor(getSharedPreferences("settings",0).getString("eye_color","EMERALD"))); robotEyes.expression("GREETING"); }
        else { face=new FaceView(this); }
        String color=getSharedPreferences("settings",0).getString("eye_color","WHITE");
        if(face!=null){ face.color("TEAL".equals(color)?TEAL:"CYAN".equals(color)?CYAN:TEXT); face.intensity(getSharedPreferences("settings",0).getFloat("expression_intensity",1f)); face.quality(getSharedPreferences("settings",0).getString("animation","NORMAL")); face.expression("GREETING"); }
        ui.postDelayed(()->{if(face!=null)face.expression(faceExpression()); if(robotEyes!=null)robotEyes.expression((demoExpression.isEmpty()&&"DISCONNECTED".equals(faceExpression()))?"DEFAULT":faceExpression());},900);
        robotLayer.addView("ROBOT".equals(faceMode)?robotEyes:face,new FrameLayout.LayoutParams(-1,-1));
        motorArmButton=button("START MOTORS",this::toggleMotorArm);motorArmButton.setTextSize(13);motorArmButton.setTypeface(Typeface.DEFAULT,Typeface.BOLD);FrameLayout.LayoutParams armP=new FrameLayout.LayoutParams(d(214),d(50),Gravity.TOP|Gravity.CENTER_HORIZONTAL);armP.topMargin=d(74);robotLayer.addView(motorArmButton,armP);updateMotorArmButton();
        autonomyStatus=text(operatingMode==RobotOperatingMode.VOICE?"Voice control is disarmed":operatingMode==RobotOperatingMode.FOLLOW?"Follow is disarmed":"AI mode is disarmed",11,TEXT,false);autonomyStatus.setGravity(Gravity.CENTER);autonomyStatus.setPadding(d(8),d(4),d(8),d(4));autonomyStatus.setBackground(bg(PANEL,10));FrameLayout.LayoutParams aiP=new FrameLayout.LayoutParams(d(370),d(94),Gravity.TOP|Gravity.CENTER_HORIZONTAL);aiP.topMargin=d(130);robotLayer.addView(autonomyStatus,aiP);
        if(operatingMode==RobotOperatingMode.VOICE){
            autonomyStatus.setText("Voice mode disarmed · tap START VOICE CONTROL\nOr tap this box to test mic (motors stay off)");
            autonomyStatus.setOnClickListener(v->{if(operatingMode==RobotOperatingMode.VOICE&&!physicalActuatorsEnabled){handsFreeSystemSpeech=false;offlineUnavailable=false;systemSpeechTried=false;startDeviceSpeechRecognition(true);}});
        }
        if(operatingMode==RobotOperatingMode.AI){FrameLayout mapBox=new FrameLayout(this);mapBox.setBackground(bg(0xff0a120f,12));localMapView=new LocalMapView(this);localMapView.setSnapshot(autonomousNavigator.map().snapshot());mapBox.addView(localMapView,new FrameLayout.LayoutParams(-1,-1));Button clearMap=button("CLEAR MAP",()->{autonomousNavigator.resetMap();if(localMapView!=null)localMapView.setSnapshot(autonomousNavigator.map().snapshot());});clearMap.setTextSize(9);clearMap.setPadding(d(6),0,d(6),0);FrameLayout.LayoutParams cmp=new FrameLayout.LayoutParams(d(84),d(24),Gravity.BOTTOM|Gravity.RIGHT);cmp.rightMargin=d(6);cmp.bottomMargin=d(6);mapBox.addView(clearMap,cmp);FrameLayout.LayoutParams mapP=new FrameLayout.LayoutParams(d(370),d(165),Gravity.TOP|Gravity.CENTER_HORIZONTAL);mapP.topMargin=d(232);robotLayer.addView(mapBox,mapP);}
        if(operatingMode==RobotOperatingMode.FOLLOW){FrameLayout bodyBox=new FrameLayout(this);bodyBox.setBackground(bg(0xff101816,12));followPreview=new android.view.TextureView(this);followPreview.setSurfaceTextureListener(new android.view.TextureView.SurfaceTextureListener(){public void onSurfaceTextureAvailable(android.graphics.SurfaceTexture surface,int width,int height){if(tabletVision!=null)tabletVision.setPreviewSurface(surface);}public void onSurfaceTextureSizeChanged(android.graphics.SurfaceTexture surface,int width,int height){}public boolean onSurfaceTextureDestroyed(android.graphics.SurfaceTexture surface){if(tabletVision!=null)tabletVision.setPreviewSurface(null);return true;}private long fpsWindow;private int fpsFrames;public void onSurfaceTextureUpdated(android.graphics.SurfaceTexture surface){long now=android.os.SystemClock.elapsedRealtime();if(fpsWindow==0)fpsWindow=now;fpsFrames++;if(now-fpsWindow>=5000){android.util.Log.i("RobotVision","TextureView rendered rate="+Math.round(fpsFrames*1000f/(now-fpsWindow))+" fps");fpsWindow=now;fpsFrames=0;}}});bodyBox.addView(followPreview,new FrameLayout.LayoutParams(-1,-1));followSkeleton=new HumanSkeletonOverlay(this);bodyBox.addView(followSkeleton,new FrameLayout.LayoutParams(-1,-1));followSkeleton.setPose(latestPersonPose);TextView bodyTag=text("TABLET FRONT CAMERA | FULL BODY TRACKING",10,Color.WHITE,true);bodyTag.setGravity(Gravity.CENTER);bodyTag.setBackgroundColor(0x99000000);FrameLayout.LayoutParams tagp=new FrameLayout.LayoutParams(-1,d(28),Gravity.TOP);bodyBox.addView(bodyTag,tagp);FrameLayout.LayoutParams bodyP=new FrameLayout.LayoutParams(d(370),d(130),Gravity.TOP|Gravity.CENTER_HORIZONTAL);bodyP.topMargin=d(235);robotLayer.addView(bodyBox,bodyP);if(followPreview.isAvailable()&&tabletVision!=null)tabletVision.setPreviewSurface(followPreview.getSurfaceTexture());}

        if(operatingMode!=RobotOperatingMode.AI&&operatingMode!=RobotOperatingMode.VOICE&&operatingMode!=RobotOperatingMode.FOLLOW)autonomyStatus.setVisibility(View.GONE);updateAutonomyStatus();
        subtitle=text("",18,TEXT,false);subtitle.setGravity(Gravity.CENTER);subtitle.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);subtitle.setPadding(d(20),d(10),d(20),d(10));subtitle.setBackground(bg(PANEL,18));subtitle.setVisibility(View.GONE);FrameLayout.LayoutParams subp=new FrameLayout.LayoutParams(d(700),d(64),Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);subp.bottomMargin=d(88);robotLayer.addView(subtitle,subp);
        robotLayer.removeView(subtitle);subtitle=null;
        MicButton mute=new MicButton(this);mute.setMuted(getPreferences(0).getBoolean("mic_muted",false));
        FrameLayout.LayoutParams mp=new FrameLayout.LayoutParams(d(54),d(54),Gravity.BOTTOM|Gravity.LEFT);mp.leftMargin=d(24);mp.bottomMargin=d(18);robotLayer.addView(mute,mp);
        mute.setOnClickListener(v->{boolean value=!getPreferences(0).getBoolean("mic_muted",false);getPreferences(0).edit().putBoolean("mic_muted",value).apply();haptic();if(value){if(operatingMode==RobotOperatingMode.VOICE)disarmMotors("muted");endVoiceSession();}else startWakeListening();mute.setMuted(value);});
        conversationButton=button("Start conversation",()->{haptic();if(voiceSession)endVoiceSession();else activateVoiceSession();});
        conversationButton.setBackground(new GlassDrawable(getResources().getDisplayMetrics().density));conversationButton.setTextColor(0xfff4f8fc);conversationButton.setTextSize(15);conversationButton.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));conversationButton.setPadding(d(24),0,d(24),0);conversationButton.setMinHeight(0);conversationButton.setMinimumHeight(0);if(Build.VERSION.SDK_INT>=21)conversationButton.setStateListAnimator(null);
        FrameLayout.LayoutParams tp=new FrameLayout.LayoutParams(d(238),d(56),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);tp.bottomMargin=d(18);robotLayer.addView(conversationButton,tp);
        Button modeButton=button("MODE: "+operatingMode.name(),this::showOperatingModeChooser);modeButton.setTextSize(11);modeButton.setContentDescription("Change operating mode");modeButton.setAllCaps(false);mainModeStatus=glassStatus("",11);mainModeStatus.setGravity(Gravity.CENTER);LinearLayout modeRow=row();modeRow.setPadding(0,0,0,0);modeRow.addView(modeButton,new LinearLayout.LayoutParams(d(142),d(42)));modeRow.addView(mainModeStatus,new LinearLayout.LayoutParams(d(240),d(42)));FrameLayout.LayoutParams modep=new FrameLayout.LayoutParams(d(390),d(44),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);modep.bottomMargin=d(82);robotLayer.addView(modeRow,modep);updateDualSenseStatus();
        wakeIndicator=text("",12,MUTED,false);wakeIndicator.setGravity(Gravity.CENTER);FrameLayout.LayoutParams wp=new FrameLayout.LayoutParams(-2,d(24),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);wp.bottomMargin=d(130);robotLayer.addView(wakeIndicator,wp);updateVoiceControls();
        GlassMenuButton open=new GlassMenuButton(this);
        FrameLayout.LayoutParams cp=new FrameLayout.LayoutParams(d(54),d(54),Gravity.BOTTOM|Gravity.RIGHT);cp.rightMargin=d(24);cp.bottomMargin=d(18);robotLayer.addView(open,cp);
        open.setOnClickListener(v->{haptic();show("SETTINGS");});
        stageTime=glassStatus("",21);stageTime.setContentDescription("Current time");
        FrameLayout.LayoutParams clockp=new FrameLayout.LayoutParams(d(112),d(64),Gravity.TOP|Gravity.LEFT);clockp.leftMargin=d(24);clockp.topMargin=d(18);robotLayer.addView(stageTime,clockp);
        stageBattery=glassStatus("",16);stageBattery.setContentDescription("Battery percentage");
        FrameLayout.LayoutParams batteryp=new FrameLayout.LayoutParams(d(64),d(64),Gravity.TOP|Gravity.RIGHT);batteryp.rightMargin=d(24);batteryp.topMargin=d(18);robotLayer.addView(stageBattery,batteryp);
        tintGlassControls(robotLayer);ui.removeCallbacks(stageStatusTick);ui.post(stageStatusTick);
    }
    private void tintGlassControls(View view){if(view.getBackground() instanceof GlassDrawable)((GlassDrawable)view.getBackground()).setTintColor(resolveEyeColor(getSharedPreferences("settings",0).getString("eye_color","EMERALD")));if(view instanceof android.view.ViewGroup){android.view.ViewGroup group=(android.view.ViewGroup)view;for(int i=0;i<group.getChildCount();i++)tintGlassControls(group.getChildAt(i));}}
    private void showOperatingModeChooser(){String[] labels={"Standby","DualSense","AI","Developer","Voice Control","Follow"};new AlertDialog.Builder(this).setTitle("Robot operating mode").setSingleChoiceItems(labels,operatingMode.ordinal(),(dialog,which)->{setOperatingMode(RobotOperatingMode.values()[which]);dialog.dismiss();}).setNegativeButton("Cancel",null).show();}
    private TextView glassStatus(String value,int size){TextView label=text(value,size,0xfff4f8fc,true);label.setGravity(Gravity.CENTER);label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));label.setBackground(new GlassDrawable(getResources().getDisplayMetrics().density));label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);return label;}
    private void updateStageStatus(){if(stageTime!=null){String clock=new java.text.SimpleDateFormat("h:mm",Locale.US).format(new java.util.Date());stageTime.setText(clock);stageTime.setContentDescription("Current time "+clock);}if(stageBattery!=null){int percent=battery();stageBattery.setText(percent+"%");stageBattery.setContentDescription("Battery "+percent+" percent");}}
    private final Runnable stageStatusTick=new Runnable(){public void run(){if(!"FACE".equals(page)||!foreground)return;updateStageStatus();ui.postDelayed(this,60000-System.currentTimeMillis()%60000);}};

    private String faceExpression(){
        if(presenceSleeping)return "SLEEP";
        if(!demoExpression.isEmpty())return demoExpression;
        if("UNDERSTANDING".equals(state)||"TRANSCRIBING".equals(state))return "TRANSCRIBING";
        if("LISTENING".equals(state))return "LISTENING";
        if("THINKING".equals(state))return "THINKING";
        if("SPEAKING".equals(state))return "SPEAKING";
        if("READY".equals(state))return "IDLE";
        if("RECONNECTING".equals(state))return "DISCONNECTED";
        return "ERROR";
    }

    private ScrollView scroll(LinearLayout inner){ScrollView s=new ScrollView(this);s.setFillViewport(true);s.addView(inner);content.addView(s,new FrameLayout.LayoutParams(-1,-1));return s;}
    private LinearLayout panel(String heading,String detail){LinearLayout p=col();p.setPadding(d(18),d(14),d(18),d(14));p.setBackground(bg(PANEL,16));TextView h=text(heading,12,CYAN,true);p.addView(h,lp(-1,28));TextView q=text(detail,17,TEXT,true);q.setTag("detail");p.addView(q,lp(-1,-2));return p;}
    private void addGrid(LinearLayout parent,LinearLayout a,LinearLayout b){LinearLayout r=row();LinearLayout.LayoutParams x=new LinearLayout.LayoutParams(0,d(108),1);x.rightMargin=d(12);r.addView(a,x);r.addView(b,new LinearLayout.LayoutParams(0,d(108),1));LinearLayout.LayoutParams rp=lp(-1,-2);rp.bottomMargin=d(12);parent.addView(r,rp);}
    private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setAllCaps(false);b.setTextColor(TEXT);b.setBackground(bg(PANEL,8));b.setOnClickListener(v->action.run());return b;}
    private void metric(LinearLayout root,String label,String value){
        LinearLayout line=row();
        TextView name=text(label,12,MUTED,false);
        TextView data=text(value,15,TEXT,true);data.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        line.addView(name,new LinearLayout.LayoutParams(0,d(50),1));
        line.addView(data,new LinearLayout.LayoutParams(0,d(50),1));
        root.addView(line,lp(-1,50));
        View separator=new View(this);separator.setBackgroundColor(0xff223031);
        root.addView(separator,lp(-1,1));
    }
    private void overview(){
        LinearLayout root=col();scroll(root);
        root.addView(text("LIVE STATUS",11,CYAN,true),lp(-1,40));
        metric(root,"AI server",state+"  /  "+mode);
        metric(root,"Tablet battery",battery()+"%");
        metric(root,"Server CPU",serverStats==null?"Awaiting telemetry":serverStats.optInt("cpu_percent")+"%");
        metric(root,"Server RAM",serverStats==null?"Awaiting telemetry":serverStats.optInt("ram_percent")+"%");
        metric(root,"Response latency",lastLatency==0?"Awaiting response":lastLatency+" ms");
        metric(root,"AI model",serverStats==null?"Awaiting telemetry":serverStats.optString("model","Qwen")+" ("+serverStats.optString("llm_backend","local")+")");
        metric(root,"ESP32",simulation?"Simulated":btState);
        metric(root,"ESP32-CAM",simulation?"Simulated":cameraState);
        metric(root,"HuskyLens",simulation?"Simulated":huskyState);
        LinearLayout actions=row();
        Button reconnect=button("RECONNECT",()->{net.stop();net=new NetClient(this,this);net.start();});
        Button updates=button("CHECK FOR UPDATES",()->{});
        updates.setOnClickListener(v->beginUpdateCheck(updates,false));
        actions.addView(reconnect,lp(160,46));
        LinearLayout.LayoutParams up=lp(190,46);up.leftMargin=d(12);actions.addView(updates,up);
        LinearLayout.LayoutParams actionP=lp(-1,55);actionP.topMargin=d(18);
        root.addView(actions,actionP);
    }
    private int battery(){Intent i=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));return i==null?0:i.getIntExtra(BatteryManager.EXTRA_LEVEL,0)*100/Math.max(1,i.getIntExtra(BatteryManager.EXTRA_SCALE,100));}
    private void conversation(){LinearLayout root=col();content.addView(root,new FrameLayout.LayoutParams(-1,-1));TextView hint=text("VOICE + TEXT  •  AUTO LANGUAGE / RTL",11,MUTED,true);root.addView(hint,lp(-1,30));ScrollView s=new ScrollView(this);chatLog=text(conversation.isEmpty()?"Your conversation will appear here.":join(conversation),15,TEXT,false);chatLog.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);chatLog.setPadding(d(20),d(16),d(20),d(16));chatLog.setBackground(bg(PANEL,14));s.addView(chatLog);root.addView(s,new LinearLayout.LayoutParams(-1,0,1));LinearLayout controls=row();input=new EditText(this);input.setTextColor(TEXT);input.setHintTextColor(MUTED);input.setHint("Ask Living School OS…");input.setTextSize(15);input.setSingleLine(true);controls.addView(input,new LinearLayout.LayoutParams(0,d(54),1));Button send=button("SEND",()->{String t=input.getText().toString().trim();if(t.isEmpty())return;addConversation("YOU",t);applyLocalExpression(t);input.setText("");lastRequest=net.send("chat",t);setState("THINKING");});controls.addView(send,lp(86,50));Button mic=button("DICTATE",()->{if(input==null)return;input.requestFocus();((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(input,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});mic.setContentDescription("Open tablet keyboard for Google voice typing");LinearLayout.LayoutParams mp=lp(140,50);mp.leftMargin=d(8);controls.addView(mic,mp);Button cancel=button("CANCEL",()->{endVoiceSession();stopSpeaking();});LinearLayout.LayoutParams cp=lp(88,50);cp.leftMargin=d(8);controls.addView(cancel,cp);root.addView(controls,lp(-1,64));Button clear=button("CLEAR SESSION",()->{conversation.clear();if(chatLog!=null)chatLog.setText("Conversation cleared locally.");});root.addView(clear,lp(138,36));}

    private void lab(){
        LinearLayout root=col();scroll(root);
        usbDiagnostics=text("USB boards: loading…",13,TEXT,false);root.addView(usbDiagnostics,lp(-1,92));controllerDiagnostics=text("DualSense: checking…",13,TEXT,false);controllerDiagnostics.setPadding(d(12),d(8),d(12),d(8));controllerDiagnostics.setBackground(bg(PANEL,12));root.addView(controllerDiagnostics,lp(-1,108));logicalCommandStatus=text("Logical command simulator: emergency stop active\nPhysical motor output: DISABLED",13,TEXT,false);logicalCommandStatus.setPadding(d(12),d(8),d(12),d(8));logicalCommandStatus.setBackground(bg(PANEL,12));root.addView(logicalCommandStatus,lp(-1,72));LinearLayout sim=row();EditText speed=new EditText(this);speed.setSingleLine(true);speed.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);speed.setHint("Speed %");speed.setTextColor(TEXT);speed.setHintTextColor(MUTED);sim.addView(speed,new LinearLayout.LayoutParams(0,d(44),1));sim.addView(button("SIMULATE 35%",()->simulateElegooCommand(speed)),new LinearLayout.LayoutParams(0,d(44),1));sim.addView(button("EMERGENCY STOP",()->{simulatedElegoo.forceStop();updateLogicalCommandStatus("Emergency stop asserted");}),new LinearLayout.LayoutParams(0,d(44),1));root.addView(sim,lp(-1,50));updateDualSenseStatus();ui.post(new Runnable(){public void run(){if(usbDiagnostics!=null&&usbSerial!=null){usbDiagnostics.setText(usbSerial.snapshot().toString());ui.postDelayed(this,1000);}}});
        root.addView(text("WAKE PHRASE RESEARCH  /  EXPLICIT VOICE ACTIVATION",11,CYAN,true),lp(-1,34));
        root.addView(text("Sample matching is experimental. Activating a conversation opens the live microphone and sends real speech through Whisper, Qwen and TTS.",13,MUTED,false),lp(-1,58));
        labStatus=text("Standby ? microphone ambient access disabled",14,TEXT,false);root.addView(labStatus,lp(-1,42));
        LinearLayout buttons=row();
        buttons.addView(button("ENGLISH WAKE SAMPLE",()->playWakeSample("en-0-0.wav","en")),lp(215,44));
        buttons.addView(button("ARABIC WAKE SAMPLE",()->playWakeSample("ar-0-0.wav","ar")),lp(215,44));
        root.addView(buttons,lp(-1,52));
        LinearLayout manual=row();
        EditText phrase=new EditText(this);phrase.setSingleLine(true);phrase.setTextColor(TEXT);phrase.setHintTextColor(MUTED);phrase.setHint("Robot's question");manual.addView(phrase,new LinearLayout.LayoutParams(0,d(48),1));
        manual.addView(button("ACTIVATE",()->labActivate(phrase.getText().toString().trim(),"en",false)),lp(132,44));root.addView(manual,lp(-1,55));
        LinearLayout timeout=row();timeout.addView(text("FOLLOW-UP IDLE TIMEOUT",12,MUTED,true),new LinearLayout.LayoutParams(0,d(42),1));
        Spinner values=new Spinner(this);String[] seconds={"5","10","15","20"};values.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,seconds));int saved=getPreferences(0).getInt("lab_timeout",10);values.setSelection(saved==5?0:saved==15?2:saved==20?3:1);values.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){}public void onItemSelected(android.widget.AdapterView<?> a,View v,int pos,long id){labTimeoutSeconds=Integer.parseInt(seconds[pos]);getPreferences(0).edit().putInt("lab_timeout",labTimeoutSeconds).apply();}});timeout.addView(values,lp(110,42));root.addView(timeout,lp(-1,48));
        Button end=button("END LAB CONVERSATION",this::labStandby);root.addView(end,lp(220,44));
        root.addView(text("PRESENTATION RENDERER  /  LOCAL ONLY",11,CYAN,true),lp(-1,34));
        LinearLayout modes=row(); modes.addView(button("ROBOT MODE",()->{setPresentationMode("ROBOT");}),lp(150,42)); modes.addView(button("CHARACTER MODE",()->{setPresentationMode("CHARACTER");}),lp(170,42)); modes.addView(button("CAMERA GAZE",this::toggleCameraGaze),lp(150,42)); root.addView(modes,lp(-1,48));
        LinearLayout robotModes=row(); String[] controlModes={"STANDBY","DUALSENSE","AI","DEVELOPER","VOICE","FOLLOW"}; for(String cm:controlModes){Button b=button(cm,()->setOperatingMode(RobotOperatingMode.parse(cm)));b.setTextSize(9);robotModes.addView(b,new LinearLayout.LayoutParams(0,d(40),1));} root.addView(text("ROBOT CONTROL MODE  /  ACTUATORS DISABLED",11,CYAN,true),lp(-1,28)); root.addView(robotModes,lp(-1,44));
        LinearLayout expressionTests=row(); expressionTests.addView(button("SMILE",()->testRobotExpression("HAPPY")),lp(110,42)); expressionTests.addView(button("LAUGH",()->testRobotExpression("LAUGH")),lp(110,42)); expressionTests.addView(button("WINK",()->testRobotExpression("WINK LEFT")),lp(110,42)); root.addView(expressionTests,lp(-1,48));
        LinearLayout gaze=row(); String[] dirs={"N","NW","W","SW","S","SE","E","NE"}; for(String dir:dirs){Button b=button(dir,()->setRobotGaze(dir));b.setTextSize(9);gaze.addView(b,new LinearLayout.LayoutParams(0,d(36),1));} root.addView(gaze,lp(-1,42));
        root.addView(text("CHARACTER STATE PREVIEW  /  LOCAL ONLY",11,CYAN,true),lp(-1,34));
        String[] demos={"IDLE","GREETING","LISTENING","THINKING","SPEAKING","HAPPY","CURIOUS","CONFUSED","SURPRISED","SLEEP","DISCONNECTED"};
        LinearLayout statesA=row(),statesB=row();for(int i=0;i<demos.length;i++){String demo=demos[i];Button b=button(demo,()->demoFace(demo));b.setTextSize(9);(i<6?statesA:statesB).addView(b,new LinearLayout.LayoutParams(0,d(40),1));}root.addView(statesA,lp(-1,46));root.addView(statesB,lp(-1,46));
    }
    private void demoFace(String value){demoExpression=value;show("FACE");ui.postDelayed(()->{if(face!=null)face.expression(value);if(robotEyes!=null)robotEyes.expression(value);},80);}
    private void queryElegoo(int command){boolean accepted=usbSerial!=null&&usbSerial.diagnosticQuery(command);events.add(0,"ELEGOO read-only query N="+command+" "+(accepted?"sent":"not sent"));if(usbDiagnostics!=null)usbDiagnostics.setText(usbSerial==null?"USB manager unavailable":usbSerial.snapshot().toString());}
    private void simulateElegooCommand(EditText speed){int value=35;try{if(speed!=null&&!speed.getText().toString().trim().isEmpty())value=Integer.parseInt(speed.getText().toString().trim());}catch(Exception ignored){}if(simulatedElegoo.emergencyStop())simulatedElegoo.releaseSimulationStop();ElegooCommandInterface.Result r=simulatedElegoo.simulate(ElegooCommandInterface.Command.SET_SPEED,value,value);updateLogicalCommandStatus("SIMULATED ACK\nrequest_id="+r.requestId+"\nstatus="+r.status+" left="+r.leftPercent+"% right="+r.rightPercent+"\nPhysical motor output: DISABLED");}
    private void updateLogicalCommandStatus(String value){if(logicalCommandStatus!=null)logicalCommandStatus.setText(value);events.add(0,value.replace('\n',' '));}
    private void testRobotExpression(String value){demoExpression="";faceMode="ROBOT";getPreferences(0).edit().putString("presentation_mode","ROBOT").apply();show("FACE");ui.postDelayed(()->{if(robotEyes!=null)robotEyes.expression(value);},90);}
    private void setPresentationMode(String selected){faceMode="CHARACTER".equals(selected)?"CHARACTER":"ROBOT";getPreferences(0).edit().putString("presentation_mode",faceMode).apply();demoExpression="";show("FACE");}
    private void setOperatingMode(RobotOperatingMode selected){if(selected!=operatingMode){disarmMotors("mode changed");stopTabletVision();}operatingMode=selected;getPreferences(0).edit().putString("robot_operating_mode",selected.name()).apply();if(selected==RobotOperatingMode.AI||selected==RobotOperatingMode.FOLLOW||selected==RobotOperatingMode.VOICE){endVoiceSession();if((selected==RobotOperatingMode.AI||selected==RobotOperatingMode.FOLLOW)&&checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)startTabletVision(selected==RobotOperatingMode.FOLLOW);else if((selected==RobotOperatingMode.AI||selected==RobotOperatingMode.FOLLOW)&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.CAMERA},43);}events.add(0,"MODE "+selected.name()+" • actuator output "+(physicalActuatorsEnabled?"ARMED":"DISARMED"));if(labStatus!=null)labStatus.setText("Mode: "+selected.name()+"\nPhysical motors: "+(physicalActuatorsEnabled?"ARMED":"DISARMED"));if(mainModeStatus!=null)mainModeStatus.setContentDescription("DualSense connection status: "+(dualSenseConnected?"connected":"disconnected")+". Physical motors "+(physicalActuatorsEnabled?"armed":"disarmed")+".");robotScreen();}
    private void stopSpeaking(){nextAudioSegment=false;nextAudioFinal=false;audio.stopPlayback();if(lastRequest!=null)net.cancel(lastRequest);if(subtitle!=null){subtitle.setText("");subtitle.setVisibility(View.GONE);}if(robotEyes!=null){robotEyes.speechAmplitude(0);robotEyes.setThinking(false);robotEyes.expression("IDLE");}setState("READY");}
    private void applyLocalExpression(String raw){String e=VoiceCommands.expression(raw);if(e!=null&&robotEyes!=null)robotEyes.expression(e);}
    private void applyServerExpression(JSONObject j){String e=j.optString("expression","");if(!"neutral".equals(e)&&!e.isEmpty())applyLocalExpression(e);}
    private void haptic(){if(!getPreferences(0).getBoolean("haptics",true))return;android.os.Vibrator v=(android.os.Vibrator)getSystemService(VIBRATOR_SERVICE);if(v!=null&&v.hasVibrator()){if(Build.VERSION.SDK_INT>=26)v.vibrate(android.os.VibrationEffect.createOneShot(35,android.os.VibrationEffect.DEFAULT_AMPLITUDE));else v.vibrate(35);}}
    private void updateVoiceControls(){if(conversationButton!=null){conversationButton.setText(voiceSession?"End conversation":"Start conversation");conversationButton.setContentDescription(voiceSession?"End conversation":"Start conversation");}if(wakeIndicator!=null)wakeIndicator.setText(voiceSession?"Conversation active":wakeEnabled()&&speechWakeMode?"Joker":wakeRequest!=null?"Checking wake phrase":"Wake microphone off");}
    private boolean wakeEnabled(){return foreground&&getPreferences(0).getBoolean("wake_enabled",true)&&!getPreferences(0).getBoolean("mic_muted",false);}
    private void startWakeListening(){updateVoiceControls();if(physicalActuatorsEnabled||operatingMode==RobotOperatingMode.VOICE||Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return;if(!wakeEnabled()||voiceSession||audio.isPlaying()||speechRecognitionRunning)return;startDeviceSpeechRecognition(false,true);}
    private void setRobotGaze(String direction){if(robotEyes==null){faceMode="ROBOT";show("FACE");} float x=0,y=0; if(direction.contains("W"))x=-1;if(direction.contains("E"))x=1;if(direction.contains("N"))y=-1;if(direction.contains("S"))y=1; if(robotEyes!=null)robotEyes.gaze(x,y);}
    private void toggleCameraGaze(){if(cameraTracker!=null){if(robotEyes!=null)robotEyes.setCameraTracking(false);cameraTracker.stop();cameraTracker=null;absentSince=0;lastDetection=0;getPreferences(0).edit().putBoolean("camera_gaze_enabled",false).apply();Toast.makeText(this,"Camera gaze disabled",Toast.LENGTH_SHORT).show();return;}if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},42);return;}getPreferences(0).edit().putBoolean("camera_gaze_enabled",true).apply();startCameraGaze();}
    private void startCameraGaze(){
        if(cameraTracker!=null||tabletVision!=null)return;
        cameraTracker=new CameraFaceTracker(this,new CameraFaceTracker.Listener(){
            public void onFace(float x,float y,boolean present){ui.post(()->{
                long observation=android.os.SystemClock.elapsedRealtime();boolean entered=present&&!latestFace;latestFace=present;
                if(present){lastDetection=observation;latestGazeX=x;latestGazeY=y;absentSince=0;
                    if(entered){wakeAttention();}else if(presenceSleeping){presenceSleeping=false;if(robotEyes!=null)robotEyes.setSleeping(false);}
                    SharedPreferences p=getPreferences(0);float dx=(x-p.getFloat("camera_center_x",0))*p.getFloat("camera_gain",1)-.08f,dy=(y-p.getFloat("camera_center_y",0))*p.getFloat("camera_gain",1);
                    if(robotEyes!=null){robotEyes.setSearching(false);robotEyes.gaze(Math.abs(dx)<.08f?0:dx,Math.abs(dy)<.08f?0:dy);}
                }else{if(absentSince==0){absentSince=observation;android.util.Log.i("LivingSchoolOS","presence absence-start t="+absentSince+" lastFace="+lastDetection);}}
            });}
            public void unavailable(){ui.post(()->{lastDetection=0;absentSince=0;latestFace=false;if(robotEyes!=null){robotEyes.setSearching(false);robotEyes.setCameraTracking(false);}});}
        });
        if(!cameraTracker.start()){cameraTracker=null;Toast.makeText(this,"Camera gaze unavailable",Toast.LENGTH_SHORT).show();}
        else if(robotEyes!=null)robotEyes.setCameraTracking(true);
        ui.removeCallbacks(presenceTick);ui.post(presenceTick);
    }
    private void wakeAttention(){boolean asleep=presenceSleeping;presenceSleeping=false;presenceSearching=false;if(asleep)setState(voiceSession?"LISTENING":net.isConnected()?"READY":"OFFLINE");if(robotEyes!=null){robotEyes.setSearching(false);robotEyes.wake();robotEyes.expression("HAPPY");if(!latestFace)robotEyes.gaze(0,0);}if(face!=null)face.expression("HAPPY");}
    private void noteSpeechActivity(){if(voiceSession)lastSpeechActivity=android.os.SystemClock.elapsedRealtime();}
    private final Runnable presenceTick=new Runnable(){public void run(){long now=android.os.SystemClock.elapsedRealtime();
        boolean pending=voiceSession&&("TRANSCRIBING".equals(state)||"THINKING".equals(state)||audio.isPlaying());
        boolean search=!presenceSleeping&&!pending&&InteractionPolicy.shouldSearch(now,absentSince,lastDetection,lastSpeechActivity);
        presenceSearching=search;if(robotEyes!=null)robotEyes.setSearching(search);
        boolean sleepEligible=cameraTracker!=null&&InteractionPolicy.shouldSleep(now,absentSince,lastDetection,lastSpeechActivity,pending)&&getPreferences(0).getBoolean("auto_sleep",true)&&!presenceSleeping;
        if(sleepEligible){
            android.util.Log.i("LivingSchoolOS","presence sleep-enter absentMs="+(now-absentSince)+" pending="+pending+" state="+state);
            endVoiceSession();presenceSleeping=true;presenceSearching=false;setState("SLEEP");if(robotEyes!=null){robotEyes.setSearching(false);robotEyes.setSleeping(true);}
        }if(cameraTracker!=null)ui.postDelayed(this,100);
    }};
    private void calibrationControls(LinearLayout root){
        root.addView(button("CENTER CAMERA ON MY FACE",()->{if(latestFace){getPreferences(0).edit().putFloat("camera_center_x",latestGazeX).putFloat("camera_center_y",latestGazeY).apply();Toast.makeText(this,"Camera center saved",Toast.LENGTH_SHORT).show();}else Toast.makeText(this,"Face detection required",Toast.LENGTH_SHORT).show();}),lp(-1,44));
        alignmentSlider(root,"Horizontal eye alignment","eye_align_x");alignmentSlider(root,"Vertical eye alignment","eye_align_y");
        root.addView(button("RESET CALIBRATION",()->{getPreferences(0).edit().remove("camera_center_x").remove("camera_center_y").remove("eye_align_x").remove("eye_align_y").apply();applyAlignment();}),lp(-1,44));
    }
    private void alignmentSlider(LinearLayout root,String label,String key){root.addView(text(label,13,TEXT,false));SeekBar bar=new SeekBar(this);bar.setMax(24);bar.setProgress((int)getPreferences(0).getFloat(key,0)+12);bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){}public void onProgressChanged(SeekBar b,int v,boolean user){if(user){getPreferences(0).edit().putFloat(key,v-12).apply();applyAlignment();}}});root.addView(bar,lp(-1,40));}
    private void applyAlignment(){if(robotEyes!=null)robotEyes.alignment(getPreferences(0).getFloat("eye_align_x",0)-6f,getPreferences(0).getFloat("eye_align_y",0));}
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==42&&grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED){getPreferences(0).edit().putBoolean("camera_gaze_enabled",true).apply();startCameraGaze();}else if(requestCode==43){if(grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED&&(operatingMode==RobotOperatingMode.AI||operatingMode==RobotOperatingMode.FOLLOW))startTabletVision(operatingMode==RobotOperatingMode.FOLLOW);else{Toast.makeText(this,"This mode needs camera permission; motors remain disarmed",Toast.LENGTH_LONG).show();updateAutonomyStatus();}}else if(requestCode==44&&(grantResults.length==0||grantResults[0]!=PackageManager.PERMISSION_GRANTED)){Toast.makeText(this,"Voice control needs microphone permission; motors remain disarmed",Toast.LENGTH_LONG).show();}}
    private void playWakeSample(String file,String lang){
        if(!"LAB".equals(page))return;
        try{java.io.InputStream in=getAssets().open("lab-audio/"+file);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))>0)out.write(b,0,n);in.close();byte[] wav=out.toByteArray();
            new Thread(()->{long started=System.nanoTime();float[] input=labPcm(wav);final long detect=System.nanoTime();final String phrase=matchWake(input,lang);long micros=(detect-started)/1000;
                runOnUiThread(()->{if(!"LAB".equals(page))return;labStatus.setText(phrase==null?"No wake phrase detected ? local lab":"Wake phrase: "+phrase+" ? "+(micros/1000f)+" ms");if(phrase!=null)labActivate(phrase,lang,true);});}).start();
        }catch(Exception e){labStatus.setText("Test sample unavailable");}
    }
    private float[] labPcm(byte[] wav){int rate=(wav[24]&255)|((wav[25]&255)<<8)|((wav[26]&255)<<16)|((wav[27]&255)<<24);int count=(wav.length-44)/2;float[] result=new float[count];for(int i=0;i<count;i++)result[i]=(short)((wav[44+i*2]&255)|(wav[45+i*2]<<8))/32768f;if(rate!=16000){int out=(int)(count*16000f/rate);float[] resampled=new float[out];for(int i=0;i<out;i++)resampled[i]=result[Math.min(count-1,(int)(i*rate/16000f))];return resampled;}return result;}
    private String matchWake(float[] pcm,String language){
        String[] names="en".equals(language)?new String[]{"en-0-0.wav","en-1-0.wav","en-2-0.wav","en-3-0.wav","en-4-0.wav"}:new String[]{"ar-0-0.wav","ar-1-0.wav","ar-2-0.wav","ar-3-0.wav","ar-4-0.wav","ar-5-0.wav"};
        float best=Float.MAX_VALUE;String found=null;
        for(String name:names)try{java.io.InputStream in=getAssets().open("lab-audio/"+name);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))>0)out.write(b,0,n);in.close();float score=labDistance(labFeatures(pcm),labFeatures(labPcm(out.toByteArray())));if(score<best){best=score;found=name;}}catch(Exception ignored){}
        float threshold="en".equals(language)?.85f:.88f;return best<threshold?found:null;
    }
    private float[][] labFeatures(float[] audio){
        int frame=400,hop=320,count=Math.max(0,(audio.length-frame)/hop+1);float[][] f=new float[count][12];
        for(int t=0;t<count;t++){double[] bins=new double[20];int offset=t*hop;double energy=0;
            for(int i=0;i<frame;i++){double x=audio[offset+i]*(.5-.5*Math.cos(2*Math.PI*i/(frame-1)));energy+=x*x;for(int k=0;k<20;k++){double hz=120+k*185;bins[k]+=x*Math.cos(2*Math.PI*hz*i/16000);}}
            f[t][0]=(float)Math.sqrt(energy/frame);for(int k=1;k<12;k++){double c=0;for(int j=0;j<20;j++)c+=Math.log(1e-7+Math.abs(bins[j]))*Math.cos(Math.PI*k*(j+.5)/20);f[t][k]=(float)c;}
        }return f;
    }
    private float labDistance(float[][] a,float[][] b){
        if(a.length==0||b.length==0)return 999;float[] prev=new float[b.length+1];java.util.Arrays.fill(prev,1e6f);prev[0]=0;
        for(int i=1;i<=a.length;i++){float[] row=new float[b.length+1];java.util.Arrays.fill(row,1e6f);for(int j=1;j<=b.length;j++){float cost=0;for(int k=0;k<12;k++){float delta=a[i-1][k]-b[j-1][k];cost+=delta*delta;}cost/=12;row[j]=cost+Math.min(prev[j],Math.min(row[j-1],prev[j-1]));}prev=row;}return prev[b.length]/(a.length+b.length);
    }
    private void labActivate(String text,String lang,boolean detected){
        if(text==null)text="";labFollowup=true;setState("LISTENING");if(face!=null)face.expression("HAPPY");
        if(labStatus!=null)labStatus.setText((detected?"Wake detected":"Manual activation")+" ? listening");
        activateVoiceSession();
    }
    private void scheduleLabTimeout(){ui.removeCallbacks(labTimeout);ui.postDelayed(labTimeout,labTimeoutSeconds*1000L);}
    private final Runnable labTimeout=()->{if(labFollowup){labStatus.setText("10-second silence timeout ? standby");labStandby();}};
    private void labStandby(){ui.removeCallbacks(labTimeout);labFollowup=false;setState(net!=null&&net.isConnected()?"READY":"OFFLINE");if(face!=null)face.expression("IDLE");if(labStatus!=null)labStatus.setText("Standby ? ambient microphone disabled");}
    private static byte[] unusedLabMarker(){return new byte[0];}

    private String join(List<String> lines){StringBuilder b=new StringBuilder();for(String x:lines)b.append(x).append("\n\n");return b.toString();}
    private void addConversation(String who,String line){conversation.add(who+"  •  "+line);while(conversation.size()>24)conversation.remove(0);if(chatLog!=null)chatLog.setText(join(conversation));if(who.startsWith("YOU"))applyLocalExpression(line);}
    private void quickVoice(){show("CONVERSATION");activateVoiceSession();}
    private void activateVoiceSession(){if(physicalActuatorsEnabled)return;if(getPreferences(0).getBoolean("mic_muted",false)){Toast.makeText(this,"Microphone muted",Toast.LENGTH_SHORT).show();return;}if(wakeRequest!=null){net.cancel(wakeRequest);wakeRequest=null;}if(presenceSleeping){presenceSleeping=false;if(robotEyes!=null)robotEyes.setSleeping(false);}audio.stop();voiceSession=true;voiceEpoch++;updateVoiceControls();startDeviceSpeechRecognition(false);}
    private void startDeviceSpeechRecognition(boolean commandMode){startDeviceSpeechRecognition(commandMode,false);}
    private final OfflineCommands offlineCommands=new OfflineCommands();
    private int speechGeneration;
    private void startDeviceSpeechRecognition(boolean command,boolean wake){
        if(!foreground||(!command&&physicalActuatorsEnabled)||command&&operatingMode!=RobotOperatingMode.VOICE)return;
        if(wake&&(!wakeEnabled()||voiceSession||operatingMode==RobotOperatingMode.VOICE||speechRecognitionRunning))return;
        if(getPreferences(0).getBoolean("mic_muted",false)){Toast.makeText(this,"Unmute the microphone first",Toast.LENGTH_LONG).show();return;}
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},command?44:1);return;
        }
        stopDeviceSpeechRecognition();
        final int generation=speechGeneration;
        final boolean armed=command&&physicalActuatorsEnabled;
        speechRecognitionRunning=true;
        if(command&&!handsFreeSystemSpeech){
            autonomyStatus.setText("Preparing offline microphone...");
            offlineCommands.listen(this,new OfflineCommands.Listener(){
                public void ready(){if(generation==speechGeneration&&autonomyStatus!=null)autonomyStatus.setText(armed?"Listening (offline) · Say Turn Left/Right/Around/360, Forward, Back, or Stop":"Mic test (offline) · say Turn Around\nMotors disarmed");}
                public void failed(String why){
                    if(generation!=speechGeneration)return;
                    stopDeviceSpeechRecognition();
                    offlineUnavailable=true;
                    if(!systemSpeechTried&&SpeechRecognizer.isRecognitionAvailable(MainActivity.this)){
                        systemSpeechTried=true;
                        handsFreeSystemSpeech=true;
                        if(autonomyStatus!=null)autonomyStatus.setText("Offline speech failed · switching to Android speech");
                        ui.postDelayed(()->{if(operatingMode==RobotOperatingMode.VOICE){if(armed)listenForVoiceCommand();else startDeviceSpeechRecognition(true);}},400);
                        return;
                    }
                    speechFailure(true,false,why);
                }
                public void result(String text,boolean heardAudio,boolean micSilent){
                    if(generation!=speechGeneration||!foreground||armed!=physicalActuatorsEnabled||operatingMode!=RobotOperatingMode.VOICE)return;
                    stopDeviceSpeechRecognition();
                    String action=VoicePhrase.parse(text);
                    android.util.Log.i("RobotSpeech","offline parsed="+action+" text="+text+" heardAudio="+heardAudio+" micSilent="+micSilent+" armed="+armed);
                    if(!armed){
                        String detail=micSilent?"mic hears silence (check external USB mic)":(text.isEmpty()?(heardAudio?"heard audio but no command matched":"no speech heard"):"heard \""+text+"\"");
                        autonomyStatus.setText("Mic test · "+detail+"\n"+(action.isEmpty()?"Tap this box to retry":"Matched "+action.toUpperCase(Locale.US))+" · motors off");
                        return;
                    }
                    if(!action.isEmpty()){
                        offlineMisses=0;
                        handleVoiceCommandTranscript(text);
                        return;
                    }
                    if(micSilent){
                        if(autonomyStatus!=null)autonomyStatus.setText("Listening (offline) · Mic hears silence\nCheck if an external USB mic is muted or off");
                        ui.postDelayed(MainActivity.this::listenForVoiceCommand,300);
                        return;
                    }
                    if(heardAudio){
                        offlineMisses++;
                        if(offlineMisses>=2&&!systemSpeechTried&&SpeechRecognizer.isRecognitionAvailable(MainActivity.this)){
                            systemSpeechTried=true;
                            handsFreeSystemSpeech=true;
                            if(autonomyStatus!=null)autonomyStatus.setText("Offline speech missed 2 commands · switching to Android speech");
                            ui.postDelayed(MainActivity.this::listenForVoiceCommand,350);
                            return;
                        }
                        if(autonomyStatus!=null)autonomyStatus.setText("Heard: "+(text.isEmpty()?"(unclear speech)":text)+"\nTry Turn Left / Right / Around / Forward / Back / Stop");
                    }
                    ui.postDelayed(MainActivity.this::listenForVoiceCommand,200);
                }
            });
            return;
        }
        speechWakeMode=wake;
        try{
            speechRecognizer=SpeechRecognizer.createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(new RecognitionListener(){
                private boolean current(){return generation==speechGeneration&&foreground&&speechRecognitionRunning&&
                    (!command||operatingMode==RobotOperatingMode.VOICE&&armed==physicalActuatorsEnabled);}
                public void onReadyForSpeech(Bundle p){
                    if(!current())return;
                    if(command)autonomyStatus.setText(armed?"Listening for a command":"Mic test - say Turn Around\nMotors disarmed");
                    else if(wake)updateVoiceControls();else setState("LISTENING");
                    android.util.Log.i("RobotSpeech","ready command="+command+" armed="+armed);
                }
                public void onBeginningOfSpeech(){if(current()&&command)autonomyStatus.setText("Hearing speech...");}
                public void onRmsChanged(float v){}
                public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){}
                public void onError(int e){
                    if(!current())return;
                    boolean quiet=e==SpeechRecognizer.ERROR_NO_MATCH||e==SpeechRecognizer.ERROR_SPEECH_TIMEOUT;
                    String reason=quiet?"No speech recognized":"Android speech error "+e;
                    android.util.Log.i("RobotSpeech",reason);
                    stopDeviceSpeechRecognition();
                    if(command&&armed){
                        speechFailures++;
                        if((!quiet||speechFailures>=2)&&!offlineUnavailable){
                            handsFreeSystemSpeech=false;
                            offlineMisses=0;
                            autonomyStatus.setText("Android speech failed - switching back to offline voice commands");
                            ui.postDelayed(MainActivity.this::listenForVoiceCommand,350);
                            return;
                        }
                    }
                    if(quiet&&(armed||wake||voiceSession)){
                        if(armed)autonomyStatus.setText(reason+" - listening again");
                        int retry=speechGeneration;
                        ui.postDelayed(()->{
                            if(retry!=speechGeneration)return;
                            if(armed)listenForVoiceCommand();else if(wake)startWakeListening();else followUp();
                        },450);
                    }else speechFailure(command,wake,reason);
                }
                public void onResults(Bundle b){
                    if(!current())return;
                    ArrayList<String> words=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if(words==null||words.isEmpty()||words.get(0).trim().isEmpty()){onError(SpeechRecognizer.ERROR_NO_MATCH);return;}
                    String text=words.get(0).trim();
                    android.util.Log.i("RobotSpeech","recognized command text="+text+" parsed="+VoicePhrase.parse(text));
                    speechFailures=0;
                    stopDeviceSpeechRecognition();
                    if(command){handleVoiceCommandTranscript(text);}
                    else if(wake){
                        if(!VoiceCommands.wake(text)){ui.postDelayed(MainActivity.this::startWakeListening,450);return;}
                        String question=VoiceCommands.afterWake(text);
                        if(question.isEmpty())activateVoiceSession();else acceptWakeQuestion(question);
                    }else sendChatText(text);
                }
                public void onPartialResults(Bundle b){}
                public void onEvent(int t,Bundle p){}
            });
            Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            String language=getSharedPreferences("settings",0).getString("language","auto");
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,command?"en-US":"auto".equals(language)?Locale.getDefault().toLanguageTag():language);
            if(command)intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            speechRecognizer.startListening(intent);
        }catch(RuntimeException ex){
            stopDeviceSpeechRecognition();
            if(command&&!offlineUnavailable){
                handsFreeSystemSpeech=false;
                if(autonomyStatus!=null)autonomyStatus.setText("Android speech unavailable · using offline voice commands");
                ui.postDelayed(()->{if(operatingMode==RobotOperatingMode.VOICE){if(armed)listenForVoiceCommand();else startDeviceSpeechRecognition(true);}},350);
            }else speechFailure(command,wake,"Speech service unavailable");
        }
    }
    private void speechFailure(boolean command,boolean wake,String reason){
        if(command){
            if(autonomyStatus!=null)autonomyStatus.setText(reason+(physicalActuatorsEnabled?" · retrying in 1s (tap EMERGENCY STOP to disarm)":" · tap this box to retry mic test"));
            if(physicalActuatorsEnabled&&operatingMode==RobotOperatingMode.VOICE)ui.postDelayed(this::listenForVoiceCommand,1000);
        }else if(!wake){endVoiceSession();addConversation("SYSTEM",reason);}
    }
    private void stopDeviceSpeechRecognition(){
        offlineCommands.cancel();
        speechGeneration++;
        speechRecognitionRunning=false;speechWakeMode=false;
        SpeechRecognizer old=speechRecognizer;speechRecognizer=null;
        if(old!=null){try{old.cancel();}finally{old.destroy();}}
    }
    private void sendChatText(String text){String t=text==null?"":text.trim();if(t.isEmpty())return;if(input!=null)input.setText(t);addConversation("YOU",t);applyLocalExpression(t);if(input!=null)input.setText("");streamedAudioForRequest=false;nextAudioSegment=false;nextAudioFinal=false;ui.removeCallbacks(chatFollowUpFallback);lastRequest=net==null?null:net.send("chat",t);if(lastRequest==null){addConversation("SYSTEM","Chat server is offline; your recognized words are shown above.");setState("OFFLINE");}else setState("THINKING");}
    private void acceptWakeQuestion(String question){
        audio.stop(); audio.setWakeMode(false); voiceSession=true; voiceEpoch++;
        streamedAudioForRequest=false; nextAudioSegment=false; nextAudioFinal=false;
        ui.removeCallbacks(voiceTimeout); ui.removeCallbacks(chatFollowUpFallback); lastSpeechActivity=android.os.SystemClock.elapsedRealtime();
        addConversation("YOU",question); lastRequest=net.send("chat",question); setState("THINKING"); updateVoiceControls();
    }
    private void endVoiceSession(){streamedAudioForRequest=false;nextAudioSegment=false;nextAudioFinal=false;voiceSession=false;voiceEpoch++;ui.removeCallbacks(voiceTimeout);ui.removeCallbacks(chatFollowUpFallback);stopDeviceSpeechRecognition();audio.stop();if(lastRequest!=null)net.cancel(lastRequest);lastRequest=null;if(wakeRequest!=null){net.cancel(wakeRequest);wakeRequest=null;}if(streamId!=null){net.cancel(streamId);streamId=null;}setState(net!=null&&net.isConnected()?"READY":"OFFLINE");updateVoiceControls();ui.postDelayed(this::startWakeListening,350);}
    private final Runnable voiceTimeout=()->{if(voiceSession&&!audio.isPlaying()&&!"THINKING".equals(state)&&!"TRANSCRIBING".equals(state))endVoiceSession();};
    private void followUp(){if(!voiceSession||getPreferences(0).getBoolean("mic_muted",false)||audio.isPlaying())return;ui.removeCallbacks(voiceTimeout);ui.postDelayed(voiceTimeout,30000L);startDeviceSpeechRecognition(false);}
    private void startMic(){if(getPreferences(0).getBoolean("mic_muted",false)){Toast.makeText(this,"Microphone muted",Toast.LENGTH_SHORT).show();return;}if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},1);return;}setState("LISTENING");micStartedAt=System.currentTimeMillis();micBytes=0;streamId=null;ui.removeCallbacks(voiceTimeout);ui.postDelayed(voiceTimeout,10000);audio.start();}
    private void vision(){LinearLayout root=col();content.addView(root,new FrameLayout.LayoutParams(-1,-1));SharedPreferences prefs=getSharedPreferences("settings",0);TextView lead=text("ESP32-CAM  •  "+prefs.getString("resolution","320x240")+"  •  "+prefs.getString("fps","5")+" FPS TARGET",11,MUTED,true);root.addView(lead,lp(-1,32));LinearLayout line=row();LinearLayout camera=panel("LIVE CAMERA",cameraState);preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);camera.addView(preview,new LinearLayout.LayoutParams(-1,0,1));if(latestFrame!=null)updatePreview(latestFrame);line.addView(camera,new LinearLayout.LayoutParams(0,-1,2));LinearLayout details=panel("DETECTION", "Object detection is disabled on the server until explicitly enabled.\nFull image descriptions are unavailable.");visionStatus=text("Latest: none\nHuskyLens: "+huskyState,13,TEXT,false);details.addView(visionStatus,new LinearLayout.LayoutParams(-1,0,1));details.addView(button("ANALYZE FRAME",()->{if(latestFrame!=null){lastRequest=net.sendBinary("vision",latestFrame);setState("THINKING");}}),lp(-1,46));LinearLayout.LayoutParams dp=new LinearLayout.LayoutParams(0,-1,1);dp.leftMargin=d(12);line.addView(details,dp);root.addView(line,new LinearLayout.LayoutParams(-1,0,1));LinearLayout opts=row();Button on=button("PREVIEW ON",()->{net.subscribeCamera(true);net.cameraConfig(true,Integer.parseInt(prefs.getString("fps","5")),prefs.getString("resolution","320x240"));});Button off=button("PREVIEW OFF",()->{net.subscribeCamera(false);net.cameraConfig(false,Integer.parseInt(prefs.getString("fps","5")),prefs.getString("resolution","320x240"));cameraState="OFFLINE";});opts.addView(on,lp(135,45));opts.addView(off,lp(140,45));root.addView(opts,lp(-1,52));}
    private void updatePreview(byte[] jpg){if(preview==null)return;BitmapFactory.Options opt=new BitmapFactory.Options();opt.inPreferredConfig=Bitmap.Config.RGB_565;opt.inSampleSize=1;Bitmap b=BitmapFactory.decodeByteArray(jpg,0,jpg.length,opt);if(b!=null)preview.setImageBitmap(b);}
    private void hardware(){LinearLayout root=col();scroll(root);TextView head=text((simulation?"SIMULATION MODE • ":"")+"MANUAL HARDWARE CONTROL",12,simulation?CYAN:MUTED,true);root.addView(head,lp(-1,34));hardwareStatus=text("ESP32: "+btState+"\nDoor: awaiting telemetry\nServos: awaiting telemetry\nLEDs: awaiting telemetry\nHuskyLens: "+huskyState,15,TEXT,false);hardwareStatus.setPadding(d(16),d(12),d(16),d(12));hardwareStatus.setBackground(bg(PANEL,14));root.addView(hardwareStatus,lp(-1,132));addControls(root,"DOOR",new String[]{"OPEN","CLOSE","STOP"});addControls(root,"LIGHTING",new String[]{"WHITE","CYAN","OFF"});addControls(root,"MOTION",new String[]{"SAFE IDLE","RESET"});root.addView(text("SERVO POSITION  •  0–180°",11,CYAN,true),lp(-1,26));SeekBar servo=new SeekBar(this);servo.setMax(180);servo.setProgress(90);servo.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int v,boolean u){}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){servoCommand(b.getProgress());}});root.addView(servo,lp(-1,38));root.addView(text("LED BRIGHTNESS  •  0–100%",11,CYAN,true),lp(-1,26));SeekBar bright=new SeekBar(this);bright.setMax(100);bright.setProgress(50);bright.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar b,int v,boolean u){}public void onStartTrackingTouch(SeekBar b){}public void onStopTrackingTouch(SeekBar b){brightnessCommand(b.getProgress());}});root.addView(bright,lp(-1,38));Button connect=button("SELECT PAIRED ESP32",this::selectBluetooth);root.addView(connect,lp(210,44));if(simulation)root.addView(button("SIMULATE HUSKYLENS EVENT",()->{huskyState="SIMULATED";events.add(0,"SIMULATED HuskyLens • tracked object at (160,120)");if(hardwareStatus!=null)hardwareStatus.setText("SIMULATED HuskyLens recognition\nTracked object at (160,120)\nRobot battery: 78% (simulated)");}),lp(240,44));}
    private void servoCommand(int position){if(simulation){events.add(0,"SIMULATED ACK • servo "+position+"°");if(hardwareStatus!=null)hardwareStatus.setText("SIMULATED ESP32 • servo "+position+"°\nAcknowledged locally");}else if(!hardwareLink.command("servo",position))Toast.makeText(this,"ESP32 not authenticated",Toast.LENGTH_SHORT).show();}
    private void brightnessCommand(int value){if(simulation){events.add(0,"SIMULATED ACK • brightness "+value+"%");if(hardwareStatus!=null)hardwareStatus.setText("SIMULATED ESP32 • LED brightness "+value+"%\nAcknowledged locally");}else if(!hardwareLink.command("led",value))Toast.makeText(this,"ESP32 not authenticated",Toast.LENGTH_SHORT).show();}
    private void simulateFrame(){if(!simulation)return;Bitmap b=Bitmap.createBitmap(320,240,Bitmap.Config.RGB_565);android.graphics.Canvas c=new android.graphics.Canvas(b);android.graphics.Paint p=new android.graphics.Paint(3);c.drawColor(Color.rgb(15,42,57));p.setColor(Color.rgb(44,100,119));c.drawRect(0,155,320,240,p);p.setColor(Color.rgb(82,186,190));c.drawRect(35,82,110,155,p);c.drawRect(208,58,278,155,p);p.setColor(TEXT);p.setTextSize(18);c.drawText("SIMULATED CAMERA",62,30,p);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();b.compress(Bitmap.CompressFormat.JPEG,65,out);latestFrame=out.toByteArray();cameraState="SIMULATED";huskyState="SIMULATED";btState="SIMULATED";if(preview!=null)preview.setImageBitmap(b);else b.recycle();}
    private void selectBluetooth(){try{android.bluetooth.BluetoothDevice[] devices=hardwareLink.paired();if(devices.length==0){new AlertDialog.Builder(this).setTitle("Bluetooth").setMessage("No paired Bluetooth Classic device found. Pair the ESP32 in Android settings first.").setPositiveButton("OK",null).show();return;}String[] names=new String[devices.length];for(int i=0;i<devices.length;i++)names[i]=devices[i].getName()+" • "+devices[i].getAddress();new AlertDialog.Builder(this).setTitle("Paired devices").setItems(names,(dialog,index)->{getPreferences(0).edit().putString("esp32_address",devices[index].getAddress()).apply();hardwareLink.connect(devices[index].getAddress());}).show();}catch(Exception e){Toast.makeText(this,"Bluetooth unavailable",Toast.LENGTH_SHORT).show();}}
    private void addControls(LinearLayout root,String heading,String[] actions){TextView label=text(heading,11,CYAN,true);root.addView(label,lp(-1,28));LinearLayout r=row();for(String a:actions){Button b=button(a,()->command(heading,a));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,d(44),1);p.rightMargin=d(8);r.addView(b,p);}LinearLayout.LayoutParams p=lp(-1,48);p.bottomMargin=d(12);root.addView(r,p);}
    private void command(String group,String action){if(!simulation){String key=action.equals("OPEN")?"door_open":action.equals("CLOSE")?"door_close":action.equals("STOP")?"stop":action.equals("SAFE IDLE")?"idle":action.equals("RESET")?"idle":"led";int value=action.equals("OFF")?0:action.equals("CYAN")?1:2;if(!hardwareLink.command(key,value))Toast.makeText(this,"No authenticated ESP32 connection; command not sent",Toast.LENGTH_SHORT).show();else if(hardwareStatus!=null)hardwareStatus.setText("Command sent; waiting for ESP32 acknowledgement…");return;}events.add(0,"SIMULATED ACK • "+group+" "+action);if(hardwareStatus!=null)hardwareStatus.setText("SIMULATED ESP32 • command acknowledged\n"+group+": "+action+"\nAll values are simulated");}
    private void diagnostics(){
        LinearLayout root=col();scroll(root);
        root.addView(text("VOICE CONFIGURATION",11,CYAN,true),lp(-1,34));
        choice(root,"LANGUAGE + VOICE",new String[]{"auto","en","es","ar","de"},"language","auto");
        toggle(root,"Microphone muted",getPreferences(0).getBoolean("mic_muted",false),
            value->{getPreferences(0).edit().putBoolean("mic_muted",value).apply();if(value)endVoiceSession();});
        LinearLayout actions=row();
        actions.addView(button("TEST AI",()->{lastRequest=net.send("chat","Reply with a brief greeting.");setState("THINKING");}),lp(120,44));
        actions.addView(button("TEST SPEAKER",()->audio.play(testTone())),lp(140,44));
        actions.addView(button("TEST MIC",this::quickVoice),lp(120,44));
        root.addView(actions,lp(-1,56));
        root.addView(text("DIAGNOSTICS",11,CYAN,true),lp(-1,40));
        diagnostics=text("",14,TEXT,false);
        root.addView(diagnostics,lp(-1,250));refreshDiagnostics();
    }
    private byte[] testTone(){byte[] out=new byte[44+16000];for(int i=0;i<8000;i++){short v=(short)(Math.sin(i*2*Math.PI*440/16000)*2200);out[44+i*2]=(byte)v;out[45+i*2]=(byte)(v>>8);}byte[] h="RIFF".getBytes();System.arraycopy(h,0,out,0,4);out[4]=0x64;out[5]=0x3e;System.arraycopy("WAVEfmt ".getBytes(),0,out,8,8);out[16]=16;out[20]=1;out[22]=1;out[24]=(byte)0x80;out[25]=0x3e;out[28]=0;out[29]=0x7d;out[32]=2;out[34]=16;System.arraycopy("data".getBytes(),0,out,36,4);out[40]=(byte)0x80;out[41]=0x3e;return out;}
    private void refreshDiagnostics(){if(diagnostics!=null)diagnostics.setText("Remote/Local: "+mode+"  •  WebSocket: "+state+"\nAuthenticated: "+("READY".equals(state)||"THINKING".equals(state)||"SPEAKING".equals(state))+"\nBluetooth: "+btState+"\nCamera: "+cameraState+"\nLast latency: "+(lastLatency==0?"n/a":lastLatency+" ms")+"\nApp heap: "+(Debug.getNativeHeapAllocatedSize()/1048576)+" MiB\nServer CPU/RAM: "+(serverStats==null?"n/a":serverStats.optInt("cpu_percent")+"% / "+serverStats.optInt("ram_percent")+"%")+"\nMic state: "+state+"  duration: "+(micStartedAt==0?"idle":(System.currentTimeMillis()-micStartedAt)+" ms")+"  bytes: "+micBytes+"\nVoice protocol: "+(getPreferences(0).getBoolean("incremental_voice",false)?"incremental experimental":"complete WAV")+"\nCredentials: hidden\n"+(simulation?"SIMULATION MODE ACTIVE":"Real hardware mode"));}
    private void settings(){LinearLayout root=col();scroll(root);SharedPreferences p=getSharedPreferences("settings",0);
        root.addView(text("SOFTWARE  /  VERSION "+BuildConfig.VERSION_NAME,11,CYAN,true),lp(-1,34));
        Button checkUpdates=button("CHECK FOR UPDATES",()->{});
        checkUpdates.setOnClickListener(v->beginUpdateCheck(checkUpdates,false));
        root.addView(checkUpdates,lp(190,46));
        View updateLine=new View(this);updateLine.setBackgroundColor(0xff223031);
        LinearLayout.LayoutParams ul=lp(-1,1);ul.topMargin=d(16);ul.bottomMargin=d(16);
        root.addView(updateLine,ul);
toggle(root,"Wake phrases: hey / hey robot / hey joker (microphone on; private-server transcription)",getPreferences(0).getBoolean("wake_enabled",true),v->{getPreferences(0).edit().putBoolean("wake_enabled",v).apply();if(!voiceSession)audio.stop();if(v)ui.postDelayed(this::startWakeListening,350);updateVoiceControls();});toggle(root,"Vibration feedback",getPreferences(0).getBoolean("haptics",true),v->getPreferences(0).edit().putBoolean("haptics",v).apply());calibrationControls(root);field(root,"REMOTE HOSTNAME",p.getString("server","aichat.laskify.com"),"server");field(root,"LOCAL FALLBACK",p.getString("local","192.168.1.174"),"local");choice(root,"CONNECTION MODE",new String[]{"AUTO","REMOTE","LOCAL"},"connection","AUTO");choice(root,"LANGUAGE + VOICE",new String[]{"auto","en","ar"},"language","auto");choice(root,"CAMERA FRAME RATE",new String[]{"1","3","5","10"},"fps","5");choice(root,"CAMERA RESOLUTION",new String[]{"160x120","320x240","640x480"},"resolution","320x240");choice(root,"EYE COLOR",new String[]{"EMERALD","NEON GREEN","PURPLE","CYAN","BLUE","WHITE","YELLOW","RED"},"eye_color","EMERALD");choice(root,"ANIMATION QUALITY",new String[]{"NORMAL","LOW"},"animation","NORMAL");toggle(root,"Automatic blinking",getPreferences(0).getBoolean("auto_blink",true),v->{if(robotEyes!=null)robotEyes.setAutoBlink(v);getPreferences(0).edit().putBoolean("auto_blink",v).apply();});toggle(root,"Idle animation",getPreferences(0).getBoolean("idle_animation",true),v->{if(robotEyes!=null)robotEyes.setIdle(v);getPreferences(0).edit().putBoolean("idle_animation",v).apply();});toggle(root,"Automatic sleep",getPreferences(0).getBoolean("auto_sleep",true),v->getPreferences(0).edit().putBoolean("auto_sleep",v).apply());toggle(root,"Simulation mode",simulation,v->{simulation=v;getPreferences(0).edit().putBoolean("simulation",v).apply();if(v)simulateFrame();else{cameraState="OFFLINE";huskyState="OFFLINE";btState=hardwareLink.ready()?"AUTHENTICATED":"DISCONNECTED";}buildSidebar();});toggle(root,"Automatic face mode",getPreferences(0).getBoolean("face_auto",true),v->getPreferences(0).edit().putBoolean("face_auto",v).apply());TextView note=text("Credentials are provisioned during build and hidden here. Camera analysis remains controlled by the server.",12,MUTED,false);root.addView(note,lp(-1,48));
        root.addView(text("Supported conversation languages: English, Spanish, Arabic and German. Pocket Alba is currently verified for English; other-language voice engines remain explicit fallback/benchmark paths.",12,MUTED,false),lp(-1,54));
        root.addView(button("RECONNECT",()->{net.stop();net=new NetClient(this,this);net.start();}),lp(160,46));}
    private void beginUpdateCheck(Button button,boolean automatic){
        if(button!=null){button.setEnabled(false);button.setText("CHECKING...");}
        new UpdateManager(this,net).check(new UpdateManager.Listener(){
            @Override public void onProgress(int percentage){if(button!=null)button.setText("DOWNLOADING "+percentage+"%");}
            @Override public void onResult(boolean downloaded,int installed,int latest,String error){
                if(isFinishing()||isDestroyed())return;
                if(button!=null){button.setEnabled(true);button.setText("CHECK FOR UPDATES");}
                if(downloaded){showInstallDialog();return;}
                if(automatic)return;
                new AlertDialog.Builder(MainActivity.this).setTitle("Updates")
                    .setMessage("Manifest version downgrade".equals(error)?"This preview is newer than the current production release.":error!=null?error:"Up to date (version code "+installed+").")
                    .setPositiveButton("OK",null).show();
            }
        });
    }
    private void showInstallDialog(){
        new AlertDialog.Builder(this).setTitle("Update ready")
            .setMessage("A verified update is ready. Android will ask you to confirm installation.")
            .setPositiveButton("Install Update",(dialog,which)->UpdateInstaller.launch(this,error->
                new AlertDialog.Builder(this).setTitle("Installation unavailable").setMessage(error).setPositiveButton("OK",null).show()))
            .setNegativeButton("Later",null).show();
    }
    private void choice(LinearLayout root,String heading,String[] values,String key,String fallback){SharedPreferences p=getSharedPreferences("settings",0);root.addView(text(heading,11,CYAN,true),lp(-1,25));Spinner spinner=new Spinner(this);ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values);spinner.setAdapter(adapter);String saved=p.getString(key,fallback);int index=java.util.Arrays.asList(values).indexOf(saved);spinner.setSelection(Math.max(0,index));spinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(android.widget.AdapterView<?> a){}public void onItemSelected(android.widget.AdapterView<?> a,View v,int pos,long id){p.edit().putString(key,values[pos]).apply();if("eye_color".equals(key)){if(robotEyes!=null)robotEyes.setColor(resolveEyeColor(values[pos]));tintGlassControls(robotLayer);}}});root.addView(spinner,lp(170,38));}
    private int resolveEyeColor(String value){if("NEON GREEN".equals(value))return 0xff39ff88;if("PURPLE".equals(value))return 0xff8b5cf6;if("CYAN".equals(value))return 0xff00e5ff;if("BLUE".equals(value))return 0xff3b82f6;if("WHITE".equals(value))return Color.WHITE;if("YELLOW".equals(value))return 0xffffd54f;if("RED".equals(value))return 0xffef4444;return 0xff00c853;}
    private interface Toggle{void set(boolean v);}private void toggle(LinearLayout root,String label,boolean checked,Toggle t){Switch s=new Switch(this);s.setText(label);s.setTextColor(TEXT);s.setChecked(checked);s.setOnCheckedChangeListener((b,v)->t.set(v));root.addView(s,lp(-1,45));}
    private void field(LinearLayout root,String label,String value,String key){root.addView(text(label,11,CYAN,true),lp(-1,27));EditText e=new EditText(this);e.setText(value);e.setSingleLine(true);e.setTextColor(TEXT);e.setTextSize(14);e.setOnFocusChangeListener((v,focus)->{if(!focus)getSharedPreferences("settings",0).edit().putString(key,e.getText().toString().trim()).apply();});root.addView(e,lp(-1,45));}
    private void setState(String value){
        if(presenceSleeping)value="SLEEP";state=value;
        if(badge!=null)badge.setText(state+"  /  "+mode);
        if(robotStatus!=null)robotStatus.setText(state+"  /  "+mode);
        if(face!=null)face.expression(faceExpression()); if(robotEyes!=null){robotEyes.conversation(faceExpression());robotEyes.setThinking("THINKING".equals(value)||"TRANSCRIBING".equals(value));}
        if(sidebar!=null&&controlLayer.getVisibility()==View.VISIBLE)buildSidebar();
        refreshDiagnostics();
    }
    @Override public void onState(String s,String m){mode=m;if("RECONNECTING".equals(s)&&voiceSession)endVoiceSession();setState(s);}
    @Override public void onJson(JSONObject j){String type=j.optString("type");if("result".equals(type)&&"transcribe".equals(j.optString("kind"))&&j.optString("id").equals(voiceCommandRequest)){ui.removeCallbacks(voiceCommandTimeout);voiceCommandRequest=null;Object value=j.opt("text");String heard=value instanceof JSONObject?((JSONObject)value).optString("text"):value==null?"":String.valueOf(value);handleVoiceCommandTranscript(heard.trim());return;}if("error".equals(type)&&j.optString("id").equals(voiceCommandRequest)){ui.removeCallbacks(voiceCommandTimeout);voiceCommandRequest=null;if(autonomyStatus!=null)autonomyStatus.setText("Voice transcription failed · retrying");if(physicalActuatorsEnabled&&operatingMode==RobotOperatingMode.VOICE)ui.postDelayed(this::listenForVoiceCommand,400);return;}if("audio.segment".equals(type)){if(j.optString("id").equals(lastRequest)){nextAudioSegment=true;nextAudioFinal=j.optBoolean("final");}return;}if("session".equals(type)){setState("READY");ui.postDelayed(this::startWakeListening,500);net.send("stats",null);if(!startupUpdateChecked){startupUpdateChecked=true;beginUpdateCheck(null,true);}}else if("result".equals(type)){lastLatency=j.optLong("latency_ms");String kind=j.optString("kind");if("transcribe".equals(kind)&&j.optString("id").equals(wakeRequest)){wakeRequest=null;lastSpeechActivity=android.os.SystemClock.elapsedRealtime();Object value=j.opt("text");String heard=value instanceof JSONObject?((JSONObject)value).optString("text"):String.valueOf(value);android.util.Log.i("LivingSchoolOS","wake-transcript id="+j.optString("id")+" chars="+heard.length());if(VoiceCommands.wake(heard)){haptic();String question=VoiceCommands.afterWake(heard);if(!question.isEmpty()){acceptWakeQuestion(question);}else{activateVoiceSession();}}else ui.postDelayed(this::startWakeListening,250);return;}if("chat".equals(kind)){if(j.optString("id").equals(aiObservationRequest)){String observation=j.optString("answer");aiObservationRequest=null;if(autonomyStatus!=null&&!observation.isEmpty())autonomyStatus.setText(autonomyStatus.getText()+"\nAI: "+observation);return;}if(!j.optString("id").equals(lastRequest))return;applyServerExpression(j);lastAnswer=j.optString("answer");if(subtitle!=null){subtitle.setText(lastAnswer);subtitle.setVisibility(View.VISIBLE);}addConversation("AI",lastAnswer);setState("READY");if(face!=null){face.expression("HAPPY");ui.postDelayed(()->{if(face!=null)face.expression(faceExpression());},1800);}if(voiceSession){boolean expectAudio=j.optBoolean("audio_stream",false)||j.optInt("audio_bytes",0)>0;ui.removeCallbacks(chatFollowUpFallback);ui.postDelayed(chatFollowUpFallback,expectAudio?9000L:1800L);}}else if("voice".equals(kind)){if(!voiceSession||!j.optString("id").equals(lastRequest))return;lastTranscript=j.optString("text");applyServerExpression(j);applyLocalExpression(lastTranscript);lastAnswer=j.optString("answer");String lang=j.optString("language","auto");double confidence=j.optDouble("confidence",0);if(subtitle!=null){subtitle.setText(lastAnswer);subtitle.setVisibility(View.VISIBLE);}addConversation("YOU • "+lang+" "+String.format(java.util.Locale.US,"%.0f%%",confidence*100),lastTranscript);addConversation("AI • "+lang,lastAnswer);setState("SPEAKING");}else if("stats".equals(kind)){serverStats=j;if("OVERVIEW".equals(page))show("OVERVIEW");refreshDiagnostics();}else if("vision".equals(kind)){if(visionStatus!=null)visionStatus.setText("Objects: "+j.optJSONArray("objects")+"\nDetection: "+lastLatency+" ms");setState("READY");}}else if("error".equals(type)){if(j.optString("id").equals(wakeRequest)){wakeRequest=null;ui.postDelayed(this::startWakeListening,2000);return;}if(j.has("id")&&!j.optString("id").equals(lastRequest))return;addConversation("SYSTEM","Request unavailable: "+j.optString("code"));audio.stopPlayback();setState("READY");if(voiceSession)ui.postDelayed(this::followUp,500);if(face!=null){face.expression("CONFUSED");ui.postDelayed(()->{if(face!=null)face.expression(faceExpression());},1800);}}else if("husky".equals(type)){huskyState="ACTIVE";events.add(0,"HuskyLens • "+j.optJSONObject("data"));}}
    @Override public void onAudio(String id,byte[] wav){if(!id.equals(lastRequest))return;ui.removeCallbacks(voiceTimeout);ui.removeCallbacks(chatFollowUpFallback);setState("SPEAKING");if(robotEyes!=null)robotEyes.conversation("SPEAKING");if(streamedAudioForRequest||nextAudioSegment){streamedAudioForRequest=true;audio.enqueue(wav,nextAudioFinal);nextAudioSegment=false;}else audio.play(wav);}
    @Override public void onCamera(byte[] jpeg){if(simulation)return;latestFrame=jpeg;cameraState="LIVE";if(preview!=null)updatePreview(jpeg);}
    @Override public void audioChunk(byte[] pcm,boolean first){micBytes+=pcm.length;if(voiceSession&&streamId!=null){if(first)setState("TRANSCRIBING");net.streamChunk(streamId,pcm);}refreshDiagnostics();}
    @Override public void recorded(byte[] wav){noteSpeechActivity();if(operatingMode==RobotOperatingMode.VOICE&&physicalActuatorsEnabled&&voiceCommandCapturing){voiceCommandCapturing=false;micBytes=wav.length;voiceCommandRequest=net.sendBinary("transcribe",wav,getSharedPreferences("settings",0).getString("language","auto"));if(voiceCommandRequest==null){if(autonomyStatus!=null)autonomyStatus.setText("Transcription server unavailable · retrying");ui.postDelayed(this::listenForVoiceCommand,500);}else{if(autonomyStatus!=null)autonomyStatus.setText("Transcribing command…");ui.removeCallbacks(voiceCommandTimeout);ui.postDelayed(voiceCommandTimeout,8000);}return;}if(!voiceSession){if(wakeEnabled()&&net.isConnected()){wakeRequest=net.sendBinary("transcribe",wav);if(wakeRequest!=null){final String pendingWake=wakeRequest;ui.postDelayed(()->{if(pendingWake.equals(wakeRequest)){net.cancel(wakeRequest);wakeRequest=null;startWakeListening();}},15000);}}return;}ui.removeCallbacks(voiceTimeout);micBytes=wav.length;streamedAudioForRequest=false;nextAudioSegment=false;if(streamId!=null){lastRequest=streamId;net.endStream(streamId);streamId=null;setState("TRANSCRIBING");return;}setState("TRANSCRIBING");lastRequest=net.sendBinary("voice",wav,getSharedPreferences("settings",0).getString("language","auto"));if(lastRequest==null){addConversation("SYSTEM","Server offline");endVoiceSession();}refreshDiagnostics();}
    @Override public void speechDetected(){noteSpeechActivity();if(!voiceSession)return;ui.removeCallbacks(voiceTimeout);ui.postDelayed(voiceTimeout,10000);}
    @Override public void interrupted(){if(!voiceSession)return;stopSpeaking();lastRequest=null;setState("LISTENING");}
    @Override public void amplitude(float v){if(!voiceSession&&!audio.isPlaying())return;if(face!=null)face.amplitude(v);if(robotEyes!=null)robotEyes.speechAmplitude(v);}
    @Override public void playbackFinished(){ui.removeCallbacks(chatFollowUpFallback);if(robotEyes!=null)robotEyes.speechAmplitude(0);if(voiceSession)followUp();else{setState("READY");ui.postDelayed(this::startWakeListening,300);}}
    @Override public void finished(){if(operatingMode==RobotOperatingMode.VOICE&&physicalActuatorsEnabled){voiceCommandCapturing=false;if(autonomyStatus!=null)autonomyStatus.setText("No speech heard · listening again");ui.postDelayed(this::listenForVoiceCommand,300);}else if(voiceSession)endVoiceSession();else ui.postDelayed(this::startWakeListening,250);}
    @Override public void error(String message){if(operatingMode==RobotOperatingMode.VOICE&&physicalActuatorsEnabled){voiceCommandCapturing=false;if(autonomyStatus!=null)autonomyStatus.setText("Microphone error: "+message);ui.postDelayed(this::listenForVoiceCommand,1000);return;}addConversation("SYSTEM",message);endVoiceSession();}
    @Override public void state(String value){btState=value;if(hardwareStatus!=null)hardwareStatus.setText("ESP32: "+value);refreshDiagnostics();}
    @Override public void ack(JSONObject data){events.add(0,"ESP32 ACK • "+data.optString("action")+" • "+data.optBoolean("ok"));if(hardwareStatus!=null)hardwareStatus.setText("ESP32 ACK • "+data.optString("action")+"\nResult: "+(data.optBoolean("ok")?"confirmed":"rejected"));}
    @Override public void telemetry(JSONObject data){if(hardwareStatus!=null)hardwareStatus.setText("ESP32: AUTHENTICATED\n"+data.toString());if(data.has("husky"))huskyState="ACTIVE";}
}
