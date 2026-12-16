package com.livingschool.os;

/** Matches spoken English movement commands while rejecting negated phrases. */
final class VoicePhrase {
    static String parse(String phrase) {
        if (phrase == null) return "";
        String p = phrase.toLowerCase(java.util.Locale.US)
                .replace("[unk]", " ")
                .replaceAll("[^a-z0-9 ]", " ")
                .trim()
                .replaceAll("\\s+", " ");
        if (p.isEmpty()) return "";
        if (p.startsWith("do not ") || p.startsWith("don t ") || p.startsWith("dont ") || p.startsWith("never ")) {
            return "";
        }
        p = p.replaceFirst("^(please |could you |can you |hey |robot |joker )+", "");
        if (p.contains("emergency stop") || p.equals("stop") || p.contains("stop the robot")
                || p.startsWith("stop ") || p.endsWith(" stop") || p.equals("halt") || p.equals("freeze")) {
            return "stop";
        }
        if (p.contains("360") || p.contains("three sixty") || p.contains("three hundred sixty")
                || p.contains("three hundred and sixty") || p.contains("full spin")) {
            return "360";
        }
        if (p.contains("around") || p.contains("a round") || p.contains("turn back")
                || p.contains("180") || p.contains("one eighty") || p.contains("one hundred eighty")
                || p.contains("u turn")) {
            return "around";
        }
        if (p.contains("left")) return "left";
        if (p.contains("right")) return "right";
        if (p.contains("forward") || p.contains("straight") || p.contains("ahead")) return "forward";
        if (p.contains("backward") || p.contains("backwards") || p.contains("reverse")
                || p.equals("back") || p.startsWith("back ") || p.contains("move back") || p.contains("go back")) {
            return "back";
        }
        return "";
    }
}
