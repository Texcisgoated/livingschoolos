package com.livingschool.os;
final class VoicePhrase {
    static String parse(String phrase){
        if(phrase==null)return "";
        String p=phrase.toLowerCase(java.util.Locale.US).replaceAll("[^a-z0-9 ]"," ").trim().replaceAll("\\s+"," ");
        p=p.replaceFirst("^(please |could you |can you )+","");
        if(p.contains("emergency stop")||p.equals("stop")||p.contains("stop the robot")||p.startsWith("stop "))return "stop";
        if(p.contains("360")||p.contains("three sixty")||p.contains("three hundred sixty")||p.contains("three hundred and sixty"))return "360";
        if(p.contains("around")||p.contains("turn back"))return "around";
        if(p.contains("left"))return "left";
        if(p.contains("right"))return "right";
        if(p.contains("forward"))return "forward";
        if(p.contains("backward")||p.contains("backwards")||p.equals("back")||p.startsWith("back ")||p.contains("move back")||p.contains("go back"))return "back";
        return "";
    }
}
