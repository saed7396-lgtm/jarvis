package com.zum.jarvis;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
/** Private, on-device long-term memory shared by dashboard and AI chat. */
public final class JarvisMemory {
 private JarvisMemory() {}
 private static SharedPreferences prefs(Context c){return c.getApplicationContext().getSharedPreferences("jarvis_memory",Context.MODE_PRIVATE);}
 public static synchronized int add(Context c,String note){
  if(note==null||note.trim().isEmpty())return count(c);
  SharedPreferences p=prefs(c);Set<String> saved=new LinkedHashSet<>(p.getStringSet("memories",new LinkedHashSet<>()));
  saved.add(note.trim());while(saved.size()>100)saved.remove(saved.iterator().next());
  p.edit().putStringSet("memories",saved).putString("memory",note.trim()).apply();return saved.size();
 }
 public static synchronized List<String> get(Context c){
  SharedPreferences p=prefs(c);Set<String> saved=p.getStringSet("memories",new LinkedHashSet<>());
  List<String> out=new ArrayList<>(saved);if(out.isEmpty()){String legacy=p.getString("memory","");if(!legacy.isEmpty())out.add(legacy);}return out;
 }
 public static int count(Context c){return get(c).size();}
 public static synchronized void clear(Context c){prefs(c).edit().remove("memories").remove("memory").apply();}
 public static String contextForAI(Context c){
  List<String> notes=get(c);if(notes.isEmpty())return "";
  StringBuilder b=new StringBuilder("\n\nUSER MEMORY (private notes saved on this phone; use only when relevant):");
  int start=Math.max(0,notes.size()-30);for(int i=start;i<notes.size();i++)b.append("\n- ").append(notes.get(i));return b.toString();
 }
}