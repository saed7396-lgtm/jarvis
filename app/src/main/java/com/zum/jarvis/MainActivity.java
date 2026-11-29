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
  getWindow().setStatusBarColor(0xFF08090D);getWindow().setNavigationBarColor(0xFF08090D);
  FrameLayout stage=new FrameLayout(this);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);
  root=new LinearLayout(this);root.setOrientation(1);root.setPadding(16,12,16,28);root.setBackgroundColor(0xFF08090D);root.setClipChildren(false);scroll.addView(root);
  stage.addView(scroll,new FrameLayout.LayoutParams(-1,-1));
  LinearLayout header=new LinearLayout(this);header.setOrientation(1);header.setGravity(Gravity.CENTER);header.setPadding(4,8,4,4);root.addView(header,new LinearLayout.LayoutParams(-1,-2));
  TextView title=label("J.A.R.V.I.S",27,0xFFFFC45A);title.setGravity(Gravity.CENTER);title.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));title.setLetterSpacing(.24f);header.addView(title);
  TextView sub=label("STARK INDUSTRIES  /  PERSONAL SYSTEM",10,0xFFB77B43);sub.setGravity(Gravity.CENTER);sub.setLetterSpacing(.16f);header.addView(sub);
  LinearLayout statusBar=new LinearLayout(this);statusBar.setGravity(Gravity.CENTER);statusBar.setPadding(0,12,0,2);root.addView(statusBar);
  TextView status=label("● ONLINE",10,0xFFFFC45A);status.setLetterSpacing(.12f);statusBar.addView(status);
  TextView divider=label("   /   ",10,0xFF75442C);statusBar.addView(divider);
  TextView mode=label("LOCAL SYSTEMS",10,0xFFB77B43);mode.setLetterSpacing(.1f);statusBar.addView(mode);
  ReactorView orb=new ReactorView(this);LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,340);rp.setMargins(0,2,0,0);root.addView(orb,rp);
  TextView reactorCaption=label("ARC REACTOR  •  CORE STABLE",9,0xFFD89A4B);reactorCaption.setGravity(Gravity.CENTER);reactorCaption.setLetterSpacing(.14f);root.addView(reactorCaption);
  TextView live=label("SYSTEM TELEMETRY",11,0xFFFFC45A);live.setLetterSpacing(.18f);live.setPadding(2,20,2,8);root.addView(live);
  LinearLayout row1=new LinearLayout(this);row1.setOrientation(0);root.addView(row1);
  batteryMetric=metric(row1,"BATTERY","--%");
  cpuMetric=metric(row1,"CPU LOAD","--%");
  LinearLayout row2=new LinearLayout(this);row2.setOrientation(0);root.addView(row2);
  memoryMetric=metric(row2,"MEMORY","-- GB");
  networkMetric=metric(row2,"NETWORK","CHECKING");
  state=label("ALL SYSTEMS NOMINAL",10,0xFFDBA75D);state.setGravity(Gravity.CENTER);state.setLetterSpacing(.16f);state.setPadding(0,12,0,8);root.addView(state);
  answer=label("Good day. JARVIS is ready. How may I assist?",16,0xFFF3E8D5);answer.setGravity(Gravity.CENTER);answer.setPadding(12,12,12,12);answer.setMinHeight(58);root.addView(answer,new LinearLayout.LayoutParams(-1,-2));
  input=new EditText(this);input.setSingleLine(true);input.setTextColor(0xFFF8EBDD);input.setHintTextColor(0xFF96765A);input.setHint("ENTER COMMAND");input.setTextSize(14);input.setLetterSpacing(.04f);input.setPadding(16,0,16,0);input.setImeOptions(EditorInfo.IME_ACTION_SEND);input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFB77B43));root.addView(input,new LinearLayout.LayoutParams(-1,52));
  input.setOnEditorActionListener((v,action,event)->{run(input.getText().toString());return true;});
  addButton("EXECUTE",()->run(input.getText().toString()),true);
  addButton("MICROPHONE  /  TALK TO JARVIS",this::listen,false);
  TextView quick=label("QUICK ACCESS",11,0xFFFFC45A);quick.setLetterSpacing(.18f);quick.setPadding(2,20,2,8);root.addView(quick);
  LinearLayout q1=new LinearLayout(this);q1.setOrientation(0);root.addView(q1);
  addCompact(q1,"BATTERY",()->run("battery"));addCompact(q1,"TIME",()->run("time"));
  LinearLayout q2=new LinearLayout(this);q2.setOrientation(0);root.addView(q2);
  addCompact(q2,"YOUTUBE",()->run("open YouTube"));addCompact(q2,"FLASHLIGHT",()->run("flashlight"));
  LinearLayout q3=new LinearLayout(this);q3.setOrientation(0);root.addView(q3);
  addCompact(q3,"READ SCREEN",()->run("read screen"));addCompact(q3,"PHONE CONTROL",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
  TextView logTitle=label("COMMAND LOG",11,0xFFFFC45A);logTitle.setLetterSpacing(.18f);logTitle.setPadding(2,18,2,6);root.addView(logTitle);
  historyBox=new LinearLayout(this);historyBox.setOrientation(1);root.addView(historyBox);refreshHistory();
  addButton("APP PERMISSIONS",()->startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))),false);
  addButton("CLEAR COMMAND HISTORY",()->{prefs.edit().remove("history").apply();refreshHistory();say("Command history cleared.");},false);
  addButton("CLEAR JARVIS MEMORY",()->{prefs.edit().remove("memory").apply();say("Your saved memory has been cleared.");},false);
  TextView foot=label("STARK INDUSTRIES  •  PERSONAL ASSISTANT",9,0xFF76543D);foot.setGravity(Gravity.CENTER);foot.setLetterSpacing(.12f);foot.setPadding(0,18,0,0);root.addView(foot);
  setContentView(stage);refreshHud();hudHandler.post(hudRefresh);
  root.setAlpha(0f);root.setTranslationY(18f);root.animate().alpha(1f).translationY(0f).setDuration(650).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
  showBootSequence(stage);
 }
 private void showBootSequence(FrameLayout stage){
  LinearLayout intro=new LinearLayout(this);intro.setOrientation(1);intro.setGravity(Gravity.CENTER);intro.setBackgroundColor(0xFF08090D);
  TextView mark=label("STARK INDUSTRIES",18,0xFFFFC45A);mark.setGravity(Gravity.CENTER);mark.setLetterSpacing(.22f);mark.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));intro.addView(mark);
  TextView boot=label("J.A.R.V.I.S  /  INITIALIZING",10,0xFFB77B43);boot.setGravity(Gravity.CENTER);boot.setLetterSpacing(.16f);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.topMargin=12;intro.addView(boot,bp);
  View line=new View(this);line.setBackgroundColor(0xFFFF8A32);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(180,2);lp.topMargin=18;intro.addView(line,lp);line.setScaleX(0f);
  stage.addView(intro,new FrameLayout.LayoutParams(-1,-1));
  line.animate().scaleX(1f).setDuration(900).start();
  intro.animate().alpha(0f).setStartDelay(1250).setDuration(450).withEndAction(()->stage.removeView(intro)).start();
 }
 private void addCompact(LinearLayout row,String text,Runnable action){
  TextView b=label(text,10,0xFFF1D8B5);b.setGravity(Gravity.CENTER);b.setLetterSpacing(.06f);b.setPadding(6,12,6,12);b.setMinHeight(48);b.setClickable(true);b.setFocusable(true);
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(0xFF171116);bg.setCornerRadius(7);bg.setStroke(1,0xFF75442C);b.setBackground(bg);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(3,3,3,3);row.addView(b,p);b.setOnClickListener(v->action.run());
 }
 private TextView metric(LinearLayout row,String caption,String initial){
  LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setGravity(Gravity.CENTER);card.setPadding(8,8,8,8);card.setMinimumHeight(96);
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(0xFF151116);bg.setCornerRadius(9);bg.setStroke(1,0xFF75442C);card.setBackground(bg);
  LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,96,1);cp.setMargins(4,4,4,4);row.addView(card,cp);
  TextView value=label(initial,21,0xFFFFC45A);value.setGravity(Gravity.CENTER);value.setIncludeFontPadding(true);value.setSingleLine(true);value.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));card.addView(value,new LinearLayout.LayoutParams(-1,48));
  TextView cap=label(caption,9,0xFFB77B43);cap.setGravity(Gravity.CENTER);cap.setLetterSpacing(.12f);cap.setSingleLine(true);card.addView(cap,new LinearLayout.LayoutParams(-1,24));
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
 private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));t.setIncludeFontPadding(true);return t;}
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
 private void addButton(String text,Runnable action,boolean primary){TextView b=new TextView(this);b.setText(text);b.setTextColor(primary?0xFFFFE7C1:0xFFE9D6C0);b.setTextSize(12);b.setLetterSpacing(.12f);b.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));b.setGravity(Gravity.CENTER);b.setPadding(14,10,14,10);b.setMinHeight(48);b.setClickable(true);b.setFocusable(true);b.setContentDescription(text);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(primary?0xFF7D2418:0xFF171116);bg.setCornerRadius(7);bg.setStroke(1,primary?0xFFFFB84D:0xFF75442C);b.setBackground(bg);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.setMargins(0,5,0,3);root.addView(b,p);b.setOnClickListener(v->action.run());}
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
