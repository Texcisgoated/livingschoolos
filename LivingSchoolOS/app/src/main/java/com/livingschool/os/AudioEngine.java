package com.livingschool.os;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;

public class AudioEngine {
    public interface Listener {void recorded(byte[] wav);void audioChunk(byte[] pcm, boolean first);void amplitude(float value);void finished();void error(String message); default void speechDetected() {} default void interrupted() {} default void playbackFinished(){finished();}}
    private final Listener listener; private final AudioManager manager; private volatile long captureEpoch;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final java.util.ArrayDeque<byte[]> speechQueue=new java.util.ArrayDeque<>();private volatile boolean streamingSpeech,streamComplete;private boolean clipActive;
    private volatile boolean wakeMode; private volatile boolean finishRequested; private volatile boolean recording; private volatile long playbackEpoch;
    private volatile AudioRecord recorder; private volatile boolean playing; private volatile AudioTrack playbackTrack;
    public AudioEngine(android.content.Context context,Listener l){listener=l;manager=(AudioManager)context.getSystemService(android.content.Context.AUDIO_SERVICE);}
    public void start(){start(false);}
    public void setWakeMode(boolean value){wakeMode=value;}
    public synchronized void start(boolean wakeCapture){
        wakeMode=wakeCapture;if(recording)return;final long generation=++captureEpoch;finishRequested=false;recording=true;
        new Thread(()->{
            byte[] result=null;boolean notifyFinished=false;String failure=null;int previousMode=manager.getMode();boolean previousSpeaker=manager.isSpeakerphoneOn();
            AudioRecord capture=null; AcousticEchoCanceler aec=null;NoiseSuppressor ns=null;
            try{
                manager.setMode(AudioManager.MODE_IN_COMMUNICATION);manager.setSpeakerphoneOn(true);
                int size=Math.max(2048,AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT));
                capture=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,size);recorder=capture;
                if(capture.getState()!=AudioRecord.STATE_INITIALIZED)throw new Exception("Microphone unavailable");
                if(AcousticEchoCanceler.isAvailable()){aec=AcousticEchoCanceler.create(capture.getAudioSessionId());if(aec!=null)aec.setEnabled(true);}
                if(NoiseSuppressor.isAvailable()){ns=NoiseSuppressor.create(capture.getAudioSessionId());if(ns!=null)ns.setEnabled(true);}
                final boolean echoReady=aec!=null&&aec.getEnabled();
                android.util.Log.i("LivingSchoolOS","Capture AEC enabled="+echoReady);
                ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[640];byte[] pre=new byte[640*10];int preCount=0;
                capture.startRecording();long start=android.os.SystemClock.elapsedRealtime(),lastVoice=start,candidate=0;boolean heard=false,first=true;float noise=.003f;
                while(recording){
                    int n=capture.read(buf,0,buf.length);if(n<0){if(recording)throw new Exception("Microphone read failed: "+n);break;}if(n==0)continue;
                    long now=android.os.SystemClock.elapsedRealtime(),sum=0;int crossings=0;short previous=0;
                    for(int i=0;i+1<n;i+=2){short sample=(short)((buf[i]&255)|(buf[i+1]<<8));sum+=Math.abs(sample);if(i>0&&(sample>0)!=(previous>0))crossings++;previous=sample;}
                    float level=sum/(float)Math.max(1,n/2)/10000f;
                    boolean playback=playing;
                    // During playback, require enabled echo rejection and sustained speech-like energy.
                    float threshold=Math.max(playback?.035f:.018f,noise*(playback?4f:3f));
                    boolean voiced=level>threshold&&crossings>2&&crossings<n/3;
                    if(!voiced)noise=noise*.98f+Math.min(level,.025f)*.02f;
                    if(voiced){if(candidate==0)candidate=now;}else candidate=0;
                    boolean confirmed=voiced&&(!playback||echoReady&&now-candidate>=160);
                    if(confirmed){
                        if(playback){stopPlayback();main.post(()->{if(generation==captureEpoch)listener.interrupted();});}
                        if(!heard){out.write(pre,0,preCount);heard=true;}
                        lastVoice=now;main.post(()->{if(generation==captureEpoch)listener.speechDetected();});
                    }
                    if(!heard){if(preCount+n>pre.length){int drop=preCount+n-pre.length;System.arraycopy(pre,drop,pre,0,preCount-drop);preCount-=drop;}System.arraycopy(buf,0,pre,preCount,n);preCount+=n;}
                    if(heard){out.write(buf,0,n);byte[] chunk=java.util.Arrays.copyOf(buf,n);boolean f=first;first=false;main.post(()->{if(generation==captureEpoch)listener.audioChunk(chunk,f);});}
                    if(!playback){float v=Math.min(1,level);main.post(()->{if(generation==captureEpoch)listener.amplitude(v);});}
                    if(heard&&now-lastVoice>(wakeMode?400:700)&&out.size()>6400)break;
                    if(playing)start=now;
                    if(!heard&&!playing&&now-start>=10000)break;
                    if(out.size()>640000)break;
                }
                boolean deliver=recording||finishRequested; // Explicit stop discards captured and queued audio.
                if(deliver&&out.size()>6400)result=wav(out.toByteArray());else if(deliver)notifyFinished=true;
            }catch(Exception e){if(recording)failure=e.getMessage();}
            finally{
                if(aec!=null)aec.release();if(ns!=null)ns.release();
                if(capture!=null){try{capture.stop();}catch(Exception ignored){}capture.release();}
                recorder=null;recording=false;manager.setSpeakerphoneOn(previousSpeaker);manager.setMode(previousMode);
            }
            final byte[] delivered=result;final boolean done=notifyFinished;final String error=failure;
            main.post(()->{if(generation!=captureEpoch)return;if(error!=null)listener.error(error);else if(delivered!=null)listener.recorded(delivered);else if(done)listener.finished();});
        },"mic").start();
    }
    public void finishRecording(){finishRequested=true;recording=false;}
    public void stop(){captureEpoch++;finishRequested=false;recording=false;stopPlayback();AudioRecord r=recorder;if(r!=null)try{r.stop();}catch(Exception ignored){}}
    public synchronized void stopPlayback(){speechQueue.clear();clipActive=false;streamingSpeech=false;streamComplete=false;playbackEpoch++;playing=false;AudioTrack t=playbackTrack;if(t!=null)try{t.pause();t.flush();t.stop();}catch(Exception ignored){}}
    public boolean isPlaying(){return playing||streamingSpeech;}
    public synchronized void enqueue(byte[] wav,boolean last){streamingSpeech=true;streamComplete=streamComplete||last;if(clipActive)speechQueue.add(wav);else{clipActive=true;play(wav);}}
    private synchronized void advancePlayback(){if(!speechQueue.isEmpty()){play(speechQueue.remove());return;}clipActive=false;if(!streamingSpeech||streamComplete){streamingSpeech=false;streamComplete=false;listener.amplitude(0);listener.playbackFinished();}}
    public boolean isRecording(){return recording;}
    private static void put(byte[] a,int p,int v,int n){for(int i=0;i<n;i++)a[p+i]=(byte)(v>>(8*i));}
    private static byte[] wav(byte[] pcm){byte[] out=new byte[44+pcm.length];byte[] riff="RIFF".getBytes(),wave="WAVEfmt ".getBytes(),data="data".getBytes();System.arraycopy(riff,0,out,0,4);put(out,4,36+pcm.length,4);System.arraycopy(wave,0,out,8,8);put(out,16,16,4);put(out,20,1,2);put(out,22,1,2);put(out,24,16000,4);put(out,28,32000,4);put(out,32,2,2);put(out,34,16,2);System.arraycopy(data,0,out,36,4);put(out,40,pcm.length,4);System.arraycopy(pcm,0,out,44,pcm.length);return out;}
    public void play(byte[] wav){
        final long epoch=++playbackEpoch;playing=true; new Thread(()->{
            AudioTrack track=null;
            try{
                if(wav.length<44||wav[0]!='R'||wav[1]!='I')throw new Exception("Invalid audio");
                int rate=(wav[24]&255)|((wav[25]&255)<<8)|((wav[26]&255)<<16)|((wav[27]&255)<<24);
                int min=Math.max(4096,AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT));
                track=new AudioTrack(AudioManager.STREAM_VOICE_CALL,rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT,min,AudioTrack.MODE_STREAM);playbackTrack=track;
                track.play();
                int total=(wav.length-44)/2, next=44;
                while(playing&&epoch==playbackEpoch&&track.getPlaybackHeadPosition()<total){
                    int played=track.getPlaybackHeadPosition();
                    int ahead=next-44-played*2;
                    if(next<wav.length&&ahead<min*2){
                        int n=Math.min(2048,wav.length-next);
                        int written=track.write(wav,next,n);
                        if(written<0)throw new Exception("Speaker unavailable");
                        next+=written;
                    }
                    int start=44+played*2;
                    int end=Math.min(wav.length,start+Math.max(256,rate/30*2));
                    long sum=0;int count=0;
                    for(int i=start;i+1<end;i+=2){
                        short sample=(short)((wav[i]&255)|(wav[i+1]<<8));
                        sum+=Math.abs(sample);count++;
                    }
                    final float amplitude=count==0?0:Math.min(1,(sum/(float)count)/11000f);
                    main.post(()->{if(epoch==playbackEpoch)listener.amplitude(amplitude);});
                    Thread.sleep(33);
                }
                boolean completed=playing&&epoch==playbackEpoch; if(epoch==playbackEpoch)playing=false;track.stop();track.release();track=null;if(epoch==playbackEpoch)playbackTrack=null;
                if(completed)main.post(()->{if(epoch==playbackEpoch){advancePlayback();}});
            }catch(Exception e){
                boolean report=epoch==playbackEpoch;if(report)playing=false;if(track!=null)try{track.release();}catch(Exception ignored){}if(report)playbackTrack=null;
                if(report)main.post(()->{if(epoch==playbackEpoch)listener.error(e.getMessage());});
            }
        },"speaker").start();
    }
}
