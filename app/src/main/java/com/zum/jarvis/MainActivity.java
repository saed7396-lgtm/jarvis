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

 private HexHudView hexHud;
 private int dp(float value){return (int)(value*getResources().getDisplayMetrics().density+0.5f);}
 private void build(){
  getWindow().setStatusBarColor(0xFF08090D);getWindow().setNavigationBarColor(0xFF08090D);
  root=new LinearLayout(this);root.setOrientation(1);root.setGravity(Gravity.CENTER_HORIZONTAL);root.setPadding(dp(14),dp(8),dp(14),dp(8));root.setBackgroundColor(0xFF08090D);
  TextView title=label("J.A.R.V.I.S",25,0xFFFFC45A);title.setGravity(Gravity.CENTER);title.setMaxLines(1);title.setIncludeFontPadding(false);title.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));title.setLetterSpacing(.12f);root.addView(title,new LinearLayout.LayoutParams(-1,dp(42)));
  TextView sub=label("STARK INDUSTRIES  /  TACTICAL INTERFACE",9,0xFFB77B43);sub.setGravity(Gravity.CENTER);sub.setMaxLines(1);sub.setIncludeFontPadding(false);sub.setLetterSpacing(.10f);root.addView(sub,new LinearLayout.LayoutParams(-1,dp(20)));
  state=label("● SYSTEM ONLINE  /  LOCAL MODE",10,0xFFFFC45A);state.setGravity(Gravity.CENTER);state.setMaxLines(1);state.setIncludeFontPadding(false);state.setPadding(0,dp(3),0,dp(4));root.addView(state,new LinearLayout.LayoutParams(-1,dp(26)));
  hexHud=new HexHudView(this);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,0,1);hp.setMargins(0,dp(4),0,dp(4));root.addView(hexHud,hp);
  answer=label("JARVIS READY. AWAITING YOUR COMMAND.",14,0xFFF1E5D2);answer.setGravity(Gravity.CENTER);answer.setPadding(dp(8),dp(8),dp(8),dp(8));root.addView(answer,new LinearLayout.LayoutParams(-1,-2));
  input=new EditText(this);input.setSingleLine(true);input.setTextColor(0xFFFFEBD0);input.setHintTextColor(0xFF9D7958);input.setHint("ENTER COMMAND");input.setTextSize(16);input.setLetterSpacing(.06f);input.setPadding(dp(14),0,dp(14),0);input.setImeOptions(EditorInfo.IME_ACTION_SEND);input.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFD99A45));root.addView(input,new LinearLayout.LayoutParams(-1,dp(52)));
  input.setOnEditorActionListener((v,action,event)->{run(input.getText().toString());return true;});
  LinearLayout controls=new LinearLayout(this);controls.setOrientation(0);root.addView(controls,new LinearLayout.LayoutParams(-1,dp(56)));
  addBottomControl(controls,"EXECUTE",()->run(input.getText().toString()),true);
  addBottomControl(controls,"◉  VOICE",this::listen,false);
  addBottomControl(controls,"OPTIONS",()->showOptionsDialog(),false);
  addBottomControl(controls,"LOG",()->showHistoryDialog(),false);
  setContentView(root);refreshHexHud();hudHandler.post(hudRefresh);
  root.setAlpha(0f);root.setTranslationY(dp(12));root.animate().alpha(1f).translationY(0f).setDuration(500).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
  showHexBoot();
 }
 private void addBottomControl(LinearLayout row,String text,Runnable action,boolean primary){
  TextView b=label(text,11,primary?0xFFFFE8C5:0xFFE5C69D);b.setGravity(Gravity.CENTER);b.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));b.setLetterSpacing(.08f);
  android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(primary?0xFF702318:0xFF171116);bg.setCornerRadius(5);bg.setStroke(1,primary?0xFFE8A447:0xFF75442C);b.setBackground(bg);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.setMargins(dp(3),dp(2),dp(3),dp(2));row.addView(b,p);b.setOnClickListener(v->action.run());
 }
 private void showOptionsDialog(){
  String[] names={"Battery","CPU load","Memory","Network"};
  String[] vals=hexHud==null?new String[]{"--","--","--","--"}:hexHud.liveValues;
  StringBuilder details=new StringBuilder("SYSTEM TELEMETRY\n");
  for(int i=0;i<4;i++)details.append(names[i]).append(":  ").append(vals[i]).append("\n");
  new AlertDialog.Builder(this).setTitle("J.A.R.V.I.S  /  OPTIONS").setMessage(details.toString())
   .setItems(new String[]{"Battery status","Voice control","Phone accessibility","Command history","App permissions"},(d,which)->{
    if(which==0)run("battery"); else if(which==1)listen(); else if(which==2)startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); else if(which==3)showHistoryDialog(); else startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
   }).setNegativeButton("CLOSE",null).show();
 }
 private void showHistoryDialog(){String h=prefs.getString("history","No commands yet.");new AlertDialog.Builder(this).setTitle("JARVIS COMMAND LOG").setMessage(h).setPositiveButton("CLOSE",null).setNeutralButton("CLEAR",(d,w)->{prefs.edit().remove("history").apply();}).show();}
 private void showHexBoot(){
  TextView boot=label("STARK INDUSTRIES  /  SYSTEM ONLINE",12,0xFFFFC45A);boot.setGravity(Gravity.CENTER);boot.setBackgroundColor(0xFF08090D);root.addView(boot,0,new LinearLayout.LayoutParams(-1,0));
  boot.setAlpha(0f);boot.animate().alpha(1f).setDuration(280).withEndAction(()->boot.animate().alpha(0f).setStartDelay(420).setDuration(350).withEndAction(()->root.removeView(boot)).start()).start();
 }
 private final Handler hudHandler=new Handler(Looper.getMainLooper());
 private final Runnable hudRefresh=new Runnable(){public void run(){refreshHexHud();hudHandler.postDelayed(this,1500);}};
 private void refreshHexHud(){if(hexHud!=null){hexHud.updateTelemetry();hexHud.invalidate();}}
 private class HexHudView extends View{
  private final android.graphics.Paint p=new android.graphics.Paint(3);
  private final float[][] centers=new float[6][2];
  private final android.graphics.RectF[] hit=new android.graphics.RectF[6];
  private String[] liveValues={"--%","--%","-- GB","CHECK","READY","CONTROL"};
  private final String[] names={"BATTERY","CPU LOAD","MEMORY","NETWORK","VOICE","PHONE"};
  private final String[] vals={"--%","--%","-- GB","CHECK","READY","CONTROL"};
  private float scale=1,cx,cy;
  private long started=SystemClock.uptimeMillis();
  HexHudView(Context c){super(c);setLayerType(View.LAYER_TYPE_SOFTWARE,null);for(int i=0;i<6;i++)hit[i]=new android.graphics.RectF();}
  private void polygon(android.graphics.Canvas c,float x,float y,float rx,float ry,float cut){
   android.graphics.Path path=new android.graphics.Path();path.moveTo(x-rx+cut,y-ry);path.lineTo(x+rx-cut,y-ry);path.lineTo(x+rx,y-ry+cut);path.lineTo(x+rx,y+ry-cut);path.lineTo(x+rx-cut,y+ry);path.lineTo(x-rx+cut,y+ry);path.lineTo(x-rx,y+ry-cut);path.lineTo(x-rx,y-ry+cut);path.close();c.drawPath(path,p);
  }
  private void panel(android.graphics.Canvas c,int i,float x,float y,float rx,float ry,String name,String val){
   centers[i][0]=x;centers[i][1]=y;hit[i].set(x-rx,y-ry,x+rx,y+ry);
   p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(0xE8171116);polygon(c,x,y,rx,ry,Math.min(13,rx*.22f));
   p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1.4f);p.setColor(i==4?0xFFFFB94F:0xFF8D4B2D);polygon(c,x,y,rx,ry,Math.min(13,rx*.22f));
   // Compact live data stays inside each hex module.
   p.setStyle(android.graphics.Paint.Style.FILL);p.setTextAlign(android.graphics.Paint.Align.CENTER);
   p.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));
   p.setColor(0xFFD49A59);p.setTextSize(9);drawCenteredFit(c,name,x,y-5,rx*1.65f);
   p.setColor(0xFFFFE0A6);p.setTextSize(12);drawCenteredFit(c,val,x,y+12,rx*1.65f);
  }
  private void drawCenteredFit(android.graphics.Canvas c,String text,float x,float y,float maxWidth){
   float width=p.measureText(text);if(width>maxWidth&&width>0)p.setTextScaleX(maxWidth/width);
   c.drawText(text,x,y,p);p.setTextScaleX(1f);
  }
  @Override protected void onDraw(android.graphics.Canvas c){
   super.onDraw(c);float w=getWidth(),h=getHeight();cx=w/2;cy=h/2;float density=getResources().getDisplayMetrics().density;scale=Math.min(density,Math.min(w/372f,h/520f));
   c.save();c.translate(cx,cy);c.scale(scale,scale);
   p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(1);p.setColor(0x332A7890);
   for(int i=0;i<3;i++)c.drawCircle(0,0,105+i*12,p);
   float pulse=.5f+.5f*(float)Math.sin((SystemClock.uptimeMillis()-started)/550.0);
   p.setColor(0x44FF8A32);p.setStrokeWidth(2);c.drawCircle(0,0,92+pulse*4,p);
   float[][] pos={{-78,-205},{78,-205},{-135,0},{135,0},{-78,205},{78,205}};
   String[] dynamic=liveValues;
   for(int i=0;i<6;i++)panel(c,i,pos[i][0],pos[i][1],i==2||i==3?46:48,38,names[i],dynamic[i]);
   p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(0xFF1D1110);polygon(c,0,0,78,91,22);
   p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(2);p.setColor(0xFFFFB53F);polygon(c,0,0,78,91,22);
   p.setStrokeWidth(1);p.setColor(0xFFFF572D);polygon(c,0,0,68,80,18);
   float spin=(SystemClock.uptimeMillis()-started)/18f;
   p.setColor(0xFFFFC45A);p.setStrokeWidth(2.5f);android.graphics.RectF arc=new android.graphics.RectF(-56,-65,56,65);c.drawArc(arc,spin%360,105,false,p);
   p.setStyle(android.graphics.Paint.Style.FILL);p.setColor(0xFFB52C1D);c.drawCircle(0,0,34,p);p.setColor(0xFFFFD36A);c.drawCircle(0,0,23,p);p.setColor(0xFFFFF0C9);c.drawCircle(0,0,10,p);
   p.setTextAlign(android.graphics.Paint.Align.CENTER);p.setTextSize(8);p.setColor(0xFFFFD99A);c.drawText("J.A.R.V.I.S",0,115,p);
   c.restore();postInvalidateDelayed(70);
  }
  void updateTelemetry(){
   String[] v={"--%","--%","-- GB","OFFLINE","TAP","TAP"};
   try{Intent b=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(b!=null){int l=b.getIntExtra("level",-1),s=b.getIntExtra("scale",100);v[0]=(l*100/Math.max(1,s))+"%";}
   ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);long total=mi.totalMem/1048576,used=total-mi.availMem/1048576;v[2]=(used/1024)+"/"+(total/1024)+"G";
   double load=0;try{java.io.BufferedReader r=new java.io.BufferedReader(new java.io.FileReader("/proc/loadavg"));String line=r.readLine();r.close();if(line!=null)load=Double.parseDouble(line.split(" ")[0]);}catch(Exception ignored){}v[1]=Math.min(100,(int)(load/Math.max(1,Runtime.getRuntime().availableProcessors())*100))+"%";
   android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);android.net.Network n=cm.getActiveNetwork();android.net.NetworkCapabilities nc=n==null?null:cm.getNetworkCapabilities(n);v[3]=nc==null?"OFFLINE":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)?"WI-FI":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)?"MOBILE":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)?"ETHERNET":"ONLINE";v[4]="TAP TO TALK";v[5]="TAP TO CTRL";
   }catch(Exception ignored){}liveValues=v;
  }
  @Override public boolean onTouchEvent(android.view.MotionEvent e){
   if(e.getAction()==MotionEvent.ACTION_UP){float lx=(e.getX()-cx)/scale,ly=(e.getY()-cy)/scale;
    int selected=-1;float best=Float.MAX_VALUE;for(int i=0;i<6;i++){float dx=lx-centers[i][0],dy=ly-centers[i][1],d=dx*dx+dy*dy;if(hit[i].contains(lx,ly)&&d<best){best=d;selected=i;}}
    if(selected==0)run("battery");else if(selected==1)run("cpu");else if(selected==2)run("memory");else if(selected==3)run("network");else if(selected==4)listen();else if(selected==5)startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    return true;
   }return true;
  }
 }
 private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));t.setIncludeFontPadding(true);t.setMaxLines(2);t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;}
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
