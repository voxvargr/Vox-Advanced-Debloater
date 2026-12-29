package org.vox.vad;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import java.io.*;
import java.util.*;
import java.util.function.Consumer;

final class SmartTubeInstaller {
    private final Context context;
    private final TimedAdb adb;
    private final Consumer<String> progress;
    SmartTubeInstaller(Context context,TimedAdb adb,Consumer<String> progress){this.context=context;this.adb=adb;this.progress=progress;}
    private SmartTubeSource source(){return new SmartTubeSource(adb::cancelled);}
    SmartTubeRelease latest()throws Exception {
        progress.accept("Checking latest stable SmartTube release");
        String supported=adb.command("getprop ro.product.cpu.abilist").trim();
        if(supported.isEmpty())supported=adb.command("getprop ro.product.cpu.abi").trim();
        return source().latest(SmartTubeRelease.selectAbi(supported));
    }
    String install(SmartTubeRelease reviewed,RunnableCheck check)throws Exception {
        // Never install a previously reviewed release without a successful fresh check.
        reviewed.requireSame(latest());
        String id=DeviceIdentity.androidId(adb.command("settings --user 0 get secure android_id"));
        String identity=DeviceIdentity.key(adb.command("getprop ro.build.fingerprint"),id);
        File local=File.createTempFile("smarttube-",".apk",context.getCacheDir());
        String remote="/data/local/tmp/vad-smarttube-"+UUID.randomUUID().toString().replace("-","")+".apk";
        android.content.SharedPreferences pending=context.getSharedPreferences("smarttube-"+identity,0);
        try{
            progress.accept("Downloading SmartTube "+reviewed.tag+" to this phone");
            source().download(reviewed,local);
            PackageInfo apk=context.getPackageManager().getPackageArchiveInfo(local.getAbsolutePath(),0);
            if(apk==null||!SmartTubeRelease.PACKAGE.equals(apk.packageName)||apk.applicationInfo==null)throw new IOException("Downloaded APK is not SmartTube");
            String expected=reviewed.version;
            if(!expected.equals(apk.versionName))throw new IOException("SmartTube APK version does not match the release");
            long version=Build.VERSION.SDK_INT>=28?apk.getLongVersionCode():apk.versionCode;
            check.run();
            int targetSdk=Integer.parseInt(adb.command("getprop ro.build.version.sdk").trim());
            if(apk.applicationInfo.minSdkVersion>targetSdk)throw new IOException("This TV's Android version is too old for the latest SmartTube");
            // Recheck after the download too, before transferring anything to the TV.
            reviewed.requireSame(latest());
            cleanup(pending);
            if(!pending.edit().putString("temporary",remote).commit())throw new IOException("Cannot record temporary SmartTube upload");
            try(InputStream in=new FileInputStream(local)){adb.pushApk(in,remote);}
            String hash=adb.command("sha256sum "+remote).trim().split("\\s+")[0];
            if(!reviewed.sha256.equalsIgnoreCase(hash))throw new IOException("SmartTube TV upload failed SHA-256 verification");
            check.run();
            // A new release could also appear during a slow LAN upload.
            reviewed.requireSame(latest());
            // Android checks APK signing and rejects downgrades. Never uninstall existing data.
            String reply=adb.command("pm install -r --user 0 "+remote).trim();
            if(!reply.equals("Success"))throw new IOException("TV rejected SmartTube installation: "+reply);
            if(!Rules.packages(adb.command("pm list packages --user 0 "+SmartTubeRelease.PACKAGE)).contains(SmartTubeRelease.PACKAGE)
                    ||SmartTubeRelease.installedVersion(adb.command("dumpsys package "+SmartTubeRelease.PACKAGE))!=version)
                throw new IOException("SmartTube installation returned success but its version could not be verified. Check the TV before retrying.");
        }finally{
            if(!local.delete()&&local.exists())progress.accept("Remove temporary SmartTube download from VAD's cache if storage is low");
            if(!adb.cancelled()&&adb.isConnected()){
                try{cleanup(pending);}catch(Exception e){progress.accept("SmartTube upload cleanup pending; reconnect and retry to remove it");}
            }
        }
        return "SmartTube "+reviewed.tag+" installed and verified on the TV. Open SmartTube from the TV's apps."
                +(!pending.getString("temporary","").isEmpty()?" Temporary upload cleanup is pending; retry on the same TV after reconnecting.":"");
    }
    private void cleanup(android.content.SharedPreferences pending)throws Exception {
        String path=pending.getString("temporary","");
        if(path.isEmpty())return;
        if(!path.matches("/data/local/tmp/vad-smarttube-[a-f0-9]{32}\\.apk"))throw new IOException("Invalid temporary SmartTube path");
        adb.command("rm -f "+path);
        if(!pending.edit().remove("temporary").commit())throw new IOException("Cannot clear temporary SmartTube record");
    }
    interface RunnableCheck {void run()throws Exception;}
}
