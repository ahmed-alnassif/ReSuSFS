// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion.tests;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Native configuration controls with a strict no-op backend for every apply. */
public final class ConfigurationRunner extends NativeTestInstrumentation {
    private Activity target;
    private File fixture,data;
    private Field backend;
    private String originalBackend,step="launch";
    @Override public void onCreate(Bundle arguments){start();}
    @Override public Activity newActivity(ClassLoader loader,String name,Intent intent)throws InstantiationException,IllegalAccessException,ClassNotFoundException{
        Activity activity=super.newActivity(loader,name,intent);Configuration configuration=new Configuration();configuration.setLocales(LocaleList.forLanguageTags("en"));configuration.setLayoutDirection(Locale.ENGLISH);activity.applyOverrideConfiguration(configuration);return activity;
    }
    @Override public void onStart(){
        Bundle result=new Bundle();Throwable failed=null;
        String[] keys={"sus_paths","sus_paths_loop","sus_maps","kstat_paths","open_redirect","uname","cmdline_bootconfig"};
        String[] flags={"--apply-sus-paths","--apply-sus-paths-loop","--apply-sus-maps","--apply-kstat-add","--apply-open-redirect","--apply-uname","--apply-cmdline-bootconfig"};
        try{
            target=startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext().getPackageName(),getTargetContext().getPackageName()+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));settle();
            backend=target.getClass().getDeclaredField("BACKEND");backend.setAccessible(true);originalBackend=(String)backend.get(null);
            fixture=new File(getTargetContext().getFilesDir(),"archive-ui-test-configuration-"+UUID.randomUUID());check(fixture.mkdir(),"fixture folder");data=new File(fixture,"config");File wrapper=new File(fixture,"backend");check(data.mkdir()&&wrapper.mkdir(),"fixture subfolders");
            for(String key:keys)write(new File(data,filename(key)),"# original "+key+"\n/original-entry\n");
            write(new File(data,"config.txt"),"# preserved comment\nUNRELATED=keep\nHIDE_SUS_MNTS_NON_SU=0\nENABLE_LOG=0\nENABLE_AVC_LOG_SPOOFING=0\n");
            write(new File(fixture,"ReSuSFS.sh"),"#!/system/bin/sh\ncase \"$1\" in --apply-sus-paths|--apply-sus-paths-loop|--apply-sus-maps|--apply-kstat-add|--apply-open-redirect|--apply-uname|--apply-cmdline-bootconfig) [ \"$#\" = 2 ] || exit 69 ;; --apply-toggles) [ \"$#\" = 3 ] || exit 69 ;; *) exit 69 ;; esac\nprintf '%s\\n' \"$*\" >> \"$RESUSFS_DATA_DIR/apply-calls\"\nprintf 'ISOLATED_APPLY %s\\n' \"$1\"\n");
            String transfers=new File(getTargetContext().getFilesDir(),"transfers").getAbsolutePath();write(new File(wrapper,"client-api.sh"),"#!/system/bin/sh\nexport RESUSFS_DATA_DIR="+quote(data.getAbsolutePath())+" RESUSFS_MODDIR="+quote(fixture.getAbsolutePath())+" RESUSFS_TRANSFER_DIR="+quote(transfers)+"\nexec /system/bin/sh "+quote(originalBackend+"client-api.sh")+" \"$@\"\n");
            runOnMainSync(()->{try{backend.set(null,wrapper.getAbsolutePath()+"/");View navigation=findDescription(target.getWindow().getDecorView(),"SuSFS");check(navigation!=null,"SuSFS navigation");navigation.performClick();}catch(Exception failure){throw new RuntimeException(failure);}});settle();
            step="saved toggle controls";runOnMainSync(()->{for(String caption:new String[]{"Hide mounts","Kernel logging","AVC log spoofing"}){Switch toggle=findSwitch(target.getWindow().getDecorView(),caption);check(toggle!=null,"toggle "+caption);toggle.setChecked(true);}});clickButton("Save toggles");settle();waitText("Saved; runtime toggles have not been applied.");clickDialog("OK");
            String config=read("config.txt");check(config.contains("# preserved comment\n")&&config.contains("UNRELATED=keep\n"),"toggle save preserves unrelated settings");for(String name:new String[]{"HIDE_SUS_MNTS_NON_SU","ENABLE_LOG","ENABLE_AVC_LOG_SPOOFING"})check(config.contains(name+"=1\n"),"saved toggle "+name);inspect("[ ! -e "+quote(new File(data,"apply-calls").getAbsolutePath())+" ]");
            for(int index=0;index<keys.length;index++){
                String key=keys[index];step=key+" edit";
                rowButton(key.replace('_',' '),"Edit saved file");settle();waitText(key+" · saved file");String edited="# edited "+key+"\n/first\n/second\n";setDialogInput(edited);clickDialog("Save");settle();waitText("Saved. Runtime settings have not been applied.");clickDialog("OK");assertBytes(filename(key),edited);
                File imported=new File(fixture,"import-"+key+".txt");String importedText="# imported "+key+"\n/import-one\n/import-two\n";write(imported,importedText);
                step=key+" import";IntentFilter documentFilter=new IntentFilter(Intent.ACTION_OPEN_DOCUMENT);documentFilter.addCategory(Intent.CATEGORY_OPENABLE);documentFilter.addDataType("*/*");ActivityMonitor monitor=addMonitor(documentFilter,new ActivityResult(Activity.RESULT_OK,new Intent().setData(android.net.Uri.fromFile(imported))),true);
                try{rowButton(key.replace('_',' '),"Import text for review");settle();waitText(key+" · saved file");clickDialog("Save");settle();waitText("Saved. Runtime settings have not been applied.");clickDialog("OK");check(monitor.getHits()==1,"document action routed for "+key);}finally{removeMonitor(monitor);}
                step=key+" count";assertBytes(filename(key),importedText);clickButton("Load saved toggles and counts");settle();runOnMainSync(()->check(findTextView(card(key.replace('_',' ')),"Entries at last read: 2")!=null,"saved count "+key));
                step=key+" apply";rowButton(key.replace('_',' '),key.equals("kstat_paths")?"Stage saved entries":"Apply saved file");waitText("Apply "+key+"?");clickDialog("Apply");settle();waitText("ISOLATED_APPLY "+flags[index]);clickDialog("OK");check(read("apply-calls").contains(flags[index]+" "+new File(data,filename(key)).getAbsolutePath()),"correct saved path/flag dispatched for "+key);
            }
            step="early and late toggle dispatch";rowButton("Runtime toggles","Apply saved file");clickDialog("Apply");settle();waitText("ISOLATED_APPLY --apply-toggles");clickDialog("OK");String calls=read("apply-calls");check(calls.contains("--apply-toggles early ")&&calls.contains("--apply-toggles late "),"both toggle stages dispatched to no-op stub");
        }catch(Throwable failure){failed=failure;}
        finally{try{if(target!=null&&fixture!=null){check(fixture.getCanonicalPath().startsWith(getTargetContext().getFilesDir().getCanonicalPath()+"/archive-ui-test-configuration-"),"cleanup scope");inspect("rm -rf "+quote(fixture.getAbsolutePath()));}if(backend!=null&&originalBackend!=null)runOnMainSync(()->{try{backend.set(null,originalBackend);}catch(Exception failure){throw new RuntimeException(failure);}});}catch(Throwable cleanup){if(failed==null)failed=cleanup;else failed.addSuppressed(cleanup);}}
        result.putString("stream",failed==null?"Native configuration acceptance passed: three saved toggles with unrelated-text preservation, all seven editors/import actions/counts, exact UTF-8 files, per-key apply/stage flags and early/late toggle dispatch. Synthetic document results and strict no-op apply backend; real picker UI and actual kernel application are not exercised.\n":"At "+step+": "+failed.toString()+"\n");finish(failed==null?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    private static String filename(String key){return key.equals("cmdline_bootconfig")?"cmdline_or_bootconfig.txt":key+".txt";}
    private void assertBytes(String relative,String expected)throws Exception{byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(expected.getBytes(StandardCharsets.UTF_8));StringBuilder wanted=new StringBuilder();for(byte value:digest)wanted.append(String.format(Locale.ROOT,"%02x",value&255));check(inspect("sha256sum "+quote(new File(data,relative).getAbsolutePath())).startsWith(wanted.toString()+" "),"exact saved bytes for "+relative);}
    private LinearLayout card(String title){TextView view=findTextView(target.getWindow().getDecorView(),title);return view!=null&&view.getParent() instanceof LinearLayout?(LinearLayout)view.getParent():null;}
    private void rowButton(String title,String text)throws Exception{runOnMainSync(()->{LinearLayout card=card(title);check(card!=null,"card "+title);Button button=findButton(card,text);check(button!=null,"row action "+text);button.performClick();});waitForIdleSync();}
    private void clickButton(String caption)throws Exception{runOnMainSync(()->{Button button=findButton(target.getWindow().getDecorView(),caption);check(button!=null,"button "+caption);button.performClick();});waitForIdleSync();}
    private void clickDialog(String text)throws Exception{AccessibilityNodeInfo node=waitNode(text,false);AccessibilityNodeInfo actionable=node;while(!actionable.isClickable()&&actionable.getParent()!=null)actionable=actionable.getParent();check(actionable.performAction(AccessibilityNodeInfo.ACTION_CLICK),"dialog action "+text);waitForIdleSync();}
    private void selectRow(String text)throws Exception{tap(waitNode(text,false));}
    private void selectRowPrefix(String text)throws Exception{tap(waitNode(text,true));}
    private void tap(AccessibilityNodeInfo row)throws Exception{android.graphics.Rect bounds=new android.graphics.Rect();row.getBoundsInScreen(bounds);check(!bounds.isEmpty(),"visible row bounds");long now=SystemClock.uptimeMillis();MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,bounds.exactCenterX(),bounds.exactCenterY(),0),up=MotionEvent.obtain(now,now+40,MotionEvent.ACTION_UP,bounds.exactCenterX(),bounds.exactCenterY(),0);try{check(getUiAutomation().injectInputEvent(down,true)&&getUiAutomation().injectInputEvent(up,true),"row touch");}finally{down.recycle();up.recycle();}waitForIdleSync();}
    private void setDialogInput(String text)throws Exception{long deadline=System.currentTimeMillis()+5000;while(System.currentTimeMillis()<deadline){AccessibilityNodeInfo root=ownWindow();if(root!=null){AccessibilityNodeInfo input=editable(root);if(input!=null){Bundle value=new Bundle();value.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);check(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,value),"set dialog input");waitForIdleSync();return;}}Thread.sleep(100);}throw new AssertionError("No dialog editor");}
    private void waitText(String text)throws Exception{waitNode(text,true);}
    private AccessibilityNodeInfo waitNode(String text,boolean contains)throws Exception{long deadline=System.currentTimeMillis()+15000;while(System.currentTimeMillis()<deadline){AccessibilityNodeInfo root=ownWindow();if(root!=null){AccessibilityNodeInfo found=findNode(root,text,contains);if(found!=null)return found;}Thread.sleep(100);}AccessibilityNodeInfo last=getUiAutomation().getRootInActiveWindow();throw new AssertionError("Missing window text: "+text+"; active package="+(last==null?"none":last.getPackageName()));}
    private boolean windowContains(String text){AccessibilityNodeInfo root=ownWindow();return root!=null&&findNode(root,text,true)!=null;}
    private AccessibilityNodeInfo ownWindow(){AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();return root!=null&&getTargetContext().getPackageName().contentEquals(root.getPackageName())?root:null;}
    private static AccessibilityNodeInfo findNode(AccessibilityNodeInfo node,String text,boolean contains){String value=node.getText()==null?"":node.getText().toString();if(node.isVisibleToUser()&&(contains?value.contains(text):value.equalsIgnoreCase(text)))return node;for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null){AccessibilityNodeInfo found=findNode(child,text,contains);if(found!=null)return found;}}return null;}
    private static AccessibilityNodeInfo editable(AccessibilityNodeInfo node){if(node.isEditable())return node;for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null){AccessibilityNodeInfo found=editable(child);if(found!=null)return found;}}return null;}
    private static Button findButton(View view,String text){if(view instanceof Button){String caption=((Button)view).getText().toString();if(caption.equals(text)||caption.equals("✓ "+text))return (Button)view;}if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){Button found=findButton(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private static Switch findSwitch(View view,String text){if(view instanceof Switch&&text.contentEquals(((Switch)view).getText()))return (Switch)view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){Switch found=findSwitch(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private static EditText findInput(View view){if(view instanceof EditText)return (EditText)view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){EditText found=findInput(group.getChildAt(i));if(found!=null)return found;}}return null;}
    private static TextView findTextView(View view,String text){if(view instanceof TextView&&text.contentEquals(((TextView)view).getText()))return (TextView)view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){TextView found=findTextView(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private static View findDescription(View view,String text){if(text.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=findDescription(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private void settle()throws Exception{Field busy=target.getClass().getDeclaredField("busy");busy.setAccessible(true);long deadline=System.currentTimeMillis()+25000;while(System.currentTimeMillis()<deadline){waitForIdleSync();boolean[] pending={true};runOnMainSync(()->{try{pending[0]=busy.getBoolean(target);}catch(Exception failure){throw new RuntimeException(failure);}});if(!pending[0]){Thread.sleep(150);waitForIdleSync();return;}Thread.sleep(100);}throw new AssertionError("I/O did not settle");}
    private String read(String relative)throws Exception{return inspect("cat "+quote(new File(data,relative).getAbsolutePath()));}
    private String inspect(String command)throws Exception{return inspect(command,false);}
    private String inspect(String command,boolean taskEnvironment)throws Exception{check(fixture!=null&&command.contains(fixture.getAbsolutePath()),"root assertion scope");Method output=target.getClass().getDeclaredMethod("rootOutput",String.class);output.setAccessible(true);if(taskEnvironment)command="( RESUSFS_DATA_DIR="+quote(data.getAbsolutePath())+"; export RESUSFS_DATA_DIR; "+command+" )";try{return (String)output.invoke(target,command);}catch(InvocationTargetException failure){throw new IOException("Fixture command failed",failure.getCause());}}
    private static void write(File file,String text)throws IOException{try(OutputStream output=new FileOutputStream(file)){output.write(text.getBytes(StandardCharsets.UTF_8));}}
    private static String quote(String text){return "'"+text.replace("'","'\\''")+"'";}
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
