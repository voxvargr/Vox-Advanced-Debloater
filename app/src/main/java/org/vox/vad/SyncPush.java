package org.vox.vad;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** ADB sync SEND, limited to VAD-owned temporary APKs and shared-file staging paths. */
final class SyncPush {
    static final int MAX_SIDELOAD=128*1024*1024;
    static final String SHARED_ROOT="/sdcard/Download/VAD/";
    static boolean sharedPath(String path,boolean partial){
        return path!=null&&path.matches("/sdcard/Download/VAD/[A-Za-z0-9][A-Za-z0-9._-]{0,63}-[a-f0-9]{32}(?:\\.[A-Za-z0-9]{1,12})?"+(partial?"\\.part":""));
    }
    static void send(InputStream source,InputStream reply,OutputStream target,String path)throws IOException {
        int limit;
        if(path.matches("/data/local/tmp/vad-clean-[a-f0-9]{32}\\.apk"))limit=2*1024*1024;
        else if(path.matches("/data/local/tmp/vad-smarttube-[a-f0-9]{32}\\.apk"))limit=MAX_SIDELOAD;
        else if(sharedPath(path,true))limit=MAX_SIDELOAD;
        else throw new IOException("Invalid VAD upload path");
        byte[] name=(path+",33188").getBytes(StandardCharsets.US_ASCII);
        frame(target,"SEND",name.length);target.write(name);
        byte[] bytes=new byte[32768];int n,total=0;
        while((n=source.read(bytes))!=-1){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Upload cancelled");
            total+=n;if(total>limit)throw new IOException("Upload too large");
            frame(target,"DATA",n);target.write(bytes,0,n);
        }
        frame(target,"DONE",(int)(System.currentTimeMillis()/1000));target.flush();
        byte[] header=new byte[8];DataInputStream input=new DataInputStream(reply);input.readFully(header);
        String status=new String(header,0,4,StandardCharsets.US_ASCII);
        int length=ByteBuffer.wrap(header,4,4).order(ByteOrder.LITTLE_ENDIAN).getInt();
        if(status.equals("OKAY")&&length==0)return;
        throw new IOException("Target refused file upload");
    }
    private static void frame(OutputStream out,String name,int length)throws IOException {
        out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                .put(name.getBytes(StandardCharsets.US_ASCII)).putInt(length).array());
    }
}
