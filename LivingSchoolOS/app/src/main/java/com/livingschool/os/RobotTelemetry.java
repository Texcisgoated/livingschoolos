package com.livingschool.os;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses the Arduino's four directional sonar readings as one timestamped sample. */
public final class RobotTelemetry {
    private static final Pattern RANGES = Pattern.compile(
        "Front:\\s*(NO\\s+ECHO|[0-9]+(?:\\.[0-9]+)?)\\s*(?:cm)?\\s*\\|\\s*Back:\\s*(NO\\s+ECHO|[0-9]+(?:\\.[0-9]+)?)\\s*(?:cm)?\\s*\\|\\s*Left:\\s*(NO\\s+ECHO|[0-9]+(?:\\.[0-9]+)?)\\s*(?:cm)?\\s*\\|\\s*Right:\\s*(NO\\s+ECHO|[0-9]+(?:\\.[0-9]+)?)\\s*(?:cm)?\\s*$",
        Pattern.CASE_INSENSITIVE);
    public static final float NO_ECHO_CLEAR_CM = 275f;

    public static final class Sample {
        public final float frontCm, rearCm, leftCm, rightCm;
        public final boolean frontEcho, rearEcho, leftEcho, rightEcho;
        public final long receivedAtMs;
        private Sample(float f, float b, float l, float r, boolean fe, boolean be, boolean le, boolean re, long at) {
            frontCm=f; rearCm=b; leftCm=l; rightCm=r; frontEcho=fe; rearEcho=be; leftEcho=le; rightEcho=re; receivedAtMs=at;
        }
        public long ageMs(long now) { return Math.max(0, now-receivedAtMs); }
        public boolean fresh(long now) { return ageMs(now) <= 1800; }
        public String summary(long now) { return String.format(Locale.US,"F %.0f%s  B %.0f%s  L %.0f%s  R %.0f%s cm  age %d ms",frontCm,frontEcho?"":"*",rearCm,rearEcho?"":"*",leftCm,leftEcho?"":"*",rightCm,rightEcho?"":"*",ageMs(now)); }
    }
    private volatile Sample latest;
    public void accept(String line,long receivedAtMs) {
        if(line==null)return;
        Matcher m=RANGES.matcher(line.trim());
        if(!m.find())return;
        latest=new Sample(value(m.group(1)),value(m.group(2)),value(m.group(3)),value(m.group(4)),echo(m.group(1)),echo(m.group(2)),echo(m.group(3)),echo(m.group(4)),receivedAtMs);
    }
    public void clear(){latest=null;}
    public Sample latest(){return latest;}
    private static boolean echo(String s){return Character.isDigit(s.charAt(0));}
    private static float value(String s){return echo(s)?Float.parseFloat(s):NO_ECHO_CLEAR_CM;}
}
