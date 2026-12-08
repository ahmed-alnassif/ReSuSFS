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
    static String BACKEND = "";
    static volatile String legacyLanguage="";
    @Override protected void attachBaseContext(android.content.Context base){
        if(android.os.Build.VERSION.SDK_INT<33&&!legacyLanguage.isEmpty()){
            android.content.res.Configuration configuration=new android.content.res.Configuration(base.getResources().getConfiguration());
            Locale locale=Locale.forLanguageTag(legacyLanguage);configuration.setLocale(locale);configuration.setLayoutDirection(locale);
            base=base.createConfigurationContext(configuration);
        }
        super.attachBaseContext(base);
    }
    static final String[] HELPERS={"companion.sh","policy_text.sh","client-api.sh","userhub-api.sh","task-api.sh","archive-api.sh","locking.sh"};
    int INK=0xff1d1b20, MUTED=0xff49454f, GREEN=0xff6750a4, BACK=0xfffef7ff, SURFACE=0xfff3edf7;
    int PRIMARY_CONTAINER=0xffeaddff, ON_PRIMARY_CONTAINER=0xff21005d, OUTLINE=0xff79747e;
    final ExecutorService worker = Executors.newSingleThreadExecutor();
    final RootSession rootSession = new RootSession();
    String connection = "Connecting…";
    long lastRefresh;
    boolean initializing=true, statusFresh=false;
    android.content.SharedPreferences preferences;
    LinearLayout content;
    TextView notice;
    String tab="Home", report="", runtime="", moreSection="main";
    final ArrayDeque<String> clientEvents=new ArrayDeque<>();
    final Map<String,String> facts = new HashMap<>();
    final ArrayList<String> types = new ArrayList<>();
    final Map<String,String> policy = new HashMap<>();
    final ArrayList<String> replacements = new ArrayList<>();
    boolean busy=true;
    int pendingWork;
    EditorSession activeEditor;
    EditText editorInput;
    ScrollView editorScroll;
    AlertDialog editorDialog;
    Runnable editorObserver;
    boolean editorInterrupted;

    @Override public void onCreate(Bundle state) {
        boolean dark=(getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)==android.content.res.Configuration.UI_MODE_NIGHT_YES;
        setTheme(getResources().getIdentifier(dark?"AppThemeDark":"AppTheme","style",getPackageName()));
        super.onCreate(state);if(state!=null){importTarget=state.getString("importTarget","");tab=state.getString("tab","Home");moreSection=state.getString("moreSection","main");scriptQuery=state.getString("scriptQuery","");scriptTag=state.getString("scriptTag","");}
        Object retained=getLastNonConfigurationInstance();if(retained instanceof EditorSession)activeEditor=(EditorSession)retained;
        editorInterrupted=state!=null&&state.getBoolean("editorOpen",false)&&activeEditor==null;
        if(dark){INK=0xffe6e0e9;MUTED=0xffcac4d0;GREEN=0xffd0bcff;BACK=0xff141218;SURFACE=0xff211f26;PRIMARY_CONTAINER=0xff4f378b;ON_PRIMARY_CONTAINER=0xffeaddff;OUTLINE=0xff938f99;}
        if(android.os.Build.VERSION.SDK_INT>=31){
            GREEN=dynamic(dark?android.R.color.system_accent1_200:android.R.color.system_accent1_600);
            PRIMARY_CONTAINER=dynamic(dark?android.R.color.system_accent1_700:android.R.color.system_accent1_100);
            ON_PRIMARY_CONTAINER=dynamic(dark?android.R.color.system_accent1_100:android.R.color.system_accent1_900);
            INK=dynamic(dark?android.R.color.system_neutral1_100:android.R.color.system_neutral1_900);
            MUTED=dynamic(dark?android.R.color.system_neutral2_200:android.R.color.system_neutral2_700);
            int black=dynamic(android.R.color.system_neutral1_1000),tone10=dynamic(android.R.color.system_neutral1_900);
            BACK=dark?blend(black,tone10,.6f):dynamic(android.R.color.system_neutral1_10);
            SURFACE=dark?blend(tone10,dynamic(android.R.color.system_neutral1_800),.2f):dynamic(android.R.color.system_neutral1_50);
            OUTLINE=dynamic(dark?android.R.color.system_neutral2_400:android.R.color.system_neutral2_500);
        }
        if(android.os.Build.VERSION.SDK_INT>=29)getWindow().getDecorView().setForceDarkAllowed(false);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        getWindow().setStatusBarColor(BACK);getWindow().setNavigationBarColor(BACK);render();
        worker.execute(()->{
            try{
                File directory=new File(getFilesDir(),"backend");if(!directory.isDirectory()&&!directory.mkdirs())throw new IOException("Cannot prepare client helpers");
                for(String name:HELPERS){
                    File destination=new File(directory,name),temporary=new File(directory,name+".new");
                    try(InputStream source=getAssets().open("backend/"+name);OutputStream out=new FileOutputStream(temporary)){byte[] block=new byte[4096];int count;while((count=source.read(block))!=-1)out.write(block,0,count);}
                    if(!temporary.renameTo(destination))throw new IOException("Cannot install client helper "+name);
                }
                BACKEND=directory.getAbsolutePath()+"/";
            }catch(IOException e){runOnUiThread(()->{if(isDestroyed())return;initializing=false;busy=false;connection="Client helper setup failed";render();message(e.getMessage());});return;}
            android.content.SharedPreferences saved=getSharedPreferences("native-client",MODE_PRIVATE);
            String cached=saved.getString("status","");long checked=saved.getLong("checked",0);
            int sort=saved.getInt("scriptSort",0);
            String language=saved.getString("language","");
            runOnUiThread(()->{if(isDestroyed())return;preferences=saved;scriptSort=sort>=0&&sort<=4?sort:0;
                if(android.os.Build.VERSION.SDK_INT<33&&!language.equals(legacyLanguage)){legacyLanguage=language;recreate();return;}
                try{if(!cached.isEmpty()){acceptStatus(new StatusSnapshot(cached));lastRefresh=checked;connection="Cached status · refreshing";}}catch(IllegalArgumentException ignored){}
                initializing=false;busy=pendingWork>0;render();if(activeEditor!=null)showEditor(activeEditor);
                if(editorInterrupted){editorInterrupted=false;message(label("The earlier editor could not be restored. Unsaved edits may be lost. Reopen the saved file and inspect it: an interrupted save may have completed. No save was retried."));}
                if(importTarget.isEmpty())refresh();});
        });
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putBoolean("editorOpen",activeEditor!=null);state.putString("importTarget",importTarget);state.putString("tab",tab);state.putString("moreSection",moreSection);state.putString("scriptQuery",scriptQuery);state.putString("scriptTag",scriptTag);super.onSaveInstanceState(state);}
    @Override protected void onResume(){super.onResume();if(!initializing && importTarget.isEmpty() && !busy && (lastRefresh==0 || System.currentTimeMillis()-lastRefresh>5000))refresh();}
    @Override public Object onRetainNonConfigurationInstance(){
        if(activeEditor!=null){checkpointEditor();activeEditor.detach(editorObserver);}return activeEditor;
    }
    void checkpointEditor(){if(activeEditor!=null&&editorInput!=null){activeEditor.text=editorInput.getText().toString();activeEditor.selectionStart=Math.max(0,editorInput.getSelectionStart());activeEditor.selectionEnd=Math.max(0,editorInput.getSelectionEnd());activeEditor.scrollX=editorInput.getScrollX();activeEditor.scrollY=editorInput.getScrollY();activeEditor.outerScroll=editorScroll==null?0:editorScroll.getScrollY();}}
    @Override protected void onDestroy(){
        if(activeEditor!=null)activeEditor.detach(editorObserver);
        if(editorDialog!=null){editorDialog.setOnDismissListener(null);editorDialog.dismiss();}
        searchTimer.removeCallbacksAndMessages(null);worker.execute(()->rootSession.close());worker.shutdown();super.onDestroy();}
    int dynamic(int resource){return getResources().getColor(resource,getTheme());}
    static int blend(int a,int b,float fraction){return Color.rgb(Math.round(Color.red(a)*(1-fraction)+Color.red(b)*fraction),Math.round(Color.green(a)*(1-fraction)+Color.green(b)*fraction),Math.round(Color.blue(a)*(1-fraction)+Color.blue(b)*fraction));}
    android.graphics.drawable.Drawable rounded(int color,int radius){GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(dp(radius));return shape;}
    android.graphics.drawable.Drawable ripple(int color,int radius){return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf((GREEN&0x00ffffff)|0x22000000),rounded(color,radius),rounded(Color.WHITE,radius));}
    void styleSwitch(Switch control){
        control.setMinHeight(dp(48));control.setThumbTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{GREEN,OUTLINE}));
        control.setTrackTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{PRIMARY_CONTAINER,blend(SURFACE,OUTLINE,.25f)}));
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);t.setPadding(0,dp(6),0,dp(6));return t;}
    LinearLayout column(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
    LinearLayout card(String title,String detail){return cardInto(content,title,detail);}
    LinearLayout cardInto(LinearLayout parent,String title,String detail){
        LinearLayout box=column();box.setPadding(dp(18),dp(12),dp(18),dp(12));
        GradientDrawable bg=new GradientDrawable();bg.setColor(SURFACE);bg.setCornerRadius(dp(24));box.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(14);box.setLayoutParams(lp);
        TextView head=text(title,20,INK);head.setTypeface(null,Typeface.BOLD);box.addView(head);
        if(!detail.isEmpty())box.addView(text(detail,14,MUTED));parent.addView(box);return box;
    }
    Button button(LinearLayout parent,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setTextSize(14);b.setAllCaps(false);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setTextColor(new android.content.res.ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},new int[]{MUTED,ON_PRIMARY_CONTAINER}));b.setBackground(ripple(PRIMARY_CONTAINER,28));b.setPadding(dp(20),dp(10),dp(20),dp(10));b.setEnabled(!busy);b.setOnClickListener(v->action.run());LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.topMargin=dp(8);b.setLayoutParams(params);parent.addView(b);return b;
    }
    LinearLayout navigation(){
        LinearLayout nav=new LinearLayout(this);nav.setPadding(0,dp(8),0,dp(8));nav.setBackgroundColor(SURFACE);
        String[] names={"Home","SuSFS","UserHub","More"},icons={"nav_home","nav_susfs","nav_userhub","nav_more"};
        for(int i=0;i<names.length;i++){
            final String name=names[i];boolean selected=tab.equals(name);LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setPadding(0,dp(4),0,dp(4));item.setMinimumHeight(dp(64));item.setBackground(ripple(SURFACE,24));item.setClickable(true);item.setFocusable(true);item.setSelected(selected);item.setContentDescription(label(name));item.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            android.widget.FrameLayout indicator=new android.widget.FrameLayout(this);indicator.setBackground(rounded(selected?PRIMARY_CONTAINER:SURFACE,20));
            ImageView icon=new ImageView(this);icon.setImageResource(getResources().getIdentifier(icons[i],"drawable",getPackageName()));icon.setColorFilter(selected?ON_PRIMARY_CONTAINER:MUTED);android.widget.FrameLayout.LayoutParams imageParams=new android.widget.FrameLayout.LayoutParams(dp(24),dp(24),Gravity.CENTER);indicator.addView(icon,imageParams);item.addView(indicator,new LinearLayout.LayoutParams(dp(64),dp(32)));
            TextView label=text(label(name),12,selected?INK:MUTED);label.setGravity(Gravity.CENTER);label.setPadding(0,dp(4),0,0);if(selected)label.setTypeface(null,Typeface.BOLD);item.addView(label);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            item.setOnClickListener(v->{if(tab.equals(name))return;tab=name;render();if(!busy){if(name.equals("UserHub"))reloadScripts();else if(name.equals("SuSFS"))loadConfigurationSummary();}});nav.addView(item,new LinearLayout.LayoutParams(0,-2,1));
        }return nav;
    }
    String value(String key,String fallback){String s=facts.get(key);return s==null||s.isEmpty()?fallback:s;}
    void render(){
        LinearLayout root=column();root.setBackgroundColor(BACK);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(20),dp(12),dp(20),dp(4));
        ImageView brand=new ImageView(this);brand.setImageResource(getResources().getIdentifier("resusfs_icon","drawable",getPackageName()));brand.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);LinearLayout.LayoutParams brandParams=new LinearLayout.LayoutParams(dp(36),dp(36));brandParams.setMarginEnd(dp(12));header.addView(brand,brandParams);
        TextView title=text(label("ReSuSFS"),24,INK);title.setTypeface(null,Typeface.BOLD);header.addView(title);root.addView(header);
        notice=text(busy?"Working… root approval may appear in your manager.":label(connection),12,MUTED);notice.setPadding(dp(20),dp(4),dp(20),dp(8));notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);root.addView(notice);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);content=column();content.setPadding(dp(16),dp(8),dp(16),dp(8));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));root.addView(navigation());setContentView(root);
        if(tab.equals("Home"))overview();else if(tab.equals("SuSFS"))configurations();else if(tab.equals("UserHub"))userhub();else more();
    }
    void overview(){
        String state=facts.isEmpty()?"Connect to your module":value("loaded","0").equals("1")?"Provider available":"Provider unavailable";
        LinearLayout c=card(label(state),facts.isEmpty()?"Request root access through your installed root manager to read module status.":value("card","Check Diagnostics for details."));
        button(c,label("Refresh status"),()->refresh());
        button(c,label("Backup and restore"),()->{tab="More";moreSection="backup";render();});
        button(c,label("Community and support"),()->{tab="More";moreSection="main";render();});
        if(lastRefresh>0)c.addView(text((statusFresh?"Last checked: ":"Cached observation from: ")+java.text.DateFormat.getDateTimeInstance().format(new Date(lastRefresh))+". Runtime may have changed since then.",12,MUTED));
        if(!facts.isEmpty()){
            button(c,label("SUSFS capabilities"),()->showCapabilities());
            if(value("module_disabled","0").equals("1"))c.addView(text(label("ReSuSFS is disabled in the root manager. Provider interfaces may still be present."),13,MUTED));
            savedSummary();
            card(label("Runtime context hiding"),runtime.isEmpty()?"Context-hiding interface unavailable. Saved configuration alone does not mean context hiding is active.":runtime);
            LinearLayout details=card(label("ReSuSFS details"),value("version","Unknown version")+"\nKernel "+value("kernel","unknown"));
            details.addView(text(label("SUSFS ")+value("susfs_version","unknown")+" · "+value("variant","unknown variant"),14,MUTED));
            details.addView(text(label("Module health does not establish whether a banking app will accept this device."),13,MUTED));
        }
    }
    void showCapabilities(){
        String features="";try{features=UserScript.decode(value("features64",""));}catch(IllegalArgumentException ignored){}
        String details="SUSFS "+value("susfs_version","unknown")+"\nVariant: "+value("variant","unknown")+"\nUserspace binary: "+(value("binary_available","0").equals("1")?"available":"unavailable")+"\n\n"+(features.isEmpty()?"No enabled-feature list reported.":features);
        TextView text=text(details,13,INK);text.setTypeface(Typeface.MONOSPACE);text.setTextIsSelectable(true);ScrollView scroll=new ScrollView(this);scroll.addView(text);new AlertDialog.Builder(this).setTitle(label("SUSFS capabilities · last checked")).setView(scroll).setPositiveButton(label("Close"),null).show();
    }
    void savedSummary(){
        LinearLayout summary=card(label("Saved configuration"),label("Counts describe saved entries, not proof that each entry is active."));
        String[] keys={"sus_paths","sus_paths_loop","sus_maps","kstat_paths","open_redirect","uname","cmdline_bootconfig"};
        String[] labels={"Hidden paths","Path loops","Hidden maps","Kstat paths","Redirects","Kernel identity","Cmdline / bootconfig"};
        LinearLayout row=null;
        for(int index=0;index<keys.length;index++){
            if(index%2==0){row=new LinearLayout(this);summary.addView(row);}
            final String key=keys[index];String count=value("count_"+key,"—");LinearLayout tile=column();tile.setPadding(dp(12),dp(10),dp(12),dp(10));tile.setMinimumHeight(dp(72));tile.setBackground(ripple(BACK,16));tile.setClickable(true);tile.setFocusable(true);tile.setContentDescription(label(labels[index])+", "+count+" saved entries");
            TextView number=text(count,22,INK),label=text(label(labels[index]),12,MUTED);number.setTypeface(null,Typeface.BOLD);number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tile.addView(number);tile.addView(label);
            tile.setOnClickListener(v->{tab="SuSFS";render();if(!busy)loadConfigurationSummary();});LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);params.setMarginEnd(dp(8));params.bottomMargin=dp(8);row.addView(tile,params);
        }
        summary.addView(text(label("Saved enabled boot entries: ")+value("enabled_boot_entries","—"),13,MUTED));
        button(summary,label("Manage scripts and boot choices"),()->{tab="UserHub";render();if(!busy)reloadScripts();});
    }
    String importTarget="";
    void pickImport(String target){importTarget=target;android.content.Intent intent=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);intent.setType("*/*");intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);try{startActivityForResult(intent,41);}catch(android.content.ActivityNotFoundException e){importTarget="";message(label("No document picker is available"));}}
    @Override protected void onActivityResult(int request,int result,android.content.Intent data){
        super.onActivityResult(request,result,data);
        if(request==42||request==43){importTarget="";if(result==RESULT_OK&&data!=null&&data.getData()!=null){if(request==42)exportArchive(data.getData());else previewArchive(data.getData());}return;}
        if(request!=41)return;
        final String target=importTarget;importTarget="";
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        backgroundWork(()->{
            try(InputStream input=getContentResolver().openInputStream(data.getData())){if(input==null)throw new IOException("Cannot open document");return TextFiles.read(input);}
        },(text,error)->{if(error!=null){message(label("Import failed: ")+error.getMessage());return;}if(target.equals("script"))importScript(text);else openConfiguration(target,text);});
    }
    void importScript(String content){
        EditText name=new EditText(this);name.setSingleLine();name.setHint(label("imported.sh"));AlertDialog dialog=new AlertDialog.Builder(this).setTitle(label("Import script for review")).setView(name).setNegativeButton(label("Cancel"),null).setPositiveButton(label("Review"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String filename=name.getText().toString().trim();if(!filename.endsWith(".sh"))filename+=".sh";if(!filename.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,116}\\.sh")||filename.contains("..")){name.setError("Use a simple .sh filename");return;}final String key="script:"+filename;dialog.dismiss();execute(shell("userhub-api.sh","init"),r->{if(r.code!=0){message(r.out);return;}openConfiguration(key,content);});}));dialog.show();
    }
    static final String[] CONFIG_KEYS={"sus_paths","sus_paths_loop","sus_maps","kstat_paths","open_redirect","uname","cmdline_bootconfig","config"};
    final Map<String,String> entryCounts=new HashMap<>();
    String toggleRevision="",toggleText="";
    static final class ConfigurationSummary {final String counts;final ManagedText toggles;ConfigurationSummary(String counts,ManagedText toggles){this.counts=counts;this.toggles=toggles;}}
    void loadConfigurationSummary(){
        backgroundWork(()->new ConfigurationSummary(rootOutput(shell("client-api.sh","summary","all")),readManagedSync("config")),(summary,error)->{
            if(error!=null){message(label("Cannot refresh configuration: ")+error.getMessage());return;}
            entryCounts.clear();for(String line:summary.counts.split("\n")){String[] field=line.split("=",2);if(field.length==2&&field[1].matches("[0-9]+"))entryCounts.put(field[0],field[1]);}
            toggleRevision=summary.toggles.revision;toggleText=summary.toggles.text;render();
        });
    }
    void toggleControls(){
        LinearLayout box=card(label("Saved toggles"),label("Save preserves other settings and comments. Apply saved file below requests the runtime change separately."));
        if(toggleRevision.isEmpty()){button(box,label("Load saved toggles and counts"),()->loadConfigurationSummary());return;}
        final Map<String,Boolean> edited=ConfigurationText.toggles(toggleText);
        for(String key:ConfigurationText.TOGGLES){Switch control=new Switch(this);control.setText(label(key.equals("HIDE_SUS_MNTS_NON_SU")?"Hide mounts":key.equals("ENABLE_LOG")?"Kernel logging":"AVC log spoofing"));control.setTextSize(13);styleSwitch(control);control.setChecked(edited.get(key));control.setEnabled(!busy);control.setOnCheckedChangeListener((v,checked)->edited.put(key,checked));box.addView(control);}
        button(box,label("Save toggles"),()->{
            saveManagedTransform("config",toggleRevision,()->ConfigurationText.update(toggleText,edited),r->{if(r.code!=0){message(label("Toggle save failed: ")+r.out);return;}loadConfigurationSummary();message(label("Saved; runtime toggles have not been applied."));});
        });
        button(box,label("Reload saved toggles and counts"),()->loadConfigurationSummary());
    }
    void configurations(){
        card(label("SuSFS configuration"),label("Save edits to disk first. Apply is a separate action; command success alone does not prove every kernel setting is active."));
        toggleControls();
        for(String key:CONFIG_KEYS){
            LinearLayout box=card(key.equals("config")?"Runtime toggles":key.replace('_',' '),key.equals("kstat_paths")?"Apply stages kstat entries; it does not commit a later update.":"Persistent configuration · maximum editor size 8 MiB");
            if(entryCounts.containsKey(key))box.addView(text(label("Entries at last read: ")+entryCounts.get(key),13,MUTED));
            button(box,label("Edit saved file"),()->openConfiguration(key));
            button(box,label("Import text for review"),()->pickImport(key));
            button(box,key.equals("kstat_paths")?"Stage saved entries":"Apply saved file",()->confirm(label("Apply ")+key+"?","This requests the existing ReSuSFS backend operation using the saved file. Runtime changes may require further steps or reboot to undo.",()->execute(shell("client-api.sh","apply",key),r->message((r.code==0?"Backend command completed. Verify runtime behavior.":"Apply failed; runtime may be partially changed.")+"\n"+r.out))));
        }
    }
    static final class ManagedText {final String revision,text,tags;ManagedText(String revision,String text,String tags){this.revision=revision;this.text=text;this.tags=tags;}}
    interface TextDone {void accept(ManagedText value);}
    ManagedText readManagedSync(String key)throws Exception{
        File transfer=newTransfer();
        try{
            File staged=new File(transfer,"file.txt");if(!staged.createNewFile())throw new IOException("Cannot prepare text transfer");
            String response=rootOutput(shell("client-api.sh","read-transfer",key,transfer.getName()));String revision=response.split("\n",2)[0].trim();
            if(!revision.equals("missing")&&!revision.matches("[0-9a-f]{64}"))throw new IOException("Invalid file revision");
            try(InputStream input=new FileInputStream(staged)){String text=TextFiles.read(input);return new ManagedText(revision,text,key.startsWith("script:")?ScriptText.tags(text):"");}
        }finally{cleanupTransfer(transfer);}
    }
    void cleanupTransfer(File transfer){try{SafeTar.deleteTree(transfer.toPath());}catch(IOException failure){runOnUiThread(()->{if(!isDestroyed()){clientEvents.addLast("Private transfer cleanup failed; staged data retained");while(clientEvents.size()>100)clientEvents.removeFirst();}});}}
    void readManaged(String key,TextDone done){backgroundWork(()->readManagedSync(key),(value,error)->{if(error!=null)message(label("Cannot open saved file: ")+error.getMessage());else done.accept(value);});}
    void saveManaged(String key,String revision,String text,Done done){saveManagedTransform(key,revision,()->text,done);}
    String writeManagedSync(String helperDirectory,String key,String revision,Callable<String> text)throws Exception{
        File transfer=newTransfer();
        try{
            try(OutputStream output=new FileOutputStream(new File(transfer,"file.txt"))){TextFiles.write(output,text.call());}
            return rootOutput(helperShell(helperDirectory,"client-api.sh","write-transfer",key,revision,transfer.getName()));
        }finally{cleanupTransfer(transfer);}
    }
    void saveManagedTransform(String key,String revision,Callable<String> text,Done done){
        final String helpers=BACKEND;archiveWork(()->writeManagedSync(helpers,key,revision,text),done);
    }
    void openConfiguration(String key){openConfiguration(key,null);}
    void openConfiguration(String key,String imported){
        if(activeEditor!=null){message(label("Finish or discard the current editor first."));return;}
        readManaged(key,state->{activeEditor=new EditorSession(key,state.revision,state.text,imported==null?state.text:imported);showEditor(activeEditor);});
    }
    void closeEditor(EditorSession session){
        if(session.isSaving()||editorInput==null||!editorInput.isEnabled())return;
        Runnable discard=()->{if(editorDialog!=null)editorDialog.dismiss();};
        if(editorInput.getText().toString().equals(session.initial))discard.run();
        else confirm(label("Discard unsaved edits?"),label("The saved file will remain unchanged."),discard);
    }
    void showEditor(EditorSession session){
        EditText editor=new EditText(this);editorInput=editor;editor.setText(session.text);editor.setTypeface(Typeface.MONOSPACE);editor.setTextDirection(View.TEXT_DIRECTION_LTR);editor.setGravity(Gravity.TOP);editor.setMinLines(10);editor.setMaxLines(20);editor.setHorizontallyScrolling(true);
        if(session.tags){editor.setSingleLine();editor.setTypeface(Typeface.DEFAULT);editor.setHint(label("tools, compatibility"));editor.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);}
        editor.setSaveEnabled(false); // The retained model avoids putting multi-megabyte text in a Bundle.
        ScrollView scroll=new ScrollView(this);editorScroll=scroll;scroll.addView(editor);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(session.tags?label("Edit tags · ")+session.key.substring("script:".length()):session.key+" · saved file").setView(scroll).setNegativeButton(label("Cancel"),null).setPositiveButton(label("Save"),null).create();editorDialog=dialog;
        editorObserver=()->runOnUiThread(()->{if(!isDestroyed()&&activeEditor==session&&dialog.isShowing())updateEditor(session,dialog,editor);});session.observe(editorObserver);
        dialog.setOnShowListener(d->{
            editor.setSelection(Math.min(session.selectionStart,editor.length()),Math.min(session.selectionEnd,editor.length()));
            editor.post(()->{scroll.scrollTo(0,session.outerScroll);editor.scrollTo(session.scrollX,session.scrollY);});
            dialog.getButton(-2).setOnClickListener(v->closeEditor(session));
            dialog.getButton(-1).setOnClickListener(v->{
                if(session.isSaving())return;
                String edited=editor.getText().toString();if(edited.length()>TextFiles.MAX_BYTES){editor.setError("Maximum 8 MiB UTF-8");return;}
                checkpointEditor();long attempt=session.beginSave(edited);updateEditor(session,dialog,editor);
                final String helpers=BACKEND;beginWork(true);final long started=System.nanoTime();
                worker.execute(()->{
                    int code=0;String output;
                    try{output=writeManagedSync(helpers,session.key,session.revision,()->session.tags?ScriptText.withTags(session.original,edited):edited);}catch(Exception failure){code=1;output=failure.getMessage()==null?failure.toString():failure.getMessage();}
                    final int exit=code;final long elapsed=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started);
                    // Complete the model even when its submitting Activity has been destroyed.
                    session.complete(attempt,exit,output);
                    runOnUiThread(()->{if(isDestroyed())return;finishWork(false);connection=exit==0?"Connected":"Operation failed · inspect the result";clientEvents.addLast("Editor save exit="+exit+" · "+elapsed+" ms");while(clientEvents.size()>100)clientEvents.removeFirst();render();});
                });
            });
            updateEditor(session,dialog,editor);
        });
        dialog.setCancelable(false);dialog.setCanceledOnTouchOutside(false);
        dialog.setOnKeyListener((d,keycode,event)->{if(keycode!=android.view.KeyEvent.KEYCODE_BACK)return false;if(event.getAction()==android.view.KeyEvent.ACTION_UP)closeEditor(session);return true;});
        dialog.setOnDismissListener(d->{session.detach(editorObserver);if(activeEditor==session){activeEditor=null;editorInput=null;editorScroll=null;editorDialog=null;editorObserver=null;}});
        dialog.show();
        if(android.os.Build.VERSION.SDK_INT>=33&&dialog.isShowing())dialog.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->closeEditor(session));
    }
    void updateEditor(EditorSession session,AlertDialog dialog,EditText editor){
        boolean pending=session.isSaving();dialog.getButton(-1).setEnabled(!pending);dialog.getButton(-2).setEnabled(!pending);editor.setEnabled(!pending);
        EditorSession.Outcome outcome=session.takeOutcome();if(outcome==null)return;
        if(outcome.code==0){dialog.dismiss();if(!session.tags)message(label("Saved. Runtime settings have not been applied."));if(session.key.startsWith("script:"))reloadScripts();else {toggleRevision="";entryCounts.clear();render();}}
        else message(label("Save failed. Keep your edits and reload if another tool changed the file.\n")+outcome.output);
    }
    final ArrayList<UserScript> scripts=new ArrayList<>();
    String scriptQuery="",scriptTag="";
    final android.os.Handler searchTimer=new android.os.Handler(android.os.Looper.getMainLooper());
    int scriptSort=0;
    boolean scriptsLoaded;
    void reloadScripts(){execute(shell("userhub-api.sh","list"),r->{if(r.code!=0){message(label("Cannot load scripts: ")+r.out);return;}ArrayList<UserScript> fresh=new ArrayList<>();try{for(String line:r.out.split("\n")){if(line.trim().isEmpty())continue;String[] fields=line.split("\t",-1);if(fields.length!=9&&fields.length!=10)throw new IllegalArgumentException();fresh.add(new UserScript(fields));}}catch(IllegalArgumentException e){message(label("Invalid script list response"));return;}scripts.clear();scripts.addAll(fresh);scriptsLoaded=true;render();});}
    void userhub(){
        final LinearLayout rows=column();
        LinearLayout tools=card(label("UserHub"),label("Run, edit and schedule your scripts."));
        LinearLayout actions=new LinearLayout(this);tools.addView(actions);
        Button refresh=button(actions,label("Refresh"),()->reloadScripts());LinearLayout.LayoutParams refreshParams=new LinearLayout.LayoutParams(0,-2,1);refreshParams.setMarginEnd(dp(8));refresh.setLayoutParams(refreshParams);
        Button menu=button(actions,label("Actions"),()->new AlertDialog.Builder(this).setTitle(label("UserHub actions")).setItems(new String[]{label("Create script"),label("Import script"),label("Recent tasks"),label("Scheduler log"),label("Sync saved schedules"),label("Clear combined scheduler log")},(d,index)->{
            if(index==0)createScript();else if(index==1)pickImport("script");else if(index==2)recentTasks();else if(index==3)showSchedulerLog("all");else if(index==4)confirm(label("Sync saved schedules?"),label("This updates the running scheduler from saved choices. Scheduled root scripts may run when their next scheduled time is reached."),()->execute(shell("userhub-api.sh","sync-schedules"),r->message(r.out)));else confirm(label("Clear scheduler log?"),label("This clears the shared log for all scripts. A recovery copy is retained."),()->execute(shell("userhub-api.sh","clear-logs","all"),r->message(r.out)));
        }).show());menu.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout searchRow=new LinearLayout(this);searchRow.setGravity(Gravity.CENTER_VERTICAL);searchRow.setPadding(0,dp(8),0,0);tools.addView(searchRow);
        EditText search=new EditText(this);search.setSingleLine();search.setTextSize(16);search.setTextColor(INK);search.setHintTextColor(MUTED);search.setHint(label("Search scripts or tags"));search.setText(scriptQuery);search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);searchRow.addView(search,new LinearLayout.LayoutParams(0,-2,1));
        search.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence text,int start,int count,int after){}public void onTextChanged(CharSequence text,int start,int before,int count){scriptQuery=text.toString();searchTimer.removeCallbacksAndMessages(null);searchTimer.postDelayed(()->{if(!isDestroyed()&&rows.isAttachedToWindow())renderScriptRows(rows);},120);}public void afterTextChanged(android.text.Editable text){}});
        search.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(),0);return true;}return false;});
        Button sort=button(searchRow,label("Sort"),()->new AlertDialog.Builder(this).setTitle(label("Sort scripts")).setSingleChoiceItems(new String[]{label("Name A–Z"),label("Name Z–A"),label("Enabled first"),label("Newest first"),label("Oldest first")},scriptSort,(d,w)->{scriptSort=w;if(preferences!=null)preferences.edit().putInt("scriptSort",w).apply();d.dismiss();render();}).show());sort.setLayoutParams(new LinearLayout.LayoutParams(dp(88),-2));
        TreeSet<String> tags=new TreeSet<>();for(UserScript item:scripts)tags.addAll(item.tagList());if(scriptsLoaded&&!tags.contains(scriptTag))scriptTag="";
        if(!tags.isEmpty()){
            HorizontalScrollView scroll=new HorizontalScrollView(this);scroll.setHorizontalScrollBarEnabled(false);LinearLayout chips=new LinearLayout(this);scroll.addView(chips);
            tagChip(chips,label("All tags"),scriptTag.isEmpty(),()->{scriptTag="";render();});
            for(String tag:tags)tagChip(chips,tag,scriptTag.equals(tag),()->{scriptTag=tag;render();});
            tools.addView(scroll);
        }
        content.addView(rows);renderScriptRows(rows);
    }
    void tagChip(LinearLayout parent,String title,boolean selected,Runnable action){
        Button chip=button(parent,(selected?"✓ ":"")+title,action);chip.setSelected(selected);chip.setTextSize(12);chip.setBackground(ripple(selected?PRIMARY_CONTAINER:SURFACE,24));chip.setTextColor(selected?ON_PRIMARY_CONTAINER:MUTED);LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,-2);params.setMarginEnd(dp(8));params.topMargin=dp(8);chip.setLayoutParams(params);
    }
    void renderScriptRows(LinearLayout rows){
        rows.removeAllViews();List<UserScript> visible=UserScript.select(scripts,scriptQuery,scriptTag,scriptSort);
        for(UserScript item:visible){
            LinearLayout box=cardInto(rows,item.title.isEmpty()?item.name:item.title,item.name+(item.author.isEmpty()?"":"\n"+item.author)+(item.description.isEmpty()?"":"\n"+item.description)+(item.tags.isEmpty()?"":"\nTags: "+item.tags));
            for(String stage:new String[]{"postfs","bootcompleted"}){
                final boolean enabled=stage.equals("postfs")?item.postfs:item.boot;Switch toggle=new Switch(this);styleSwitch(toggle);toggle.setText(stage.equals("postfs")?label("At post-fs-data"):label("At boot completion"));toggle.setTextSize(14);toggle.setChecked(enabled);toggle.setEnabled(!busy);
                toggle.setOnClickListener(v->{toggle.setChecked(enabled);confirm(label("Change saved boot setting?"),item.name+" will "+(enabled?"no longer ":"")+"run at "+stage+" on a future boot.",()->execute(shell("userhub-api.sh","stage",item.name,stage,enabled?"0":"1"),r->{if(r.code!=0)message(r.out);reloadScripts();}));});box.addView(toggle);
            }
            box.addView(text(label("Schedule: ")+(item.schedule.isEmpty()?"off":item.schedule),13,MUTED));
            if(!item.lastRun.isEmpty())box.addView(text(label("Last scheduler report: ")+item.lastRun,12,MUTED));
            LinearLayout actions=new LinearLayout(this);box.addView(actions);
            Button run=button(actions,label("Run"),()->confirm(label("Run ")+item.name+" as root?","This executes the saved script. Cancelling signals its task group; processes that deliberately leave the group cannot be stopped this way.",()->execute(shell("task-api.sh","start",item.name),r->{if(r.code!=0){message(r.out);return;}showTask(r.out.trim());})));LinearLayout.LayoutParams runParams=new LinearLayout.LayoutParams(0,-2,1);runParams.setMarginEnd(dp(8));run.setLayoutParams(runParams);
            Button options=button(actions,label("Options"),()->new AlertDialog.Builder(this).setTitle(item.title.isEmpty()?item.name:item.title).setItems(new String[]{label("Edit source and metadata"),label("Edit tags"),label("Change schedule"),label("Scheduler log"),label("Delete")},(d,index)->{
                if(index==0)openConfiguration("script:"+item.name);else if(index==1)editScriptTags(item);else if(index==2)scheduleScript(item);else if(index==3)showSchedulerLog(item.name);else deleteScript(item);
            }).show());options.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        }
        if(visible.isEmpty())cardInto(rows,scripts.isEmpty()?"No scripts loaded":"No matching scripts",scripts.isEmpty()?"Refresh to read existing UserHub scripts.":"Change the search or choose All tags.");
    }
    void editScriptTags(UserScript item){
        if(activeEditor!=null){message(label("Finish or discard the current editor first."));return;}
        readManaged("script:"+item.name,state->{activeEditor=new EditorSession("script:"+item.name,state.revision,state.text,state.tags,true);showEditor(activeEditor);});
    }
    void showSchedulerLog(String name){execute(shell("userhub-api.sh","logs",name),r->{TextView log=text(r.out.trim().isEmpty()?label("No scheduler log entries"):r.out,12,INK);log.setTypeface(Typeface.MONOSPACE);log.setTextIsSelectable(true);ScrollView scroll=new ScrollView(this);scroll.addView(log);new AlertDialog.Builder(this).setTitle(name+" · scheduler log (last 64 KiB)").setView(scroll).setPositiveButton(label("Close"),null).show();});}
    void recentTasks(){execute(shell("task-api.sh","list"),r->{if(r.code!=0){message(r.out);return;}ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();for(String line:r.out.split("\n")){String[] fields=line.split("\t",-1);if(fields.length!=2)continue;ids.add(fields[0]);labels.add(UserScript.decode(fields[1]).trim()+" · "+fields[0]);}if(ids.isEmpty()){message(label("No companion tasks recorded"));return;}new AlertDialog.Builder(this).setTitle(label("Recent tasks")).setItems(labels.toArray(new String[0]),(d,w)->showTask(ids.get(w))).setNegativeButton(label("Close"),null).show();});}
    void showTask(String id){
        if(!id.matches("task\\.[A-Za-z0-9]{6}")){message(label("Invalid task identifier; inspect task history before retrying."));return;}
        TextView output=text(label("Connecting to task…"),12,INK);output.setTypeface(Typeface.MONOSPACE);output.setTextIsSelectable(true);ScrollView scroll=new ScrollView(this);scroll.addView(output);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(label("UserHub · ")+id).setView(scroll).setNegativeButton(label("Close"),null).setNeutralButton(label("Cancel task"),null).create();
        android.os.Handler timer=new android.os.Handler(getMainLooper());
        Runnable poll=new Runnable(){public void run(){
            if(isDestroyed()||!dialog.isShowing())return;
            if(busy){timer.postDelayed(this,500);return;}
            executeQuiet(shell("task-api.sh","poll",id),r->{
                if(!dialog.isShowing())return;
                if(r.code!=0){output.setText(label("Cannot read task: ")+r.out+"\nOpen Recent tasks to reconnect; the task may still be running.");return;}
                Map<String,String> state=new HashMap<>();for(String line:r.out.split("\n")){int split=line.indexOf('=');if(split>0)state.put(line.substring(0,split),line.substring(split+1));}
                try{String text=UserScript.decode(state.getOrDefault("output",""));output.setText(label("State: ")+state.get("state")+" · exit: "+state.getOrDefault("exit","—")+"\nOutput bytes: "+state.get("bytes")+" (showing last 48 KiB)\n\n"+text);}catch(IllegalArgumentException e){output.setText(label("Invalid task output encoding"));return;}
                boolean running="running".equals(state.get("state"));dialog.getButton(-3).setEnabled(running);if(running)timer.postDelayed(this,500);
            });
        }};
        dialog.setOnShowListener(d->{dialog.getButton(-3).setOnClickListener(v->{if(busy)return;executeQuiet(shell("task-api.sh","cancel",id),r->{if(r.code!=0)message(r.out);timer.post(poll);});});timer.post(poll);});
        dialog.setOnDismissListener(d->timer.removeCallbacksAndMessages(null));dialog.show();
    }
    void createScript(){EditText name=new EditText(this);name.setSingleLine();name.setHint(label("example.sh"));AlertDialog dialog=new AlertDialog.Builder(this).setTitle(label("Create UserHub script")).setView(name).setNegativeButton(label("Cancel"),null).setPositiveButton(label("Create"),null).create();dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String filename=name.getText().toString().trim();if(!filename.endsWith(".sh"))filename+=".sh";if(!filename.matches("[A-Za-z0-9_-][A-Za-z0-9_.-]{0,116}\\.sh")||filename.contains("..")){name.setError("Use letters, digits, underscores or hyphens");return;}final String key="script:"+filename;dialog.dismiss();execute(shell("userhub-api.sh","init"),r->{if(r.code!=0){message(r.out);return;}execute(shell("client-api.sh","write",key,"missing",android.util.Base64.encodeToString("#!/system/bin/sh\n#title=\n#author=\n#desc=\n#tags=\n".getBytes(StandardCharsets.UTF_8),android.util.Base64.NO_WRAP)),answer->{if(answer.code!=0){message(answer.out);return;}openConfiguration(key);});});}));dialog.show();}
    void scheduleScript(UserScript item){
        new AlertDialog.Builder(this).setTitle(label("Schedule ")+item.name).setItems(new String[]{label("Off"),label("Every N minutes"),label("Every N hours"),label("Daily at HH:MM")},(d,index)->{
            if(index==0){saveSchedule(item,"off","");return;}
            EditText value=new EditText(this);value.setSingleLine();value.setHint(index==3?"03:00":"5");
            new AlertDialog.Builder(this).setTitle(label("Schedule value")).setView(value).setNegativeButton(label("Cancel"),null).setPositiveButton(label("Save"),(dialog,w)->saveSchedule(item,index==1?"minutes":index==2?"hours":"daily",value.getText().toString().trim())).show();
        }).show();
    }
    void saveSchedule(UserScript item,String type,String value){execute(shell("userhub-api.sh","schedule",item.name,type,value),r->{message(r.out);reloadScripts();});}
    void deleteScript(UserScript item){execute(shell("client-api.sh","revision","script:"+item.name),result->{if(result.code!=0){message(result.out);return;}String revision=result.out.trim();if(!revision.matches("[0-9a-f]{64}")){message(label("Script is no longer available; refresh the list"));return;}confirm(label("Delete ")+item.name+"?","Disable both boot stages and remove its schedule first. A recovery copy is retained.",()->execute(shell("userhub-api.sh","delete",item.name,revision),answer->{if(answer.code!=0)message(answer.out);reloadScripts();}));});}

    void backupPage(){
        LinearLayout back=card(label("Backup and restore"),label("Archives include saved configuration, scripts and boot choices. Restoring does not run scripts or change the current kernel settings."));
        button(back,label("Back to More"),()->{moreSection="main";render();});
        button(back,label("Export tar.gz backup"),()->pickArchive(true));
        button(back,label("Import and preview tar.gz"),()->pickArchive(false));
        back.addView(text(label("Import limits: 32 MiB compressed/expanded, 8 MiB per file, 2,048 archive entries. Links and special files are rejected."),13,MUTED));
        String previous=preferences==null?"":preferences.getString("lastRestore","");
        if(!previous.isEmpty())button(back,label("Roll back last restore"),()->confirm(label("Roll back saved-file restore?"),label("Only files still matching that restore are reverted. Externally edited files are left untouched. Current kernel settings are unchanged."),()->execute(shell("archive-api.sh","rollback",previous),r->{toggleRevision="";entryCounts.clear();message(r.out);})));
    }
    void pickArchive(boolean exporting){
        android.content.Intent intent=new android.content.Intent(exporting?android.content.Intent.ACTION_CREATE_DOCUMENT:android.content.Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(android.content.Intent.CATEGORY_OPENABLE);intent.setType(exporting?"application/gzip":"*/*");
        if(exporting)intent.putExtra(android.content.Intent.EXTRA_TITLE,"ReSuSFS_config_"+new java.text.SimpleDateFormat("yyyyMMdd_HHmmss",Locale.ROOT).format(new Date())+".tar.gz");
        importTarget=exporting?"archive-export":"archive-import";
        try{startActivityForResult(intent,exporting?42:43);}catch(android.content.ActivityNotFoundException e){importTarget="";message(label("No document picker is available"));}
    }
    File newTransfer()throws IOException{
        File transfers=new File(getFilesDir(),"transfers");if(!transfers.isDirectory()&&!transfers.mkdirs())throw new IOException("Cannot create transfer directory");
        File transfer=new File(transfers,"transfer."+UUID.randomUUID().toString().replace("-","").substring(0,12));
        if(!transfer.mkdir())throw new IOException("Cannot create private transfer");return transfer;
    }
    String rootOutput(String script)throws Exception{
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new IllegalStateException("Root I/O must run off the main thread");
        RootSession.Reply reply=rootSession.run(script,45000);if(reply.code!=0)throw new IOException(reply.output);return reply.output;
    }
    void beginWork(boolean repaint){pendingWork++;busy=true;if(repaint)render();}
    void finishWork(boolean repaint){pendingWork--;if(pendingWork<0)throw new IllegalStateException("Unbalanced client operation");busy=pendingWork>0;if(repaint)render();}
    interface WorkDone<T>{void accept(T value,Exception failure);}
    <T> void backgroundWork(Callable<T> task,WorkDone<T> done){
        beginWork(true);final long started=System.nanoTime();
        worker.execute(()->{T value=null;Exception failure=null;try{value=task.call();}catch(Exception error){failure=error;}
            final boolean connected=rootSession.isOpen();final long elapsed=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started);
            final T answer=value;final Exception error=failure;runOnUiThread(()->{if(isDestroyed())return;finishWork(false);
                connection=error!=null?"Operation failed · inspect the result":connected?"Connected":"Root not connected";
                clientEvents.addLast(java.text.DateFormat.getTimeInstance().format(new Date())+" · I/O operation exit="+(error==null?0:1)+" · "+elapsed+" ms");while(clientEvents.size()>100)clientEvents.removeFirst();
                render();done.accept(answer,error);});
        });
    }
    void archiveWork(Callable<String> task,Done done){backgroundWork(task,(value,error)->done.accept(new Result(error==null?0:1,error==null?value:error.getMessage()==null?error.toString():error.getMessage())));}
    void exportArchive(android.net.Uri destination){
        archiveWork(()->{
            File transfer=newTransfer();
            try{
                File archive=new File(transfer,"archive.tar.gz");if(!archive.createNewFile())throw new IOException("Cannot prepare backup destination");
                String result=rootOutput(shell("archive-api.sh","export",transfer.getName()));
                try(InputStream input=new FileInputStream(archive);OutputStream output=getContentResolver().openOutputStream(destination,"wt")){
                    if(output==null)throw new IOException("Cannot write selected backup document");byte[] buffer=new byte[16384];int count;while((count=input.read(buffer))!=-1)output.write(buffer,0,count);
                }
                return "Backup exported.\n"+result;
            }finally{SafeTar.deleteTree(transfer.toPath());}
        },r->message(r.code==0?r.out:"Backup export failed; a partial document may remain.\n"+r.out));
    }
    void previewArchive(android.net.Uri source){
        archiveWork(()->{
            File transfer=newTransfer();
            try{
                File archive=new File(transfer,"archive.tar.gz");
                try(InputStream input=getContentResolver().openInputStream(source);OutputStream output=new FileOutputStream(archive)){
                    if(input==null)throw new IOException("Cannot open selected archive");byte[] buffer=new byte[16384];long total=0;int count;
                    while((count=input.read(buffer))!=-1){total+=count;if(total>32*1024*1024)throw new IOException("Compressed archive exceeds 32 MiB");output.write(buffer,0,count);}
                }
                SafeTar.Plan plan;try(InputStream input=new FileInputStream(archive)){plan=SafeTar.extract(input,new File(transfer,"data").toPath());}
                try(Writer writer=new OutputStreamWriter(new FileOutputStream(new File(transfer,"manifest")),StandardCharsets.UTF_8)){
                    for(SafeTar.Entry entry:plan.files)writer.write(entry.sha256+" "+entry.size+" "+android.util.Base64.encodeToString(entry.path.getBytes(StandardCharsets.UTF_8),android.util.Base64.NO_WRAP)+"\n");
                }
                try(Writer writer=new OutputStreamWriter(new FileOutputStream(new File(transfer,"listing.txt")),StandardCharsets.UTF_8)){for(SafeTar.Entry entry:plan.files)writer.write(entry.path+" · "+entry.size+" bytes\n");}
                String details=rootOutput(shell("archive-api.sh","preview",transfer.getName()));
                StringBuilder listing=new StringBuilder();int index=0;for(SafeTar.Entry entry:plan.files){if(index++>=100){listing.append("… additional entries omitted from this short preview\n");break;}listing.append(entry.path).append(" · ").append(entry.size).append(" bytes\n");}
                return transfer.getName()+"\n"+details+"__FILES__\n"+listing;
            }catch(Exception failure){try{SafeTar.deleteTree(transfer.toPath());}catch(IOException cleanup){failure.addSuppressed(cleanup);}throw failure;}
        },r->{if(r.code!=0){message(label("Archive rejected; no saved files changed.\n")+r.out);return;}int newline=r.out.indexOf('\n');String transfer=r.out.substring(0,newline);String details=r.out.substring(newline+1);String digest="";for(String line:details.split("\n"))if(line.startsWith("plan="))digest=line.substring(5);if(!digest.matches("[0-9a-f]{64}")){message(label("Invalid restore preview response"));return;}showRestorePreview(transfer,digest,details);});
    }
    void showRestorePreview(String transfer,String digest,String details){
        Map<String,String> summary=new HashMap<>();String[] sections=details.split("__FILES__",2);for(String line:sections[0].split("\n")){String[] pair=line.split("=",2);if(pair.length==2)summary.put(pair[0],pair[1]);}
        String readable="Files: "+summary.get("files")+" · Existing: "+summary.get("existing")+" · New: "+summary.get("new")+"\nSize: "+summary.get("bytes")+" bytes\n\n"+(sections.length==2?sections[1]:"");TextView text=text(readable,13,INK);text.setTextIsSelectable(true);text.setTypeface(Typeface.MONOSPACE);ScrollView scroll=new ScrollView(this);scroll.addView(text);
        AlertDialog review=new AlertDialog.Builder(this).setTitle(label("Review saved-file restore")).setView(scroll).setNegativeButton(label("Cancel"),null).setNeutralButton(label("All file paths"),null).setPositiveButton(label("Restore saved files"),(d,w)->confirm(label("Restore these saved files?"),label("This may replace scripts, boot choices and configuration. A pre-restore backup is retained. Current kernel settings are unchanged; apply configurations or sync schedules separately."),()->{
            if(preferences!=null)preferences.edit().putString("lastRestore",transfer).apply();
            execute(shell("archive-api.sh","commit",transfer,digest),r->{toggleRevision="";entryCounts.clear();message(r.code==0?"Saved files restored.\n"+r.out:"Restore did not complete. Inspect the result and recovery before retrying.\n"+r.out);});
        })).create();
        review.setOnShowListener(d->review.getButton(-3).setOnClickListener(v->{
            worker.execute(()->{try{java.util.List<String> paths=java.nio.file.Files.readAllLines(new File(new File(new File(getFilesDir(),"transfers"),transfer),"listing.txt").toPath(),StandardCharsets.UTF_8);
                runOnUiThread(()->{if(isDestroyed()||!review.isShowing())return;ListView list=new ListView(this);list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,paths));new AlertDialog.Builder(this).setTitle(label("All files in this restore")).setView(list).setPositiveButton(label("Close"),null).show();});
            }catch(IOException failure){runOnUiThread(()->{if(!isDestroyed())message(label("Cannot read file listing: ")+failure.getMessage());});}});
        }));review.show();
    }
    void openLink(String url){try{startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)));}catch(android.content.ActivityNotFoundException e){message(label("No browser is available.\n")+url);}}
    String label(String source){
        String name=NativeLabels.resource(source);
        if(name==null)return source;
        int id=getResources().getIdentifier(name,"string",getPackageName());
        return id==0?source:getString(id);
    }
    void chooseLanguage(){
        String current=android.os.Build.VERSION.SDK_INT>=33?getSystemService(android.app.LocaleManager.class).getApplicationLocales().toLanguageTags():legacyLanguage;
        String[] names=new String[NativeLabels.NAMES.length+1];names[0]=label("System default");
        System.arraycopy(NativeLabels.NAMES,0,names,1,NativeLabels.NAMES.length);
        int selected=0;for(int i=0;i<NativeLabels.CODES.length;i++)if(NativeLabels.CODES[i].equalsIgnoreCase(current))selected=i+1;
        new AlertDialog.Builder(this).setTitle(label("Language")).setSingleChoiceItems(names,selected,(dialog,index)->{
            dialog.dismiss();String chosen=index==0?"":NativeLabels.CODES[index-1];
            if(android.os.Build.VERSION.SDK_INT>=33)getSystemService(android.app.LocaleManager.class).setApplicationLocales(android.os.LocaleList.forLanguageTags(chosen));
            else if(preferences!=null){legacyLanguage=chosen;preferences.edit().putString("language",chosen).apply();recreate();}
        }).setNegativeButton(label("Cancel"),null).show();
    }
    void more(){
        if(moreSection.equals("backup")){backupPage();return;}
        if(!moreSection.equals("main")){
            LinearLayout back=card(moreSection.equals("compatibility")?"App compatibility":"Diagnostics","");button(back,label("Back to More"),()->{moreSection="main";render();});
            if(moreSection.equals("compatibility"))protection();else diagnostics();return;
        }
        LinearLayout language=card(label("Language"),getResources().getConfiguration().getLocales().get(0).getDisplayName()+"\n"+label("Shared translations are incomplete; missing captions use English."));button(language,label("Language"),this::chooseLanguage);
        LinearLayout backup=card(label("Backup and restore"),label("Export configuration and UserHub scripts, or review an existing WebUI tar.gz backup."));button(backup,label("Open backup and restore"),()->{moreSection="backup";render();});
        LinearLayout tools=card(label("Tools"),label("Provider-owned context controls and optional UserHub policy text views remain separate from the app itself."));
        button(tools,label("App compatibility controls"),()->{moreSection="compatibility";render();});
        button(tools,label("Apply all saved SuSFS settings"),()->confirm(label("Apply all saved settings?"),label("This invokes the existing early and late stages and resyncs schedules. Kernel changes may be partial if a command fails; inspect the output and current status."),()->execute(shell("client-api.sh","apply-all","all"),r->message((r.code==0?"Backend command completed; verify runtime behavior.":"Apply did not complete; runtime may be partially changed.")+"\n"+r.out))));
        button(tools,label("Reboot device"),()->confirm(label("Reboot this device?"),label("Save your work first. The Android device and this connection will restart."),()->execute(shell("companion.sh","reboot"),r->{if(r.code!=0)message(label("Reboot request did not complete: ")+r.out);})));
        button(tools,label("Diagnostics and client log"),()->{moreSection="diagnostics";render();});
        LinearLayout docs=card(label("Documentation"),label("Open the same upstream documentation used by the WebUI in your browser."));
        for(String document:new String[]{"usage","hiding","faq","localize"})button(docs,document.equals("localize")?"Contribute translations":document,()->openLink("https://github.com/ahmed-alnassif/ReSuSFS/blob/crowdin_docs/Documentation/"+document+".md"));
        LinearLayout support=card(label("Support"),label("Upstream community and project links"));
        button(support,label("Telegram"),()->openLink("https://t.me/ahmed_alnassif_tg"));
        button(support,label("Report an issue"),()->openLink("https://github.com/ahmed-alnassif/ReSuSFS/issues/new"));
        button(support,label("Support the maintainer"),()->openLink("https://github.com/ahmed-alnassif#-support-my-work"));
        LinearLayout credits=card(label("Credits"),label("ReSuSFS by Ahmed Al-Nassif. SuSFS by simonpunk. WebUI based on bindhosts. Native app contribution by nataphon-ktsystems. GPLv3."));
        button(credits,label("ReSuSFS"),()->openLink("https://github.com/ahmed-alnassif/ReSuSFS"));
        button(credits,label("SuSFS"),()->openLink("https://gitlab.com/simonpunk/susfs4ksu"));
        button(credits,label("bindhosts"),()->openLink("https://github.com/bindhosts/bindhosts"));
        button(credits,label("License"),()->openLink("https://www.gnu.org/licenses/gpl-3.0.html"));
        button(credits,label("About this build"),()->{String version="unknown";try{version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(android.content.pm.PackageManager.NameNotFoundException ignored){}message(label("ReSuSFS ")+version+"\nContributor development build; not an upstream-approved release.\nPackage: "+getPackageName()+"\nFull WebUI parity and device validation are still in progress.");});
    }
    @Override public void onBackPressed(){
        if(tab.equals("More")&&!moreSection.equals("main")){moreSection="main";render();}
        else if(!tab.equals("Home")){tab="Home";render();}
        else super.onBackPressed();
    }
    void protection(){
        LinearLayout c=card(label("Hidden SELinux types"),label("These names are managed and restored by the SUSFS LKM provider. Active hooks are shown separately. Applies only to eligible app processes; check the app’s KernelSU module-unmount setting."));
        if(types.isEmpty())c.addView(text(label("No saved types loaded. Refresh before editing."),14,MUTED));
        for(String type:types){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView label=text(type,16,INK);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));Button remove=new Button(this);remove.setText(label("Remove"));remove.setAllCaps(false);remove.setEnabled(!busy);remove.setOnClickListener(v->confirm(label("Remove ")+type+"?","This changes saved and runtime context hiding.",()->command("companion.sh","contexts","remove",type)));row.addView(remove);c.addView(row);}
        button(c,label("Add a type"),()->editType());button(c,label("Refresh"),()->refresh());
        c.addView(text(label("Hiding root-tool types can affect tools that legitimately use them. No root access or app profile is changed here."),13,MUTED));
        LinearLayout views=card(label("Policy text views"),label("Changes the readable copies of three policy-text files for eligible apps. The enforced SELinux policy is unchanged."));
        if(!policy.containsKey("enabled")){
            views.addView(text(label("The optional Policy text views UserHub script is not available. Import it through UserHub to manage it here; existing device rules are untouched."),14,MUTED));
        }else{
            final boolean enabled="1".equals(policy.get("enabled"));
            Switch toggle=new Switch(this);styleSwitch(toggle);toggle.setText(label("Enable filtered text views"));toggle.setChecked(enabled);toggle.setEnabled(!busy);
            toggle.setOnClickListener(v->{toggle.setChecked(enabled);confirm(enabled?"Disable text filtering?":"Enable text filtering?", "Only the configured literal replacements are used. Enable the UserHub script at boot to restore this setting.",()->command("policy_text.sh",enabled?"disable":"enable"));});views.addView(toggle);
            views.addView(text(label("Saved: ")+(enabled?"enabled":"disabled")+" · Active files: "+policy.get("active_files")+" of 3",14,GREEN));
            if(enabled && (!"3".equals(policy.get("active_files")) || !"1".equals(policy.get("rules_match"))))views.addView(text(label("Saved settings are not fully active. Check diagnostics before relying on them."),14,0xff9b3c20));
            for(String rule:replacements){String[] pair=rule.split("\\|",2);if(pair.length!=2)continue;views.addView(text(pair[0]+" → "+pair[1],16,INK));button(views,label("Remove ")+pair[0],()->confirm(label("Remove replacement?"),rule,()->command("policy_text.sh","remove",pair[0])));}
            button(views,label("Add replacement"),()->editReplacement());
            views.addView(text(label("Affected files\n/vendor/etc/selinux/vendor_sepolicy.cil\n/system_ext/etc/selinux/system_ext_sepolicy.cil\n/vendor/etc/selinux/vendor_file_contexts"),12,MUTED));
        }
    }
    void diagnostics(){
        LinearLayout c=card(label("Diagnostics"),label("Read module checks and share the result. Kernel loading and the boot guard remain with the SUSFS provider. Policy text views are managed by their UserHub script."));
        button(c,label("Run checks"),()->execute(shell("companion.sh","check"),r->{report=r.out;render();message(r.code==0?"Checks finished":"Checks reported a failure");}));
        button(c,label("Copy report"),()->{((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("ReSuSFS diagnostics",report));message(label("Report copied"));});
        button(c,label("View client operation log"),()->message(clientEvents.isEmpty()?"No client operations recorded this session":String.join("\n",clientEvents)));
        button(c,label("Clear client operation log"),()->{clientEvents.clear();message(label("Client log cleared"));});
        button(c,label("Share diagnostics"),()->{android.content.Intent share=new android.content.Intent(android.content.Intent.ACTION_SEND);share.setType("text/plain");share.putExtra(android.content.Intent.EXTRA_TEXT,report+"\nClient operations (no command arguments):\n"+String.join("\n",clientEvents));try{startActivity(android.content.Intent.createChooser(share,"Share ReSuSFS diagnostics"));}catch(android.content.ActivityNotFoundException e){message(label("No sharing application available"));}});
        if(!report.isEmpty()){TextView t=text(report,12,INK);t.setTypeface(Typeface.MONOSPACE);t.setTextIsSelectable(true);c.addView(t);}
    }
    void editReplacement(){
        LinearLayout fields=column();fields.setPadding(dp(20),0,dp(20),0);EditText from=new EditText(this),to=new EditText(this);from.setHint(label("Original identifier"));to.setHint(label("Equal-length replacement"));from.setSingleLine();to.setSingleLine();fields.addView(from);fields.addView(to);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(label("Literal text replacement")).setView(fields).setNegativeButton(label("Cancel"),null).setPositiveButton(label("Add"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String a=from.getText().toString().trim(),b=to.getText().toString().trim();if(!a.matches("[A-Za-z0-9_]{1,63}")||!b.matches("[A-Za-z0-9_]{1,63}")||a.length()!=b.length()||a.equals(b)){to.setError("Use different equal-length ASCII identifiers");return;}dialog.dismiss();command("policy_text.sh","add",a,b);}));dialog.show();
    }
    void editType(){EditText field=new EditText(this);field.setSingleLine();field.setHint(label("SELinux type, for example adbroot"));field.setPadding(dp(20),dp(12),dp(20),dp(12));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(label("Add hidden type")).setView(field).setNegativeButton(label("Cancel"),null).setPositiveButton(label("Add"),null).create();
        dialog.setOnShowListener(d->dialog.getButton(-1).setOnClickListener(v->{String name=field.getText().toString().trim();if(!name.matches("[A-Za-z0-9_]{1,63}")){field.setError("Use 1–63 letters, digits or underscores");return;}dialog.dismiss();confirm(label("Hide ")+name+"?","Eligible apps will see this type as absent. Root-tool domains require care.",()->command("companion.sh","contexts","add",name));}));dialog.show();
    }
    void confirm(String title,String detail,Runnable task){new AlertDialog.Builder(this).setTitle(title).setMessage(detail).setNegativeButton(label("Cancel"),null).setPositiveButton(label("Apply"),(d,w)->task.run()).show();}
    void command(String name,String...args){execute(shell(name,args),r->{if(r.code!=0){refresh();message(label("Operation did not finish. Saved settings may differ from runtime:\n")+r.out);return;}refresh();});}
    static String quote(String s){return "'"+s.replace("'","'\\''")+"'";}
    static String shell(String name,String...args){return helperShell(BACKEND,name,args);}
    static String helperShell(String directory,String name,String...args){
        if(!Arrays.asList(HELPERS).contains(name))throw new IllegalArgumentException("Unsupported operation");
        if(directory.isEmpty())return "printf 'Client helpers are unavailable\\n' >&2; exit 69";
        String command="/system/bin/sh "+quote(directory+name);for(String a:args)command+=" "+quote(a);return command;
    }
    void refresh(){
        // Read the saved list directly: the current module's 'list' command seeds defaults.
        String script=shell("companion.sh","status")+" || exit $?; printf '\\n__TYPES__\\n' && "+shell("companion.sh","contexts","list")+"; printf '\\n__RUNTIME__\\n'; "+shell("companion.sh","contexts","runtime")+"; printf '\\n__POLICY__\\n'; "+shell("policy_text.sh","status")+" || true";
        statusFresh=false;
        execute(script,r->{
            if(r.code!=0){connection="Status refresh failed · previous observation retained";render();message(label("Root or module unavailable: ")+r.out);return;}
            try{
                StatusSnapshot snapshot=new StatusSnapshot(r.out);acceptStatus(snapshot);lastRefresh=System.currentTimeMillis();statusFresh=true;
                if(preferences!=null)preferences.edit().putString("status",r.out).putLong("checked",lastRefresh).apply();
                render();if(tab.equals("UserHub"))reloadScripts();else if(tab.equals("SuSFS"))loadConfigurationSummary();
            }catch(IllegalArgumentException e){connection="Invalid status reply · previous observation retained";render();message(e.getMessage());}
        });
    }
    void acceptStatus(StatusSnapshot snapshot){
        facts.clear();facts.putAll(snapshot.facts);types.clear();types.addAll(snapshot.types);runtime=snapshot.runtime;
        policy.clear();policy.putAll(snapshot.policy);replacements.clear();replacements.addAll(snapshot.rules);
    }
    interface Done{void accept(Result result);}
    static final class Result{final int code;final String out;Result(int c,String o){code=c;out=o;}}
    void execute(String script,Done done){dispatch(script,done,true);}
    void executeQuiet(String script,Done done){dispatch(script,done,false);}
    void dispatch(String script,Done done,boolean repaint){
        beginWork(repaint);
        final long started=System.nanoTime();
        worker.execute(()->{Result result;
            try{
                RootSession.Reply reply=rootSession.run(script,45000);
                result=new Result(reply.code,reply.output);
            }catch(Exception e){result=new Result(1,e.getMessage()==null?e.toString():e.getMessage());}
            final long elapsed=TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started);
            Result answer=result;runOnUiThread(()->{if(isDestroyed())return;finishWork(false);
                clientEvents.addLast(java.text.DateFormat.getTimeInstance().format(new Date())+" · Root operation exit="+answer.code+" · "+elapsed+" ms");while(clientEvents.size()>100)clientEvents.removeFirst();
                connection=answer.code==0?"Connected":"Operation failed · refresh to retry";
                if(repaint)render();done.accept(answer);});
        });
    }
    void message(String s){new AlertDialog.Builder(this).setMessage(s).setPositiveButton(label("OK"),null).show();}
}
