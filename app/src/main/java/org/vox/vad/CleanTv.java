package org.vox.vad;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

final class CleanTv {
    private static final String APK_SHA="86196fffa0cc8864c12c13e9d195ba7cd2ed3fbb67fb3c78672e7e8eb8795ba6";
    private final Context context;
    private final TimedAdb adb;
    private final TvWorkflow workflow;
    CleanTv(Context context,TimedAdb adb,String fingerprint)throws Exception {
        this.context=context;this.adb=adb;
        if(!adb.command("am get-current-user").trim().equals("0")||!adb.command("getprop ro.build.fingerprint").trim().equals(fingerprint))throw new IOException("Target changed; reconnect");
        String id=adb.command("settings --user 0 get secure android_id").trim();
        DebloatStore store=new DebloatStore(new DebloatStore.Files(){
            public byte[] read(String name)throws IOException {
                return new AtomicFile(new File(context.getNoBackupFilesDir(),name)).readFully();
            }
            public void write(String name,byte[] bytes)throws IOException {
                AtomicFile file=new AtomicFile(new File(context.getNoBackupFilesDir(),name));
                FileOutputStream out=file.startWrite();
                try{out.write(bytes);file.finishWrite(out);}
                catch(IOException e){file.failWrite(out);throw e;}
            }
        },fingerprint,id);
        workflow=new TvWorkflow(adb::command,store,fingerprint);
    }
    String apply(List<String> selected,boolean replace,TvWorkflow.Check check)throws Exception {
        return workflow.apply(selected,replace,check,this::installLauncher);
    }
    String restore(TvWorkflow.Check check)throws Exception {
        return workflow.restore(check,this::stopRedirect);
    }
    private void installLauncher()throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=context.getAssets().open("cleanyourtv-tivo.apk")){
            byte[] chunk=new byte[32768];int n;while((n=in.read(chunk))!=-1)digest.update(chunk,0,n);
        }
        StringBuilder local=new StringBuilder();for(byte b:digest.digest())local.append(String.format(Locale.ROOT,"%02x",b&255));
        if(!local.toString().equals(APK_SHA))throw new IOException("Bundled launcher failed integrity check");
        String path="/data/local/tmp/vad-clean-"+UUID.randomUUID().toString().replace("-","")+".apk";
        if(!context.getSharedPreferences("tv-setup",0).edit().putString("temporary",path).commit())throw new IOException("Cannot save temporary-upload recovery path");
        try{
            try(InputStream in=context.getAssets().open("cleanyourtv-tivo.apk")){adb.pushLauncher(in,path);}
            String remote=adb.command("sha256sum "+path).trim().split("\\s+")[0];
            if(!APK_SHA.equalsIgnoreCase(remote))throw new IOException("Uploaded launcher failed integrity check");
            if(!adb.command("pm install --user 0 "+path).trim().equals("Success"))throw new IOException("Target did not confirm launcher installation");
            if(!Rules.packages(adb.command("pm list packages --user 0 "+TvPlan.LAUNCHER)).contains(TvPlan.LAUNCHER))throw new IOException("Installed launcher could not be verified");
            String opened=adb.command("am start --user 0 -n "+TvPlan.LAUNCHER+"/.MainActivity");
            if(opened.contains("Error:")||opened.contains("Exception"))throw new IOException("Launcher did not open. Stock Home is still available.");
            // Accessibility is enabled by the user on the TV, never silently granted.
            try{adb.command("am start --user 0 -a android.settings.ACCESSIBILITY_SETTINGS");}
            catch(IOException ignored){/* The user can open TV Accessibility settings manually. */}
        }finally{
            if(!adb.cancelled()&&adb.isConnected()){
                try{cleanupUpload();}catch(Exception ignored){/* Retain the path for recovery. */}
            }
        }
    }
    private void cleanupUpload()throws Exception {
        String path=context.getSharedPreferences("tv-setup",0).getString("temporary","");
        if(path.isEmpty())return;
        if(!path.matches("/data/local/tmp/vad-clean-[a-f0-9]{32}\\.apk"))throw new IOException("Invalid saved upload path");
        adb.command("rm -f "+path);
        context.getSharedPreferences("tv-setup",0).edit().remove("temporary").commit();
    }
    private void stopRedirect()throws Exception {
        String before=adb.command("settings --user 0 get secure enabled_accessibility_services").trim();
        String after=TvPlan.withoutHelper(before);
        if(TvPlan.helperEnabled(before)){
            adb.command("settings --user 0 put secure enabled_accessibility_services '"+after+"'");
            if(after.isEmpty())adb.command("settings --user 0 put secure accessibility_enabled 0");
            if(TvPlan.helperEnabled(adb.command("settings --user 0 get secure enabled_accessibility_services")))throw new IOException("Launcher helper is still enabled");
        }
        cleanupUpload();
        adb.command("am start --user 0 -a android.intent.action.MAIN -c android.intent.category.HOME");
    }
}
