package com.livingschool.os;

import java.util.Locale;

/** Local, discard-after-check wake and expression matching for four supported languages. */
public final class VoiceCommands {
    private VoiceCommands() {}
    public static boolean wake(String raw){
        if(raw==null)return false;
        String t=raw.toLowerCase(Locale.ROOT).trim();
        return t.matches("(?s).*(\\b(hey|hello|hi)\\b)(?:\\s+(joker|robot))?.*")
            || t.matches("(?s).*(\\b(hola|oye)\\b)(?:\\s+(joker|robot))?.*")
            || t.matches("(?s).*(\\b(hallo|hey)\\b)(?:\\s+(joker|roboter))?.*")
            || t.matches("(?s).*(\\b(\\u064a\\s*\\u0627\\u0644\\u062c\\u0648\\u0643\\u0631|\\u064a\\s*\\u0631\\u0648\\u0628\\u0648\\u062a|\\u0647\\u0644\\u0627|\\u0645\\u0631\\u062d\\u0628\\u0627|\\u0627\\u0644\\u0633\\u0644\\u0627\\u0645\\s+\\u0639\\u0644\\u064a\\u0643\\u0645)\\b).*");
    }
    public static String afterWake(String raw){
        if(raw==null)return "";
        return raw.replaceFirst("(?is)^.*?(?:\\b(?:hey|hello|hi|hola|oye|hallo)\\b\\s*(?:joker|robot|roboter)?|\\u064a\\s*\\u0627\\u0644\\u062c\\u0648\\u0643\\u0631|\\u064a\\s*\\u0631\\u0648\\u0628\\u0648\\u062a|\\u0647\\u0644\\u0627|\\u0645\\u0631\\u062d\\u0628\\u0627|\\u0627\\u0644\\u0633\\u0644\\u0627\\u0645\\s+\\u0639\\u0644\\u064a\\u0643\\u0645)[\\s,!:.?-]*","").trim();
    }
    public static String expression(String raw){String t=raw==null?"":raw.toLowerCase(Locale.ROOT);if(t.matches("(?s).*\\b(laugh|laughing)\\b.*")||t.contains("\\u0627\\u0636\\u062d\\u0643"))return "LAUGH";if(t.matches("(?s).*\\b(smirk)\\b.*"))return "SMIRK";if(t.matches("(?s).*\\b(smile|happy)\\b.*")||t.contains("\\u0627\\u0628\\u062a\\u0633\\u0645"))return "HAPPY";if(t.matches("(?s).*\\bwink\\b.*")||t.contains("\\u0627\\u063a\\u0645\\u0632"))return "WINK LEFT";if(t.contains("confused"))return "CONFUSED";if(t.contains("surprised"))return "SURPRISED";if(t.contains("curious"))return "CURIOUS";if(t.contains("angry"))return "ANGRY";if(t.contains("tired"))return "TIRED";return null;}
}
