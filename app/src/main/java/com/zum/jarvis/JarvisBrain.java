package com.zum.jarvis;

import android.content.SharedPreferences;
import java.util.Locale;

/** Offline intent layer: understands common natural-language variations without network or API keys. */
public final class JarvisBrain {
    private JarvisBrain() {}

    public static String normalize(String input) {
        if (input == null) return "";
        String s = input.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[?!,.]+", " ").replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) return input;
        if (any(s, "how much battery", "battery level", "check battery", "check my battery",
                "how much charge", "is my phone charging", "is the phone charging", "battery percentage",
                "battery status", "check battery status", "how much battery is left", "how much battery left",
                "remaining battery", "battery remaining", "what's my battery")) return "battery";
        if (any(s, "cpu usage", "cpu load", "processor usage", "how hard is the cpu working")) return "cpu";
        if (any(s, "ram usage", "memory usage", "how much ram", "how much memory", "check memory")) return "memory";
        if (any(s, "internet status", "am i online", "are we online", "check network",
                "network status", "is internet connected", "is wi fi connected", "is wifi connected")) return "network";
        if (any(s, "take me home", "go to home screen", "return home", "go back to home")) return "home";
        if (any(s, "go to previous screen", "return to previous screen")) return "back";
        if (any(s, "show recent apps", "open recent apps", "app switcher")) return "recent";
        if (any(s, "show notifications", "open notifications")) return "notifications";
        if (any(s, "open quick settings", "show quick settings")) return "quick settings";
        if (any(s, "lock my phone", "lock the phone", "lock screen")) return "lock screen";
        if (any(s, "turn the flashlight off", "switch flashlight off", "disable flashlight", "turn off flashlight", "turn off the torch", "torch off")) return "flashlight off";
        if (any(s, "turn the flashlight on", "switch flashlight on", "enable flashlight", "turn on flashlight", "turn on the torch", "torch on")) return "flashlight on";
        if (any(s, "make it louder", "turn volume up", "increase volume", "raise the volume")) return "volume up";
        if (any(s, "make it quieter", "turn volume down", "decrease volume", "lower the volume")) return "volume down";
        if (any(s, "mute the phone", "mute audio", "silence media")) return "mute";
        if (any(s, "make screen brighter", "increase brightness", "turn brightness up")) return "brightness up";
        if (any(s, "dim the screen", "lower brightness", "decrease brightness")) return "brightness down";
        if (any(s, "what time is it", "tell me the time", "current time", "what's the time")) return "time";
        if (any(s, "what's today's date", "what is today's date", "what day is it", "tell me the date", "today's date",
                "what date is it", "what is the date today")) return "date";
        if (s.startsWith("launch ")) return "open " + input.trim().substring(7).trim();
        if (s.startsWith("start ")) return "open " + input.trim().substring(6).trim();
        if (s.startsWith("find ")) return "search " + input.trim().substring(5).trim();
        if (s.startsWith("look up ")) return "search " + input.trim().substring(8).trim();
        if (s.startsWith("google ")) return "search " + input.trim().substring(7).trim();
        return input.trim();
    }

    public static String offlineReply(String input, SharedPreferences prefs) {
        if (input == null) return null;
        String s = input.trim().toLowerCase(Locale.ROOT);
        if (s.matches("^(hi|hello|hey|hey jarvis|hi jarvis|hello jarvis|good morning|good evening)[.! ]*$"))
            return "Hello. I'm ready to help. What should we do?";
        if (s.contains("how are you") || s.contains("how are things"))
            return "All systems are running. I'm ready for your next instruction.";
        if (s.contains("who are you") || s.contains("what are you"))
            return "I'm JARVIS, your Android assistant. I can understand supported requests, operate phone features, and remember notes. My offline brain is still learning.";
        if (s.contains("thank")) return "You're welcome. Ready when you are.";
        if (s.contains("what can you do") || s.equals("help") || s.contains("help me"))
            return "I can check battery, CPU, memory and network; control volume, brightness and flashlight; open apps and settings; prepare calls and texts; set alarms and timers; search the web; and control navigation when Accessibility is enabled.";
        if (s.contains("what do you remember") || s.equals("memory")) {
            java.util.Set<String> memories = prefs == null ? null : prefs.getStringSet("memories", null);
            if (memories == null || memories.isEmpty()) {
                String legacy = prefs == null ? "" : prefs.getString("memory", "");
                return legacy.isEmpty() ? "I don't have saved notes yet. Say: remember that followed by something important."
                        : "Your saved note is: " + legacy;
            }
            return "I have saved " + memories.size() + " note(s): " + String.join("; ", memories);
        }
        return null;
    }

    private static boolean any(String value, String... phrases) {
        for (String phrase : phrases) if (value.contains(phrase)) return true;
        return false;
    }
}
