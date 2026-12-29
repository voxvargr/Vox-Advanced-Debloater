package org.vox.vad;

import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

/** Copies a reviewed private phone snapshot to a unique file in shared TV Downloads. */
final class TvFileTransfer {
    interface Remote {
        String command(String command)throws Exception;
        void push(InputStream input,String path)throws Exception;
    }
    interface Check {void run()throws Exception;}
    static final class Upload {
        final File local;
        final String destination,sha256;
        final long size;
        private Upload(File local,String destination,String sha256,long size){
            this.local=local;this.destination=destination;this.sha256=sha256;this.size=size;
        }
        String partial(){return destination+".part";}
    }
    static String destination(String displayName,String token){
        if(!token.matches("[a-f0-9]{32}"))throw new IllegalArgumentException("Invalid transfer token");
        String name=Objects.toString(displayName,"file").replace('\\','/');
        name=name.substring(name.lastIndexOf('/')+1).replaceAll("[^A-Za-z0-9._-]","_").replaceAll("^[._-]+","");
        if(name.isEmpty())name="file";
        String extension="";int dot=name.lastIndexOf('.');
        if(dot>0&&name.substring(dot+1).matches("[A-Za-z0-9]{1,12}")){
            extension=name.substring(dot);name=name.substring(0,dot);
        }
        if(name.length()>64)name=name.substring(0,64);
        return SyncPush.SHARED_ROOT+name+"-"+token+extension;
    }
    static Upload stage(InputStream in,File directory,String displayName,BooleanSupplier cancelled)throws Exception {
        File local=File.createTempFile("vad-transfer-",".cache",directory);
        boolean complete=false;
        try{
            MessageDigest digest=MessageDigest.getInstance("SHA-256");
            byte[] chunk=new byte[32768];long size=0;int n;
            try(FileOutputStream out=new FileOutputStream(local)){
                while(true){
                    stopIfCancelled(cancelled);
                    n=in.read(chunk);if(n==-1)break;
                    size+=n;if(size>SyncPush.MAX_SIDELOAD)throw new IOException("File exceeds the 128 MiB transfer limit");
                    out.write(chunk,0,n);digest.update(chunk,0,n);
                }
                if(size==0)throw new IOException("The selected file is empty");
                out.getFD().sync();
            }
            Upload upload=new Upload(local,destination(displayName,UUID.randomUUID().toString().replace("-","")),hex(digest.digest()),size);
            complete=true;return upload;
        }finally{if(!complete)local.delete();}
    }
    static void send(Upload upload,Remote remote,Check check,BooleanSupplier cancelled)throws Exception {
        if(!SyncPush.sharedPath(upload.destination,false)||!SyncPush.sharedPath(upload.partial(),true))throw new IOException("Invalid TV destination");
        stopIfCancelled(cancelled);
        if(upload.local.length()!=upload.size||!upload.sha256.equals(hash(upload.local,cancelled)))throw new IOException("Reviewed phone file changed; choose it again");
        check.run();
        remote.command("test ! -L /sdcard/Download && test ! -L /sdcard/Download/VAD && mkdir -p /sdcard/Download/VAD");
        remote.command("test ! -e "+upload.destination+" && test ! -L "+upload.destination
                +" && test ! -e "+upload.partial()+" && test ! -L "+upload.partial());
        boolean attempted=false;
        try{
            stopIfCancelled(cancelled);attempted=true;
            try(InputStream in=new FileInputStream(upload.local)){remote.push(in,upload.partial());}
            verifyHash(remote.command("sha256sum "+upload.partial()),upload.sha256);
            stopIfCancelled(cancelled);check.run();
            // -n refuses to replace any file that appeared after the initial existence check.
            remote.command("mv -n "+upload.partial()+" "+upload.destination);
            remote.command("test ! -e "+upload.partial());
            verifyHash(remote.command("sha256sum "+upload.destination),upload.sha256);
        }finally{
            if(attempted){try{remote.command("rm -f "+upload.partial());}catch(Exception ignored){/* The recorded path stays available in VAD's last-transfer details. */}}
        }
    }
    private static void verifyHash(String reply,String expected)throws IOException {
        if(!expected.equalsIgnoreCase(reply.trim().split("\\s+")[0]))throw new IOException("TV file checksum did not match; transfer was not verified");
    }
    private static String hash(File file,BooleanSupplier cancelled)throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] bytes=new byte[32768];int n;
        try(InputStream in=new FileInputStream(file)){
            while((n=in.read(bytes))!=-1){stopIfCancelled(cancelled);digest.update(bytes,0,n);}
        }
        return hex(digest.digest());
    }
    private static void stopIfCancelled(BooleanSupplier cancelled){if(cancelled.getAsBoolean())throw new CancellationException();}
    private static String hex(byte[] bytes){
        StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
    }
}
