package com.zum.jarvis;

import org.junit.Test;
import static org.junit.Assert.*;

public class JarvisBrainTest {
    @Test public void normalizesBatteryAndSystemQueries() {
        assertEquals("battery", JarvisBrain.normalize("How much battery do I have?"));
        assertEquals("cpu", JarvisBrain.normalize("CPU usage"));
        assertEquals("memory", JarvisBrain.normalize("check memory"));
        assertEquals("network", JarvisBrain.normalize("Am I online?"));
    }

    @Test public void normalizesNavigationAndDeviceControls() {
        assertEquals("home", JarvisBrain.normalize("take me home"));
        assertEquals("recent", JarvisBrain.normalize("show recent apps"));
        assertEquals("flashlight on", JarvisBrain.normalize("turn on the torch"));
        assertEquals("volume down", JarvisBrain.normalize("make it quieter"));
        assertEquals("brightness up", JarvisBrain.normalize("increase brightness"));
    }

    @Test public void normalizesOpenAndSearchCommands() {
        assertEquals("open YouTube", JarvisBrain.normalize("launch YouTube"));
        assertEquals("open Settings", JarvisBrain.normalize("start Settings"));
        assertEquals("search weather tomorrow", JarvisBrain.normalize("look up weather tomorrow"));
        assertEquals("search Genshin Impact", JarvisBrain.normalize("google Genshin Impact"));
    }

    @Test public void preservesUnknownRequestsAndHandlesEmptyInput() {
        assertEquals("tell me a story", JarvisBrain.normalize(" tell me a story "));
        assertEquals("", JarvisBrain.normalize(null));
        assertEquals("   ", JarvisBrain.normalize("   "));
    }

    @Test public void offlineRepliesCoverBasicConversationAndHelp() {
        assertTrue(JarvisBrain.offlineReply("hello JARVIS", null).contains("Hello"));
        assertTrue(JarvisBrain.offlineReply("how are you?", null).contains("All systems"));
        assertTrue(JarvisBrain.offlineReply("who are you?", null).contains("Android assistant"));
        assertTrue(JarvisBrain.offlineReply("what can you do?", null).contains("battery"));
        assertNull(JarvisBrain.offlineReply("explain quantum physics", null));
    }
}
