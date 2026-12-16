package com.livingschool.os;
final class VoicePhrase {
    static String parse(String phrase){
        if(phrase==null)return "";
        String p=phrase.toLowerCase(java.util.Locale.US).replaceAll("[^a-z0-9 ]"," ").trim().replaceAll("\\s+"," ");
        p=p.replaceFirst("^(please |could you |can you )+","");
        if(p.equals("stop")||p.equals("stop robot")||p.equals("emergency stop"))return "stop";
        if(p.equals("move forward")||p.equals("go forward")||p.equals("forward"))return "forward";
        if(p.equals("move backwards")||p.equals("move back")||p.equals("move backward")||p.equals("go back")||p.equals("go backward")||p.equals("backward"))return "back";
        if(p.equals("turn right")||p.equals("turn to the right")||p.equals("right"))return "right";
        if(p.equals("turn left")||p.equals("turn to the left")||p.equals("left"))return "left";
        if(p.equals("turnaround")||p.equals("turn around")||p.equals("turn back around"))return "around";
        if(p.equals("turn 360")||p.equals("turn 360 degrees")||p.equals("turn three sixty")||p.equals("turn three hundred sixty")||p.equals("turn three hundred and sixty"))return "360";
        return "";
    }
}
