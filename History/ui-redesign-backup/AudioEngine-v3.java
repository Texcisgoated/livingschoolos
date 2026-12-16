package com.livingschool.os;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;

public class AudioEngine {
    public interface Listener {void recorded(byte[] wav);void amplitude(float value);void finished();void error(String message);}
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean recording;
    private AudioRecord recorder;
    public AudioEngine(Listener l){listener=l;}
    public void start(){if(recording)return;new Thread(()->{try{int size=Math.max(2048,AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT));recorder=new AudioRecord(MediaRecorder.AudioSource.MIC,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,size);if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new Exception("Microphone unavailable");ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];recording=true;recorder.startRecording();long end=System.currentTimeMillis()+15000;while(recording&&System.currentTimeMillis()<end){int n=recorder.read(buf,0,buf.length);if(n>0)out.write(buf,0,n);}recorder.stop();recorder.release();recorder=null;recording=false;byte[] pcm=out.toByteArray();if(pcm.length<3200)throw new Exception("Recording too short");byte[] wav=wav(pcm);main.post(()->listener.recorded(wav));}catch(Exception e){recording=false;if(recorder!=null){try{recorder.release();}catch(Exception ignored){}recorder=null;}main.post(()->listener.error(e.getMessage()));}},"mic").start();}
    public void stop(){recording=false;}
    public boolean isRecording(){return recording;}
    private static void put(byte[] a,int p,int v,int n){for(int i=0;i<n;i++)a[p+i]=(byte)(v>>(8*i));}
    private static byte[] wav(byte[] pcm){byte[] out=new byte[44+pcm.length];byte[] riff="RIFF".getBytes(),wave="WAVEfmt ".getBytes(),data="data".getBytes();System.arraycopy(riff,0,out,0,4);put(out,4,36+pcm.length,4);System.arraycopy(wave,0,out,8,8);put(out,16,16,4);put(out,20,1,2);put(out,22,1,2);put(out,24,16000,4);put(out,28,32000,4);put(out,32,2,2);put(out,34,16,2);System.arraycopy(data,0,out,36,4);put(out,40,pcm.length,4);System.arraycopy(pcm,0,out,44,pcm.length);return out;}
    public void play(byte[] wav){new Thread(()->{AudioTrack track=null;try{if(wav.length<44||wav[0]!='R'||wav[1]!='I')throw new Exception("Invalid audio");int rate=(wav[24]&255)|((wav[25]&255)<<8)|((wav[26]&255)<<16)|((wav[27]&255)<<24);int min=Math.max(4096,AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT));track=new AudioTrack(AudioManager.STREAM_MUSIC,rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT,min,AudioTrack.MODE_STREAM);track.play();for(int p=44;p<wav.length;p+=2048){int n=Math.min(2048,wav.length-p);long sum=0;for(int i=0;i+1<n;i+=2){int v=(short)((wav[p+i]&255)|(wav[p+i+1]<<8));sum+=Math.abs(v);}float a=Math.min(1,(sum/(n/2f))/14000f);main.post(()->listener.amplitude(a));track.write(wav,p,n);}track.stop();track.release();track=null;main.post(()->{listener.amplitude(0);listener.finished();});}catch(Exception e){if(track!=null)try{track.release();}catch(Exception ignored){}main.post(()->listener.error(e.getMessage()));}},"speaker").start();}
}
