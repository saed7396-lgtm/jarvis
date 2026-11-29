package com.zum.jarvis;

import android.Manifest;
import android.app.*;
import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.content.pm.*;
import android.hardware.camera2.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.text.DateFormat;
import java.util.*;

public class MainActivity extends Activity {
 private TextToSpeech tts;
 private TextView answer,state,historyView;
 private EditText input;
 private CameraManager camera;
 private String cameraId;
 private boolean torch=false;
 private AudioManager audio;
 private android.content.SharedPreferences prefs;
 private LinearLayout root,historyBox;
 private static final int SPEECH=101, AUDIO=102, CAMERA_PERMISSION=103;

 @Override public void onCreate(Bundle b) {
  super.onCreate(b);
  getWindow().setStatusBarColor(0xFF100806);
  getWindow().setNavigationBarColor(0xFF100806);
  audio=(AudioManager)getSystemService(AUDIO_SERVICE);
  camera=(CameraManager)getSystemService(CAMERA_SERVICE);
  prefs=getSharedPreferences("jarvis_memory",MODE_PRIVATE);
  try { for(String id:camera.getCameraIdList()) if(Boolean.TRUE.equals(camera.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))){cameraId=id;break;} } catch(Exception ignored){}
  tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS){int r=tts.setLanguage(Locale.getDefault());if(r==TextToSpeech.LANG_MISSING_DATA||r==TextToSpeech.LANG_NOT_SUPPORTED)tts.setLanguage(Locale.US);}});
  build();
 }

 private TextView batteryMetric,cpuMetric,memoryMetric,networkMetric;
 private final Handler hudHandler=new Handler(Looper.getMainLooper());
 private final Runnable hudRefresh=new Runnable(){public void run(){refreshHud();hudHandler.postDelayed(this,1500);}};
 private void build(){
  getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);
  root=new LinearLayout(this);root.setOrientation(1);root.setPadding(14,12,14,24);root.setBackgroundColor(0xFF090604);scroll.addView(root);
  TextView title=label("J.A.R.V.I.S",25,0xFFFFC247);title.setGravity(Gravity.CENTER);title.setLetterSpacing(.18f);root.addView(title,new LinearLayout.LayoutParams(-1,42));
  TextView sub=label("STARK INDUSTRIES  //  MARK VII SYSTEMS",10,0xFFFF8A32);sub.setGravity(Gravity.CENTER);root.addView(sub);
  TextView status=label("● REACTOR ONLINE     //     SYSTEM DIAGNOSTICS",10,0xFFFFB52E);status.setGravity(Gravity.CENTER);status.setPadding(0,8,0,0);root.addView(status);
  ReactorView orb=new ReactorView(this);root.addView(orb,new LinearLayout.LayoutParams(-1,400));
  TextView reactorCaption=label("ARC REACTOR  •  CORE TEMPERATURE STABLE",10,0xFFFFC247);reactorCaption.setGravity(Gravity.CENTER);root.addView(reactorCaption);
  TextView live=label("LIVE SYSTEM TELEMETRY",11,0xFFFF8A32);live.setPadding(2,16,2,8);root.addView(live);
  LinearLayout row1=new LinearLayout(this);row1.setOrientation(0);root.addView(row1);
  batteryMetric=metric(row1,"BATTERY","--%");
  cpuMetric=metric(row1,"CPU LOAD","--%");
  LinearLayout row2=new LinearLayout(this);row2.setOrientation(0);root.addView(row2);
  memoryMetric=metric(row2,"RAM USED","--");
  networkMetric=metric(row2,"NETWORK","CHECKING");
  state=label("● ALL SYSTEMS NOMINAL  //  LOCAL MODE",11,0xFFFFC247);state.setGravity(Gravity.CENTER);state.setPadding(0,12,0,8);root.addView(state);
  answer=label("Good day. JARVIS is ready. How may I assist?",16,0xFFFFE8C2);answer.setGravity(Gravity.CENTER);answer.setPadding(12,14,12,14);answer.setMinHeight(64);root.addView(answer,new LinearLayout.LayoutParams(-1,-2));
  input=new EditText(this);input.setSingleLine(true);input.setTextColor(0xFFFFFFFF);input.setHintTextColor(0xFFB58B62);input.setHint("Ask JARVIS or enter a command");input.setImeOptions(EditorInfo.IME_ACTION_SEND);input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFF8A32));root.addView(input,new LinearLayout.LayoutParams(-1,54));
  input.setOnEditorActionListener((v,action,event)->{String q=input.getText().toString();run(q);return true;});
  addButton("EXECUTE COMMAND",()->run(input.getText().toString()),true);
  addButton("🎙  TALK TO JARVIS",this::listen,false);
  TextView quick=label("TACTICAL COMMANDS",12,0xFFFFB52E);quick.setPadding(2,18,2,5);root.addView(quick);
  addButton("BATTERY STATUS",()->run("battery"),false);
  addButton("WHAT TIME IS IT?",()->run("time"),false);
  addButton("OPEN YOUTUBE",()->run("open YouTube"),false);
  addButton("FLASHLIGHT ON / OFF",()->run("flashlight"),false);
  addButton("READ SCREEN",()->run("read screen"),false);
  addButton("PHONE CONTROL & ACCESSIBILITY",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)),false);
  addButton("APP PERMISSIONS",()->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))),false);
  TextView h=label("COMMAND LOG",12,0xFFFFB52E);h.setPadding(2,18,2,5);root.addView(h);
  historyBox=new LinearLayout(this);historyBox.setOrientation(1);root.addView(historyBox);refreshHistory();
  addButton("CLEAR COMMAND HISTORY",()->{prefs.edit().remove("history").apply();refreshHistory();say("Command history cleared.");},false);
  addButton("CLEAR JARVIS MEMORY",()->{prefs.edit().remove("memory").apply();say("Your saved memory has been cleared.");},false);
  TextView note=label("LOCAL COMMAND ENGINE  //  AI CHAT AND ALWAYS-ON WAKE WORD NOT YET CONNECTED",10,0xFFB58B62);note.setPadding(4,18,4,0);root.addView(note);
  setContentView(scroll);refreshHud();hudHandler.post(hudRefresh);
 }
 private TextView metric(LinearLayout row,String caption,String initial){
  LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setGravity(Gravity.CENTER);card.setPadding(8,8,8,8);card.setMinimumHeight(112);card.setClipChildren(false);card.setClipToPadding(false);
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(0xFF1B0C08);bg.setCornerRadius(10);bg.setStroke(1,0xFFFF8A32);card.setBackground(bg);
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,112,1);cp.setMargins(4,4,4,4);row.addView(card,cp);
  TextView value=label(initial,22,0xFFFFD36A);value.setGravity(Gravity.CENTER);value.setIncludeFontPadding(true);value.setSingleLine(true);value.setEllipsize(android.text.TextUtils.TruncateAt.END);value.setMinHeight(48);value.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD));card.addView(value,new LinearLayout.LayoutParams(-1,52));
  TextView cap=label(caption,10,0xFFFFA34A);cap.setGravity(Gravity.CENTER);cap.setIncludeFontPadding(true);cap.setSingleLine(true);cap.setMinHeight(28);cap.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));card.addView(cap,new LinearLayout.LayoutParams(-1,28));
  return value;
 }
 private void refreshHud(){
  try{
   Intent b=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
   if(b!=null){int level=b.getIntExtra("level",-1),scale=b.getIntExtra("scale",100);int pct=level*100/Math.max(1,scale);batteryMetric.setText(pct+"%");}
   ActivityManager am=(ActivityManager)getSystemService(ACTIVITY_SERVICE);ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();am.getMemoryInfo(mi);long total=mi.totalMem/1024/1024,used=total-mi.availMem/1024/1024;memoryMetric.setText(used/1024+" / "+total/1024+" GB");
   double load=0;try{java.io.BufferedReader br=new java.io.BufferedReader(new java.io.FileReader("/proc/loadavg"));String line=br.readLine();br.close();if(line!=null)load=Double.parseDouble(line.split(" ")[0]);}catch(Exception ignored){}int cores=Math.max(1,Runtime.getRuntime().availableProcessors());cpuMetric.setText(Math.min(100,(int)(load/cores*100))+"%");
   android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);android.net.Network nw=cm.getActiveNetwork();android.net.NetworkCapabilities nc=nw==null?null:cm.getNetworkCapabilities(nw);String net=nc==null?"OFFLINE":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)?"WI-FI":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)?"MOBILE":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)?"ETHERNET":"ONLINE";networkMetric.setText(net);
  }catch(Exception ignored){}
 }
 private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
 private class ReactorView extends View {
  private final android.graphics.Paint p=new android.graphics.Paint(3);
  private final android.graphics.RectF oval=new android.graphics.RectF();
  ReactorView(Context c){super(c);}
  @Override protected void onDraw(android.graphics.Canvas c){
   super.onDraw(c);float cx=getWidth()/2f,cy=getHeight()/2f,r=Math.min(getWidth()*.42f,getHeight()*.42f);
   c.save();c.translate(cx,cy);float spin=(SystemClock.uptimeMillis()%12000)/12000f*360f;
   p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0xFF5A1B12);c.drawCircle(0,0,r*1.48f,p);
   p.setStrokeWidth(1);p.setColor(0xFF9B3A16);c.drawCircle(0,0,r*1.28f,p);
   p.setStrokeWidth(3);p.setColor(0xFFFF3B22);oval.set(-r,-r,r,r);c.drawArc(oval,spin,235,false,p);
   p.setColor(0xFFFFC247);oval.set(-r*1.16f,-r*1.16f,r*1.16f,r*1.16f);c.drawArc(oval,-spin*1.3f,105,false,p);
   p.setStrokeWidth(1);p.setColor(0xFFB66A24);
   for(int i=0;i<48;i++){double a=Math.PI*2*i/48;float x1=(float)Math.cos(a)*r*1.32f,y1=(float)Math.sin(a)*r*1.32f;float x2=(float)Math.cos(a)*r*(i%4==0?1.46f:1.39f),y2=(float)Math.sin(a)*r*(i%4==0?1.46f:1.39f);c.drawLine(x1,y1,x2,y2,p);}
   p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(0xFF3A160D);c.drawCircle(0,0,r*.77f,p);
   p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0xFFFFA52A);c.drawCircle(0,0,r*.67f,p);
   p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(0xFFFF3B22);c.drawCircle(0,0,r*.34f,p);
   p.setColor(0xFFFFF0C2);c.drawCircle(0,0,r*.15f,p);
   p.setTextAlign(android.graphics.Paint.Align.CENTER);p.setTextSize(11);p.setColor(0xFFFFC56B);c.drawText("ARC REACTOR",0,r*1.55f,p);
   c.restore();postInvalidateDelayed(50);
  }
 }
 private void addButton(String text,Runnable action,boolean primary){TextView b=new TextView(this);b.setText(text);b.setTextColor(0xFFFFFFFF);b.setTextSize(14);b.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));b.setGravity(Gravity.CENTER);b.setPadding(14,12,14,12);b.setMinHeight(52);b.setClickable(true);b.setFocusable(true);b.setContentDescription(text);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(primary?0xFF8F2415:0xFF24100B);bg.setCornerRadius(8);bg.setStroke(1,primary?0xFFFFC247:0xFF9C4A20);b.setBackground(bg);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,6,0,4);root.addView(b,p);b.setOnClickListener(v->action.run());}
 private void say(String s){answer.setText(s);state.setText("● JARVIS RESPONSE");if(tts!=null)tts.speak(s,TextToSpeech.QUEUE_FLUSH,null,"jarvis");}
 private void saveHistory(String command){String old=prefs.getString("history","");String next=command+(old.isEmpty()?"":"\n"+old);String[] lines=next.split("\n");StringBuilder b=new StringBuilder();for(int i=0;i<Math.min(5,lines.length);i++){if(i>0)b.append("\n");b.append(lines[i]);}prefs.edit().putString("history",b.toString()).apply();refreshHistory();}
 private void refreshHistory(){if(historyBox==null)return;historyBox.removeAllViews();String h=prefs.getString("history","");if(h.isEmpty())h="No commands yet.";TextView t=label(h,12,0xFFFFDDAA);t.setPadding(5,6,5,6);historyBox.addView(t);}
 private void listen(){if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},AUDIO);return;}Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_PROMPT,"JARVIS is listening");try{startActivityForResult(i,SPEECH);}catch(Exception e){say("Speech recognition is not available on this device.");}}
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==SPEECH&&c==RESULT_OK&&d!=null){ArrayList<String>a=d.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(a!=null&&!a.isEmpty())run(a.get(0));}}
 @Override public void onRequestPermissionsResult(int r,String[]p,int[]g){super.onRequestPermissionsResult(r,p,g);if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED){if(r==AUDIO)listen();if(r==CAMERA_PERMISSION)flash();}}
 private void run(String raw){
  if(raw==null||raw.trim().isEmpty())return;
  String c=raw.toLowerCase(Locale.ROOT).trim();input.setText(raw);saveHistory(raw);
  try{
   if(c.startsWith("remember that ")||c.startsWith("remember ")){String m=raw.substring(c.startsWith("remember that ")?14:9).trim();if(!m.isEmpty()){prefs.edit().putString("memory",m).apply();say("I will remember: "+m);}else say("Tell me what you want me to remember.");}
   else if(c.contains("what do you remember")||c.equals("memory")){String m=prefs.getString("memory","");say(m.isEmpty()?"I don't have anything saved yet. Say, remember that, followed by a note.":"You asked me to remember: "+m);}
   else if(c.contains("battery")){Intent b=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(b!=null){int level=b.getIntExtra("level",-1),scale=b.getIntExtra("scale",100),statusCode=b.getIntExtra("status",-1);int pct=level*100/Math.max(1,scale);boolean charging=statusCode==2||statusCode==5;say("Battery is at "+pct+" percent. "+(charging?"The phone is charging.":"The phone is not charging."));}else say("Battery information is unavailable.");}
   else if(c.startsWith("tap ")){String[]v=c.split("\\s+");JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&v.length>=3){s.tap(Float.parseFloat(v[1]),Float.parseFloat(v[2]));say("Tap sent.");}else say("Enable JARVIS in Accessibility settings and provide X and Y coordinates.");}
   else if(c.startsWith("swipe ")){swipeCommand(c);}
   else if(c.startsWith("click ")){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&s.clickText(raw.substring(6)))say("Clicked "+raw.substring(6));else say("I could not find that clickable item.");}
   else if(c.startsWith("type ")){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&s.typeText(raw.substring(5)))say("Text entered.");else say("Tap an input field first and enable Accessibility.");}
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
   else if(c.contains("brightness")){if(!Settings.System.canWrite(this)){say("Please allow JARVIS to modify system settings.");startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName())));}else{int old=Settings.System.getInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,120);int n=c.contains("up")?Math.min(255,old+35):Math.max(10,old-35);Settings.System.putInt(getContentResolver(),Settings.System.SCREEN_BRIGHTNESS,n);say("Brightness adjusted.");}}
   else if(c.contains("wifi")){openIntent(new Intent(Settings.ACTION_WIFI_SETTINGS),"Wi-Fi settings");}
   else if(c.contains("bluetooth")){openIntent(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS),"Bluetooth settings");}
   else if(c.contains("airplane")){openIntent(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS),"Airplane mode settings");}
   else if(c.startsWith("call ")){String n=raw.substring(5).replaceAll("[^0-9+*#]","");openIntent(new Intent(Intent.ACTION_DIAL,Uri.parse("tel:"+n)),"Phone dialer");}
   else if(c.startsWith("text ")||c.startsWith("sms ")){String n=raw.substring(raw.indexOf(' ')+1).replaceAll("[^0-9+*#]","");openIntent(new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"+n)),"Messages");}
   else if(c.contains("alarm")){Intent i=new Intent(AlarmClock.ACTION_SET_ALARM);i.putExtra(AlarmClock.EXTRA_SKIP_UI,false);openIntent(i,"Clock");}
   else if(c.contains("timer")){int mins=5;java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d+)").matcher(c);if(m.find())mins=Integer.parseInt(m.group(1));Intent i=new Intent(AlarmClock.ACTION_SET_TIMER);i.putExtra(AlarmClock.EXTRA_LENGTH,Math.max(1,mins)*60);i.putExtra(AlarmClock.EXTRA_SKIP_UI,false);openIntent(i,"Timer");}
   else if(c.startsWith("search ")){Intent i=new Intent(Intent.ACTION_WEB_SEARCH);i.putExtra("query",raw.substring(7));openIntent(i,"Web search");}
   else if(c.startsWith("open ")){openApp(raw.substring(5).trim());}
   else if(c.contains("time")){say("The time is "+DateFormat.getTimeInstance().format(new Date()));}
   else if(c.contains("date")||c.contains("day is it")){say("Today is "+DateFormat.getDateInstance().format(new Date()));}
   else if(c.contains("who are you")||c.contains("your name")){say("I am JARVIS, your personal Android assistant. I can run phone commands, speak responses, and remember one saved note.");}
   else if(c.contains("hello")||c.equals("hi")||c.contains("hi jarvis")){say("Hello. All systems are online. What do you need?");}
   else if(c.contains("thank")){say("You're welcome. Always ready.");}
   else if(c.contains("help")||c.contains("what can you do")){say("I can open installed apps, check battery, tell time and date, save a memory, control volume, brightness and flashlight, open Wi-Fi and Bluetooth settings, prepare calls and texts, set alarms and timers, search the web, navigate the phone, tap, swipe, click, type and read screen text when Accessibility is enabled.");}
   else{say("I don't know that command yet. Try help to hear what I can do.");}
  }catch(Exception e){say("I couldn't complete that action. "+e.getMessage());}
 }
 private void openApp(String name){
  String n=name.toLowerCase(Locale.ROOT);PackageManager pm=getPackageManager();
  if(Build.VERSION.SDK_INT>=33){for(ResolveInfo ri:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),PackageManager.ResolveInfoFlags.of(0))){String label=ri.loadLabel(pm).toString();if(label.toLowerCase(Locale.ROOT).contains(n)){Intent i=pm.getLaunchIntentForPackage(ri.activityInfo.packageName);if(i!=null){startActivity(i);say("Opening "+label+".");return;}}}}
  else{for(ResolveInfo ri:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){String label=ri.loadLabel(pm).toString();if(label.toLowerCase(Locale.ROOT).contains(n)){Intent i=pm.getLaunchIntentForPackage(ri.activityInfo.packageName);if(i!=null){startActivity(i);say("Opening "+label+".");return;}}}}
  say("I couldn't find "+name+" among the available apps.");
 }
 private void openIntent(Intent i,String label){if(i.resolveActivity(getPackageManager())!=null){startActivity(i);say("Opening "+label+".");}else say(label+" is not available on this device.");}
 private void readScreen(){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s==null){say("Enable JARVIS Accessibility first.");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}else say(s.readScreen());}
 private void swipeCommand(String c){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s==null){say("Enable JARVIS Accessibility first.");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));return;}android.util.DisplayMetrics m=getResources().getDisplayMetrics();float x=m.widthPixels/2f,y=m.heightPixels/2f;if(c.contains("up"))s.swipe(x,y+m.heightPixels*.25f,x,y-m.heightPixels*.25f);else if(c.contains("down"))s.swipe(x,y-m.heightPixels*.25f,x,y+m.heightPixels*.25f);else if(c.contains("left"))s.swipe(x+m.widthPixels*.3f,y,x-m.widthPixels*.3f,y);else if(c.contains("right"))s.swipe(x-m.widthPixels*.3f,y,x+m.widthPixels*.3f,y);say("Swipe sent.");}
 private void nav(int action){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null)s.perform(action);else{say("Enable JARVIS Control in Accessibility settings first.");startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}}
 private void flash(){if(cameraId==null){say("No flashlight found on this device.");return;}if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_PERMISSION);return;}try{torch=!torch;camera.setTorchMode(cameraId,torch);say(torch?"Flashlight on.":"Flashlight off.");}catch(Exception e){say("Flashlight control failed.");}}
 @Override protected void onDestroy(){if(tts!=null){tts.stop();tts.shutdown();}super.onDestroy();}
}
