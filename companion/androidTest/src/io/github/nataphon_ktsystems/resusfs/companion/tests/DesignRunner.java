// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion.tests;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.TextView;
import java.io.*;

/** Test APK only: draws the target's views; never captures other applications. */
public final class DesignRunner extends NativeTestInstrumentation {
    private String mode,locale;
    private float fontScale;
    @Override public void onCreate(Bundle args){mode=args==null?"light":args.getString("mode","light");locale=args==null?"en":args.getString("locale","en");fontScale=Float.parseFloat(args==null?"1.0":args.getString("fontScale","1.0"));start();}
    @Override public Activity newActivity(ClassLoader loader,String name,Intent intent)throws InstantiationException,IllegalAccessException,ClassNotFoundException {
        Activity activity=super.newActivity(loader,name,intent);
        Configuration override=new Configuration();
        override.uiMode=Configuration.UI_MODE_TYPE_NORMAL | (mode.equals("dark")?Configuration.UI_MODE_NIGHT_YES:Configuration.UI_MODE_NIGHT_NO);
        override.setLocales(android.os.LocaleList.forLanguageTags(locale));override.setLayoutDirection(java.util.Locale.forLanguageTag(locale));override.fontScale=fontScale;
        activity.applyOverrideConfiguration(override);
        return activity;
    }
    @Override public void onStart(){
        Bundle result=new Bundle();Activity activity=null;
        try{
            Intent launch=new Intent(Intent.ACTION_MAIN).setClassName(getTargetContext().getPackageName(),getTargetContext().getPackageName()+".MainActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
            activity=startActivitySync(launch);
            final Activity target=activity;
            java.lang.reflect.Method translate=target.getClass().getDeclaredMethod("label",String.class);translate.setAccessible(true);
            String home=(String)translate.invoke(target,"Home");
            if(locale.equals("fr-FR")&&!home.equals("Domicile"))throw new AssertionError("French shared translation missing: "+home);
            if(locale.equals("ar")&&!home.equals("الرئيسية"))throw new AssertionError("Arabic shared translation missing: "+home);
            if(locale.equals("ar")&&target.getResources().getConfiguration().getLayoutDirection()!=View.LAYOUT_DIRECTION_RTL)throw new AssertionError("Arabic layout must be RTL");
            if(!translate.invoke(target,"my_private_script.sh").equals("my_private_script.sh"))throw new AssertionError("Unknown user text must stay verbatim");
            File directory=new File(getTargetContext().getFilesDir(),"design-validation");if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Cannot create screenshot folder");
            for(String page:new String[]{"Home","SuSFS","UserHub","More"}){
                String caption=(String)translate.invoke(target,page);
                waitForIdleSync();runOnMainSync(()->{View navigation=findDescription(target.getWindow().getDecorView(),caption);if(navigation==null)throw new AssertionError("Missing navigation: "+caption);if(navigation.getHeight()<48*target.getResources().getDisplayMetrics().density)throw new AssertionError("Navigation touch target too small");navigation.performClick();});
                settle(target);
                final File file=new File(directory,mode+"-"+locale+"-"+fontScale+"-"+page.toLowerCase(java.util.Locale.ROOT)+".png");
                final Throwable[] error={null};
                runOnMainSync(()->{
                    View view=target.getWindow().getDecorView();Bitmap bitmap=Bitmap.createBitmap(view.getWidth(),view.getHeight(),Bitmap.Config.ARGB_8888);
                    try(FileOutputStream stream=new FileOutputStream(file)){view.draw(new Canvas(bitmap));if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,stream))throw new IOException("Screenshot encoding failed");}
                    catch(Throwable failure){error[0]=failure;}finally{bitmap.recycle();}
                });
                if(error[0]!=null)throw new IOException("Capture failed",error[0]);
            }
            result.putString("stream","Captured four "+mode+" "+locale+" fontScale="+fontScale+" pages. Translation/fallback, RTL configuration and navigation touch sizes checked. Test-only Activity configuration; no device settings applied.\n");finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){result.putString("stream",failure.toString()+"\n");finish(Activity.RESULT_CANCELED,result);}
    }
    private void settle(Activity target)throws Exception{
        long deadline=System.currentTimeMillis()+20000;
        while(System.currentTimeMillis()<deadline){
            waitForIdleSync();final boolean[] waiting={true};runOnMainSync(()->waiting[0]=containsWorking(target.getWindow().getDecorView()));
            if(!waiting[0]){Thread.sleep(150);waitForIdleSync();return;}Thread.sleep(150);
        }throw new IOException("UI did not finish its read-only refresh");
    }
    private static View findDescription(View view,String text){
        if(text.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=findDescription(group.getChildAt(i),text);if(found!=null)return found;}}return null;
    }
    private static boolean containsWorking(View view){
        if(view instanceof TextView&&((TextView)view).getText().toString().startsWith("Working…"))return true;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(containsWorking(group.getChildAt(i)))return true;}return false;
    }
}
