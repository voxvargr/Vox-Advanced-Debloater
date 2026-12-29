package org.vox.vad;

import java.io.*;
import java.nio.charset.StandardCharsets;

final class ShellReply {
    private static final class Buffer extends ByteArrayOutputStream {
        boolean matches(int offset,byte[] marker){
            if(count-offset<marker.length)return false;
            for(int i=0;i<marker.length;i++)if(buf[offset+i]!=marker[i])return false;
            return true;
        }
    }
    interface Reader { int read(byte[] bytes) throws IOException; }

    // The final status line is part of our protocol. ADB stream closure can lag it.
    static String read(Reader reader,String token) throws IOException {
        Buffer data=new Buffer();
        byte[] marker=token.getBytes(StandardCharsets.US_ASCII);
        byte[] buf=new byte[8192];
        int lineStart=0;
        while(true){
            int n=reader.read(buf);
            if(n<=0)throw new IOException("Incomplete ADB reply");
            if(data.size()+n>4*1024*1024)throw new IOException("ADB output too large");
            int start=0;
            for(int i=0;i<n;i++){
                if(buf[i]!='\n')continue;
                data.write(buf,start,i-start+1);
                start=i+1;
                int length=data.size()-lineStart;
                if(length>=token.length()+2 && length<=token.length()+5 && data.matches(lineStart,marker)){
                    byte[] bytes=data.toByteArray();
                    String line=new String(bytes,lineStart,length,StandardCharsets.US_ASCII).trim();
                    if(line.startsWith(token)){
                        String exit=line.substring(token.length());
                        if(!exit.matches("[0-9]{1,3}"))throw new IOException("Malformed ADB status");
                        if(!exit.equals("0"))throw new IOException("Remote command returned "+exit);
                        return new String(bytes,0,lineStart,StandardCharsets.UTF_8).trim();
                    }
                }
                lineStart=data.size();
            }
            data.write(buf,start,n-start);
        }
    }
}
