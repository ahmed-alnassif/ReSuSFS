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

/** Test APK only. Large-file editor operations use isolated app-private fixtures. */
public final class EditorRunner extends Instrumentation {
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
            target=startActivitySync(new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext().getPackageName(),getTargetContext().getPackageName()+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));settle();
            backend=target.getClass().getDeclaredField("BACKEND");backend.setAccessible(true);originalBackend=(String)backend.get(null);
            fixture=new File(getTargetContext().getFilesDir(),"archive-ui-test-editor-"+UUID.randomUUID());check(fixture.mkdir(),"fixture directory");
            File data=new File(fixture,"config"),scripts=new File(data,"scripts"),wrapper=new File(fixture,"backend");check(data.mkdir()&&scripts.mkdir()&&wrapper.mkdir(),"fixture subdirectories");
            StringBuilder body=new StringBuilder("#!/system/bin/sh\n#title=Large fixture\n#tags=test\n");while(body.length()<180000)body.append("# unchanged body ไทย\r\n");String original=body.toString();
            File script=new File(scripts,"large.sh");write(script,original);
            String transfers=new File(getTargetContext().getFilesDir(),"transfers").getAbsolutePath();
            for(String name:new String[]{"client-api.sh","userhub-api.sh"})write(new File(wrapper,name),"#!/system/bin/sh\nexport RESUSFS_DATA_DIR="+quote(data.getAbsolutePath())+" RESUSFS_MODDIR="+quote(fixture.getAbsolutePath())+" RESUSFS_TRANSFER_DIR="+quote(transfers)+"\nexec /system/bin/sh "+quote(originalBackend+name)+" \"$@\"\n");
            runOnMainSync(()->{try{backend.set(null,wrapper.getAbsolutePath()+"/");}catch(Exception e){throw new RuntimeException(e);}});
            rootInspect("chmod 750 ",script,"");
            openEditor("script:large.sh");settle();waitText("script:large.sh · saved file",false);
            String changed=original+"# saved by native editor\n";setInput(changed);
            Class<?> done=Class.forName(target.getClass().getName()+"$Done",true,target.getClassLoader());Object callback=Proxy.newProxyInstance(target.getClassLoader(),new Class<?>[]{done},(proxy,method,values)->null);
            Method quiet=target.getClass().getDeclaredMethod("executeQuiet",String.class,done);quiet.setAccessible(true);
            runOnMainSync(()->{try{quiet.invoke(target,"sleep 2; printf queued-read",callback);}catch(Exception e){throw new RuntimeException(e);}});
            clickText("Save");Field pending=target.getClass().getDeclaredField("pendingWork");pending.setAccessible(true);int[] queued={0};runOnMainSync(()->{try{queued[0]=pending.getInt(target);}catch(Exception e){throw new RuntimeException(e);}});check(queued[0]>=2,"save queues behind active I/O rather than being dropped");
            settle();waitText("Saved. Runtime settings have not been applied.",true);clickText("OK");
            check(rootHash(script).equals(hash(changed)),"large UTF-8/CRLF save exact bytes");check(rootInspect("stat -c %a ",script,"").trim().equals("750"),"script mode preserved");
            openEditor("script:large.sh");settle();setInput("my unsaved edit");rootInspect("printf 'external writer' > ",script,"");clickText("Save");settle();waitText("Save failed.",true);clickText("OK");
            check(rootHash(script).equals(hash("external writer")),"external edit preserved after conflict");sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);waitText("Discard unsaved edits?",false);clickText("Apply");
            // Test the native import handler with a document larger than the old argv limit.
            File imported=new File(fixture,"import.sh");write(imported,original);Field destination=target.getClass().getDeclaredField("importTarget");destination.setAccessible(true);runOnMainSync(()->{try{destination.set(target,"script");}catch(Exception e){throw new RuntimeException(e);}});
            deliver(41,Uri.fromFile(imported));settle();waitText("Import script for review",false);setInput("imported-large.sh");clickText("Review");settle();waitText("script:imported-large.sh · saved file",false);clickText("Save");settle();waitText("Saved. Runtime settings have not been applied.",true);clickText("OK");
            check(rootHash(new File(scripts,"imported-large.sh")).equals(hash(original)),"large document import/save exact bytes");
            Method rootOutput=target.getClass().getDeclaredMethod("rootOutput",String.class);rootOutput.setAccessible(true);boolean[] guarded={false};runOnMainSync(()->{try{rootOutput.invoke(target,"printf forbidden-main-thread");}catch(InvocationTargetException expected){guarded[0]=expected.getCause() instanceof IllegalStateException;}catch(Exception ignored){}});check(guarded[0],"main-thread root I/O rejected before execution");
            Field session=target.getClass().getDeclaredField("rootSession");session.setAccessible(true);Object root=session.get(target);Method starts=root.getClass().getDeclaredMethod("starts");starts.setAccessible(true);check((Integer)starts.invoke(root)==1,"root session reused");
            result.putString("stream","Native large-file editor/import passed: exact UTF-8/CRLF bytes, save queued behind active I/O, preserved file mode, conflict kept external data, unsaved Back confirmation, main-thread root-I/O guard, one root interpreter. Synthetic document results supplied; picker UI not driven.\n");
        }catch(Throwable failure){failed=failure;}
        finally{
            try{
                if(target!=null&&fixture!=null){check(fixture.getCanonicalPath().startsWith(getTargetContext().getFilesDir().getCanonicalPath()+"/archive-ui-test-editor-"),"cleanup scope");Method rootOutput=target.getClass().getDeclaredMethod("rootOutput",String.class);rootOutput.setAccessible(true);rootOutput.invoke(target,"rm -rf "+quote(fixture.getAbsolutePath()));}
                if(backend!=null&&originalBackend!=null)runOnMainSync(()->{try{backend.set(null,originalBackend);}catch(Exception e){throw new RuntimeException(e);}});
            }catch(Throwable cleanup){if(failed==null)failed=cleanup;else failed.addSuppressed(cleanup);}
        }
        if(failed!=null){result.putString("stream",failed.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}else finish(Activity.RESULT_OK,result);
    }
    private void openEditor(String key)throws Exception{Method open=target.getClass().getDeclaredMethod("openConfiguration",String.class);open.setAccessible(true);runOnMainSync(()->{try{open.invoke(target,key);}catch(Exception error){throw new RuntimeException(error);}});}
    private void setInput(String text)throws Exception{AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();check(root!=null&&getTargetContext().getPackageName().contentEquals(root.getPackageName()),"target input window");AccessibilityNodeInfo input=editable(root);check(input!=null,"editable field");Bundle value=new Bundle();value.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,text);check(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,value),"set editor text");waitForIdleSync();}
    private static AccessibilityNodeInfo editable(AccessibilityNodeInfo node){if(node.isEditable())return node;for(int i=0;i<node.getChildCount();i++){AccessibilityNodeInfo child=node.getChild(i);if(child!=null){AccessibilityNodeInfo found=editable(child);if(found!=null)return found;}}return null;}
    private String rootHash(File file)throws Exception{return rootInspect("sha256sum ",file,"").substring(0,64);}
    private static String hash(String text)throws Exception{byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));StringBuilder result=new StringBuilder();for(byte value:digest)result.append(String.format(Locale.ROOT,"%02x",value&255));return result.toString();}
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
        while(SystemClock.uptimeMillis()<deadline){AccessibilityNodeInfo root=getUiAutomation().getRootInActiveWindow();if(root!=null&&getTargetContext().getPackageName().contentEquals(root.getPackageName()==null?"":root.getPackageName())){AccessibilityNodeInfo found=node(root,text,contains);if(found!=null)return found;}Thread.sleep(100);}throw new IOException("Missing target-app UI text: "+text);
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
