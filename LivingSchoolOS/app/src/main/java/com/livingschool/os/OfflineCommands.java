package com.livingschool.os;

import android.content.Context;
import android.media.*;
import android.os.*;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.StorageService;
import java.util.concurrent.*;

final class OfflineCommands {
    interface Listener { void ready(); void result(String phrase); void failed(String why); }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private volatile int epoch;
    private Model model;
    private boolean loading,closed;
    private Listener pending;

    void listen(Context context,Listener listener){
        if(closed)return;
        int id=++epoch;
        if(model!=null){worker.execute(()->capture(id,listener));return;}
        pending=listener;
        if(loading)return;
        loading=true;
        StorageService.unpack(context.getApplicationContext(),"vosk-model-small-en-us-0.15","commands",m->{
            loading=false;
            if(closed){m.close();return;}
            model=m;
            Listener next=pending;pending=null;
            if(next!=null)listen(context,next);
        },e->{
            loading=false;
            Listener next=pending;pending=null;
            if(next!=null)next.failed("Could not load offline speech model");
        });
    }

    private void capture(int id,Listener l){
        if(epoch!=id)return;
        AudioRecord mic=null;
        String phrase="",problem=null;
        try(Recognizer decoder=new Recognizer(model,16000f)){
            int mono=AudioFormat.CHANNEL_IN_MONO,pcm=AudioFormat.ENCODING_PCM_16BIT;
            mic=new AudioRecord(MediaRecorder.AudioSource.MIC,16000,mono,pcm,
                Math.max(16000,AudioRecord.getMinBufferSize(16000,mono,pcm)));
            if(epoch!=id)return;
            mic.startRecording();
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException();
            main.post(()->{if(epoch==id)l.ready();});
            short[] samples=new short[1600];
            long until=SystemClock.elapsedRealtime()+10000;
            while(epoch==id&&SystemClock.elapsedRealtime()<until){
                int n=mic.read(samples,0,samples.length);
                if(n<=0)throw new IllegalStateException();
                if(decoder.acceptWaveForm(samples,n)){
                    phrase=new JSONObject(decoder.getResult()).optString("text").trim();
                    if(!phrase.isEmpty())break;
                }
            }
            if(epoch==id&&phrase.isEmpty())phrase=new JSONObject(decoder.getFinalResult()).optString("text").trim();
        }catch(Exception|LinkageError e){problem="Offline microphone error - "+e.getClass().getSimpleName();}
        finally{if(mic!=null)mic.release();}
        String text=phrase,error=problem;
        main.post(()->{
            if(epoch!=id)return;
            if(error!=null)l.failed(error);else l.result(text);
        });
    }
    void cancel(){epoch++;pending=null;}
    void close(){cancel();closed=true;worker.execute(()->{if(model!=null)model.close();});worker.shutdown();}
}
