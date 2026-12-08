// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion.tests;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.GZIPInputStream;

/** Test APK only. Root archive API is redirected to isolated app-private fixtures. */
public final class ArchiveRunner extends NativeTestInstrumentation {
    private Activity target;
    private File fixture;
    private Field backend;
    private String originalBackend,restoreId,previousRestore;
    private SharedPreferences preferences;
    private boolean hadPrevious;
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        Bundle result=new Bundle();Throwable failed=null;
        try{
            long started=SystemClock.uptimeMillis();
            target=startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext().getPackageName(),getTargetContext().getPackageName()+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
            settle();long ready=SystemClock.uptimeMillis()-started;
            backend=target.getClass().getDeclaredField("BACKEND");backend.setAccessible(true);originalBackend=(String)backend.get(null);
            preferences=getTargetContext().getSharedPreferences("native-client",0);hadPrevious=preferences.contains("lastRestore");previousRestore=preferences.getString("lastRestore","");
            fixture=new File(getTargetContext().getFilesDir(),"archive-ui-test-"+UUID.randomUUID());check(fixture.mkdir(),"fixture directory");
            File data=new File(fixture,"config"),wrapper=new File(fixture,"backend");check(data.mkdir()&&wrapper.mkdir(),"fixture subdirectories");
            write(new File(data,"config.txt"),"original-native-value\n");write(new File(data,"unrelated.txt"),"keep me\n");
            String transfers=new File(getTargetContext().getFilesDir(),"transfers").getAbsolutePath();
            write(new File(wrapper,"archive-api.sh"),"#!/system/bin/sh\nexport RESUSFS_DATA_DIR="+quote(data.getAbsolutePath())+" RESUSFS_TRANSFER_DIR="+quote(transfers)+"\nexec /system/bin/sh "+quote(originalBackend+"archive-api.sh")+" \"$@\"\n");
            runOnMainSync(()->{try{backend.set(null,wrapper.getAbsolutePath()+"/");}catch(Exception e){throw new RuntimeException(e);}});
            File exported=new File(fixture,"export.tar.gz");deliver(42,Uri.fromFile(exported));settle();waitText("Backup exported.",true);clickText("OK");
            check(exported.isFile(),"native export document exists");
            try(InputStream input=new GZIPInputStream(new FileInputStream(exported));ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] block=new byte[4096];int count;while((count=input.read(block))!=-1)bytes.write(block,0,count);
                String raw=new String(bytes.toByteArray(),StandardCharsets.UTF_8);check(raw.contains("original-native-value"),"export uses isolated config");
            }
            File imported=new File(fixture,"import.tar.gz");
            try(InputStream input=getContext().getAssets().open("restore-fixture.tar.gz");OutputStream output=new FileOutputStream(imported)){byte[] block=new byte[4096];int count;while((count=input.read(block))!=-1)output.write(block,0,count);}
            deliver(43,Uri.fromFile(imported));settle();waitText("Review saved-file restore",false);
            check(read(new File(data,"config.txt")).equals("original-native-value\n"),"preview does not restore");
            clickText("All file paths");waitText("All files in this restore",false);waitText("new/nested.txt",true);clickText("Close");
            clickText("Restore saved files");waitText("Restore these saved files?",false);clickText("Apply");settle();waitText("Saved files restored.",true);clickText("OK");
            restoreId=preferences.getString("lastRestore","");check(restoreId.matches("transfer\\.[A-Za-z0-9]{12}"),"recovery id retained");
            check(read(new File(data,"config.txt")).equals("restored-by-native-ui\n"),"native restore contents");check(rootRead(new File(data,"new/nested.txt")).trim().equals("new-native-file"),"new root-owned file restored");check(read(new File(data,"unrelated.txt")).equals("keep me\n"),"unrelated data preserved");
            runOnMainSync(()->{View button=findText(target.getWindow().getDecorView(),"Backup and restore");check(button!=null,"Home backup entry");button.performClick();});
            waitText("Roll back last restore",false);clickText("Roll back last restore");waitText("Roll back saved-file restore?",false);clickText("Apply");settle();waitText("state=rolled_back",true);clickText("OK");
            check(read(new File(data,"config.txt")).equals("original-native-value\n"),"native rollback contents");rootCheckAbsent(new File(data,"new/nested.txt"));rootCheckAbsent(new File(data,"new"));
            Field session=target.getClass().getDeclaredField("rootSession");session.setAccessible(true);Object root=session.get(target);Method starts=root.getClass().getDeclaredMethod("starts");starts.setAccessible(true);int processes=(Integer)starts.invoke(root);check(processes==1,"root interpreter reused across archive UI operations");
            result.putString("stream","Native export, validated import preview, full file list, restore and rollback passed against isolated data. Root interpreter starts="+processes+". Launch-to-ready observation="+ready+" ms (includes test settling). Picker UI not driven; document results supplied by the test.\n");
        }catch(Throwable failure){failed=failure;}
        finally{
            try{
                if(preferences!=null){SharedPreferences.Editor edit=preferences.edit();if(hadPrevious)edit.putString("lastRestore",previousRestore);else edit.remove("lastRestore");check(edit.commit(),"restore original app preference");}
                if(target!=null&&fixture!=null){
                    String parent=getTargetContext().getFilesDir().getCanonicalPath()+"/";check(fixture.getCanonicalPath().startsWith(parent+"archive-ui-test-"),"cleanup scope");
                    String command="rm -rf "+quote(fixture.getAbsolutePath());
                    if(restoreId!=null&&restoreId.matches("transfer\\.[A-Za-z0-9]{12}"))command+=" "+quote(new File(new File(getTargetContext().getFilesDir(),"transfers"),restoreId).getAbsolutePath());
                    Method rootOutput=target.getClass().getDeclaredMethod("rootOutput",String.class);rootOutput.setAccessible(true);rootOutput.invoke(target,command);
                }
                if(backend!=null&&originalBackend!=null)runOnMainSync(()->{try{backend.set(null,originalBackend);}catch(Exception e){throw new RuntimeException(e);}});
            }catch(Throwable cleanup){if(failed==null)failed=cleanup;else failed.addSuppressed(cleanup);}
        }
        if(failed!=null){result.putString("stream",failed.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}else finish(Activity.RESULT_OK,result);
    }
    private String rootRead(File file)throws Exception{return rootInspect("cat ",file,"");}
    private void rootCheckAbsent(File file)throws Exception{rootInspect("[ ! -e ",file," ]");}
    private String rootInspect(String prefix,File file,String suffix)throws Exception{
        check(file.getAbsolutePath().startsWith(fixture.getAbsolutePath()+"/"),"root assertion scope");
        Method output=target.getClass().getDeclaredMethod("rootOutput",String.class);output.setAccessible(true);
        return (String)output.invoke(target,prefix+quote(file.getAbsolutePath())+suffix);
    }
    private void deliver(int request,Uri uri)throws Exception{
        Method callback=target.getClass().getDeclaredMethod("onActivityResult",int.class,int.class,Intent.class);callback.setAccessible(true);
        runOnMainSync(()->{try{callback.invoke(target,request,Activity.RESULT_OK,new Intent().setData(uri));}catch(Exception e){throw new RuntimeException(e);}});
    }
    private void settle()throws Exception{
        long deadline=SystemClock.uptimeMillis()+45000;
        while(SystemClock.uptimeMillis()<deadline){waitForIdleSync();boolean[] busy={true};runOnMainSync(()->busy[0]=hasWorking(target.getWindow().getDecorView()));if(!busy[0]){Thread.sleep(100);waitForIdleSync();return;}Thread.sleep(100);}throw new IOException("Native operation did not settle");
    }
    private void waitText(String expected,boolean contains)throws Exception{waitNode(expected,contains);}
    private AccessibilityNodeInfo waitNode(String text,boolean contains)throws Exception{
        long deadline=SystemClock.uptimeMillis()+10000;
        while(SystemClock.uptimeMillis()<deadline){AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();if(root!=null&&getTargetContext().getPackageName().contentEquals(root.getPackageName()==null?"":root.getPackageName())){AccessibilityNodeInfo found=node(root,text,contains);if(found!=null)return found;}Thread.sleep(100);}AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();StringBuilder observed=new StringBuilder();if(root!=null){if(getTargetContext().getPackageName().contentEquals(root.getPackageName()==null?"":root.getPackageName()))describe(root,observed);else observed.append("Active package: ").append(root.getPackageName());}throw new IOException("Missing target-app UI text: "+text+"; observed: "+observed);
    }
    private static void describe(AccessibilityNodeInfo root,StringBuilder out){if(out.length()>4096)return;if(root.getText()!=null)out.append(root.getText()).append(" | ");for(int i=0;i<root.getChildCount();i++){AccessibilityNodeInfo child=root.getChild(i);if(child!=null)describe(child,out);}}
    private void clickText(String text)throws Exception{AccessibilityNodeInfo button=waitNode(text,false);while(button!=null&&!button.isClickable())button=button.getParent();check(button!=null&&button.performAction(AccessibilityNodeInfo.ACTION_CLICK),"click "+text);waitForIdleSync();}
    private static AccessibilityNodeInfo node(AccessibilityNodeInfo root,String expected,boolean contains){CharSequence value=root.getText();if(value!=null&&(contains?value.toString().contains(expected):value.toString().equalsIgnoreCase(expected)))return root;for(int i=0;i<root.getChildCount();i++){AccessibilityNodeInfo child=root.getChild(i);if(child!=null){AccessibilityNodeInfo found=node(child,expected,contains);if(found!=null)return found;}}return null;}
    private static View findText(View view,String text){if(view instanceof TextView&&((TextView)view).getText().toString().equals(text))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=findText(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private static boolean hasWorking(View view){if(view instanceof TextView&&((TextView)view).getText().toString().startsWith("Working…"))return true;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(hasWorking(group.getChildAt(i)))return true;}return false;}
    private static String read(File file)throws IOException{return new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8);}
    private static void write(File file,String value)throws IOException{try(OutputStream out=new FileOutputStream(file)){out.write(value.getBytes(StandardCharsets.UTF_8));}}
    private static String quote(String value){return "'"+value.replace("'","'\\''")+"'";}
    private static void check(boolean condition,String message){if(!condition)throw new AssertionError(message);}
}
