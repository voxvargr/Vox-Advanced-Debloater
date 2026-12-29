package org.vox.vad;

import android.content.Context;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class TimedAdb {
    private final Context context;
    private final Consumer<String> progress, record;
    private AdbClient client;
    private final ExecutorService workers=Executors.newCachedThreadPool();
    private volatile Future<?> active;
    private volatile boolean cancelled;
    private volatile String stage;
    private long deadline;

    TimedAdb(Context ctx,Consumer<String> progress,Consumer<String> record)throws Exception {
        context=ctx.getApplicationContext();
        this.progress=progress;
        this.record=record;
        client=new AdbClient(context);
    }
    void begin(boolean connecting){
        cancelled=false;
        stage=null;
        deadline=connecting?System.nanoTime()+TimeUnit.SECONDS.toNanos(60):Long.MAX_VALUE;
    }
    String stage(){return stage;}
    void cancel(){
        cancelled=true;
        Future<?> running=active;
        if(running!=null)running.cancel(true);
    }
    boolean cancelled(){return cancelled;}
    boolean isConnected(){return client!=null&&client.isConnected();}
    void closeLan(){
        AdbClient old=client;
        client=null;
        if(old!=null)workers.execute(()->{try{old.closeLan();}catch(IOException ignored){}});
    }
    void dispose(){closeLan();workers.shutdown();}
    private interface Call<T>{T run(AdbClient transport)throws Exception;}
    private <T>T run(String name,int seconds,Call<T> call)throws Exception{
        if(cancelled)throw new CancellationException();
        stage=name;
        progress.accept(name);
        record.accept(name+" started");
        long start=System.nanoTime();
        if(client==null)client=new AdbClient(context);
        AdbClient transport=client;
        Future<T> job=workers.submit(()->call.run(transport));
        active=job;
        try{
            if(cancelled)throw new CancellationException();
            long limit=Math.min(TimeUnit.SECONDS.toNanos(seconds),deadline-start);
            T result=job.get(limit,TimeUnit.NANOSECONDS);
            record.accept(name+" OK "+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)+" ms");
            return result;
        }catch(TimeoutException|CancellationException|InterruptedException e){
            job.cancel(true);
            closeLan();
            record.accept(name+" stopped after "+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)+" ms");
            if(e instanceof TimeoutException)throw new TimeoutException(name+" timed out. Retry or export logs.");
            throw new CancellationException();
        }catch(ExecutionException e){
            Throwable cause=e.getCause();
            record.accept(name+" failed after "+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)+" ms ("+cause.getClass().getSimpleName()+")");
            if(cause instanceof Exception)throw (Exception)cause;
            throw new IOException("ADB library failure",cause);
        }finally{active=null;}
    }
    void pairLan(String ip,int port,String code)throws Exception{
        run("Pairing with target",30,c->{c.pairLan(ip,port,code);return null;});
    }
    void connectLan(String ip,int port)throws Exception{
        closeLan();
        run("Opening ADB connection",22,c->{c.connectLan(ip,port);return null;});
    }
    String command(String cmd)throws Exception{
        if(client==null)throw new IOException("Reconnect to the device");
        return run(label(cmd),cmd.startsWith("pm install ")?60:cmd.startsWith("pm list")?20:12,c->c.command(cmd,record));
    }
    void pushLauncher(InputStream input,String path)throws Exception {
        run("Uploading CleanYourTV launcher",60,c->{c.pushLauncher(input,path);return null;});
    }
    void pushApk(InputStream input,String path)throws Exception {
        run("Uploading SmartTube APK",180,c->{c.pushApk(input,path);return null;});
    }
    void pushSharedFile(InputStream input,String path)throws Exception {
        if(!SyncPush.sharedPath(path,true))throw new IOException("Invalid shared-file upload path");
        run("Sending file to TV",180,c->{c.pushFile(input,path);return null;});
    }
    private static String label(String cmd){
        if(cmd.startsWith("getprop "))return "Reading "+cmd.substring(8).replace("ro.product.","").replace("ro.build.","build ");
        if(cmd.equals("am get-current-user"))return "Checking active user";
        if(cmd.startsWith("pm list packages -u"))return "Reading known packages";
        if(cmd.startsWith("pm list packages -d"))return "Reading disabled packages";
        if(cmd.startsWith("pm list packages -s"))return "Reading system packages";
        if(cmd.startsWith("pm list packages"))return "Reading installed packages";
        if(cmd.startsWith("cmd package"))return "Checking launcher";
        if(cmd.startsWith("settings "))return cmd.contains(" put ")?"Updating launcher helper settings":"Checking "+cmd.substring(cmd.lastIndexOf(' ')+1);
        if(cmd.startsWith("dumpsys package "))return "Reading package state";
        if(cmd.startsWith("df ")||cmd.startsWith("dumpsys "))return "Reading storage";
        if(cmd.startsWith("pm list features"))return "Reading device features";
        if(cmd.startsWith("am start"))return "Opening app info";
        if(cmd.startsWith("pm install "))return cmd.contains("vad-smarttube-")?"Installing SmartTube":"Installing CleanYourTV launcher";
        if(cmd.startsWith("cmd appops get"))return "Checking background operation";
        if(cmd.startsWith("cmd appops set"))return "Changing background operation";
        if(cmd.startsWith("sha256sum "))return cmd.contains(SyncPush.SHARED_ROOT)?"Verifying TV file":"Verifying APK upload";
        if(cmd.startsWith("mv -n "+SyncPush.SHARED_ROOT))return "Saving transferred TV file";
        if(cmd.startsWith("test ! -L /sdcard/Download"))return "Preparing TV Downloads folder";
        if(cmd.startsWith("test ! -e "+SyncPush.SHARED_ROOT))return "Checking TV transfer destination";
        if(cmd.startsWith("rm -f "+SyncPush.SHARED_ROOT))return "Removing partial TV upload";
        if(cmd.startsWith("rm -f /data/local/tmp/vad-clean-"))return "Removing temporary launcher upload";
        if(cmd.startsWith("rm -f /data/local/tmp/vad-smarttube-"))return "Removing temporary SmartTube upload";
        return "Changing package state";
    }
}
