package org.vox.vad;

import android.app.*;
import android.os.*;
import android.content.*;
import android.graphics.Color;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile TimedAdb adb; private Button cancel; private Catalog catalog; private Discovery discovery;
    private LinearLayout body,results,deviceRows; private TextView status,device,summary;
    private EditText ip,pairPort,connectPort,code,search; private Spinner filter;
    private CheckBox writes;
    private TextView storage;
    private Button analyze,cache;
    private String capacity="";
    private Map<String,Long> estimates=Collections.emptyMap();
    private final Set<String> personal=new TreeSet<>();
    private ListView list; private ArrayAdapter<String> adapter;
    private final List<String> visible=new ArrayList<>();
    private final Set<String> advertised=new HashSet<>();
    private Set<String> suspendedNow=new TreeSet<>();
    private Set<String> all=new TreeSet<>(),installed=new TreeSet<>(),disabled=new TreeSet<>(),system=new TreeSet<>(),protectedNow=new HashSet<>();
    private final List<Button> controls=new ArrayList<>();
    private boolean busy,connected,ready,protectionOk; private String target="",fingerprint="",endpoint=""; private File session; private volatile boolean closing;
    private File filePickerSession;
    private volatile TvFileTransfer.Upload reviewedTransfer;
    private LinearLayout packagePanel;
    private Button packageToggle;
    private static final int TEAL=0xff64e5be;
    private static final String[] FILTERS={"All packages","Recommended","Advanced","Expert","Unsafe","Unknown / unlisted","Disabled","Not installed (known)","System only","My protected apps","Suspended (TV profile)"};
    @Override public void onCreate(Bundle b){super.onCreate(b);personal.addAll(getPreferences(0).getStringSet("protected",Collections.emptySet()));catalog=new Catalog(this);build();discovery=new Discovery(this,new Discovery.Callback(){
        public void found(String name,String address,int port,boolean pairing){if(!advertised.add(address+":"+port+":"+pairing))return;diagnostic(pairing?"Pairing service found":"Connection service found");Button found=new Button(MainActivity.this);found.setText((pairing?"PAIR • ":"SELECT TV / DEVICE • ")+address+":"+port+"\n"+name);found.setAllCaps(false);found.setOnClickListener(v->{if(busy)return;ip.setText(address);if(pairing)pairPort.setText(""+port);else connectPort.setText(""+port);status.setText(pairing?"Enter the pairing code shown on the other device.":"Device selected, not connected. Tap Connect, or use SmartTube to connect and continue.");});deviceRows.addView(found);}
        public void status(String msg){if(!busy)status.setText(msg);}
    });
    task("Initializing",()->{adb=new TimedAdb(this,this::progress,this::diagnostic);try{catalog.load();}catch(Exception ignored){}main.post(()->{ready=true;render();});return "Ready. Pair a newer Android device, or connect a TV with network ADB enabled.";});}
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int sp){TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(Color.WHITE);t.setPadding(0,dp(4),0,dp(4));return t;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);return l;}
    private void heading(String s){TextView t=text(s,20);t.setTextColor(TEAL);body.addView(t);}
    private Button button(LinearLayout parent,String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->{if(!busy)r.run();});controls.add(b);if(parent.getOrientation()==LinearLayout.HORIZONTAL)parent.addView(b,new LinearLayout.LayoutParams(0,-2,1));else parent.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;}
    private EditText field(LinearLayout p,String hint,int input){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setInputType(input);if(p.getOrientation()==LinearLayout.HORIZONTAL)p.addView(e,new LinearLayout.LayoutParams(0,-2,1));else p.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;}
    private void build(){
        LinearLayout root=column();root.setPadding(dp(12),dp(8),dp(12),dp(8));setContentView(root);
        TextView title=text("Vox Advanced Debloater",23);title.setTextColor(TEAL);root.addView(title);root.addView(text("0.1.11-alpha  •  Wireless only  •  Local Wi-Fi",13));
        status=text("Starting…",14);root.addView(status);
        LinearLayout logs=row();root.addView(logs);
        logButton(logs,"View logs",this::viewLogs);
        logButton(logs,"Export logs",this::exportLogs);
        cancel=logButton(logs,"Cancel",()->{
            if(adb!=null)adb.cancel();
            cancel.setEnabled(false);
            status.setText("Cancelling…");
        });
        cancel.setVisibility(View.GONE);
        ScrollView scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));body=column();scroll.addView(body);
        heading("01  Device connection");body.addView(text("Newer Android: Developer options → Wireless debugging → Pair device with pairing code. Pairing and connection ports differ.\n\nTVs / older Android: enable USB or network debugging on the target, then try port 5555. Approve ‘Allow USB debugging?’ on the TV. No pairing code is needed for legacy ADB. USB debugging alone does not enable network ADB on every TV.",14));
        button(body,"Scan advertised ADB devices",()->{diagnostic("Discovery started");advertised.clear();deviceRows.removeAllViews();discovery.start();});
        button(body,"Find TVs / legacy ADB (port 5555)",()->{diagnostic("Legacy discovery started");advertised.clear();deviceRows.removeAllViews();discovery.startLegacy();});
        body.addView(text("TV scan checks up to 253 nearby Wi-Fi addresses in your local /24. Enter the IP manually if the TV is elsewhere on your subnet. Scanning does not authorize or change devices.",13));
        button(body,"Stop scan",()->{discovery.stop();status.setText("Scan stopped.");});
        deviceRows=column();body.addView(deviceRows);
        ip=field(body,"Target IPv4 address",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);ip.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789."));ip.setText(getPreferences(0).getString("ip",""));
        LinearLayout pair=row();body.addView(pair);pairPort=field(pair,"Pairing port",InputType.TYPE_CLASS_NUMBER);code=field(pair,"6-digit code",InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});code.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);button(pair,"Pair",this::pair);
        LinearLayout conn=row();body.addView(conn);connectPort=field(conn,"Connect port",InputType.TYPE_CLASS_NUMBER);connectPort.setText(getPreferences(0).getString("port",""));button(conn,"Connect",this::connect);button(conn,"Disconnect",this::disconnect);
        button(body,"Connect TV / legacy ADB at entered IP (5555)",()->{connectPort.setText("5555");connect();});
        device=text("Not connected",14);body.addView(device);
        heading("02  Repository data");button(body,"Update UAD-NG package database",()->task("Downloading UAD-NG",()->{catalog.update();return "Loaded "+catalog.data.length()+" package entries. No device changes made.";}));
        heading("03  Storage");
        writes=new CheckBox(this);
        writes.setText("Allow package changes and opening target settings");
        writes.setEnabled(false);
        storage=text("",14);
        body.addView(storage);
        LinearLayout actions=row();
        body.addView(actions);
        analyze=button(actions,"Analyze storage",this::analyzeStorage);
        cache=button(actions,"App caches",this::showCaches);
        body.addView(writes);
        packageToggle=new Button(this);packageToggle.setAllCaps(false);packageToggle.setTextColor(TEAL);
        body.addView(packageToggle,new LinearLayout.LayoutParams(-1,-2));
        packagePanel=column();body.addView(packagePanel);
        packageToggle.setOnClickListener(v->setPackageExpanded(packagePanel.getVisibility()!=View.VISIBLE));
        setPackageExpanded(getPreferences(0).getBoolean("packages_expanded",true));
        packagePanel.addView(text("Tap an app to protect it across all targets.",13));
        LinearLayout tools=row();packagePanel.addView(tools);button(tools,"Refresh / snapshot",this::refresh);button(tools,"TV audit (read-only)",this::tvAudit);button(tools,"Session history",this::history);
        button(packagePanel,"Debloat setup — phones, tablets and TVs",this::cleanTvSetup);
        LinearLayout tvTools=row();packagePanel.addView(tvTools);
        button(tvTools,"Restore debloat plan",this::restoreTvPlan);
        button(tvTools,"Check Home helper",this::checkTvHelper);
        button(packagePanel,"CleanYourTV source and licenses",this::cleanTvNotices);
        summary=text("No device inventory",13);packagePanel.addView(summary);search=field(packagePanel,"Search packages or descriptions",InputType.TYPE_CLASS_TEXT);search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){if(!busy&&adapter!=null)render();}public void afterTextChanged(Editable e){}});
        filter=new Spinner(this);filter.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,FILTERS));packagePanel.addView(filter);filter.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int i,long id){if(!busy&&adapter!=null)render();}});
        list=new ListView(this);adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>());list.setAdapter(adapter);list.setOnItemClickListener((p,v,pos,id)->{if(!busy&&pos<visible.size())details(visible.get(pos));});list.setNestedScrollingEnabled(true);packagePanel.addView(list,new LinearLayout.LayoutParams(-1,dp(420)));
        heading("05  Install apps on TV");
        body.addView(text("SmartTube • Free and open-source video app for Android TV. Download the latest stable release to this phone, then sideload it to the connected TV over local Wi-Fi. Internet is required to check each installation. Existing SmartTube installations are updated with Android's signing and downgrade checks.",14));
        button(body,"SmartTube — check latest version / install on TV",this::prepareSmartTube);
        body.addView(text("Source: github.com/yuliskov/SmartTube\nVAD checks GitHub again when you confirm Install. If the release changes or the check fails, installation stops. Review the version and target before confirming.",13));
        heading("06  Send files to TV");
        body.addView(text("Choose a file on this phone and copy it to the TV's shared Download/VAD folder. Up to 128 MiB per file. Review the TV, filename and size before sending. Enable the session's Allow package changes and opening target settings switch to allow file transfers.",14));
        button(body,"Choose file / send to TV",this::chooseTvFile);
        LinearLayout fileTools=row();body.addView(fileTools);
        button(fileTools,"Last file transfer",this::lastFileTransfer);
        body.addView(text("Alpha: choose a UAD-NG rating list and review apps to disable on phones, tablets and TVs, with per-device recovery. TiVo SC.1272 uses its reviewed suspension plan. No uninstall or root. Package changes can break features.",13));
    }
    private void setPackageExpanded(boolean expanded){
        packagePanel.setVisibility(expanded?View.VISIBLE:View.GONE);
        packageToggle.setText("04  Package manager • "+(expanded?"Collapse ▲":"Expand ▼"));
        if(Build.VERSION.SDK_INT>=30)packageToggle.setStateDescription(expanded?"Expanded":"Collapsed");
        if(!expanded&&search!=null&&search.hasFocus()){
            search.clearFocus();packageToggle.requestFocus();
            android.view.inputmethod.InputMethodManager keyboard=(android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);
            if(keyboard!=null)keyboard.hideSoftInputFromWindow(search.getWindowToken(),0);
        }
        getPreferences(0).edit().putBoolean("packages_expanded",expanded).apply();
    }
    private interface Work{String run()throws Exception;}
    private Button logButton(LinearLayout parent,String title,Runnable action){
        Button b=new Button(this);
        b.setText(title); b.setAllCaps(false);
        b.setOnClickListener(v->action.run());
        parent.addView(b,new LinearLayout.LayoutParams(0,-2,1));
        return b;
    }
    private String logs(){return getPreferences(0).getString("diagnostics","");}
    private synchronized void diagnostic(String event){
        String line=java.time.Instant.now()+" "+event+"\n";
        String history=logs()+line;
        if(history.length()>24576)history=history.substring(history.indexOf('\n',history.length()-24576)+1);
        getPreferences(0).edit().putString("diagnostics",history).apply();
    }
    private void viewLogs(){
        String[] lines=logs().split("\n");
        Collections.reverse(Arrays.asList(lines));
        new AlertDialog.Builder(this).setTitle("Diagnostics • newest first")
                .setMessage(String.join("\n",lines)).setNegativeButton("Close",null)
                .setPositiveButton("Export logs",(d,w)->exportLogs()).show();
    }
    private void exportLogs(){
        try{
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE,"VAD-diagnostics-"+System.currentTimeMillis()+".txt"),71);
        }catch(ActivityNotFoundException e){Toast.makeText(this,"No document picker available",Toast.LENGTH_LONG).show();}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==72){chosenTvFile(result,data);return;}
        if(request!=71||result!=RESULT_OK||data==null||data.getData()==null)return;
        String report="VAD 0.1.11-alpha | Android API "+Build.VERSION.SDK_INT+" | UTC\n"+logs();
        new Thread(()->{
            boolean saved=false;
            try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){
                if(out==null)throw new IOException();
                out.write(report.getBytes(StandardCharsets.UTF_8));
                saved=true;
            }catch(Exception e){saved=false;}
            String message=saved?"Logs saved":"Unable to save logs";
            main.post(()->Toast.makeText(getApplicationContext(),message,Toast.LENGTH_LONG).show());
        },"vad-export").start();
    }
    private void progress(String step){
        main.post(()->{
            if(closing||!busy)return;
            status.setText(step+"…");
            if(step.equals("Reading model"))device.setText("ADB connected • checking device");
        });
    }
    private void task(String title,Work work){
        task(title,work,null);
    }
    private void task(String title,Work work,Runnable onSuccess){
        if(busy||closing)return;
        discovery.stop();
        boolean connecting=title.equals("Connecting"), pairing=title.equals("Pairing");
        if(adb!=null)adb.begin(connecting);
        busy=true;
        status.setText(title+"…");
        setControls(false);
        cancel.setEnabled(true);
        cancel.setVisibility(connecting||pairing||title.contains("CleanYourTV")||title.contains("debloat")||title.contains("SmartTube")||title.equals("Preparing file")||title.equals("Sending file")?View.VISIBLE:View.GONE);
        if(connecting)device.setText("Waiting for ADB…");
        io.execute(()->{
            String msg;
            boolean completed=false;
            diagnostic(title+" started");
            try{
                msg=work.run();
                if(adb!=null&&adb.cancelled())throw new CancellationException();
                diagnostic(title+" complete");
                completed=true;
            }catch(Exception e){
                String step=adb!=null&&adb.stage()!=null?adb.stage():title;
                boolean stopped=adb!=null&&adb.cancelled();
                diagnostic(title+(stopped?" cancelled":" failed "+e.getClass().getSimpleName()));
                if(e instanceof DeviceIdentity.Failure)diagnostic("Device identity rejected: "+((DeviceIdentity.Failure)e).reason);
                if(connecting||pairing||e instanceof TimeoutException||stopped){
                    if(adb!=null)adb.closeLan();
                    connected=false;clearInventory();
                }
                msg=stopped?"Cancelled. Ready to retry.":e instanceof TimeoutException?
                    e.getMessage():step+" failed • "+e.getClass().getSimpleName()+" "+Objects.toString(e.getMessage(),"");
                if(!stopped&&e instanceof DeviceIdentity.Failure)msg=e.getMessage();
                if(connecting&&step.equals("Opening ADB connection")&&!stopped)msg+="\nCheck ‘Allow USB debugging?’ on the target and approve it, then retry. If no prompt appears, toggle USB debugging off/on on the target. Verify the IP and connection port. A legacy TV usually uses 5555; newer Wireless debugging uses its displayed port.";
                if(title.equals("Applying debloat plan")||title.equals("Restoring debloat plan"))msg+="\nA saved recovery record is retained if changes began. Reconnect to the same device and use Restore debloat plan.";
                if(title.equals("Sending file"))msg+="\nOpen Last file transfer for the destination and partial-upload path. Check the TV before retrying; an interrupted transfer may already have saved the file.";
            }
            final String result=msg;
            final boolean succeeded=completed;
            main.post(()->{
                if(closing)return;
                busy=false;
                cancel.setVisibility(View.GONE);
                if(!connected)writes.setChecked(false);
                setControls(true);status.setText(result);render();
                if(succeeded&&onSuccess!=null)onSuccess.run();
            });
        });
    }
    private void setControls(boolean enabled){for(Button b:controls)b.setEnabled(enabled);for(EditText field:new EditText[]{ip,pairPort,code,connectPort,search})field.setEnabled(enabled);
        writes.setEnabled(enabled&&connected);
        filter.setEnabled(enabled);}
    private String value(EditText e){return e.getText().toString().trim();}
    private void requireReady(){if(adb==null)throw new IllegalStateException("ADB initialization failed; restart the app.");}
    private void pair(){if(connected){status.setText("Disconnect before pairing another target.");return;}String h=value(ip),p=value(pairPort),c=value(code);code.setText("");task("Pairing",()->{requireReady();adb.pairLan(h,Rules.port(p),c);return "Paired. Close the pairing dialog on the target; enter its main Wireless debugging connection port.";});}
    private void connect(){connect(null);}
    private void connect(Runnable onSuccess){writes.setChecked(false);String h=value(ip),p=value(connectPort);task("Connecting",()->{requireReady();connected=false;clearInventory();adb.connectLan(h,Rules.port(p));try{diagnostic("ADB transport connected");String model=adb.command("getprop ro.product.model");String brand=adb.command("getprop ro.product.manufacturer");String version=adb.command("getprop ro.build.version.release");fingerprint=adb.command("getprop ro.build.fingerprint");String current=adb.command("am get-current-user");if(!current.trim().equals("0"))throw new IllegalStateException("This alpha supports active user 0 only.");endpoint=h+":"+p;target=brand+" "+model+" • Android "+version+" • "+endpoint;session=new File(getFilesDir(),"sessions/"+System.currentTimeMillis()+"-"+UUID.randomUUID().toString().substring(0,8));if(!session.mkdirs())throw new IOException("Cannot create session folder");write("device.txt",target+"\n"+fingerprint+"\n");connected=true;getPreferences(0).edit().putString("ip",h).putString("port",p).apply();inventory();return "Connected and inventoried. No packages modified.";}catch(Exception e){connected=false;adb.closeLan();throw e;}},onSuccess);}
    private void disconnect(){writes.setChecked(false);task("Disconnecting",()->{if(adb!=null)adb.closeLan();connected=false;clearInventory();return "Disconnected. To revoke access, forget VAD on the target.";});}
    private void clearInventory(){suspendedNow=new TreeSet<>();capacity="";estimates=Collections.emptyMap();all=new TreeSet<>();installed=new TreeSet<>();disabled=new TreeSet<>();system=new TreeSet<>();protectedNow=new HashSet<>();protectionOk=false;target="";fingerprint="";session=null;}
    private void needConnection()throws Exception{requireReady();if(!connected||!adb.isConnected())throw new IOException("Connect first");if(!adb.command("am get-current-user").trim().equals("0"))throw new IOException("Active user changed; reconnect as user 0");if(!fingerprint.equals(adb.command("getprop ro.build.fingerprint")))throw new IOException("Build changed; reconnect and rescan");}
    private void write(String name,String s)throws IOException{if(session==null)throw new IOException("No active session");try(FileOutputStream o=new FileOutputStream(new File(session,name))){o.write(s.getBytes(StandardCharsets.UTF_8));o.getFD().sync();}}
    private void log(String s)throws IOException{try(FileOutputStream o=new FileOutputStream(new File(session,"history.txt"),true)){o.write((new Date()+" "+s+"\n").getBytes(StandardCharsets.UTF_8));o.getFD().sync();}}
    private void inventory()throws Exception{
        needConnection();protectionOk=false;
        Set<String> a=Rules.packages(adb.command("pm list packages -u --user 0")),i=Rules.packages(adb.command("pm list packages --user 0")),d=Rules.packages(adb.command("pm list packages -d --user 0")),s=Rules.packages(adb.command("pm list packages -s -u --user 0"));
        if(i.isEmpty()||a.isEmpty()||s.isEmpty()||!a.containsAll(i)||!i.containsAll(d))throw new IOException("Unexpected package inventory; no changes allowed");
        Set<String> protect=new HashSet<>();boolean ok=false;
        try{String home=adb.command("cmd package resolve-activity --brief --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME");String ime=adb.command("settings --user 0 get secure default_input_method");String enabledIme=adb.command("settings --user 0 get secure enabled_input_methods");String accessibility=adb.command("settings --user 0 get secure enabled_accessibility_services");
            String homePkg=componentPackage(home);String imePkg=componentPackage(ime);if(homePkg!=null&&imePkg!=null&&i.contains(homePkg)&&i.contains(imePkg)&&!homePkg.equals("android")){protect.add(homePkg);protect.add(imePkg);for(String part:(enabledIme+":"+accessibility).split(":")){String q=componentPackage(part);if(q!=null)protect.add(q);}ok=true;}
        }catch(TimeoutException|CancellationException e){throw e;}catch(Exception ignored){}
        Set<String> suspended=new TreeSet<>();
        if(!Rules.disableRestriction(fingerprint).isEmpty())for(String p:TvPlan.PACKAGES.keySet())
            if(i.contains(p)&&TvPlan.suspended(adb.command("dumpsys package "+p)))suspended.add(p);
        StringBuilder snap=new StringBuilder("package\tsystem\tstate\n");for(String p:a)snap.append(p).append('\t').append(s.contains(p)).append('\t').append(!i.contains(p)?"not-installed":d.contains(p)?"disabled":suspended.contains(p)?"suspended":"enabled").append('\n');write("snapshot-"+System.currentTimeMillis()+".tsv",snap.toString());
        suspendedNow=suspended;all=a;installed=i;disabled=d;system=s;protectedNow=protect;protectionOk=ok;
    }
    private String componentPackage(String value){for(String line:value.split("\\R")){int slash=line.indexOf('/');if(slash>0){String p=line.substring(0,slash).trim();if(Rules.packageName(p))return p;}}return null;}
    private void refresh(){task("Reading packages",()->{inventory();return "Snapshot saved. "+installed.size()+" installed; "+disabled.size()+" disabled.";});}
    private void render(){if(closing||summary==null||adapter==null)return;storage.setText(!connected?"Connect a phone, tablet or TV to check internal storage.":capacity.isEmpty()?"Analyze internal storage to review app caches.":capacity);
        analyze.setEnabled(!busy&&connected);
        cache.setEnabled(!busy&&connected&&!capacity.isEmpty());
        device.setText(connected?target+"\n"+fingerprint:"Not connected");summary.setText("UAD entries: "+catalog.data.length()+"  •  Installed: "+installed.size()+"  •  Disabled: "+disabled.size()+"  •  Suspended (TV profile): "+suspendedNow.size()+"\n"+(connected&&!protectionOk?"Safety checks incomplete: disable locked.":connected&&!Rules.disableRestriction(fingerprint).isEmpty()?Rules.disableRestriction(fingerprint):"Tap a package for details."));String q=value(search).toLowerCase(Locale.ROOT);int f=filter.getSelectedItemPosition();visible.clear();adapter.setNotifyOnChange(false);adapter.clear();
        Set<String> packages=all;
        if(!connected&&catalog.data.length()>0){
            packages=new TreeSet<>();
            for(Iterator<String> keys=catalog.data.keys();keys.hasNext();)packages.add(keys.next());
            summary.setText("Catalog preview • "+packages.size()+" entries • Connect for device status");
        }
        if(f==9)packages=personal;
        for(String p:packages){String r=catalog.rating(p);String desc=catalog.entry(p).optString("description","");if(!q.isEmpty()&&!p.toLowerCase(Locale.ROOT).contains(q)&&!desc.toLowerCase(Locale.ROOT).contains(q))continue;if(f>=1&&f<=4&&!r.equals(FILTERS[f]))continue;if(f==5&&!r.equals("Unknown")&&!r.equals("Unlisted"))continue;if(!connected&&f>=6&&f<=8)continue;if(f==6&&!disabled.contains(p))continue;if(f==7&&installed.contains(p))continue;if(f==8&&!system.contains(p))continue;if(f==10&&!suspendedNow.contains(p))continue;visible.add(p);adapter.add(p+"\n"+r+"  •  "+(!connected?"catalog only":!installed.contains(p)?"not installed":disabled.contains(p)?"disabled":suspendedNow.contains(p)?"suspended":"enabled")+(isProtected(p)?"  •  protected":""));}adapter.notifyDataSetChanged();}
    private void details(String p){String state=!connected?"Catalog preview":!installed.contains(p)?"Not installed":disabled.contains(p)?"Disabled":suspendedNow.contains(p)?"Suspended":"Enabled";AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(p).setMessage(state+"\n\n"+catalog.describe(p)).setNegativeButton("Close",null);
        if(Rules.packageName(p)) dialog.setNeutralButton(personal.contains(p)?"Unprotect":"Protect",(d,w)->{
            if(!personal.remove(p))personal.add(p);
            getPreferences(0).edit().putStringSet("protected",new HashSet<>(personal)).apply();
            render();
            status.setText(personal.contains(p)?"Protected on all targets.":"Removed from your list. Built-in protections still apply.");
        });
        if(connected&&writes.isChecked()&&protectionOk&&Rules.disableRestriction(fingerprint).isEmpty()&&Rules.canDisable(p,system.contains(p),installed.contains(p)&&!disabled.contains(p),catalog.rating(p),protections()))dialog.setPositiveButton("Disable…",(d,w)->confirm(p,false));
        else if(connected&&writes.isChecked()&&!personal.contains(p)&&disabled.contains(p))dialog.setPositiveButton("Enable…",(d,w)->confirm(p,true));dialog.show();}
    private void confirm(String p,boolean enable){new AlertDialog.Builder(this).setTitle((enable?"Enable ":"Disable ")+p+"?").setMessage("Target: "+target+"\n\n"+(enable?"Enables the package for user 0.":"Community rating is not a guarantee. This can break device features. A fresh snapshot and an attempt record will be saved before changing the package.")).setNegativeButton("Cancel",null).setPositiveButton(enable?"Enable":"Disable",(d,w)->change(p,enable)).show();}
    private void change(String p,boolean enable){if(!connected||!writes.isChecked())return;task("Applying package change",()->{inventory();if(!Rules.packageName(p))throw new IOException("Invalid package name");if(!enable&&!Rules.disableRestriction(fingerprint).isEmpty())throw new IOException(Rules.disableRestriction(fingerprint));if(personal.contains(p))throw new IOException("Protected by your list");if(enable&&!disabled.contains(p))throw new IOException("Package is not disabled");if(!enable&&(!protectionOk||!Rules.canDisable(p,system.contains(p),installed.contains(p)&&!disabled.contains(p),catalog.rating(p),protections())))throw new IOException("Safety check rejected this package");String cmd="pm "+(enable?"enable":"disable-user")+" --user 0 "+p;log("ATTEMPT "+cmd);try{String output=adb.command(cmd);inventory();boolean verified=installed.contains(p)&&(enable?!disabled.contains(p):disabled.contains(p));log((verified?"VERIFIED ":"UNVERIFIED ")+cmd+" :: "+output.replace('\n',' '));if(!verified)throw new IOException("State could not be verified");return "Verified: "+p+(enable?" enabled":" disabled");}catch(Exception e){protectionOk=false;log("ERROR / VERIFY MANUALLY "+cmd+" :: "+e.getClass().getSimpleName());throw e;}});}
    private Set<String> protections(){
        Set<String> result=new HashSet<>(protectedNow);
        result.addAll(personal);
        return result;
    }
    private boolean isProtected(String p){
        return personal.contains(p)||protectedNow.contains(p)||Rules.protectedPackage(p);
    }
    private void analyzeStorage(){
        task("Reading internal storage",()->{
            capacity="";
            estimates=Collections.emptyMap();
            
            needConnection();
            String usage=Storage.capacity(adb.command("df -k /data"));
            try{estimates=Storage.caches(adb.command("dumpsys diskstats"));}catch(IOException ignored){}
            capacity=usage+"\n"+(estimates.isEmpty()?"Per-app estimates unavailable.":"Cache estimates may be stale.")
                    +" Review and clear individual caches in the target’s settings.";
            return "Storage checked. No caches cleared.";
        });
    }
    private void showCaches(){
        List<String> names=new ArrayList<>(installed);
        names.sort(Comparator.comparingLong((String p)->estimates.getOrDefault(p,0L)).reversed());
        String[] labels=new String[names.size()];
        for(int i=0;i<names.size();i++){
            String p=names.get(i);
            labels[i]=p+"\n"+(estimates.containsKey(p)?Storage.size(estimates.get(p))+" estimated":"Size unknown")
                    +(isProtected(p)?"  •  protected":"");
        }
        new AlertDialog.Builder(this).setTitle("App caches • user 0").setItems(labels,(d,i)->{
            String p=names.get(i);
            if(!protectionOk||isProtected(p)||!writes.isChecked()){
                status.setText(!protectionOk?"Safety checks incomplete.":isProtected(p)?"Protected app.":"Read-only. Allow opening settings first.");
                return;
            }
            new AlertDialog.Builder(this).setTitle("Open app info for "+p+"?")
                .setMessage(target+"\n\nOn the target, choose Storage & cache → Clear cache. Avoid Clear storage, which deletes app data. VAD only opens the settings page.")
                .setNegativeButton("Cancel",null).setPositiveButton("Open app info",(dialog,id)->openAppInfo(p)).show();
        }).setNegativeButton("Close",null).show();
    }
    private void openAppInfo(String p){
        if(!connected||!writes.isChecked())return;
        task("Opening app info",()->{
            inventory();
            if(!protectionOk||isProtected(p)||!installed.contains(p))throw new IOException("Protected or unavailable app");
            String command=Storage.settingsCommand(p);
            log("REQUEST APP INFO "+p);
            String reply=adb.command(command);
            if(reply.contains("Error:")||reply.contains("Exception"))throw new IOException("App info unavailable on target");
            return "Check app info on the target. Analyze again after clearing cache.";
        });
    }
    private void tvAudit(){task("Read-only TV audit",()->{
        inventory();
        String features=adb.command("pm list features");
        boolean tv=features.contains("android.software.leanback")||features.contains("android.hardware.type.television");
        String restriction=Rules.disableRestriction(fingerprint);
        String msg=(tv?"TV / streaming box detected":"No standard TV feature detected")
                +"\n\n"+target+"\n"+fingerprint+"\n\nDisabled packages: "+disabled.size()
                +"\nKnown uninstalled packages: "+(all.size()-installed.size())
                +"\nSuspended packages in TiVo profile: "+suspendedNow.size()
                +"\nThese states do not prove prior debloating."
                +(restriction.isEmpty()?"":"\n\n"+restriction)
                +"\n\nThis audit only reads device information. Use Debloat setup to review apps for this device. No upstream shell script is executed.";
        main.post(()->{if(!closing)new AlertDialog.Builder(this).setTitle("TV audit • read-only").setMessage(msg).setPositiveButton("Close",null).show();});
        return "Read-only TV audit complete. No scripts run or packages changed.";
    });}
    private void cleanTvSetup(){
        task("Preparing debloat plan",()->{
            inventory();
            boolean tivo=TvPlan.tivo(fingerprint);
            diagnostic(tivo?"Debloat mode: TiVo suspension":"Debloat mode: standard Android disabling");
            if(!protectionOk){diagnostic("Debloat preview blocked: protection checks incomplete");throw new IOException("Safety checks incomplete; refresh or reconnect before reviewing apps.");}
            if(!tivo&&catalog.data.length()==0){diagnostic("Debloat preview blocked: package database empty");throw new IOException("Update UAD-NG package database in section 02, then open Debloat setup again.");}
            List<String> candidates=new ArrayList<>(tivo?TvPlan.PACKAGES.keySet():installed);
            String expected=fingerprint;
            File expectedSession=session;
            main.post(()->{if(!closing)showTvChoices(candidates,expected,expectedSession);});
            return "Debloat preview ready. No device changes made.";
        });
    }
    private void showTvChoices(List<String> candidates,String expected,File expectedSession){
        boolean tivo=TvPlan.tivo(expected);
        LinearLayout options=column();options.setPadding(dp(16),dp(8),dp(16),dp(8));
        options.addView(text(tivo?"Choose a launcher and any apps you want to suspend. UAD-NG rating lists filter the reviewed TiVo subset. All apps start unchecked. Streaming apps, Assistant, Chromecast, remote services and updates stay outside this plan.":"Choose a UAD-NG rating list, then pick installed system apps to disable. All apps start unchecked. Read each description; community ratings do not guarantee safety on this device. The current launcher stays in place.",14));
        RadioGroup launchers=new RadioGroup(this);
        RadioButton keep=new RadioButton(this);keep.setId(View.generateViewId());keep.setText("Keep current launcher");launchers.addView(keep);
        RadioButton replace=new RadioButton(this);replace.setId(View.generateViewId());replace.setText("Use CleanYourTV launcher (Home-button helper)");if(tivo)launchers.addView(replace);
        launchers.check(keep.getId());options.addView(launchers);
        if(tivo)options.addView(text("On TiVo, the replacement uses an Accessibility helper. The stock launcher stays installed and still owns the Home role as a recovery path. VAD will open Accessibility settings; you enable the helper on the TV.",13));
        Spinner ratingList=new Spinner(this);ratingList.setId(View.generateViewId());
        TextView listLabel=text("UAD-NG rating list",16);listLabel.setLabelFor(ratingList.getId());options.addView(listLabel);
        List<String> lists=new ArrayList<>();if(tivo)lists.add(TvPlan.TIVO_PROFILE);lists.addAll(TvPlan.UAD_RATINGS);lists.add(TvPlan.ALL_RATINGS);
        ratingList.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,lists));options.addView(ratingList);
        TextView listInfo=text("",13);options.addView(listInfo);
        LinearLayout packageChoices=column();options.addView(packageChoices);
        Map<String,CheckBox> choices=new LinkedHashMap<>();String[] shownList={null};
        Runnable updateChoices=()->{
            String selectedList=lists.get(ratingList.getSelectedItemPosition());
            if(selectedList.equals(shownList[0]))return;
            shownList[0]=selectedList;choices.clear();packageChoices.removeAllViews();
            for(String p:candidates){
                if(!TvPlan.eligible(expected,p,installed,system,disabled,protections(),catalog.rating(p),selectedList))continue;
                CheckBox choice=new CheckBox(this);choice.setText(tivo&&TvPlan.TIVO_PROFILE.equals(selectedList)?TvPlan.PACKAGES.get(p)+"\n"+p:p+"\n"+catalog.describe(p));
                packageChoices.addView(choice);choices.put(p,choice);
            }
            boolean broader=!selectedList.equals("Recommended")&&!selectedList.equals(TvPlan.TIVO_PROFILE);
            listInfo.setText(choices.size()+" eligible app(s). Changing lists clears selections. All apps start unchecked."
                    +(broader?"\nThis list includes apps outside Recommended. Disabling them can break device features. Review descriptions carefully.":"")
                    +(choices.isEmpty()?"\nNo eligible apps in this list. Protected, already-disabled, non-system and unavailable apps are excluded.":"")
                    +(tivo&&catalog.data.length()==0&&!selectedList.equals(TvPlan.TIVO_PROFILE)?"\nUpdate UAD-NG in section 02 to filter the TiVo subset by rating.":""));
            diagnostic("Debloat list: "+selectedList+"; "+choices.size()+" eligible apps");
        };
        ratingList.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> parent){}
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){updateChoices.run();}
        });
        updateChoices.run();
        options.addView(text(tivo?"Selected apps will be suspended, restricted from running in the background, and force-stopped. Some TiVo services can restart at boot. This does not delete APKs or promise free storage. Already-disabled, protected and unavailable apps are excluded.":"Selected apps will be disabled for user 0. VAD records their prior enabled state for Restore debloat plan. This does not delete APKs or app data, or guarantee storage savings. Protected and already-disabled apps are excluded.",13));
        ScrollView scroll=new ScrollView(this);scroll.addView(options);
        new AlertDialog.Builder(this).setTitle(tivo?"Debloat • TiVo SC.1272":"Debloat • choose UAD list").setView(scroll)
                .setNegativeButton("Cancel",null).setPositiveButton("Review",(d,w)->{
                    List<String> selected=new ArrayList<>();for(Map.Entry<String,CheckBox> entry:choices.entrySet())if(entry.getValue().isChecked())selected.add(entry.getKey());
                    reviewTvPlan(selected,replace.isChecked(),expected,expectedSession,lists.get(ratingList.getSelectedItemPosition()));
                }).show();
    }
    private void reviewTvPlan(List<String> selected,boolean replace,String expected,File expectedSession,String selectedList){
        boolean tivo=TvPlan.tivo(expected);
        if(selected.isEmpty()&&!replace){status.setText("Choose an app or the replacement launcher; no changes selected.");return;}
        List<String> labels=new ArrayList<>();for(String p:selected)labels.add(p+" ["+catalog.rating(p)+"]");
        String message=target+"\n\nUAD-NG list: "+selectedList+"\n\nLauncher: "+(replace?"Install CleanYourTV; enable its Home helper yourself on the TV.":"Keep current launcher.")
                +(tivo?"\n\nSuspend / restrict / stop:\n":"\n\nDisable for user 0:\n")+(selected.isEmpty()?"No packages selected":String.join("\n",labels))
                +(!selectedList.equals("Recommended")&&!selectedList.equals(TvPlan.TIVO_PROFILE)?"\n\nYou chose a list outside Recommended. Selected apps may be needed for device features.":"")
                +(tivo?"\n\nVAD records prior suspension and background-operation states before changing them. Force-stopped sessions cannot be recreated.":"\n\nVAD records each app's original enabled state before disabling it. Restore debloat plan restores those recorded states.")
                +" Recovery is tied to this device, firmware and controller; keep VAD's app data. The original launcher is never disabled."
                +(tivo?"\n\nSource: CleanYourTV TiVo profile, revision 2e51b292; cached UAD-NG ratings when filtering.":"\n\nSource: cached UAD-NG ratings.")+" Community guidance is not a guarantee.";
        new AlertDialog.Builder(this).setTitle("Apply this debloat plan?").setMessage(message).setNegativeButton("Cancel",null)
                .setPositiveButton("Apply selected",(d,w)->{
                    if(!connected||!writes.isChecked()){status.setText("Read-only. Enable ‘Allow package changes and opening target settings’ before applying a debloat plan.");return;}
                    task("Applying debloat plan",()->{
                        if(session!=expectedSession||!expected.equals(fingerprint))throw new IOException("Target session changed; preview again");
                        needConnection();
                        log("Debloat plan requested: "+(tivo?"TiVo suspension":"standard disabling")+"; "+selectedList+"; "+(replace?"replacement launcher":"keep launcher")+"; "+selected.size()+" packages");
                        String result=new CleanTv(this,adb,fingerprint).apply(selected,replace,p->checkTvPackage(p,selectedList));
                        inventory();log("Debloat plan complete");return result;
                    });
                }).show();
    }
    private void checkTvPackage(String p,String selectedList)throws Exception {
        inventory();
        if(!protectionOk||!TvPlan.eligible(fingerprint,p,installed,system,disabled,protections(),catalog.rating(p),selectedList))throw new IOException("Package is protected, disabled, unavailable or no longer in the selected UAD-NG list; plan stopped");
    }
    private void checkTvRecoveryPackage(String p)throws Exception {
        inventory();
        if(!protectionOk||!Rules.packageName(p)||!installed.contains(p)||!system.contains(p)||isProtected(p))throw new IOException("Recorded package is protected or unavailable; recovery record retained");
    }
    private void restoreTvPlan(){
        if(!connected||!writes.isChecked()){status.setText("Connect to the original device and allow changes before restoring its plan.");return;}
        new AlertDialog.Builder(this).setTitle("Restore recorded debloat changes?")
                .setMessage("Restore this device's recorded enabled states, or the suspension and background-operation states in a TiVo plan. If the plan installed CleanYourTV, remove only its Home helper and open stock Home; the launcher APK stays installed. Recovery stops and keeps its record if verification fails. Keep VAD's app data to retain recovery for all your devices.")
                .setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->task("Restoring debloat plan",()->{
                    needConnection();String result=new CleanTv(this,adb,fingerprint).restore(this::checkTvRecoveryPackage);
                    inventory();log("Debloat recovery completed");return result;
                })).show();
    }
    private void checkTvHelper(){
        task("Checking CleanYourTV helper",()->{
            needConnection();String services=adb.command("settings --user 0 get secure enabled_accessibility_services");
            return TvPlan.helperEnabled(services)?"CleanYourTV Home helper is enabled. Press the physical remote's Home button and confirm it opens CleanYourTV. This check cannot verify the remote button itself.":"Home helper is not enabled. On the TV, open Settings → Accessibility and enable CleanYourTV's Home-button helper after installing it.";
        });
    }
    private void cleanTvNotices(){
        StringBuilder notice=new StringBuilder("Source: "+TvPlan.SOURCE+"\n\nLauncher source revision: 2e51b2920d3c1162cdc1cbbcb760ff745a34e29a. Built locally with its HOME intent filter removed and stock_home_redirect set for TiVo. No Internet permission.\n\n");
        try{
            for(String name:new String[]{"cleanyourtv-LICENSE.txt","FONT-LICENSE-OFL.txt","ICONS-LICENSE-FLUENT-EMOJI.txt"}){
                try(InputStream in=getAssets().open(name);ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] bytes=new byte[4096];int n;while((n=in.read(bytes))!=-1){if(out.size()+n>32768)throw new IOException();out.write(bytes,0,n);}
                    notice.append(new String(out.toByteArray(),StandardCharsets.UTF_8)).append("\n\n");
                }
            }
        }catch(IOException e){notice.append("License files unavailable");}
        new AlertDialog.Builder(this).setTitle("CleanYourTV • source and licenses").setMessage(notice.toString()).setPositiveButton("Close",null).show();
    }
    private void requireTv()throws Exception {
        needConnection();
        String features=adb.command("pm list features");
        if(!features.contains("feature:android.software.leanback")&&!features.contains("feature:android.hardware.type.television"))
            throw new IOException("Connect to an Android TV / Fire TV first");
    }
    private void prepareSmartTube(){
        if(adb==null){status.setText("Wait for VAD to finish initializing, then try SmartTube again.");return;}
        if(!connected||!adb.isConnected()){
            diagnostic("SmartTube requires connection; no active target session");
            try{Rules.ipv4(value(ip));Rules.port(value(connectPort));}
            catch(IllegalArgumentException e){
                new AlertDialog.Builder(this).setTitle("Connect to the TV first")
                        .setMessage("Scanning only finds devices. Select your TV in section 01, then tap Connect. After inventory finishes, use SmartTube again.")
                        .setPositiveButton("OK",null).show();return;
            }
            new AlertDialog.Builder(this).setTitle("Connect to the selected TV?")
                    .setMessage("Selected address: "+value(ip)+":"+value(connectPort)+"\n\nVAD will connect and read its inventory, then check the latest SmartTube release. Approve the debugging prompt on the TV if shown. You will review SmartTube before any installation.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Connect & continue",(d,w)->connect(this::prepareSmartTube)).show();return;
        }
        File expectedSession=session;String targetName=target;
        SmartTubeRelease[] latest={null};
        task("Checking SmartTube",()->{
            requireTv();
            latest[0]=new SmartTubeInstaller(this,adb,this::progress).latest();
            return "SmartTube "+latest[0].tag+" is ready to review. No TV changes made.";
        },()->{
            if(session!=expectedSession||!connected||!adb.isConnected()){status.setText("TV connection changed. Check SmartTube again.");return;}
            reviewSmartTube(latest[0],expectedSession,targetName);
        });
    }
    private void reviewSmartTube(SmartTubeRelease release,File expectedSession,String targetName){
        LinearLayout review=column();review.setPadding(dp(20),dp(8),dp(20),dp(8));
        review.addView(text(targetName+"\n\nLatest stable version: "+release.version+"\nTV architecture: "+release.abi+"\nDownload: "+String.format(Locale.ROOT,"%.1f MiB",release.size/1048576.0)
                +"\n\nOfficial source: "+SmartTubeRelease.REPO+"\n\nDownload to this phone, verify the APK, then install / update org.smarttube.stable on this TV. Existing app data is kept. Android will reject incompatible signatures and downgrades. The latest release is checked again before installation.",14));
        CheckBox allow=new CheckBox(this);allow.setText("Allow installing SmartTube on this TV");allow.setChecked(writes.isChecked());review.addView(allow);
        ScrollView scroll=new ScrollView(this);scroll.addView(review);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Install SmartTube "+release.tag+"?").setView(scroll)
                .setNegativeButton("Cancel",null).setPositiveButton("Install on TV",null).create();
        dialog.setOnShowListener(d->{
            Button install=dialog.getButton(AlertDialog.BUTTON_POSITIVE);install.setEnabled(allow.isChecked());
            allow.setOnCheckedChangeListener((b,checked)->install.setEnabled(checked));
            install.setOnClickListener(v->{
                if(session!=expectedSession||!connected||!adb.isConnected()){dialog.dismiss();status.setText("TV connection changed. Check SmartTube again.");return;}
                dialog.dismiss();installSmartTube(release,expectedSession,allow.isChecked());
            });
        });
        dialog.show();
    }
    private void installSmartTube(SmartTubeRelease release,File expectedSession,boolean allowInstall){
        if(!connected||!allowInstall){status.setText("Connect to the TV and explicitly allow SmartTube in its installation review.");return;}
        task("Installing SmartTube",()->{
            SmartTubeInstaller.RunnableCheck check=()->{
                if(session!=expectedSession)throw new IOException("Target session changed; review SmartTube again");
                requireTv();inventory();
                if(!protectionOk||isProtected(SmartTubeRelease.PACKAGE))throw new IOException("SmartTube is protected or safety checks are incomplete");
            };
            check.run();
            log("SmartTube "+release.tag+" installation requested");
            String result=new SmartTubeInstaller(this,adb,this::progress).install(release,check);
            inventory();log("SmartTube "+release.tag+" installation verified");return result;
        });
    }
    private void chooseTvFile(){
        if(filePickerSession!=null)return;
        if(!connected||!writes.isChecked()){status.setText("Connect to the TV and enable ‘Allow package changes and opening target settings’ before sending a file.");return;}
        filePickerSession=session;
        try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),72);}
        catch(ActivityNotFoundException e){filePickerSession=null;status.setText("No document picker is available on this phone.");}
    }
    private void chosenTvFile(int result,Intent data){
        File expectedSession=filePickerSession;filePickerSession=null;
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        if(expectedSession==null||session!=expectedSession||busy||!connected){status.setText("Connection changed while choosing the file. Reconnect and choose it again.");return;}
        android.net.Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){status.setText("Choose a file using the phone's document picker.");return;}
        task("Preparing file",()->{
            requireTv();String name="file";
            try(android.database.Cursor cursor=getContentResolver().query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
                if(cursor!=null&&cursor.moveToFirst()){
                    int column=cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                    if(column>=0)name=cursor.getString(column);
                }
            }
            TvFileTransfer.Upload staged=null;
            try{
                try(InputStream in=getContentResolver().openInputStream(uri)){
                    if(in==null)throw new IOException("Cannot read the chosen file");
                    staged=TvFileTransfer.stage(in,getCacheDir(),name,adb::cancelled);
                }
            }catch(Exception e){if(staged!=null)staged.local.delete();throw e;}
            TvFileTransfer.Upload upload=staged;
            if(closing||adb.cancelled()){upload.local.delete();throw new CancellationException();}
            reviewedTransfer=upload;String targetName=target;
            main.post(()->{
                if(closing||session!=expectedSession||adb.cancelled()){
                    if(reviewedTransfer==upload)reviewedTransfer=null;
                    upload.local.delete();return;
                }
                reviewTvFile(upload,expectedSession,targetName);
            });
            return "File ready to review. Nothing sent to the TV yet.";
        });
    }
    private void reviewTvFile(TvFileTransfer.Upload upload,File expectedSession,String targetName){
        new AlertDialog.Builder(this).setTitle("Send this file to the TV?")
                .setMessage(targetName+"\n\nSize: "+upload.size+" bytes\nDestination: "+upload.destination
                        +"\n\nVAD gives this copy a unique name and verifies its checksum. Open an app that supports this file type on the TV and browse Internal storage → Download → VAD.")
                .setNegativeButton("Cancel",null).setPositiveButton("Send file",(d,w)->{
                    reviewedTransfer=null;
                    if(session!=expectedSession||!connected||!writes.isChecked()||busy){upload.local.delete();status.setText("Target or permission changed. Choose the file again.");return;}
                    sendTvFile(upload,expectedSession,targetName);
                }).setOnDismissListener(d->{if(reviewedTransfer==upload){reviewedTransfer=null;upload.local.delete();}}).show();
    }
    private void sendTvFile(TvFileTransfer.Upload upload,File expectedSession,String targetName){
        task("Sending file",()->{
            try{
                TvFileTransfer.Check check=()->{
                    if(session!=expectedSession)throw new IOException("Target session changed; choose the file again");
                    requireTv();
                };
                check.run();
                String receipt="Target: "+targetName+"\nDestination: "+upload.destination+"\nPartial upload: "+upload.partial()
                        +"\nSize: "+upload.size+" bytes\nSHA-256: "+upload.sha256;
                if(!getPreferences(0).edit().putString("last_file_transfer",receipt+"\nStatus: not verified / may be incomplete").commit())throw new IOException("Cannot save file-transfer details");
                TvFileTransfer.send(upload,new TvFileTransfer.Remote(){
                    public String command(String command)throws Exception{return adb.command(command);}
                    public void push(InputStream input,String path)throws Exception{adb.pushSharedFile(input,path);}
                },check,adb::cancelled);
                getPreferences(0).edit().putString("last_file_transfer",receipt+"\nStatus: sent and checksum verified").apply();
                log("Shared file transfer verified ("+upload.size+" bytes)");
                return "File sent and checksum verified. TV: Internal storage → Download → VAD\n"+upload.destination.substring(SyncPush.SHARED_ROOT.length());
            }finally{upload.local.delete();}
        });
    }
    private void lastFileTransfer(){
        new AlertDialog.Builder(this).setTitle("Last file transfer")
                .setMessage(getPreferences(0).getString("last_file_transfer","No file has been sent yet.")
                        +"\n\nBrowse Internal storage → Download → VAD on the recorded TV. Files ending .part are incomplete uploads; delete them with the TV's file manager if a cancelled transfer left one behind.")
                .setPositiveButton("Close",null).show();
    }
    private void history(){task("Reading session history",()->{if(session==null)throw new IOException("Connect to a target first");File f=new File(session,"history.txt");String s=f.exists()?new String(java.nio.file.Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8):"No changes recorded in this session.";main.post(()->{if(!closing)new AlertDialog.Builder(this).setTitle("Session history").setMessage(s).setPositiveButton("Close",null).show();});return "History read.";});}
    @Override protected void onDestroy(){closing=true;TvFileTransfer.Upload preview=reviewedTransfer;reviewedTransfer=null;if(preview!=null)preview.local.delete();if(adb!=null&&cancel.getVisibility()==View.VISIBLE)adb.cancel();if(discovery!=null)discovery.stop();io.execute(()->{try{if(adb!=null)adb.dispose();}catch(Exception ignored){}});io.shutdown();super.onDestroy();}
}
