package com.zum.jarvis;

import android.Manifest;
import android.app.*;
import android.accessibilityservice.AccessibilityService;
import android.provider.AlarmClock;
import android.content.*;
import android.content.pm.PackageManager;
import android.hardware.camera2.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
 private TextToSpeech tts;
 private TextView answer, state;
 private EditText input;
 private CameraManager camera;
 private String cameraId;
 private boolean torch=false;
 private AudioManager audio;
 private static final int SPEECH=101, AUDIO=102, CAMERA_PERMISSION=103;
 private LinearLayout root;

 @Override public void onCreate(Bundle b) {
  super.onCreate(b);
  getWindow().setStatusBarColor(0xFF050B14);
  getWindow().setNavigationBarColor(0xFF050B14);
  audio=(AudioManager)getSystemService(AUDIO_SERVICE);
  camera=(CameraManager)getSystemService(CAMERA_SERVICE);
  try { for(String id:camera.getCameraIdList()) if(camera.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE)){cameraId=id;break;} } catch(Exception ignored){}
  tts=new TextToSpeech(this, status->{if(status==TextToSpeech.SUCCESS)tts.setLanguage(Locale.getDefault());});
  build();
 }

 private void build(){
  ScrollView scroll=new ScrollView(this);
  root=new LinearLayout(this); root.setOrientation(1); root.setPadding(24,24,24,28); root.setBackgroundColor(0xFF050B14);
  scroll.addView(root);
  TextView title=label("J.A.R.V.I.S",30,0xFF52E5FF); title.setGravity(Gravity.CENTER); root.addView(title,new LinearLayout.LayoutParams(-1,58));
  TextView sub=label("PERSONAL ANDROID CONTROL SYSTEM",11,0xFF7899AA); sub.setGravity(Gravity.CENTER); root.addView(sub);
  TextView orb=label("◉",94,0xFF2CCFFF); orb.setGravity(Gravity.CENTER); root.addView(orb,new LinearLayout.LayoutParams(-1,150));
  state=label("SYSTEM ONLINE  •  VOICE READY",13,0xFF59E5C1); state.setGravity(Gravity.CENTER); root.addView(state);
  answer=label("Awaiting your command.",16,0xFFE7F6FF); answer.setGravity(Gravity.CENTER); answer.setPadding(8,18,8,18); root.addView(answer,new LinearLayout.LayoutParams(-1,76));
  input=new EditText(this); input.setSingleLine(true); input.setTextColor(0xFFFFFFFF); input.setHintTextColor(0xFF7899AA); input.setHint("Type a command"); input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF36CFFF)); root.addView(input,new LinearLayout.LayoutParams(-1,54));
  addButton("EXECUTE COMMAND",()->run(input.getText().toString()));
  addButton("🎙  TALK TO JARVIS",this::listen);
  addButton("⚙  ENABLE ADVANCED CONTROL",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  addButton("APP PERMISSIONS",()->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
  addButton("QUICK SETTINGS",()->nav(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS));
  addButton("NOTIFICATIONS",()->nav(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS));
  addButton("RECENT APPS",()->nav(AccessibilityService.GLOBAL_ACTION_RECENTS));
  addButton("HOME",()->nav(AccessibilityService.GLOBAL_ACTION_HOME));
  addButton("BACK",()->nav(AccessibilityService.GLOBAL_ACTION_BACK));
  addButton("LOCK SCREEN",()->nav(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN));
  addButton("FLASHLIGHT",()->flash());
  addButton("OPEN SETTINGS",()->openIntent(new Intent(Settings.ACTION_SETTINGS),"Settings"));
  addButton("READ SCREEN",()->readScreen());
  TextView note=label("Commands: open YouTube • open camera • Wi-Fi • Bluetooth • volume up • brightness down • flashlight • call 5551234 • text 5551234 • alarm • timer 5 minutes • search cats • home • back",12,0xFF7899AA);
  note.setPadding(4,18,4,8); root.addView(note);
  setContentView(scroll);
 }

 private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
 private void addButton(String text,Runnable action){Button b=new Button(this);b.setText(text);b.setTextColor(0xFFD5F7FF);b.setTextSize(13);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF102B40));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,52);p.setMargins(0,6,0,2);root.addView(b,p);b.setOnClickListener(v->action.run());}
 private void say(String s){answer.setText(s);state.setText("JARVIS RESPONSE");if(tts!=null)tts.speak(s,TextToSpeech.QUEUE_FLUSH,null,"jarvis");}
 private void listen(){
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},AUDIO);return;}
  Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_PROMPT,"JARVIS is listening");
  try{startActivityForResult(i,SPEECH);}catch(Exception e){say("Speech recognition is not available on this device.");}
 }
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==SPEECH&&c==RESULT_OK&&d!=null){ArrayList<String>a=d.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(a!=null&&!a.isEmpty())run(a.get(0));}}
 @Override public void onRequestPermissionsResult(int r,String[]p,int[]g){super.onRequestPermissionsResult(r,p,g);if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED){if(r==AUDIO)listen();if(r==CAMERA_PERMISSION)flash();}}
 private void run(String raw){
  if(raw==null||raw.trim().isEmpty())return;
  String c=raw.toLowerCase(Locale.ROOT).trim(); input.setText(raw); answer.setText("You: "+raw);
  try{
   if(c.startsWith("tap ")){String[] v=c.split("\\s+");JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&v.length>=3){s.tap(Float.parseFloat(v[1]),Float.parseFloat(v[2]));say("Tap sent.");}else say("Enable Accessibility and say tap followed by X and Y coordinates.");}
   else if(c.startsWith("swipe ")){swipeCommand(c);}
   else if(c.startsWith("click ")){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&s.clickText(raw.substring(6)))say("Clicked "+raw.substring(6));else say("I could not find a clickable item with that text.");}
   else if(c.startsWith("type ")){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&s.typeText(raw.substring(5)))say("Text entered.");else say("No focused text field. Tap an input field first.");}
   else if(c.contains("read screen")){readScreen();}
   else if(c.equals("home")||c.contains("go home")){nav(AccessibilityService.GLOBAL_ACTION_HOME);say("Going home.");}
   else if(c.equals("back")||c.contains("go back")){nav(AccessibilityService.GLOBAL_ACTION_BACK);say("Going back.");}
   else if(c.contains("recent")){nav(AccessibilityService.GLOBAL_ACTION_RECENTS);say("Opening recent apps.");}
   else if(c.contains("quick settings")){nav(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS);say("Opening quick settings.");}
   else if(c.contains("notification")){nav(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);say("Opening notifications.");}
   else if(c.contains("lock screen")){nav(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);say("Locking screen.");}
   else if(c.contains("flashlight")||c.contains("torch")){flash();}
   else if(c.contains("volume up")){audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_RAISE,AudioManager.FLAG_SHOW_UI);say("Volume increased.");}
   else if(c.contains("volume down")){audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI);say("Volume decreased.");}
   else if(c.contains("mute")){audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_MUTE,AudioManager.FLAG_SHOW_UI);say("Media muted.");}
   else if(c.contains("brightness")){
    if(!Settings.System.canWrite(this)){say("Allow JARVIS to modify system settings on the next screen.");startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName())));}
    else{int old=Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,120);int n=c.contains("up")?Math.min(255,old+35):Math.max(10,old-35);Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,n);say("Brightness adjusted.");}
   }
   else if(c.contains("wifi")){openIntent(new Intent(Settings.ACTION_WIFI_SETTINGS),"Wi-Fi settings");}
   else if(c.contains("bluetooth")){openIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS),"Bluetooth settings");}
   else if(c.contains("airplane")){openIntent(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS),"Airplane mode settings");}
   else if(c.startsWith("call ")){String n=raw.substring(5).replaceAll("[^0-9+*#]","");Intent i=new Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+n));openIntent(i,"Phone dialer");}
   else if(c.startsWith("text ")||c.startsWith("sms ")){String n=raw.substring(raw.indexOf(' ')+1).replaceAll("[^0-9+*#]","");openIntent(new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+n)),"Messages");}
   else if(c.contains("alarm")){Intent i=new Intent(AlarmClock.ACTION_SET_ALARM);i.putExtra(AlarmClock.EXTRA_SKIP_UI,false);openIntent(i,"Clock");}
   else if(c.contains("timer")){int mins=5;java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d+)").matcher(c);if(m.find())mins=Integer.parseInt(m.group(1));Intent i=new Intent(AlarmClock.ACTION_SET_TIMER);i.putExtra(AlarmClock.EXTRA_LENGTH,Math.max(1,mins)*60);i.putExtra(AlarmClock.EXTRA_SKIP_UI,false);openIntent(i,"Timer");}
   else if(c.startsWith("search ")){String q=raw.substring(7);Intent i=new Intent(Intent.ACTION_WEB_SEARCH);i.putExtra("query",q);openIntent(i,"Web search");}
   else if(c.startsWith("open ")){openApp(raw.substring(5).trim());}
   else if(c.contains("time")){say("The time is "+java.text.DateFormat.getTimeInstance().format(new Date()));}
   else if(c.contains("date")){say("Today is "+java.text.DateFormat.getDateInstance().format(new Date()));}
   else if(c.contains("hello")||c.contains("hi jarvis")){say("Hello. JARVIS is online. What do you need?");}
   else if(c.contains("help")){say("I can open apps, adjust volume and brightness, control the flashlight, open Wi-Fi and Bluetooth settings, start calls and texts, set alarms and timers, search the web, navigate your phone, tap and click screen items, type into focused fields, swipe, and read screen text when Accessibility is enabled.");}
   else{say("Command not recognized. Say help to hear available commands.");}
  }catch(Exception e){say("I couldn't complete that action: "+e.getMessage());}
 }
 private void openApp(String name){
  String n=name.toLowerCase(Locale.ROOT);
  String[] guesses={n,"com.google.android.youtube","com.android.chrome","com.google.android.apps.maps","com.android.settings","com.android.camera","com.google.android.dialer","com.whatsapp"};
  if(n.contains("youtube"))guesses=new String[]{"com.google.android.youtube"};
  else if(n.contains("chrome")||n.contains("browser"))guesses=new String[]{"com.android.chrome","com.chrome.beta"};
  else if(n.contains("map"))guesses=new String[]{"com.google.android.apps.maps"};
  else if(n.contains("setting"))guesses=new String[]{"com.android.settings"};
  else if(n.contains("camera"))guesses=new String[]{"com.android.camera","com.google.android.GoogleCamera"};
  else if(n.contains("phone")||n.contains("dialer"))guesses=new String[]{"com.google.android.dialer","com.android.dialer"};
  else if(n.contains("whatsapp"))guesses=new String[]{"com.whatsapp"};
  else if(n.contains("telegram"))guesses=new String[]{"org.telegram.messenger"};
  else if(n.contains("music"))guesses=new String[]{"com.spotify.music","com.google.android.music"};
  for(String pkg:guesses){Intent i=getPackageManager().getLaunchIntentForPackage(pkg);if(i!=null){startActivity(i);say("Opening "+name);return;}}
  for(android.content.pm.ApplicationInfo a:getPackageManager().getInstalledApplications(0)){String label=getPackageManager().getApplicationLabel(a).toString();if(label.toLowerCase(Locale.ROOT).contains(n)){Intent i=getPackageManager().getLaunchIntentForPackage(a.packageName);if(i!=null){startActivity(i);say("Opening "+label);return;}}}
  say("I couldn't find "+name+" on this phone.");
 }
 private void openIntent(Intent i,String label){if(i.resolveActivity(getPackageManager())!=null){startActivity(i);say("Opening "+label+".");}else say(label+" is not available on this device.");}
 private void readScreen(){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s==null){say("Enable JARVIS Accessibility first.");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}else say(s.readScreen());}
 private void swipeCommand(String c){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s==null){say("Enable JARVIS Accessibility first.");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return;}android.util.DisplayMetrics m=getResources().getDisplayMetrics();float x=m.widthPixels/2f,y=m.heightPixels/2f;if(c.contains("up"))s.swipe(x,y+m.heightPixels*.25f,x,y-m.heightPixels*.25f);else if(c.contains("down"))s.swipe(x,y-m.heightPixels*.25f,x,y+m.heightPixels*.25f);else if(c.contains("left"))s.swipe(x+m.widthPixels*.3f,y,x-m.widthPixels*.3f,y);else if(c.contains("right"))s.swipe(x-m.widthPixels*.3f,y,x+m.widthPixels*.3f,y);say("Swipe sent.");}
 private void nav(int action){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null)s.perform(action);else{say("Enable JARVIS Control in Accessibility settings first.");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}}
 private void flash(){if(cameraId==null){say("No flashlight found on this device.");return;}if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_PERMISSION);return;}try{torch=!torch;camera.setTorchMode(cameraId,torch);say(torch?"Flashlight on.":"Flashlight off.");}catch(Exception e){say("Flashlight control failed.");}}
 @Override protected void onDestroy(){if(tts!=null){tts.stop();tts.shutdown();}super.onDestroy();}
}
