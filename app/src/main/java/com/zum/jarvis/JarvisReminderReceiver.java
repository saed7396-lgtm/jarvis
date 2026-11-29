package com.zum.jarvis;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
public class JarvisReminderReceiver extends BroadcastReceiver {
 private static final String CHANNEL="jarvis_reminders";
 @Override public void onReceive(Context context,Intent intent){
  if(intent==null)return;String id=intent.getStringExtra("id"),title=intent.getStringExtra("title");boolean daily=intent.getBooleanExtra("daily",false);
  if(title==null||title.trim().isEmpty())title="Your JARVIS reminder";
  JarvisAutomation.fired(context,id==null?"":id,title,daily);
  NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);if(nm==null)return;
  if(Build.VERSION.SDK_INT>=26)nm.createNotificationChannel(new NotificationChannel(CHANNEL,"JARVIS reminders",NotificationManager.IMPORTANCE_HIGH));
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(context,CHANNEL):new Notification.Builder(context);
  b.setSmallIcon(context.getApplicationInfo().icon).setContentTitle("JARVIS reminder").setContentText(title).setAutoCancel(true);
  nm.notify(id==null?title.hashCode():id.hashCode(),b.build());
 }
}