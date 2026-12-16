package com.livingschool.os;
/** Monotonic interaction deadlines shared by runtime and host regression checks. */
public final class InteractionPolicy {
    public static final long TIMEOUT_MS=10000, SEARCH_DELAY_MS=2000, DETECTION_FRESH_MS=1500;
    public static boolean freshAbsence(long now,long absentSince,long lastDetection){return absentSince>0&&lastDetection>0&&now>=lastDetection&&now-lastDetection<=DETECTION_FRESH_MS;}
    public static boolean shouldSearch(long now,long absentSince,long lastDetection,long lastSpeech){return freshAbsence(now,absentSince,lastDetection)&&now-Math.max(absentSince,lastSpeech)>=SEARCH_DELAY_MS;}
    public static boolean shouldSleep(long now,long absentSince,long lastDetection){return shouldSleep(now,absentSince,lastDetection,0,false);}
    /** Sleep is based on a continuous confirmed absence interval.  The last face
     * timestamp must not remain "fresh" after the face has disappeared. */
    public static boolean shouldSleep(long now,long absentSince,long lastDetection,long lastSpeech,boolean transcribing){
        return !transcribing && absentSince>0 && now>=absentSince
            && now-Math.max(absentSince,lastSpeech)>=TIMEOUT_MS;
    }
    public static float[] displayGaze(float x,float y,int sensor,int display){
        int angle=(sensor+display)%360;float dx=x,dy=y;
        if(angle==90){dx=-y;dy=x;}else if(angle==180){dx=-x;dy=-y;}else if(angle==270){dx=y;dy=-x;}
        return new float[]{-dx,dy};
    }
}
