// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion.tests;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.Map;

/** Observes actual rendered cache/status frames; no production timing hooks or root mutations. */
public final class TimingRunner extends NativeTestInstrumentation {
    private static final class Probe {
        long created;
        volatile long firstFrame,cachedFrame,currentFrame,currentChecked,resumed,resumeCached,resumeCurrent;
        volatile Throwable failure;
    }
    private final Probe probe=new Probe();
    private Activity target;
    private String phase="entry frames";
    @Override public void onCreate(Bundle args){start();}
    @Override public void callActivityOnCreate(Activity activity,Bundle state){
        probe.created=SystemClock.uptimeMillis();super.callActivityOnCreate(activity,state);
        try{
            Field facts=activity.getClass().getDeclaredField("facts"),fresh=activity.getClass().getDeclaredField("statusFresh"),checked=activity.getClass().getDeclaredField("lastRefresh");facts.setAccessible(true);fresh.setAccessible(true);checked.setAccessible(true);
            activity.getWindow().getDecorView().getViewTreeObserver().addOnDrawListener(()->{
                try{
                    long now=SystemClock.uptimeMillis();if(probe.firstFrame==0)probe.firstFrame=now;
                    boolean available=!((Map<?,?>)facts.get(activity)).isEmpty(),current=fresh.getBoolean(activity);long when=checked.getLong(activity);
                    if(probe.resumed==0){if(available&&!current&&probe.cachedFrame==0)probe.cachedFrame=now;if(current&&probe.currentFrame==0){probe.currentChecked=when;probe.currentFrame=now;}}
                    else{if(available&&!current&&probe.resumeCached==0)probe.resumeCached=now;if(current&&when>probe.currentChecked&&probe.resumeCurrent==0)probe.resumeCurrent=now;}
                }catch(Throwable failure){probe.failure=failure;}
            });
        }catch(Throwable failure){probe.failure=failure;}
    }
    @Override public void callActivityOnResume(Activity activity){if(probe.currentFrame!=0)probe.resumed=SystemClock.uptimeMillis();super.callActivityOnResume(activity);}
    @Override public void onStart(){
        Bundle result=new Bundle();
        try{
            target=startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext().getPackageName(),getTargetContext().getPackageName()+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            await(false);check(probe.cachedFrame>0,"A cached data frame must actually render before current status");check(probe.cachedFrame<=probe.currentFrame,"Cached frame precedes current frame");
            check(getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME),"Home action");
            // The application's resume refresh threshold is five seconds; exceed it deliberately.
            Thread.sleep(5500);
            String command="am start -W -f 0x34000000 -n "+getTargetContext().getPackageName()+"/.MainActivity";
            try(ParcelFileDescriptor pipe=getUiAutomation().executeShellCommand(command);InputStream stream=new ParcelFileDescriptor.AutoCloseInputStream(pipe)){byte[] block=new byte[1024];while(stream.read(block)!=-1){}}
            await(true);check(probe.resumed>0&&probe.resumeCached>0,"Warm resume renders previous data during refresh");check(probe.resumeCached<=probe.resumeCurrent,"Warm cached frame precedes new current status");
            boolean[] focused={false};runOnMainSync(()->focused[0]=target.hasWindowFocus());check(focused[0],"Warm resume returned to same Activity");
            phase="failure/cache preservation";verifyFailureRecovery();
            Field field=target.getClass().getDeclaredField("rootSession");field.setAccessible(true);Object session=field.get(target);Method starts=session.getClass().getDeclaredMethod("starts");starts.setAccessible(true);check((Integer)starts.invoke(session)==1,"Entry and warm resume reuse one root interpreter");
            result.putString("stream","Native rendering timings passed (ms, existing root grant): activity-create to first frame="+(probe.firstFrame-probe.created)+", cached-data frame="+(probe.cachedFrame-probe.created)+", current-status frame="+(probe.currentFrame-probe.created)+"; warm-resume to previous-data frame="+(probe.resumeCached-probe.resumed)+", refreshed-status frame="+(probe.resumeCurrent-probe.resumed)+"; root interpreters=1. Failed/malformed backend replies retained the previous snapshot and persistent cache; normal refresh recovered. Activity-level observations include test overhead, exclude process startup/root-approval latency, and are not a WebUI speed comparison.\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){result.putString("stream","At "+phase+": "+failure.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}
    }
    private void verifyFailureRecovery()throws Exception{
        Field backend=target.getClass().getDeclaredField("BACKEND"),facts=target.getClass().getDeclaredField("facts"),checked=target.getClass().getDeclaredField("lastRefresh"),fresh=target.getClass().getDeclaredField("statusFresh"),connection=target.getClass().getDeclaredField("connection"),busy=target.getClass().getDeclaredField("busy");
        for(Field field:new Field[]{backend,facts,checked,fresh,connection,busy})field.setAccessible(true);
        String original=(String)backend.get(null);long previous=checked.getLong(target);Map<?,?> snapshot=new java.util.HashMap<Object,Object>((Map<?,?>)facts.get(target));
        android.content.SharedPreferences preferences=getTargetContext().getSharedPreferences("native-client",Context.MODE_PRIVATE);String cached=preferences.getString("status","");
        File fixture=new File(getTargetContext().getFilesDir(),"timing-failure-"+java.util.UUID.randomUUID());check(fixture.mkdir(),"failure fixture folder");
        try{
            Method refresh=target.getClass().getDeclaredMethod("refresh");refresh.setAccessible(true);
            for(boolean malformed:new boolean[]{false,true}){
                String script=malformed?"#!/system/bin/sh\n[ \"$1\" != status ] || printf 'malformed-snapshot\\n'\nexit 0\n":"#!/system/bin/sh\nprintf 'Synthetic read failure\\n' >&2\nexit 69\n";
                write(new File(fixture,"companion.sh"),script);write(new File(fixture,"policy_text.sh"),"#!/system/bin/sh\nexit 0\n");
                runOnMainSync(()->{try{backend.set(null,fixture.getAbsolutePath()+"/");refresh.invoke(target);}catch(Exception failure){throw new RuntimeException(failure);}});awaitIdle(busy);
                runOnMainSync(()->{try{check(!fresh.getBoolean(target),"Failed response cannot become fresh");check(checked.getLong(target)==previous&&snapshot.equals(facts.get(target)),"Failed response preserves last valid snapshot/timestamp");String expected=malformed?"Invalid status reply":"Status refresh failed";check(((String)connection.get(target)).startsWith(expected),"Explicit failure state");}catch(Exception failure){throw new RuntimeException(failure);}});
                check(preferences.getString("status","").equals(cached),"Failed response preserves persistent cache");dismissResult();
            }
            runOnMainSync(()->{try{backend.set(null,original);refresh.invoke(target);}catch(Exception failure){throw new RuntimeException(failure);}});awaitIdle(busy);
            runOnMainSync(()->{try{check(fresh.getBoolean(target)&&checked.getLong(target)>previous,"Normal status refresh recovers after failure");}catch(Exception failure){throw new RuntimeException(failure);}});
        }finally{
            runOnMainSync(()->{try{backend.set(null,original);}catch(Exception failure){throw new RuntimeException(failure);}});
            check(fixture.getCanonicalPath().startsWith(getTargetContext().getFilesDir().getCanonicalPath()+"/timing-failure-"),"failure cleanup scope");
            File[] files=fixture.listFiles();if(files!=null)for(File file:files)check(file.delete(),"remove synthetic helper");check(fixture.delete(),"remove synthetic folder");
        }
    }
    private void awaitIdle(Field busy)throws Exception{long deadline=SystemClock.uptimeMillis()+25000;while(SystemClock.uptimeMillis()<deadline){waitForIdleSync();boolean[] waiting={true};runOnMainSync(()->{try{waiting[0]=busy.getBoolean(target);}catch(Exception failure){throw new RuntimeException(failure);}});if(!waiting[0])return;Thread.sleep(50);}throw new AssertionError("Status request did not finish");}
    private void dismissResult()throws Exception{long deadline=SystemClock.uptimeMillis()+5000;while(SystemClock.uptimeMillis()<deadline){android.view.accessibility.AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();if(root!=null&&getTargetContext().getPackageName().contentEquals(root.getPackageName())){android.view.accessibility.AccessibilityNodeInfo button=findOk(root);if(button!=null){while(!button.isClickable()&&button.getParent()!=null)button=button.getParent();check(button.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK),"close failure result");waitForIdleSync();return;}}Thread.sleep(100);}throw new AssertionError("Failure dialog not shown");}
    private static android.view.accessibility.AccessibilityNodeInfo findOk(android.view.accessibility.AccessibilityNodeInfo node){if(node.getText()!=null&&node.getText().toString().equalsIgnoreCase("OK"))return node;for(int index=0;index<node.getChildCount();index++){android.view.accessibility.AccessibilityNodeInfo child=node.getChild(index);if(child!=null){android.view.accessibility.AccessibilityNodeInfo found=findOk(child);if(found!=null)return found;}}return null;}
    private static void write(File file,String text)throws IOException{try(OutputStream stream=new FileOutputStream(file)){stream.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));}}
    private void await(boolean resume)throws Exception{long deadline=SystemClock.uptimeMillis()+25000;while(SystemClock.uptimeMillis()<deadline){if(probe.failure!=null)throw new AssertionError("Frame observer failed",probe.failure);if(resume?probe.resumeCurrent>0:probe.currentFrame>0)return;Thread.sleep(50);}throw new AssertionError("Current status did not render; first="+probe.firstFrame+" cached="+probe.cachedFrame+" current="+probe.currentFrame+" resumed="+probe.resumed+" resumeCached="+probe.resumeCached+" resumeCurrent="+probe.resumeCurrent);}
    private static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
}
