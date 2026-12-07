// SPDX-License-Identifier: GPL-3.0-only
package io.github.nataphon_ktsystems.resusfs.companion;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Native module client. No WebView, network, background service or root-grant manipulation. */
public final class MainActivity extends Activity {
    static final String MODULE = "/data/adb/modules/ReSuSFS/";
    int INK=0xff1d1b20, MUTED=0xff49454f, GREEN=0xff6750a4, BACK=0xfffef7ff, SURFACE=0xfff3edf7;
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    LinearLayout content;
    TextView notice;
    String tab="Overview", report="", runtime="";
    final Map<String,String> facts = new HashMap<>();
    final ArrayList<String> types = new ArrayList<>();
    final Map<String,String> policy = new HashMap<>();
    final ArrayList<String> replacements = new ArrayList<>();
    boolean busy=false;

    @Override public void onCreate(Bundle state) {
        boolean dark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        setTheme(getResources().getIdentifier(dark?"AppThemeDark":"AppTheme","style",getPackageName()));
        super.onCreate(state);
        if(dark){INK=0xffe6e0e9;MUTED=0xffcac4d0;GREEN=0xffd0bcff;BACK=0xff141218;SURFACE=0xff211f26;}
        if(android.os.Build.VERSION.SDK_INT>=31)GREEN=getResources().getColor(dark?android.R.color.system_accent1_200:android.R.color.system_accent1_600,getTheme());
        getWindow().setStatusBarColor(BACK);getWindow().setNavigationBarColor(BACK);render();
    }
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(6),0,dp(6));return t;}
    LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    LinearLayout card(String title,String detail){
        LinearLayout box=column();box.setPadding(dp(18),dp(12),dp(18),dp(12));
        GradientDrawable bg=new GradientDrawable();bg.setColor(SURFACE);bg.setCornerRadius(dp(20));box.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(14);box.setLayoutParams(lp);
        TextView head=text(title,20,INK);head.setTypeface(null,Typeface.BOLD);box.addView(head);
        if(!detail.isEmpty())box.addView(text(detail,14,MUTED));content.addView(box);return box;
    }
    void button(LinearLayout parent,String title,Runnable action){Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setEnabled(!busy);b.setOnClickListener(v->action.run());parent.addView(b);}
    String value(String key,String fallback){String s=facts.get(key);return s==null||s.isEmpty()?fallback:s;}
    void render(){
        LinearLayout root=column();root.setPadding(dp(20),dp(20),dp(20),0);root.setBackgroundColor(BACK);
        ImageView brand=new ImageView(this);brand.setImageResource(getResources().getIdentifier("resusfs_icon","drawable",getPackageName()));brand.setContentDescription("ReSuSFS project icon");root.addView(brand,new LinearLayout.LayoutParams(dp(56),dp(56)));
        TextView title=text("ReSuSFS",30,INK);title.setTypeface(null,Typeface.BOLD);root.addView(title);
        root.addView(text("Companion · development preview",13,MUTED));
        LinearLayout nav=new LinearLayout(this);
        for(String name:new String[]{"Overview","Protection","Diagnostics"}){Button b=new Button(this);b.setText(name);b.setTextSize(12);b.setAllCaps(false);b.setEnabled(!busy);b.setTextColor(tab.equals(name)?GREEN:MUTED);b.setLayoutParams(new LinearLayout.LayoutParams(0,dp(52),1));b.setOnClickListener(v->{tab=name;render();});nav.addView(b);}root.addView(nav);
        notice=text(busy?"Working… root approval may appear in your manager.":"",13,MUTED);root.addView(notice);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);content=column();scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        if(tab.equals("Overview"))overview();else if(tab.equals("Protection"))protection();else diagnostics();
    }
    void overview(){
        String state=facts.isEmpty()?"Connect to your module":value("loaded","0").equals("1")?"Module loaded":"Module not loaded";
        LinearLayout c=card(state,facts.isEmpty()?"Request root access through your installed root manager to read module status.":value("card","Check Diagnostics for details."));
        button(c,"Refresh status",()->refresh());
        if(!facts.isEmpty()){
            card("Runtime protection",runtime.isEmpty()?"Context-hiding interface unavailable. Saved configuration alone does not mean protection is active.":runtime);
            LinearLayout details=card("ReSuSFS details",value("version","Unknown version")+"\nKernel "+value("kernel","unknown"));
            details.addView(text("Module health does not establish whether a banking app will accept this device.",13,MUTED));
        }
    }
    void protection(){
        LinearLayout c=card("Hidden SELinux types","These names are managed and restored by the SUSFS LKM provider. Active hooks are shown separately. Applies only to eligible app processes; check the app’s KernelSU module-unmount setting.");
        if(types.isEmpty())c.addView(text("No saved types loaded. Refresh before editing.",14,MUTED));
        for(String type:types){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView label=text(type,16,INK);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));Button remove=new Button(this);remove.setText("Remove");remove.setAllCaps(false);remove.setEnabled(!busy);remove.setOnClickListener(v->confirm("Remove "+type+"?","This changes saved and runtime context hiding.",()->command("companion.sh","contexts","remove",type)));row.addView(remove);c.addView(row);}
        button(c,"Add a type",()->editType());button(c,"Refresh",()->refresh());
        c.addView(text("Hiding root-tool types can affect tools that legitimately use them. No root access or app profile is changed here.",13,MUTED));
        LinearLayout views=card("Policy text views","Changes the readable copies of three policy-text files for eligible apps. The enforced SELinux policy is unchanged.");
        if(!policy.containsKey("enabled")){
            views.addView(text("This module does not expose the policy-text backend. Update the module to manage it here; existing device rules are untouched.",14,MUTED));
        }else{
            final boolean enabled="1".equals(policy.get("enabled"));
            Switch toggle=new Switch(this);toggle.setText("Enable filtered text views");toggle.setChecked(enabled);toggle.setEnabled(!busy);
            toggle.setOnClickListener(v->{toggle.setChecked(enabled);confirm(enabled?"Disable text filtering?":"Enable text filtering?", "Only the configured literal replacements are used. The module restores this setting at boot.",()->command("policy_text.sh",enabled?"disable":"enable"));});views.addView(toggle);
            views.addView(text("Saved: "+(enabled?"enabled":"disabled")+" · Active files: "+policy.get("active_files")+" of 3",14,GREEN));
            if(enabled && (!"3".equals(policy.get("active_files")) || !"1".equals(policy.get("rules_match"))))views.addView(text("Saved settings are not fully active. Check diagnostics before relying on them.",14,0xff9b3c20));
            for(String rule:replacements){String[] pair=rule.split("\\|",2);if(pair.length!=2)continue;views.addView(text(pair[0]+" → "+pair[1],16,INK));button(views,"Remove "+pair[0],()->confirm("Remove replacement?",rule,()->command("policy_text.sh","remove",pair[0])));}
            button(views,"Add replacement",()->editReplacement());
            views.addView(text("Affected files\n/vendor/etc/selinux/vendor_sepolicy.cil\n/system_ext/etc/selinux/system_ext_sepolicy.cil\n/vendor/etc/selinux/vendor_file_contexts",12,MUTED));
        }
    }
    void diagnostics(){
        LinearLayout c=card("Diagnostics","Read module checks and share the result. Kernel loading and the boot guard remain with the SUSFS provider. ReSuSFS owns these protection settings.");
        button(c,"Run checks",()->execute(shell("companion.sh","check"),r->{report=r.out;render();message(r.code==0?"Checks finished":"Checks reported a failure");}));
        button(c,"Copy report",()->{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ReSuSFS diagnostics",report));message("Report copied");});
        if(!report.isEmpty()){TextView t=text(report,12,INK);t.setTypeface(Typeface.MONOSPACE);t.setTextIsSelectable(true);c.addView(t);}
    }
    void editReplacement(){
        LinearLayout fields=column();fields.setPadding(dp(20),0,dp(20),0);EditText from=new EditText(this),to=new EditText(this);from.setHint("Original identifier");to.setHint("Equal-length replacement");from.setSingleLine();to.setSingleLine();fields.addView(from);fields.addView(to);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Literal text replacement").setView(fields).setNegativeButton("Cancel",null).setPositiveButton("Add",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String a=from.getText().toString().trim(),b=to.getText().toString().trim();if(!a.matches("[A-Za-z0-9_]{1,63}")||!b.matches("[A-Za-z0-9_]{1,63}")||a.length()!=b.length()||a.equals(b)){to.setError("Use different equal-length ASCII identifiers");return;}dialog.dismiss();command("policy_text.sh","add",a,b);}));dialog.show();
    }
    void editType(){EditText field=new EditText(this);field.setSingleLine();field.setHint("SELinux type, for example adbroot");field.setPadding(dp(20),dp(12),dp(20),dp(12));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Add hidden type").setView(field).setNegativeButton("Cancel",null).setPositiveButton("Add",null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String name=field.getText().toString().trim();if(!name.matches("[A-Za-z0-9_]{1,63}")){field.setError("Use 1–63 letters, digits or underscores");return;}dialog.dismiss();confirm("Hide "+name+"?","Eligible apps will see this type as absent. Root-tool domains require care.",()->command("companion.sh","contexts","add",name));}));dialog.show();
    }
    void confirm(String title,String detail,Runnable task){new AlertDialog.Builder(this).setTitle(title).setMessage(detail).setNegativeButton("Cancel",null).setPositiveButton("Apply",(d,w)->task.run()).show();}
    void command(String name,String...args){execute(shell(name,args),r->{if(r.code!=0){refresh();message("Operation did not finish. Saved settings may differ from runtime:\n"+r.out);return;}refresh();});}
    static String quote(String s){return "'"+s.replace("'","'\\''")+"'";}
    static String shell(String name,String...args){
        if(!Arrays.asList("companion.sh","policy_text.sh").contains(name))throw new IllegalArgumentException("Unsupported operation");
        String command="/system/bin/sh "+quote(MODULE+name);for(String a:args)command+=" "+quote(a);return command;
    }
    void refresh(){
        // Read the saved list directly: the current module's 'list' command seeds defaults.
        String script=shell("companion.sh","status")+" && printf '\\n__TYPES__\\n' && "+shell("companion.sh","contexts","list")+"; printf '\\n__RUNTIME__\\n'; "+shell("companion.sh","contexts","runtime")+"; printf '\\n__POLICY__\\n'; "+shell("policy_text.sh","status");
        execute(script,r->{if(r.code!=0){message("Root or module unavailable: "+r.out);return;}String[] parts=r.out.split("__TYPES__",2);if(parts.length!=2){message("Status format unavailable");return;}facts.clear();for(String line:parts[0].split("\\n")){int sep=line.indexOf('=');if(sep>0)facts.put(line.substring(0,sep),line.substring(sep+1));}String[] rest=parts[1].split("__RUNTIME__",2);types.clear();for(String line:rest[0].split("\\n")){line=line.trim();if(line.matches("[A-Za-z0-9_]{1,63}"))types.add(line);}String[] tail=(rest.length>1?rest[1]:"").split("__POLICY__",2);runtime=tail[0].trim();policy.clear();replacements.clear();if(tail.length>1)for(String line:tail[1].split("\\n")){int sep=line.indexOf('=');if(sep>0){String key=line.substring(0,sep).trim(),val=line.substring(sep+1).trim();if(key.equals("rule"))replacements.add(val);else policy.put(key,val);}}render();});
    }
    interface Done{void accept(Result result);}
    static final class Result{final int code;final String out;Result(int c,String o){code=c;out=o;}}
    void execute(String script,Done done){
        if(busy)return;busy=true;render();
        worker.execute(()->{Result result;Process process=null;
            try{
                process=new ProcessBuilder("su","-c",script).redirectErrorStream(true).start();
                final Process running=process;
                ExecutorService reader=Executors.newSingleThreadExecutor();
                try{
                    Future<String> output=reader.submit(()->{try(InputStream stream=running.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){byte[] block=new byte[4096];int n;while((n=stream.read(block))!=-1){if(bytes.size()+n>262144)throw new IOException("Diagnostic output too large");bytes.write(block,0,n);}return bytes.toString("UTF-8");}});
                    if(!running.waitFor(45,TimeUnit.SECONDS)){running.destroyForcibly();throw new IOException("Root request timed out");}
                    result=new Result(running.exitValue(),output.get(5,TimeUnit.SECONDS));
                }finally{reader.shutdownNow();}
            }catch(Exception e){if(process!=null)process.destroyForcibly();result=new Result(1,e.getMessage()==null?e.toString():e.getMessage());}
            Result answer=result;runOnUiThread(()->{if(isDestroyed())return;busy=false;render();done.accept(answer);});
        });
    }
    void message(String s){new AlertDialog.Builder(this).setMessage(s).setPositiveButton("OK",null).show();}
}
