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

/** Real native controls, synthetic data, and a scheduler stub that never starts cron. */
public final class UserHubRunner extends NativeTestInstrumentation {
    private Activity target;
    private File fixture,data,helperWrapper;
    private int retiredRootStarts;
    private Field backend;
    private String originalBackend,step="launch";
    private SharedPreferences preferences;
    private int oldSort;
    private boolean hadSort;
    @Override public void onCreate(Bundle arguments){start();}
    @Override public Activity newActivity(ClassLoader loader,String name,Intent intent)throws InstantiationException,IllegalAccessException,ClassNotFoundException{
        Activity activity=super.newActivity(loader,name,intent);Configuration configuration=new Configuration();configuration.setLocales(LocaleList.forLanguageTags("en"));configuration.setLayoutDirection(Locale.ENGLISH);activity.applyOverrideConfiguration(configuration);return activity;
    }
    @Override public void onStart(){
        Bundle result=new Bundle();Throwable failed=null;
        try{
            target=startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext().getPackageName(),getTargetContext().getPackageName()+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));settle();
            preferences=getTargetContext().getSharedPreferences("native-client",Context.MODE_PRIVATE);hadSort=preferences.contains("scriptSort");oldSort=preferences.getInt("scriptSort",0);
            backend=target.getClass().getDeclaredField("BACKEND");backend.setAccessible(true);originalBackend=(String)backend.get(null);
            fixture=new File(getTargetContext().getFilesDir(),"archive-ui-test-userhub-"+UUID.randomUUID());check(fixture.mkdir(),"fixture folder");
            data=new File(fixture,"config");File scripts=new File(data,"scripts"),wrapper=new File(fixture,"backend");helperWrapper=wrapper;check(data.mkdir()&&scripts.mkdir()&&wrapper.mkdir(),"fixture subfolders");
            write(new File(scripts,"alpha.sh"),"#!/system/bin/sh\n#title=Alpha tool\n#author=Native acceptance\n#tags=tools\nprintf 'alpha-phase-one\\n'\nsleep 4\nprintf 'alpha-phase-two\\n'\nexit 7\n");
            write(new File(scripts,"beta.sh"),"#!/system/bin/sh\n#title=Beta slow\n#tags=slow\nprintf 'beta-start\\n'\nsleep 30\nprintf 'beta-finished\\n'\n");
            write(new File(data,"scripts_postfs.txt"),"legacy-other.sh\n");write(new File(data,"scripts_bootcompleted.txt"),"!legacy-other.sh\n");
            write(new File(data,"cron.log"),"[2026-12-08 10:00:00] START alpha.sh\nalpha-log-only\n[2026-12-08 10:00:01] END alpha.sh exit=7\n[2026-12-08 10:01:00] START beta.sh\nbeta-log-only\n[2026-12-08 10:01:01] END beta.sh exit=0\n");
            write(new File(fixture,"ReSuSFS.sh"),"#!/system/bin/sh\n[ \"$#\" = 1 ] && [ \"$1\" = --sync-cron-scripts ] || exit 69\nprintf 'sync\\n' >> \"$RESUSFS_DATA_DIR/sync-called\"\nprintf 'ISOLATED_SCHEDULER_SYNC\\n'\n");
            String transfers=new File(getTargetContext().getFilesDir(),"transfers").getAbsolutePath();
            for(String name:new String[]{"client-api.sh","userhub-api.sh","task-api.sh"})write(new File(wrapper,name),"#!/system/bin/sh\nexport RESUSFS_DATA_DIR="+quote(data.getAbsolutePath())+" RESUSFS_MODDIR="+quote(fixture.getAbsolutePath())+" RESUSFS_TRANSFER_DIR="+quote(transfers)+"\nexec /system/bin/sh "+quote(originalBackend+name)+" \"$@\"\n");
            runOnMainSync(()->{try{backend.set(null,wrapper.getAbsolutePath()+"/");View navigation=findDescription(target.getWindow().getDecorView(),"UserHub");check(navigation!=null,"UserHub navigation");navigation.performClick();}catch(Exception failure){throw new RuntimeException(failure);}});settle();
            step="list/search/tags/sort";check(cardPresent("Alpha tool")&&cardPresent("Beta slow"),"two synthetic scripts listed");
            editSearch("Alpha");check(cardPresent("Alpha tool")&&!cardPresent("Beta slow"),"debounced search filters native rows");editSearch("");
            clickButton("slow");check(!cardPresent("Alpha tool")&&cardPresent("Beta slow"),"whole-tag filter");clickButton("All tags");
            clickButton("Sort");selectRow("Name Z–A");settle();check(titles().equals(Arrays.asList("Beta slow","Alpha tool")),"native descending sort");
            step="create/edit";actions("Create script");waitText("Create UserHub script");setDialogInput("created.sh");clickDialog("Create");settle();waitText("script:created.sh · saved file");setDialogInput("#!/system/bin/sh\n#title=Created native\n#tags=new\nprintf 'created\\n'\n");clickDialog("Save");settle();waitText("Saved. Runtime settings have not been applied.");clickDialog("OK");settle();check(cardPresent("Created native"),"created script returned to list");
            step="saved boot switches";toggle("Alpha tool","At post-fs-data");check(read("scripts_postfs.txt").contains("legacy-other.sh\n")&&read("scripts_postfs.txt").contains("alpha.sh\n"),"postfs enable preserves unrelated entry");toggle("Alpha tool","At post-fs-data");check(read("scripts_postfs.txt").contains("!alpha.sh\n"),"postfs disable saved");
            toggle("Alpha tool","At boot completion");check(read("scripts_bootcompleted.txt").contains("alpha.sh\n"),"bootcompleted enable");toggle("Alpha tool","At boot completion");check(read("scripts_bootcompleted.txt").contains("!alpha.sh\n"),"bootcompleted disable");
            step="tag editor";options("Alpha tool","Edit tags");settle();waitText("Edit tags · alpha.sh");setDialogInput("tools,verified");recreateTagEditor();waitText("Edit tags · alpha.sh");assertTagDraft("tools,verified");clickDialog("Save");settle();check(read("scripts/alpha.sh").contains("verified"),"native tag editor saved header");check(read("scripts/alpha.sh").contains("alpha-phase-two"),"tag edit preserves executable body");
            step="schedules";schedule("Every N minutes","5","*/5 * * * * alpha.sh");schedule("Every N hours","2","0 */2 * * * alpha.sh");schedule("Daily at HH:MM","03:07","7 3 * * * alpha.sh");schedule("Off",null,"");check(read("sync-called").split("\n").length==4,"four requests reached isolated scheduler, no actual cron started");
            step="script and combined logs";options("Alpha tool","Scheduler log");settle();waitText("alpha-log-only");check(!windowContains("beta-log-only"),"script log excludes other script");clickDialog("Close");actions("Scheduler log");settle();waitText("beta-log-only");clickDialog("Close");actions("Clear combined scheduler log");clickDialog("Apply");settle();waitText("Combined scheduler log cleared");clickDialog("OK");inspect("[ ! -s "+quote(new File(data,"cron.log").getAbsolutePath())+" ]");check(!inspect("find "+quote(data.getAbsolutePath())+" -maxdepth 1 -name '.companion-before-log.*' -print").trim().isEmpty(),"log recovery retained");
            actions("Scheduler log");settle();waitText("No scheduler log entries");clickDialog("Close");
            step="live task and exact exit";runScript("Alpha tool","alpha.sh");waitText("alpha-phase-one");check(windowContains("State: running"),"intermediate live output displayed before completion");waitText("State: done · exit: 7");check(windowContains("alpha-phase-two"),"live dialog has final output");clickDialog("Close");
            step="scoped cancellation";runScript("Beta slow","beta.sh");waitText("beta-start");clickDialog("Cancel task");waitText("State: cancelled");check(!windowContains("beta-finished"),"cancelled task did not finish payload");clickDialog("Close");
            step="history reconnect";actions("Recent tasks");settle();selectRowPrefix("alpha.sh · task.");waitText("State: done · exit: 7");clickDialog("Close");
            step="delete with recovery";options("Created native","Delete");settle();waitText("Delete created.sh?");clickDialog("Apply");settle();check(!cardPresent("Created native"),"deleted script removed from rows");inspect("[ ! -e "+quote(new File(data,"scripts/created.sh").getAbsolutePath())+" ]");check(!inspect("find "+quote(data.getAbsolutePath())+" -maxdepth 1 -name '.companion-deleted-script.*' -print").trim().isEmpty(),"deleted source recovery retained");
            Field session=target.getClass().getDeclaredField("rootSession");session.setAccessible(true);Object root=session.get(target);Method starts=root.getClass().getDeclaredMethod("starts");starts.setAccessible(true);check((Integer)starts.invoke(root)==1&&retiredRootStarts==1,"one interpreter per Activity, reused across its operations");
        }catch(Throwable failure){failed=failure;}
        finally{
            try{
                if(target!=null&&fixture!=null&&originalBackend!=null){
                    check(fixture.getCanonicalPath().startsWith(getTargetContext().getFilesDir().getCanonicalPath()+"/archive-ui-test-userhub-"),"cleanup scope");
                    if(data!=null){String taskPath=new File(data,".companion-tasks").getAbsolutePath();inspect("for d in "+quote(taskPath)+"/task.*; do [ -d \"$d\" ] || continue; /system/bin/sh "+quote(originalBackend+"task-api.sh")+" cancel \"${d##*/}\" >/dev/null 2>&1 || :; done",true);}
                    inspect("rm -rf "+quote(fixture.getAbsolutePath()));
                }
                if(backend!=null&&originalBackend!=null)runOnMainSync(()->{try{backend.set(null,originalBackend);}catch(Exception failure){throw new RuntimeException(failure);}});
                if(preferences!=null){SharedPreferences.Editor edit=preferences.edit();if(hadSort)edit.putInt("scriptSort",oldSort);else edit.remove("scriptSort");check(edit.commit(),"sort preference restored");}
            }catch(Throwable cleanup){if(failed==null)failed=cleanup;else failed.addSuppressed(cleanup);}
        }
        result.putString("stream",failed==null?"Native UserHub acceptance passed: list/search/tag filter/sort, create/source save/delete/recovery, tag editing/recreation/draft retention, both saved boot switches, minute/hour/daily/off schedules with isolated sync, script/combined logs and recovery, live output with exit 7, scoped cancellation, task-history reconnect, one root interpreter per Activity. Synthetic app-private data only; no live boot choices, real cron or kernel settings changed.\n":"At "+step+": "+failed.toString()+"\n");finish(failed==null?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    private void recreateTagEditor()throws Exception{
        Field field=target.getClass().getDeclaredField("rootSession");field.setAccessible(true);Object session=field.get(target);Method starts=session.getClass().getDeclaredMethod("starts");starts.setAccessible(true);retiredRootStarts+=(Integer)starts.invoke(session);
        ActivityMonitor monitor=addMonitor(target.getClass().getName(),null,false);
        try{runOnMainSync(()->target.recreate());Activity replacement=waitForMonitorWithTimeout(monitor,15000);check(replacement!=null,"tag editor Activity recreation");target=replacement;settle();runOnMainSync(()->{try{backend.set(null,helperWrapper.getAbsolutePath()+"/");}catch(Exception failure){throw new RuntimeException(failure);}});}finally{removeMonitor(monitor);}
    }
    private void assertTagDraft(String expected){runOnMainSync(()->{try{Field input=target.getClass().getDeclaredField("editorInput");input.setAccessible(true);EditText editor=(EditText)input.get(target);check(editor!=null&&editor.getText().toString().equals(expected)&&editor.isSingleLine(),"tag draft and single-line presentation retained");}catch(Exception failure){throw new RuntimeException(failure);}});}
    private void schedule(String kind,String value,String expected)throws Exception{options("Alpha tool","Change schedule");selectRow(kind);if(value!=null){waitText("Schedule value");setDialogInput(value);clickDialog("Save");}settle();waitText("ISOLATED_SCHEDULER_SYNC");clickDialog("OK");settle();String saved=read("scripts_cron.txt");check(expected.isEmpty()?!saved.contains("alpha.sh"):saved.contains(expected),"saved expression "+kind);}
    private void runScript(String title,String name)throws Exception{rowButton(title,"Run");waitText("Run "+name+" as root?");clickDialog("Apply");settle();}
    private void toggle(String title,String caption)throws Exception{runOnMainSync(()->{LinearLayout card=card(title);check(card!=null,"script card");Switch control=findSwitch(card,caption);check(control!=null,"stage switch");control.performClick();});clickDialog("Apply");settle();}
    private void options(String title,String option)throws Exception{rowButton(title,"Options");selectRow(option);}
    private void actions(String action)throws Exception{clickButton("Actions");selectRow(action);}
    private void rowButton(String title,String text)throws Exception{runOnMainSync(()->{LinearLayout card=card(title);check(card!=null,"card "+title);Button button=findButton(card,text);check(button!=null,"row action "+text);button.performClick();});waitForIdleSync();}
    private void clickButton(String caption)throws Exception{runOnMainSync(()->{Button button=findButton(target.getWindow().getDecorView(),caption);check(button!=null,"button "+caption);button.performClick();});waitForIdleSync();}
    private void editSearch(String value)throws Exception{runOnMainSync(()->{EditText input=findInput(target.getWindow().getDecorView());check(input!=null,"search input");input.setText(value);});Thread.sleep(200);waitForIdleSync();}
    private boolean cardPresent(String title){boolean[] present={false};runOnMainSync(()->present[0]=card(title)!=null);return present[0];}
    private LinearLayout card(String title){TextView view=findTextView(target.getWindow().getDecorView(),title);return view!=null&&view.getParent() instanceof LinearLayout?(LinearLayout)view.getParent():null;}
    private List<String> titles(){ArrayList<String> result=new ArrayList<>();runOnMainSync(()->collectTitles(target.getWindow().getDecorView(),result));return result;}
    private static void collectTitles(View view,List<String> result){if(view instanceof TextView){String text=((TextView)view).getText().toString();if(text.equals("Alpha tool")||text.equals("Beta slow"))result.add(text);}if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)collectTitles(group.getChildAt(i),result);}}
    private void clickDialog(String text)throws Exception{AccessibilityNodeInfo node=waitNode(text,false);AccessibilityNodeInfo actionable=node;while(!actionable.isClickable()&&actionable.getParent()!=null)actionable=actionable.getParent();check(actionable.performAction(AccessibilityNodeInfo.ACTION_CLICK),"dialog action "+text);waitForIdleSync();}
    private void selectRow(String text)throws Exception{tap(waitNode(text,false));}
    private void selectRowPrefix(String text)throws Exception{tap(waitNode(text,true));}
    private void tap(AccessibilityNodeInfo row)throws Exception{android.graphics.Rect bounds=new android.graphics.Rect();row.getBoundsInScreen(bounds);check(!bounds.isEmpty(),"visible row bounds");long now=SystemClock.uptimeMillis();MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,bounds.exactCenterX(),bounds.exactCenterY(),0),up=MotionEvent.obtain(now,now+40,MotionEvent.ACTION_UP,bounds.exactCenterX(),bounds.exactCenterY(),0);try{check(getUiAutomation().injectInputEvent(down,true)&&getUiAutomation().injectInputEvent(up,true),"row touch");}finally{down.recycle();up.recycle();}waitForIdleSync();}
    private void setDialogInput(String text)throws Exception{long deadline=System.currentTimeMillis()+5000;while(System.currentTimeMillis()<deadline){AccessibilityNodeInfo root=ownWindow();if(root!=null){AccessibilityNodeInfo input=editable(root);if(input!=null){Bundle value=new Bundle();value.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);check(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,value),"set dialog input");waitForIdleSync();return;}}Thread.sleep(100);}throw new AssertionError("No dialog editor");}
    private void waitText(String text)throws Exception{waitNode(text,true);}
    private AccessibilityNodeInfo waitNode(String text,boolean contains)throws Exception{long deadline=System.currentTimeMillis()+15000;while(System.currentTimeMillis()<deadline){AccessibilityNodeInfo root=ownWindow();if(root!=null){AccessibilityNodeInfo found=findNode(root,text,contains);if(found!=null)return found;}Thread.sleep(100);}throw new AssertionError("Missing window text: "+text);}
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
