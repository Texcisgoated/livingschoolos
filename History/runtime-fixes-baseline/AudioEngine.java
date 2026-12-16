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
    public interface Listener {void recorded(byte[] wav);void audioChunk(byte[] pcm, boolean first);void amplitude(float value);void finished();void error(String message);}
    private final Listener listener;
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean recording;
    private AudioRecord recorder; private AcousticEchoCanceler echoCanceler; private NoiseSuppressor noiseSuppressor; private volatile boolean playing; private volatile AudioTrack playbackTrack;
    public AudioEngine(Listener l){listener=l;}
    public void start(){if(recording)return;recording=true;new Thread(()->{try{int size=Math.max(2048,AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT));recorder=new AudioRecord(MediaRecorder.AudioSource.MIC,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,size);if(recorder.getState()!=AudioRecord.STATE_INITIALIZED)throw new Exception("Microphone unavailable");ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];recorder.startRecording();long start=System.currentTimeMillis(),lastVoice=start;boolean heard=false,first=true;while(recording&&System.currentTimeMillis()-start<20000){int n=recorder.read(buf,0,buf.length);if(n<=0)continue;long sum=0;for(int i=0;i+1<n;i+=2)sum+=Math.abs((short)((buf[i]&255)|(buf[i+1]<<8)));float level=Math.min(1f,sum/(float)Math.max(1,n/2)/10000f);main.post(()->listener.amplitude(level));if(level>.018f){heard=true;lastVoice=System.currentTimeMillis();}if(heard){out.write(buf,0,n);byte[] chunk=new byte[n];System.arraycopy(buf,0,chunk,0,n);boolean f=first;first=false;main.post(()->listener.audioChunk(chunk,f));}if(heard&&System.currentTimeMillis()-lastVoice>700&&out.size()>6400)break;if(!heard&&System.currentTimeMillis()-start>10000)break;}recording=false;recorder.stop();recorder.release();recorder=null;main.post(()->listener.amplitude(0));if(out.size()>6400){byte[] wav=wav(out.toByteArray());main.post(()->listener.recorded(wav));}else main.post(()->listener.finished());}catch(Exception e){recording=false;if(recorder!=null){try{recorder.release();}catch(Exception ignored){}recorder=null;}main.post(()->listener.error(e.getMessage()));}},"mic").start();}
    public void stop(){recording=false;stopPlayback();AudioRecord r=recorder;if(r!=null)try{r.stop();}catch(Exception ignored){}}
    public void stopPlayback(){playing=false;AudioTrack t=playbackTrack;if(t!=null)try{t.pause();t.flush();t.stop();}catch(Exception ignored){}}
    public boolean isPlaying(){return playing;}
    public boolean isRecording(){return recording;}
    private static void put(byte[] a,int p,int v,int n){for(int i=0;i<n;i++)a[p+i]=(byte)(v>>(8*i));}
    private static byte[] wav(byte[] pcm){byte[] out=new byte[44+pcm.length];byte[] riff="RIFF".getBytes(),wave="WAVEfmt ".getBytes(),data="data".getBytes();System.arraycopy(riff,0,out,0,4);put(out,4,36+pcm.length,4);System.arraycopy(wave,0,out,8,8);put(out,16,16,4);put(out,20,1,2);put(out,22,1,2);put(out,24,16000,4);put(out,28,32000,4);put(out,32,2,2);put(out,34,16,2);System.arraycopy(data,0,out,36,4);put(out,40,pcm.length,4);System.arraycopy(pcm,0,out,44,pcm.length);return out;}
    public void play(byte[] wav){
        playing=true; new Thread(()->{
            AudioTrack track=null;
            try{
                if(wav.length<44||wav[0]!='R'||wav[1]!='I')throw new Exception("Invalid audio");
                int rate=(wav[24]&255)|((wav[25]&255)<<8)|((wav[26]&255)<<16)|((wav[27]&255)<<24);
                int min=Math.max(4096,AudioTrack.getMinBufferSize(rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT));
                track=new AudioTrack(AudioManager.STREAM_MUSIC,rate,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT,min,AudioTrack.MODE_STREAM);playbackTrack=track;
                track.play();
                int total=(wav.length-44)/2, next=44;
                while(playing&&track.getPlaybackHeadPosition()<total){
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
                    main.post(()->listener.amplitude(amplitude));
                    Thread.sleep(33);
                }
                playing=false;track.stop();track.release();track=null;playbackTrack=null;
                main.post(()->{listener.amplitude(0);listener.finished();});
            }catch(Exception e){
                playing=false;if(track!=null)try{track.release();}catch(Exception ignored){}playbackTrack=null;
                main.post(()->listener.error(e.getMessage()));
            }
        },"speaker").start();
    }
}
