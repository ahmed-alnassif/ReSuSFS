// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion.tests;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.lang.reflect.*;

/** Exercises real per-app language selection and recreation, restoring the old choice. */
public final class LanguageRunner extends NativeTestInstrumentation {
    private Activity target;
    private String step="launch";
    @Override public void onCreate(Bundle arguments){start();}
    @Override public void onStart(){
        Bundle result=new Bundle();Throwable failed=null;
        LocaleManager manager=getTargetContext().getSystemService(LocaleManager.class);
        LocaleList original=manager.getApplicationLocales();
        try{
            target=startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext().getPackageName(),getTargetContext().getPackageName()+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            settle();
            Method translate=target.getClass().getDeclaredMethod("label",String.class);translate.setAccessible(true);
            String more=(String)translate.invoke(target,"More");
            runOnMainSync(()->{View navigation=findDescription(target.getWindow().getDecorView(),more);check(navigation!=null,"More navigation");navigation.performClick();});
            for(String[] language:new String[][]{{"fr-FR","Français","Domicile"},{"ar","العربية","الرئيسية"},{"","System default",""}}){
                step="select "+language[0];String caption=(String)translate.invoke(target,"Language");
                ActivityMonitor monitor=addMonitor(target.getClass().getName(),null,false);
                try{
                    runOnMainSync(()->{Button button=findButton(target.getWindow().getDecorView(),caption);check(button!=null,"Language button");button.performClick();});
                    String row=language[0].isEmpty()?(String)translate.invoke(target,"System default"):language[1];
                    selectRow(row);
                    Activity replacement=waitForMonitorWithTimeout(monitor,15000);
                    check(replacement!=null,"Language selection recreates Activity");target=replacement;settle();
                    check(manager.getApplicationLocales().toLanguageTags().equals(language[0]),"Per-app selection persisted: "+language[0]);
                    Field tab=target.getClass().getDeclaredField("tab");tab.setAccessible(true);check(tab.get(target).equals("More"),"Language change preserves current page");
                    if(!language[2].isEmpty())check(translate.invoke(target,"Home").equals(language[2]),"Selected-language resource applied");
                    if(language[0].equals("ar"))check(target.getResources().getConfiguration().getLayoutDirection()==View.LAYOUT_DIRECTION_RTL,"Actual selected Arabic is RTL");
                }finally{removeMonitor(monitor);}
            }
        }catch(Throwable failure){failed=failure;}
        finally{
            try{runOnMainSync(()->manager.setApplicationLocales(original));
                long deadline=System.currentTimeMillis()+5000;
                while(!manager.getApplicationLocales().equals(original)&&System.currentTimeMillis()<deadline)Thread.sleep(50);
                check(manager.getApplicationLocales().equals(original),"Original per-app language restored");
            }catch(Throwable cleanup){if(failed==null)failed=cleanup;else failed.addSuppressed(cleanup);}
        }
        result.putString("stream",failed==null?"Native language picker passed: French, Arabic and system default; actual per-app locale persistence, Activity recreation, preserved More page, selected translations and RTL; original app language restored.\n":"At "+step+": "+failed.toString()+"\n");
        finish(failed==null?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    private void settle()throws Exception{
        Field busy=target.getClass().getDeclaredField("busy");busy.setAccessible(true);
        long deadline=System.currentTimeMillis()+25000;
        while(System.currentTimeMillis()<deadline){waitForIdleSync();boolean[] waiting={true};runOnMainSync(()->{try{waiting[0]=busy.getBoolean(target);}catch(Exception failure){throw new RuntimeException(failure);}});if(!waiting[0]){Thread.sleep(150);waitForIdleSync();return;}Thread.sleep(100);}
        throw new AssertionError("Refresh did not finish");
    }
    private void selectRow(String text)throws Exception{
        boolean forward=false;
        for(int attempt=0;attempt<35;attempt++){
            waitForIdleSync();AccessibilityNodeInfo root=null;long deadline=System.currentTimeMillis()+5000;
            while(System.currentTimeMillis()<deadline){root=getUiAutomation().getRootInActiveWindow();if(root!=null&&getTargetContext().getPackageName().contentEquals(root.getPackageName()))break;Thread.sleep(100);}
            check(root!=null&&getTargetContext().getPackageName().contentEquals(root.getPackageName()),"Target language dialog; active package="+(root==null?"none":root.getPackageName()));
            AccessibilityNodeInfo row=findText(root,text);
            if(row!=null){
                android.graphics.Rect bounds=new android.graphics.Rect();row.getBoundsInScreen(bounds);check(!bounds.isEmpty(),"Visible row bounds for "+text);
                long now=SystemClock.uptimeMillis();MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,bounds.exactCenterX(),bounds.exactCenterY(),0);MotionEvent up=MotionEvent.obtain(now,now+40,MotionEvent.ACTION_UP,bounds.exactCenterX(),bounds.exactCenterY(),0);
                try{check(getUiAutomation().injectInputEvent(down,true)&&getUiAutomation().injectInputEvent(up,true),"Select "+text);}finally{down.recycle();up.recycle();}return;
            }
            AccessibilityNodeInfo list=findScrollable(root);check(list!=null,"Scrollable language list");
            boolean moved=list.performAction(forward?AccessibilityNodeInfo.ACTION_SCROLL_FORWARD:AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);
            if(!moved){if(forward)break;forward=true;}Thread.sleep(150);
        }throw new AssertionError("Language row not found: "+text);
    }
    private static AccessibilityNodeInfo findText(AccessibilityNodeInfo node,String text){if(node.isVisibleToUser()&&text.contentEquals(node.getText()==null?"":node.getText()))return node;for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null){AccessibilityNodeInfo found=findText(child,text);if(found!=null)return found;}}return null;}
    private static AccessibilityNodeInfo findScrollable(AccessibilityNodeInfo node){if(node.isScrollable())return node;for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null){AccessibilityNodeInfo found=findScrollable(child);if(found!=null)return found;}}return null;}
    private static Button findButton(View view,String text){if(view instanceof Button&&text.contentEquals(((Button)view).getText()))return (Button)view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){Button found=findButton(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private static View findDescription(View view,String text){if(text.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=findDescription(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
