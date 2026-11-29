package com.zum.jarvis;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;

public class JarvisAccessibilityService extends AccessibilityService {
 public static JarvisAccessibilityService instance;
 @Override public void onServiceConnected(){super.onServiceConnected();instance=this;}
 @Override public void onAccessibilityEvent(AccessibilityEvent event){}
 @Override public void onInterrupt(){}
 @Override public void onDestroy(){if(instance==this)instance=null;super.onDestroy();}
 public boolean perform(int action){return performGlobalAction(action);}
 public void tap(float x,float y){Path p=new Path();p.moveTo(x,y);GestureDescription g=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p,0,80)).build();dispatchGesture(g,null,null);}
 public void swipe(float x1,float y1,float x2,float y2){Path p=new Path();p.moveTo(x1,y1);p.lineTo(x2,y2);GestureDescription g=new GestureDescription.Builder().addStroke(new GestureDescription.StrokeDescription(p,0,350)).build();dispatchGesture(g,null,null);}
 public boolean typeText(String text){AccessibilityNodeInfo n=getRootInActiveWindow();if(n==null)return false;AccessibilityNodeInfo f=n.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);if(f==null)return false;Bundle b=new Bundle();b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);return f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,b);}
 public boolean clickText(String text){AccessibilityNodeInfo root=getRootInActiveWindow();if(root==null)return false;for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(text)){AccessibilityNodeInfo x=n;while(x!=null){if(x.isClickable()&&x.performAction(AccessibilityNodeInfo.ACTION_CLICK))return true;x=x.getParent();}}return false;}
 public String readScreen(){AccessibilityNodeInfo n=getRootInActiveWindow();if(n==null)return "No readable screen content. Enable JARVIS Accessibility.";StringBuilder out=new StringBuilder();ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(n);while(!q.isEmpty()&&out.length()<1800){AccessibilityNodeInfo x=q.removeFirst();CharSequence t=x.getText();CharSequence d=x.getContentDescription();if(t!=null&&t.length()>0)out.append(t).append(". ");else if(d!=null&&d.length()>0)out.append(d).append(". ");for(int i=0;i<x.getChildCount();i++){AccessibilityNodeInfo child=x.getChild(i);if(child!=null)q.add(child);}}return out.length()==0?"No text found on this screen.":out.toString();}
}
