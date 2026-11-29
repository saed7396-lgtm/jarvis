package com.zum.jarvis;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
/** Local reminder and daily-routine scheduler; inexact alarms require no special access. */
public final class JarvisAutomation {
 static final String PREFS="jarvis_automation", ACTION="com.zum.jarvis.REMINDER";
 private JarvisAutomation(){}
 private static JSONArray all(Context c){try{return new JSONArray(c.getSharedPreferences(PREFS,0).getString("items","[]"));}catch(Exception e){return new JSONArray();}}
 private static void save(Context c,JSONArray a){c.getSharedPreferences(PREFS,0).edit().putString("items",a.toString()).apply();}
 private static JSONObject item(String id,String title,long when,boolean daily){
  JSONObject o=new JSONObject();try{o.put("id",id);o.put("title",title);o.put("when",when);o.put("daily",daily);}catch(org.json.JSONException ignored){}return o;
 }
 private static void put(Context c,String id,String title,long when,boolean daily){
  JSONArray a=all(c),next=new JSONArray();for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null&&!id.equals(o.optString("id")))next.put(o);}
  next.put(item(id,title,when,daily));save(c,next);schedule(c,id,title,when,daily);
 }
 public static String remindIn(Context c,String title,long delayMs){
  if(title==null||title.trim().isEmpty()||delayMs<1000)return null;String id=UUID.randomUUID().toString();
  put(c,id,title.trim(),System.currentTimeMillis()+delayMs,false);return id;
 }
 public static String remindDaily(Context c,String title,int hour,int minute){
  if(title==null||title.trim().isEmpty()||hour<0||hour>23||minute<0||minute>59)return null;
  java.util.Calendar cal=java.util.Calendar.getInstance();cal.set(java.util.Calendar.HOUR_OF_DAY,hour);cal.set(java.util.Calendar.MINUTE,minute);cal.set(java.util.Calendar.SECOND,0);cal.set(java.util.Calendar.MILLISECOND,0);
  if(cal.getTimeInMillis()<=System.currentTimeMillis())cal.add(java.util.Calendar.DAY_OF_YEAR,1);
  String id=UUID.randomUUID().toString();put(c,id,title.trim(),cal.getTimeInMillis(),true);return id;
 }
 private static PendingIntent pending(Context c,String id,String title,boolean daily){
  Intent i=new Intent(c,JarvisReminderReceiver.class).setAction(ACTION).putExtra("id",id).putExtra("title",title).putExtra("daily",daily);
  return PendingIntent.getBroadcast(c,id.hashCode(),i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
 }
 private static void schedule(Context c,String id,String title,long when,boolean daily){AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(am!=null)am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pending(c,id,title,daily));}
 private static long nextDailyTime(long previousWhen){
  java.util.Calendar previous=java.util.Calendar.getInstance();
  previous.setTimeInMillis(previousWhen);
  java.util.Calendar next=java.util.Calendar.getInstance();
  next.set(java.util.Calendar.HOUR_OF_DAY,previous.get(java.util.Calendar.HOUR_OF_DAY));
  next.set(java.util.Calendar.MINUTE,previous.get(java.util.Calendar.MINUTE));
  next.set(java.util.Calendar.SECOND,0);
  next.set(java.util.Calendar.MILLISECOND,0);
  if(next.getTimeInMillis()<=System.currentTimeMillis())next.add(java.util.Calendar.DAY_OF_YEAR,1);
  return next.getTimeInMillis();
 }
 static void fired(Context c,String id,String title,boolean daily){
  JSONArray items=all(c),next=new JSONArray();
  for(int i=0;i<items.length();i++){
   JSONObject o=items.optJSONObject(i);if(o==null)continue;
   if(!id.equals(o.optString("id"))){next.put(o);continue;}
   if(daily){
    long when=nextDailyTime(o.optLong("when",System.currentTimeMillis()));
    JSONObject updated=item(id,title,when,true);next.put(updated);schedule(c,id,title,when,true);
   }
  }
  save(c,next);
 }
 public static void rescheduleAll(Context c){
  JSONArray items=all(c),next=new JSONArray();long now=System.currentTimeMillis();
  for(int i=0;i<items.length();i++){
   JSONObject o=items.optJSONObject(i);if(o==null)continue;
   String id=o.optString("id"),title=o.optString("title");boolean daily=o.optBoolean("daily");
   long when=o.optLong("when");
   if(daily){when=nextDailyTime(when);next.put(item(id,title,when,true));schedule(c,id,title,when,true);}
   else if(when>now){next.put(o);schedule(c,id,title,when,false);}
  }
  save(c,next);
 }
 public static String list(Context c){
  JSONArray a=all(c);if(a.length()==0)return "No reminders or routines are scheduled.";
  StringBuilder b=new StringBuilder("Scheduled reminders:");SimpleDateFormat f=new SimpleDateFormat("EEE, MMM d · h:mm a",Locale.getDefault());
  for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null)b.append("\n• ").append(o.optString("title")).append(" — ").append(f.format(new Date(o.optLong("when")))).append(o.optBoolean("daily")?" (daily)":"");}return b.toString();
 }
 public static int cancelAll(Context c){
  JSONArray a=all(c);AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);int n=0;
  for(int i=0;i<a.length();i++){JSONObject o=a.optJSONObject(i);if(o!=null){PendingIntent p=pending(c,o.optString("id"),o.optString("title"),o.optBoolean("daily"));if(am!=null)am.cancel(p);p.cancel();n++;}}
  save(c,new JSONArray());return n;
 }
}