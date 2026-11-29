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
import android.util.TypedValue;
import com.boyoffi9.scifikit.HudFrameView;
import com.boyoffi9.scifikit.NeonButtonView;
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
 private boolean pendingTorchState=false;
 private AudioManager audio;
 private android.content.SharedPreferences prefs;
 private LinearLayout root,historyBox;
 private static final int SPEECH=101, AUDIO=102, CAMERA_PERMISSION=103, WAKEWORD_AUDIO=104;

 @Override public void onCreate(Bundle b) {
  super.onCreate(b);
  if (getIntent()!=null && "com.zum.jarvis.WAKE_WORD".equals(getIntent().getAction())) {
   openChatFromWakeWord();
   return;
  }
  getWindow().setStatusBarColor(0xFF061321);
  getWindow().setNavigationBarColor(0xFF061321);
  audio=(AudioManager)getSystemService(AUDIO_SERVICE);
  camera=(CameraManager)getSystemService(CAMERA_SERVICE);
  prefs=getSharedPreferences("jarvis_memory",MODE_PRIVATE);
  try { for(String id:camera.getCameraIdList()) if(Boolean.TRUE.equals(camera.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))){cameraId=id;break;} } catch(Exception ignored){}
  tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS){int r=tts.setLanguage(Locale.getDefault());if(r==TextToSpeech.LANG_MISSING_DATA||r==TextToSpeech.LANG_NOT_SUPPORTED)tts.setLanguage(Locale.US);}});
  build();
  showStartupAnimation();
  String pending=getIntent().getStringExtra("jarvis_command");
  if(pending!=null&&!pending.trim().isEmpty())root.post(()->run(pending));
 }

 @Override protected void onNewIntent(Intent intent) {
  super.onNewIntent(intent);
  setIntent(intent);
  if (intent!=null && "com.zum.jarvis.WAKE_WORD".equals(intent.getAction())) openChatFromWakeWord();
  else if(intent!=null&&intent.hasExtra("jarvis_command")){String command=intent.getStringExtra("jarvis_command");if(command!=null)root.post(()->run(command));}
 }

 private void openChatFromWakeWord() {
  Intent chat=new Intent(this,ChatActivity.class);
  chat.putExtra("start_recording",true);
  chat.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
  startActivity(chat);
  finish();
 }

 private HexHudView hexHud;
 private int dp(float value){return (int)(value*getResources().getDisplayMetrics().density+0.5f);}
 private float sp(float value){return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,value,getResources().getDisplayMetrics());}
 private void build(){
  getWindow().setStatusBarColor(0xFF061321);
  getWindow().setNavigationBarColor(0xFF061321);
  root=new LinearLayout(this);
  root.setOrientation(1);
  root.setGravity(Gravity.CENTER_HORIZONTAL);
  root.setPadding(dp(10),dp(5),dp(10),dp(6));
  root.setBackgroundColor(0xFF061321);
  root.setClipChildren(false);

  TextView title=label("J.A.R.V.I.S",25,0xFF59C7FF);
  title.setGravity(Gravity.CENTER);
  title.setMaxLines(1);
  title.setIncludeFontPadding(false);
  title.setLineSpacing(0f,1f);
  title.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));
  title.setLetterSpacing(.10f);
  root.addView(title,new LinearLayout.LayoutParams(-1,dp(42)));

  TextView sub=label("PERSONAL AI SYSTEM",9,0xFF76AFCB);
  sub.setGravity(Gravity.CENTER);
  sub.setMaxLines(1);
  sub.setIncludeFontPadding(false);
  sub.setLetterSpacing(.10f);
  root.addView(sub,new LinearLayout.LayoutParams(-1,dp(16)));

  HudFrameView statusFrame=new HudFrameView(this);
  statusFrame.setAccentColor(0xFF39BFFF);
  statusFrame.setFillColor(0xFF0A1C2B);
  statusFrame.setScanlines(false);
  statusFrame.setSweep(true);
  statusFrame.setPadding(dp(8),dp(2),dp(8),dp(2));
  state=label("● SYSTEM ONLINE  /  LOCAL MODE",10,0xFF59C7FF);
  state.setGravity(Gravity.CENTER);
  state.setMaxLines(1);
  state.setIncludeFontPadding(false);
  statusFrame.addView(state,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
  root.addView(statusFrame,new LinearLayout.LayoutParams(-1,dp(31)));

  hexHud=new HexHudView(this);
  LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(-1,0,1f);
  hp.setMargins(0,dp(2),0,dp(2));
  root.addView(hexHud,hp);

  HudFrameView responseFrame=new HudFrameView(this);
  responseFrame.setAccentColor(0xFF238BC4);
  responseFrame.setFillColor(0xFF081827);
  responseFrame.setScanlines(false);
  responseFrame.setSweep(false);
  responseFrame.setPadding(dp(10),dp(5),dp(10),dp(5));
  answer=label("JARVIS READY. AWAITING YOUR COMMAND.",13,0xFFDDF5FF);
  answer.setGravity(Gravity.CENTER);
  answer.setMaxLines(2);
  answer.setIncludeFontPadding(false);
  responseFrame.addView(answer,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
  root.addView(responseFrame,new LinearLayout.LayoutParams(-1,dp(46)));

  input=new EditText(this);
  input.setSingleLine(true);
  input.setTextColor(0xFFE5F7FF);
  input.setHintTextColor(0xFF7DA9C0);
  input.setHint("ENTER COMMAND");
  input.setTextSize(16);
  input.setIncludeFontPadding(false);
  input.setLetterSpacing(.04f);
  input.setPadding(dp(14),0,dp(14),0);
  input.setImeOptions(EditorInfo.IME_ACTION_SEND);
  android.graphics.drawable.GradientDrawable inputBg=new android.graphics.drawable.GradientDrawable();
  inputBg.setColor(0xFF091B2A);
  inputBg.setCornerRadius(dp(6));
  inputBg.setStroke(dp(1),0xFF238BC4);
  input.setBackground(inputBg);
  root.addView(input,new LinearLayout.LayoutParams(-1,dp(50)));
  input.setOnEditorActionListener((v,action,event)->{run(input.getText().toString());return true;});

  LinearLayout controls=new LinearLayout(this);
  controls.setOrientation(0);
  controls.setGravity(Gravity.CENTER);
  root.addView(controls,new LinearLayout.LayoutParams(-1,dp(55)));
  addBottomControl(controls,"EXECUTE",()->run(input.getText().toString()),true);
  addBottomControl(controls,"VOICE",this::listen,false);
  addBottomControl(controls,"OPTIONS",()->showOptionsDialog(),false);
  addBottomControl(controls,"LOG",()->showHistoryDialog(),false);

  setContentView(root);
  refreshHexHud();
  hudHandler.post(hudRefresh);
  root.setAlpha(0f);
  root.setTranslationY(dp(8));
  root.animate().alpha(1f).translationY(0f).setDuration(420).setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
 }

 private void showStartupAnimation(){
  android.view.ViewGroup decor=(android.view.ViewGroup)getWindow().getDecorView();
  BootIntroView intro=new BootIntroView(this);
  decor.addView(intro,new android.view.ViewGroup.LayoutParams(-1,-1));
 }
 private class BootIntroView extends View{
  private final android.graphics.Paint p=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
  private final long started=SystemClock.uptimeMillis();
  private final android.graphics.Path hex=new android.graphics.Path();
  BootIntroView(Context c){super(c);setLayerType(View.LAYER_TYPE_HARDWARE,null);setClickable(true);setFocusable(true);}
  @Override protected void onDraw(android.graphics.Canvas c){
   super.onDraw(c);
   float elapsed=(SystemClock.uptimeMillis()-started)/1000f;
   float w=getWidth(),h=getHeight(),cx=w/2f,cy=h*.43f;
   float fade=elapsed>3.72f?Math.max(0f,1f-(elapsed-3.72f)/.28f):1f;
   c.drawColor(0xFF030914);
   p.setStyle(android.graphics.Paint.Style.FILL);
   p.setShader(new android.graphics.RadialGradient(cx,cy,Math.max(w,h)*.7f,new int[]{0xFF10283B,0xFF071321,0xFF030914},null,android.graphics.Shader.TileMode.CLAMP));
   c.drawRect(0,0,w,h,p);p.setShader(null);
   // Fine energy haze and central spark.
   float pulse=.5f+.5f*(float)Math.sin(elapsed*8f);
   p.setColor(0x3339DFFF);p.setStyle(android.graphics.Paint.Style.FILL);
   c.drawCircle(cx,cy,dp(18)+dp(26)*pulse,p);
   if(elapsed<1.05f){
    float a=Math.min(1f,elapsed/.18f);
    p.setColor(0xFFBDF8FF);p.setAlpha((int)(255*a));
    c.drawCircle(cx,cy,dp(2)+dp(5)*pulse,p);
    p.setAlpha(255);
    p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(dp(1.5f));
    c.drawCircle(cx,cy,dp(7)+elapsed*dp(27),p);
   }
   // Hexagon assembles as a traced electric outline.
   if(elapsed>.45f){
    float t=Math.min(1f,(elapsed-.45f)/1.05f);
    float r=dp(104);
    float[] xs=new float[7],ys=new float[7];
    for(int i=0;i<6;i++){double a=-Math.PI/2+i*Math.PI/3;xs[i]=cx+(float)Math.cos(a)*r;ys[i]=cy+(float)Math.sin(a)*r;}
    xs[6]=xs[0];ys[6]=ys[0];
    p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(dp(2.4f));p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
    p.setColor(0xFF39DFFF);p.setShadowLayer(dp(12),0,0,0xCC20CFFF);
    float total=0;for(int i=0;i<6;i++)total+=Math.hypot(xs[i+1]-xs[i],ys[i+1]-ys[i]);
    float remain=total*t;
    for(int i=0;i<6&&remain>0;i++){float len=(float)Math.hypot(xs[i+1]-xs[i],ys[i+1]-ys[i]);float part=Math.min(1f,remain/len);c.drawLine(xs[i],ys[i],xs[i]+(xs[i+1]-xs[i])*part,ys[i]+(ys[i+1]-ys[i])*part,p);remain-=len;}
    p.clearShadowLayer();
   }
   // Circular energy ring and metallic A emblem form in the center.
   if(elapsed>1.35f){
    float t=Math.min(1f,(elapsed-1.35f)/1.15f);
    float radius=dp(73);
    p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(dp(2));
    p.setColor(0xFF5DE6FF);p.setShadowLayer(dp(10),0,0,0xCC21CFFF);
    android.graphics.RectF ring=new android.graphics.RectF(cx-radius,cy-radius,cx+radius,cy+radius);
    c.drawArc(ring,-90,360*t,false,p);p.clearShadowLayer();
    if(t>.42f){
     float q=Math.min(1f,(t-.42f)/.58f);
     android.graphics.Path a=new android.graphics.Path();
     a.moveTo(cx,cy-dp(43));a.lineTo(cx+dp(36),cy+dp(37));a.lineTo(cx+dp(17),cy+dp(37));a.lineTo(cx,cy-dp(3));a.lineTo(cx-dp(17),cy+dp(37));a.lineTo(cx-dp(36),cy+dp(37));a.close();
     p.setStyle(android.graphics.Paint.Style.FILL);
     p.setShader(new android.graphics.LinearGradient(cx,cy-dp(43),cx,cy+dp(37),new int[]{0xFFE9FFFF,0xFF75E8FF,0xFF1D91C8},null,android.graphics.Shader.TileMode.CLAMP));
     p.setAlpha((int)(255*q));c.drawPath(a,p);p.setShader(null);p.setAlpha(255);
     p.setStyle(android.graphics.Paint.Style.STROKE);p.setStrokeWidth(dp(3));p.setColor(0xFFDBFAFF);c.drawLine(cx-dp(17),cy+dp(10),cx+dp(17),cy+dp(10),p);
    }
   }
   // Wordmark and system-online confirmation.
   if(elapsed>2.55f){
    float q=Math.min(1f,(elapsed-2.55f)/.55f);
    p.setAlpha((int)(255*q));p.setStyle(android.graphics.Paint.Style.FILL);p.setTextAlign(android.graphics.Paint.Align.CENTER);
    p.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));p.setTextSize(sp(29));p.setColor(0xFFE5FAFF);
    c.drawText("J.A.R.V.I.S",cx,cy+dp(145),p);
    p.setTextSize(sp(10));
    p.setColor(0xFF72DFFF);c.drawText("PERSONAL AI SYSTEM",cx,cy+dp(165),p);
    if(elapsed>3.35f){p.setTextSize(sp(12));p.setColor(0xFFB7F8FF);c.drawText("SYSTEM ONLINE",cx,cy+dp(205),p);}
    p.setAlpha(255);
   }
   if(elapsed<4.05f)postInvalidateDelayed(16);
   else{android.view.ViewParent parent=getParent();if(parent instanceof android.view.ViewGroup)((android.view.ViewGroup)parent).removeView(this);}
  }
 }

 private void addBottomControl(LinearLayout row,String text,Runnable action,boolean primary){
  NeonButtonView b=new NeonButtonView(this);
  b.setText(text);
  b.setTextSizePx(sp(11));
  b.setAccentColor(primary?0xFF39BFFF:0xFF176F9F);
  b.setLabelColor(0xFFDDF5FF);
  b.setContentDescription(text);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1f);
  p.setMargins(dp(3),dp(3),dp(3),dp(3));
  row.addView(b,p);
  b.setOnClickListener(v->action.run());
 }
 private void showOptionsDialog(){
  String[] names={"Battery","CPU load","Memory","Network"};
  String[] vals=hexHud==null?new String[]{"--","--","--","--"}:hexHud.liveValues;
  StringBuilder details=new StringBuilder("SYSTEM TELEMETRY\n");
  for(int i=0;i<4;i++)details.append(names[i]).append(":  ").append(vals[i]).append("\n");
  new AlertDialog.Builder(this).setTitle("J.A.R.V.I.S  /  OPTIONS").setMessage(details.toString())
   .setItems(new String[]{"Battery status","Voice control","Phone accessibility","Command history","App permissions","Start Hey JARVIS wake word","Stop wake word","Offline AI chat","Long-term memory","Reminders & routines"},(d,which)->{
    if(which==0)run("battery"); else if(which==1)listen(); else if(which==2)startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); else if(which==3)showHistoryDialog(); else if(which==4)startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))); else if(which==5)startWakeWord(); else if(which==6)stopWakeWord(); else if(which==7)startActivity(new Intent(this, ChatActivity.class)); else if(which==8)showMemoryDialog(); else showAutomationDialog();
   }).setNegativeButton("CLOSE",null).show();
 }
 private void startWakeWord(){
  if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
   requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},WAKEWORD_AUDIO);
   return;
  }
  try{
   Intent service=new Intent(this,WakeWordService.class);
   if(Build.VERSION.SDK_INT>=26)startForegroundService(service);else startService(service);
   say("Hey JARVIS wake-word detection is starting. It runs locally on this phone.");
  }catch(Exception e){say("Could not start wake-word detection: "+e.getMessage());}
 }
 private void stopWakeWord(){
  stopService(new Intent(this,WakeWordService.class));
  say("Wake-word detection stopped.");
 }

 private void showMemoryDialog(){
  java.util.List<String> notes=JarvisMemory.get(this);
  String body=notes.isEmpty()?"No saved memories yet.":android.text.TextUtils.join("\n\n",notes);
  new AlertDialog.Builder(this).setTitle("JARVIS / LONG-TERM MEMORY").setMessage(body)
   .setPositiveButton("ADD NOTE",(d,w)->{EditText e=new EditText(this);e.setHint("Remember that…");new AlertDialog.Builder(this).setTitle("Save a memory").setView(e).setPositiveButton("SAVE",(x,y)->{int n=JarvisMemory.add(this,e.getText().toString());say("Saved. I now have "+n+" memories.");}).setNegativeButton("CANCEL",null).show();})
   .setNeutralButton("CLEAR ALL",(d,w)->new AlertDialog.Builder(this).setTitle("Clear all saved memories?").setMessage("This does not delete chat history.").setPositiveButton("CLEAR",(x,y)->{JarvisMemory.clear(this);say("All saved memories cleared.");}).setNegativeButton("CANCEL",null).show())
   .setNegativeButton("CLOSE",null).show();
 }
 private void showAutomationDialog(){
  new AlertDialog.Builder(this).setTitle("JARVIS / AUTOMATIONS").setMessage(JarvisAutomation.list(this))
   .setPositiveButton("NEW REMINDER",(d,w)->{LinearLayout box=new LinearLayout(this);box.setOrientation(1);EditText titleField=new EditText(this);titleField.setHint("What should I remind you?");EditText minutesField=new EditText(this);minutesField.setHint("In how many minutes?");minutesField.setInputType(2);box.addView(titleField);box.addView(minutesField);new AlertDialog.Builder(this).setTitle("Create reminder").setView(box).setPositiveButton("SCHEDULE",(x,y)->{try{long mins=Long.parseLong(minutesField.getText().toString());if(JarvisAutomation.remindIn(this,titleField.getText().toString(),mins*60000L)!=null)say("Reminder scheduled.");else say("Enter a reminder and a delay.");}catch(Exception ex){say("Enter the delay in minutes.");}}).setNegativeButton("CANCEL",null).show();})
   .setNeutralButton("CANCEL ALL",(d,w)->new AlertDialog.Builder(this).setTitle("Cancel all reminders?").setPositiveButton("CANCEL ALL",(x,y)->say(JarvisAutomation.cancelAll(this)+" reminder(s) cancelled.")).setNegativeButton("KEEP",null).show())
   .setNegativeButton("CLOSE",null).show();
 }
 private boolean handleAutomationCommand(String raw){
  String s=raw.trim();
  if(s.equalsIgnoreCase("list reminders")||s.equalsIgnoreCase("show reminders")||s.equalsIgnoreCase("my reminders")){say(JarvisAutomation.list(this));return true;}
  if(s.equalsIgnoreCase("cancel reminders")||s.equalsIgnoreCase("cancel all reminders")){say(JarvisAutomation.cancelAll(this)+" reminder(s) cancelled.");return true;}
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)^remind me to (.+) in (\\d+)\\s*(seconds?|minutes?|hours?|days?)$").matcher(s);
  if(m.matches()){long amount=Long.parseLong(m.group(2));String unit=m.group(3).toLowerCase(Locale.ROOT);long factor=unit.startsWith("second")?1000L:unit.startsWith("minute")?60000L:unit.startsWith("hour")?3600000L:86400000L;String id=JarvisAutomation.remindIn(this,m.group(1),amount*factor);say(id==null?"I couldn't schedule that reminder.":"Reminder scheduled: "+m.group(1)+".");return true;}
  m=java.util.regex.Pattern.compile("(?i)^every day at (\\d{1,2}):(\\d{2}) remind me to (.+)$").matcher(s);
  if(m.matches()){int hour=Integer.parseInt(m.group(1)),minute=Integer.parseInt(m.group(2));String id=JarvisAutomation.remindDaily(this,m.group(3),hour,minute);say(id==null?"Use a valid 24-hour time, like 08:30.":"Daily routine scheduled for "+String.format(Locale.getDefault(),"%02d:%02d",hour,minute)+".");return true;}
  return false;
 }
 private void showHistoryDialog(){String h=prefs.getString("history","No commands yet.");new AlertDialog.Builder(this).setTitle("JARVIS COMMAND LOG").setMessage(h).setPositiveButton("CLOSE",null).setNeutralButton("CLEAR",(d,w)->{prefs.edit().remove("history").apply();}).show();}
 private void showHexBoot(){
  TextView boot=label("STARK INDUSTRIES  /  SYSTEM ONLINE",12,0xFF59C7FF);boot.setGravity(Gravity.CENTER);boot.setBackgroundColor(0xFF061321);root.addView(boot,0,new LinearLayout.LayoutParams(-1,0));
  boot.setAlpha(0f);boot.animate().alpha(1f).setDuration(280).withEndAction(()->boot.animate().alpha(0f).setStartDelay(420).setDuration(350).withEndAction(()->root.removeView(boot)).start()).start();
 }
 private final Handler hudHandler=new Handler(Looper.getMainLooper());
 private final Runnable hudRefresh=new Runnable(){public void run(){refreshHexHud();hudHandler.postDelayed(this,1500);}};
 private void refreshHexHud(){if(hexHud!=null)hexHud.updateTelemetry();}

 private class HexHudView extends FrameLayout{
  private final HexTile[] tiles=new HexTile[6];
  private final String[] names={"BATTERY","CPU LOAD","MEMORY","NETWORK","VOICE","PHONE"};
  private String[] liveValues={"--%","--%","-- GB","OFFLINE","TAP TO TALK","TAP TO CTRL"};
  private final ReactorView reactor;
  private int tileW,tileH,reactorW,reactorH;
  private float fit=1f;

  HexHudView(Context c){
   super(c);
   setClipChildren(false);
   setClipToPadding(false);
   setBackgroundColor(0xFF061321);
   for(int i=0;i<6;i++){
    final int index=i;
    tiles[i]=new HexTile(c,names[i],liveValues[i],i==4);
    tiles[i].setOnClickListener(v->{
     if(index==0)run("battery");
     else if(index==1)run("cpu");
     else if(index==2)run("memory");
     else if(index==3)run("network");
     else if(index==4)listen();
     else startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    });
    addView(tiles[i]);
   }
   reactor=new ReactorView(c);
   addView(reactor);
   setContentDescription("JARVIS six-module system HUD");
  }

  @Override protected void onMeasure(int widthMeasureSpec,int heightMeasureSpec){
   int w=MeasureSpec.getSize(widthMeasureSpec);
   int h=MeasureSpec.getSize(heightMeasureSpec);
   if(w<=0)w=dp(360);
   if(h<=0)h=dp(430);
   // Regular flat-top hexagons: size the complete six-cell ring to fit the HUD.
   tileW=Math.round(Math.min(w*.48f,h*.37f));
   tileH=Math.round(tileW*.8660254f);
   reactorW=Math.round(tileW*.72f);
   reactorH=Math.round(tileH*.72f);
   int tileWSpec=MeasureSpec.makeMeasureSpec(tileW,MeasureSpec.EXACTLY);
   int tileHSpec=MeasureSpec.makeMeasureSpec(tileH,MeasureSpec.EXACTLY);
   for(HexTile tile:tiles)tile.measure(tileWSpec,tileHSpec);
   reactor.measure(MeasureSpec.makeMeasureSpec(reactorW,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(reactorH,MeasureSpec.EXACTLY));
   setMeasuredDimension(resolveSize(w,widthMeasureSpec),resolveSize(h,heightMeasureSpec));
  }

  @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
   int w=r-l,h=b-t;
   float cx=w/2f,cy=h/2f;
   float xSide=tileW*.75f;
   float ySide=tileH*.50f;
   float yTop=tileH;
   // Exact edge-sharing honeycomb ring: adjacent hexagons meet without overlapping.
   place(0,cx,cy-yTop);
   place(1,cx+xSide,cy-ySide);
   place(2,cx+xSide,cy+ySide);
   place(3,cx,cy+yTop);
   place(4,cx-xSide,cy+ySide);
   place(5,cx-xSide,cy-ySide);
   reactor.layout(Math.round(cx-reactorW/2f),Math.round(cy-reactorH/2f),Math.round(cx+reactorW/2f),Math.round(cy+reactorH/2f));
   // Reactor stays behind every tappable hexagon; the spacing above prevents overlap.
   bringChildToFront(reactor);
  }

  private void place(int index,float centerX,float centerY){
   int left=Math.round(centerX-tileW/2f),top=Math.round(centerY-tileH/2f);
   tiles[index].layout(left,top,left+tileW,top+tileH);
  }

  void updateTelemetry(){
   String[] v={"--%","--%","-- GB","OFFLINE","TAP TO TALK","TAP TO CTRL"};
   try{
    Intent battery=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    if(battery!=null){
     int level=battery.getIntExtra("level",-1),scale=battery.getIntExtra("scale",100);
     v[0]=(level*100/Math.max(1,scale))+"%";
    }
    ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();
    ((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
    long total=mi.totalMem/1048576,used=total-mi.availMem/1048576;
    v[2]=(used/1024)+"/"+(total/1024)+"G";
    double load=0;
    try{
     java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.FileReader("/proc/loadavg"));
     String line=reader.readLine();reader.close();
     if(line!=null)load=Double.parseDouble(line.split(" ")[0]);
    }catch(Exception ignored){}
    v[1]=Math.min(100,(int)(load/Math.max(1,Runtime.getRuntime().availableProcessors())*100))+"%";
    android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
    android.net.Network network=cm.getActiveNetwork();
    android.net.NetworkCapabilities nc=network==null?null:cm.getNetworkCapabilities(network);
    v[3]=nc==null?"OFFLINE":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)?"WI-FI":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)?"MOBILE":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)?"ETHERNET":"ONLINE";
   }catch(Exception ignored){}
   liveValues=v;
   for(int i=0;i<6;i++)tiles[i].setValue(v[i]);
  }
 }

 private class HexTile extends FrameLayout{
  private final TextView heading;
  private final TextView value;
  HexTile(Context c,String title,String initial,boolean highlight){
   super(c);
   setLayerType(View.LAYER_TYPE_SOFTWARE,null);
   setBackground(new HexagonDrawable(highlight?0xFFB4EAFF:0xFF59C7FF,0xFF0B4B70));
   setPadding(dp(10),dp(8),dp(10),dp(8));
   setClickable(true);
   setFocusable(true);
   LinearLayout content=new LinearLayout(c);
   content.setOrientation(1);
   content.setGravity(Gravity.CENTER);
   heading=new TextView(c);
   heading.setText(title);
   heading.setTextColor(0xFF72BDE5);
   heading.setTextSize(10);
   heading.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));
   heading.setGravity(Gravity.CENTER);
   heading.setSingleLine(true);
   heading.setIncludeFontPadding(false);
   value=new TextView(c);
   value.setText(initial);
   value.setTextColor(0xFFDDF5FF);
   value.setTextSize(15);
   value.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));
   value.setGravity(Gravity.CENTER);
   value.setSingleLine(true);
   value.setIncludeFontPadding(false);
   value.setEllipsize(android.text.TextUtils.TruncateAt.END);
   content.addView(heading,new LinearLayout.LayoutParams(-1,dp(19)));
   content.addView(value,new LinearLayout.LayoutParams(-1,dp(24)));
   addView(content,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
   setContentDescription(title+" "+initial);
  }
  void setValue(String v){value.setText(v);setContentDescription(heading.getText()+" "+v);}
 }

 private class HexagonDrawable extends android.graphics.drawable.Drawable{
  private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
  private final android.graphics.Path path=new android.graphics.Path();
  private final android.graphics.Path inner=new android.graphics.Path();
  private final int strokeColor,fillColor;
  HexagonDrawable(int stroke,int fill){strokeColor=stroke;fillColor=fill;}
  private void makeHex(android.graphics.Path p,float left,float top,float right,float bottom,float cut){
   p.reset();float h=bottom-top;
   p.moveTo(left+cut,top);p.lineTo(right-cut,top);p.lineTo(right,top+h*.5f);
   p.lineTo(right-cut,bottom);p.lineTo(left+cut,bottom);p.lineTo(left,top+h*.5f);p.close();
  }
  @Override public void draw(android.graphics.Canvas canvas){
   android.graphics.Rect b=getBounds();
   float w=b.width(),h=b.height(),cut=w*.23f,inset=dp(4);
   makeHex(path,b.left,b.top,b.right,b.bottom,cut);
   // Deep cast shadow gives each module physical lift from the dark HUD.
   paint.setShader(null);paint.setStyle(android.graphics.Paint.Style.FILL);
   paint.setColor(0xFF061321);paint.setShadowLayer(dp(7),0,dp(4),0xCC000000);
   canvas.drawPath(path,paint);paint.clearShadowLayer();
   // Brushed red metal: dark edges, warm red center, narrow reflected highlight.
   paint.setShader(new android.graphics.LinearGradient(0,b.top,0,b.bottom,
     new int[]{0xFFFF765F,0xFFB92720,0xFF76130F,0xFF3B0909},
     new float[]{0f,.20f,.68f,1f},android.graphics.Shader.TileMode.CLAMP));
   canvas.drawPath(path,paint);paint.setShader(null);
   // Gold outer shell with a darker lower edge.
   paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
   paint.setStrokeWidth(dp(3.2f));paint.setColor(0xFF70400F);canvas.drawPath(path,paint);
   paint.setStrokeWidth(dp(1.8f));paint.setColor(strokeColor);canvas.drawPath(path,paint);
   // Inset metallic-red bevel and inner shadow line.
   makeHex(inner,b.left+inset,b.top+inset,b.right-inset,b.bottom-inset,Math.max(dp(2),cut-inset*.55f));
   paint.setStrokeWidth(dp(1));paint.setColor(0x99FFB18A);canvas.drawPath(inner,paint);
   // Top-edge specular reflection.
   paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(dp(1.2f));
   paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);paint.setColor(0xCCFFE0A0);
   canvas.drawLine(b.left+cut+dp(5),b.top+dp(2),b.right-cut-dp(5),b.top+dp(2),paint);
   // Subtle lower bevel makes the face look machined, not printed.
   paint.setStrokeWidth(dp(1));paint.setColor(0xAA3B0806);
   canvas.drawLine(b.left+cut+dp(7),b.bottom-dp(2),b.right-cut-dp(7),b.bottom-dp(2),paint);
   paint.setStrokeCap(android.graphics.Paint.Cap.BUTT);paint.setStyle(android.graphics.Paint.Style.FILL);
  }
  @Override public void setAlpha(int alpha){}
  @Override public void setColorFilter(android.graphics.ColorFilter colorFilter){}
  @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
 }

 private class ReactorView extends View{
  private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
  private final android.graphics.RectF arc=new android.graphics.RectF();
  private final long started=SystemClock.uptimeMillis();
  ReactorView(Context c){super(c);setLayerType(View.LAYER_TYPE_HARDWARE,null);setContentDescription("Animated JARVIS arc reactor core");}
  @Override protected void onDraw(android.graphics.Canvas canvas){
   super.onDraw(canvas);
   float cx=getWidth()/2f,cy=getHeight()/2f;
   float radius=Math.min(getWidth()*.39f,getHeight()*.34f);
   canvas.save();
   canvas.translate(cx,cy);
   paint.setStyle(android.graphics.Paint.Style.STROKE);
   paint.setStrokeWidth(dp(2));
   paint.setColor(0x886A9AAE);
   canvas.drawCircle(0,0,radius*1.42f,paint);
   paint.setStrokeWidth(dp(1));
   paint.setColor(0xFF65B7D2);
   canvas.drawCircle(0,0,radius*1.22f,paint);
   paint.setStrokeWidth(dp(3));
   paint.setColor(0xFF4DDCFF);
   arc.set(-radius,-radius,radius,radius);
   float spin=(SystemClock.uptimeMillis()-started)/18f;
   canvas.drawArc(arc,spin%360,238,false,paint);
   paint.setColor(0xFFB9F4FF);
   arc.set(-radius*1.13f,-radius*1.13f,radius*1.13f,radius*1.13f);
   canvas.drawArc(arc,-spin*1.25f,105,false,paint);
   paint.setStrokeWidth(dp(1));
   paint.setColor(0xFF6ABFD8);
   for(int i=0;i<36;i++){
    double angle=Math.PI*2*i/36;
    float x1=(float)Math.cos(angle)*radius*1.27f;
    float y1=(float)Math.sin(angle)*radius*1.27f;
    float x2=(float)Math.cos(angle)*radius*(i%3==0?1.43f:1.36f);
    float y2=(float)Math.sin(angle)*radius*(i%3==0?1.43f:1.36f);
    canvas.drawLine(x1,y1,x2,y2,paint);
   }
   paint.setStyle(android.graphics.Paint.Style.FILL);
   paint.setColor(0xFF102C3A);
   canvas.drawCircle(0,0,radius*.76f,paint);
   paint.setStyle(android.graphics.Paint.Style.STROKE);
   paint.setStrokeWidth(dp(2));
   paint.setColor(0xFF7CEBFF);
   canvas.drawCircle(0,0,radius*.66f,paint);
   paint.setStyle(android.graphics.Paint.Style.FILL);
   paint.setColor(0xFF39CFFF);
   canvas.drawCircle(0,0,radius*.33f,paint);
   paint.setColor(0xFFE8FCFF);
   canvas.drawCircle(0,0,radius*.14f,paint);
   paint.setTextAlign(android.graphics.Paint.Align.CENTER);
   paint.setTypeface(android.graphics.Typeface.create("sans-serif-condensed",android.graphics.Typeface.BOLD));
   paint.setTextSize(sp(10));
   paint.setColor(0xFFB9F4FF);
   canvas.drawText("J.A.R.V.I.S",0,radius*1.72f,paint);
   canvas.restore();
   postInvalidateDelayed(60);
  }
 }
 private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setTypeface(android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.NORMAL));t.setIncludeFontPadding(true);t.setMaxLines(2);t.setEllipsize(android.text.TextUtils.TruncateAt.END);return t;}
 private void say(String s){answer.setText(s);state.setText("● JARVIS RESPONSE");if(tts!=null)tts.speak(s,TextToSpeech.QUEUE_FLUSH,null,"jarvis");}
 private void saveHistory(String command){String old=prefs.getString("history","");String next=command+(old.isEmpty()?"":"\n"+old);String[] lines=next.split("\n");StringBuilder b=new StringBuilder();for(int i=0;i<Math.min(5,lines.length);i++){if(i>0)b.append("\n");b.append(lines[i]);}prefs.edit().putString("history",b.toString()).apply();refreshHistory();}
 private void refreshHistory(){if(historyBox==null)return;historyBox.removeAllViews();String h=prefs.getString("history","");if(h.isEmpty())h="No commands yet.";TextView t=label(h,12,0xFFBDEBFF);t.setPadding(5,6,5,6);historyBox.addView(t);}
 private void listen(){if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},AUDIO);return;}Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_PROMPT,"JARVIS is listening");try{startActivityForResult(i,SPEECH);}catch(Exception e){say("Speech recognition is not available on this device.");}}
 @Override protected void onActivityResult(int r,int c,Intent d){super.onActivityResult(r,c,d);if(r==SPEECH&&c==RESULT_OK&&d!=null){ArrayList<String>a=d.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(a!=null&&!a.isEmpty())run(a.get(0));}}
 @Override public void onRequestPermissionsResult(int r,String[]p,int[]g){super.onRequestPermissionsResult(r,p,g);if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED){if(r==AUDIO)listen();if(r==WAKEWORD_AUDIO)startWakeWord();if(r==CAMERA_PERMISSION)setFlash(pendingTorchState);}}
 private void run(String raw){
  if(raw==null||raw.trim().isEmpty())return;
  input.setText(raw);String original=raw;raw=JarvisBrain.normalize(raw);String c=raw.toLowerCase(Locale.ROOT).trim();saveHistory(original);
  try{
   if(handleAutomationCommand(original)){}
   else if(c.equals("forget memory")||c.equals("clear memory")||c.equals("forget everything")){JarvisMemory.clear(this);say("Saved notes cleared.");}
   else if(c.startsWith("remember that ")||c.startsWith("remember ")){String note=raw.substring(c.startsWith("remember that ")?14:9).trim();int count=JarvisMemory.add(this,note);say(note.isEmpty()?"Tell me what you want me to remember.":"Saved. I now remember "+count+" note(s).");}
   else if(c.contains("what do you remember")||c.equals("memory")){java.util.List<String> notes=JarvisMemory.get(this);say(notes.isEmpty()?"I don't have any saved notes yet. Say, remember that, followed by a note.":"I have saved "+notes.size()+" note(s): "+android.text.TextUtils.join("; ",notes));}
   else if(c.contains("battery")){Intent b=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(b!=null){int level=b.getIntExtra("level",-1),scale=b.getIntExtra("scale",100),statusCode=b.getIntExtra("status",-1);int pct=level*100/Math.max(1,scale);boolean charging=statusCode==2||statusCode==5;say("Battery is at "+pct+" percent. "+(charging?"The phone is charging.":"The phone is not charging."));}else say("Battery information is unavailable.");}
   else if(c.equals("cpu")||c.contains("cpu load")){double load=0;try{java.io.BufferedReader reader=new java.io.BufferedReader(new java.io.FileReader("/proc/loadavg"));String line=reader.readLine();reader.close();if(line!=null)load=Double.parseDouble(line.split(" ")[0]);}catch(Exception ignored){}int pct=Math.min(100,(int)(load/Math.max(1,Runtime.getRuntime().availableProcessors())*100));say("Estimated CPU load is "+pct+" percent.");}
   else if(c.equals("memory")||c.contains("ram")){ActivityManager.MemoryInfo mi=new ActivityManager.MemoryInfo();((ActivityManager)getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);long total=mi.totalMem/1048576,used=total-mi.availMem/1048576;say("Memory in use: "+(used/1024)+" gigabytes of "+(total/1024)+" gigabytes.");}
   else if(c.equals("network")||c.contains("network status")){android.net.ConnectivityManager cm=(android.net.ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);android.net.Network n=cm.getActiveNetwork();android.net.NetworkCapabilities nc=n==null?null:cm.getNetworkCapabilities(n);String type=nc==null?"offline":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)?"mobile data":nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)?"Ethernet":"online";say("Network status: "+type+".");}
   else if(c.startsWith("tap ")){String[]v=c.split("\\s+");JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&v.length>=3){s.tap(Float.parseFloat(v[1]),Float.parseFloat(v[2]));say("Tap sent.");}else say("Enable JARVIS in Accessibility settings and provide X and Y coordinates.");}
   else if(c.startsWith("swipe ")){swipeCommand(c);}
   else if(c.startsWith("click ")){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&s.clickText(raw.substring(6)))say("Clicked "+raw.substring(6));else say("I could not find that clickable item.");}
   else if(c.startsWith("type ")){JarvisAccessibilityService s=JarvisAccessibilityService.instance;if(s!=null&&s.typeText(raw.substring(5)))say("Text entered.");else say("Tap an input field first and enable Accessibility.");}
   else if(c.contains("read screen")){readScreen();}
   else if(c.contains("take screenshot")||c.equals("screenshot")){if(Build.VERSION.SDK_INT>=28)nav(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT);else say("Screenshot control needs Android 9 or newer.");}
   else if(c.equals("open settings")||c.equals("settings")){openIntent(new Intent(Settings.ACTION_SETTINGS),"Settings");}
   else if(c.contains("do not disturb")){openIntent(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),"Do Not Disturb access settings");}
   else if(c.equals("home")||c.contains("go home")){nav(AccessibilityService.GLOBAL_ACTION_HOME);say("Going home.");}
   else if(c.equals("back")||c.contains("go back")){nav(AccessibilityService.GLOBAL_ACTION_BACK);say("Going back.");}
   else if(c.contains("recent")){nav(AccessibilityService.GLOBAL_ACTION_RECENTS);say("Opening recent apps.");}
   else if(c.contains("quick settings")){nav(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS);say("Opening quick settings.");}
   else if(c.contains("notification")){nav(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);say("Opening notifications.");}
   else if(c.contains("lock screen")){nav(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);say("Locking screen.");}
   else if(c.equals("flashlight on")){setFlash(true);}
   else if(c.equals("flashlight off")){setFlash(false);}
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
   else if(c.equals("time")){say("The time is "+DateFormat.getTimeInstance().format(new Date()));}
   else if(c.equals("date")){say("Today is "+DateFormat.getDateInstance().format(new Date()));}
   else if(c.contains("who are you")||c.contains("your name")){say("I am JARVIS, your personal Android assistant. I can run phone commands, speak responses, and remember saved notes.");}
   else if(c.contains("hello")||c.equals("hi")||c.contains("hi jarvis")){say("Hello. All systems are online. What do you need?");}
   else if(c.contains("thank")){say("You're welcome. Always ready.");}
   else if(c.contains("help")||c.contains("what can you do")){say("I can open installed apps, check battery, tell time and date, save a memory, control volume, brightness and flashlight, open Wi-Fi and Bluetooth settings, prepare calls and texts, set alarms and timers, search the web, navigate the phone, tap, swipe, click, type and read screen text when Accessibility is enabled.");}
   else{startActivity(new Intent(this, ChatActivity.class).putExtra("initial_prompt", original));}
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
 private void flash(){setFlash(!torch);}
 private void setFlash(boolean enabled){if(cameraId==null){say("No flashlight found on this device.");return;}if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){pendingTorchState=enabled;requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_PERMISSION);return;}try{torch=enabled;camera.setTorchMode(cameraId,torch);say(torch?"Flashlight on.":"Flashlight off.");}catch(Exception e){say("Flashlight control failed.");}}
 @Override protected void onDestroy(){hudHandler.removeCallbacks(hudRefresh);if(tts!=null){tts.stop();tts.shutdown();}super.onDestroy();}
}
