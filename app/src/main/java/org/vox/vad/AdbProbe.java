package org.vox.vad;

import java.io.*;
import java.net.Socket;
import java.nio.*;
import java.nio.charset.StandardCharsets;

/** A greeting only: no key, pairing, shell commands or changes to the target. */
final class AdbProbe {
    private static final int CNXN=0x4e584e43, AUTH=0x48545541;
    static boolean check(Socket socket)throws IOException {
        byte[] hello="host::\0".getBytes(StandardCharsets.US_ASCII);
        ByteBuffer packet=ByteBuffer.allocate(24+hello.length).order(ByteOrder.LITTLE_ENDIAN);
        packet.putInt(CNXN).putInt(0x01000000).putInt(4096).putInt(hello.length)
                .putInt(sum(hello)).putInt(CNXN^0xffffffff).put(hello);
        socket.getOutputStream().write(packet.array());
        socket.getOutputStream().flush();
        DataInputStream input=new DataInputStream(socket.getInputStream());
        byte[] header=new byte[24];input.readFully(header);
        ByteBuffer reply=ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        int command=reply.getInt(),arg0=reply.getInt(),arg1=reply.getInt(),length=reply.getInt(),checksum=reply.getInt(),magic=reply.getInt();
        if(magic!=(command^0xffffffff)||length<1||length>4096)return false;
        if(command!=CNXN && !(command==AUTH&&arg0==1&&arg1==0&&length==20))return false;
        byte[] body=new byte[length];input.readFully(body);
        return checksum==sum(body) && (command==AUTH || new String(body,StandardCharsets.US_ASCII).startsWith("device::"));
    }
    private static int sum(byte[] bytes){int total=0;for(byte b:bytes)total+=b&255;return total;}
}
