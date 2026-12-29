package org.vox.vad;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

class AdbProbeTest {
    private static byte[] response(int command,int arg0,byte[] body){
        int sum=0;for(byte b:body)sum+=b&255;
        return ByteBuffer.allocate(24+body.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(command).putInt(arg0).putInt(0).putInt(body.length)
                .putInt(sum).putInt(command^0xffffffff).put(body).array();
    }
    private static void expect(byte[] reply,boolean expected)throws Exception {
        try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())){
            ExecutorService worker=Executors.newSingleThreadExecutor();
            Future<?> sent=worker.submit(()->{
                try(Socket peer=server.accept()){
                    peer.setSoTimeout(1500);
                    byte[] greeting=new byte[31];new DataInputStream(peer.getInputStream()).readFully(greeting);
                    if(!new String(greeting,24,7,StandardCharsets.US_ASCII).equals("host::\0"))throw new AssertionError("Bad greeting");
                    // Split writes ensure the reader handles fragmented headers and bodies.
                    for(byte b:reply)peer.getOutputStream().write(b);
                }catch(IOException e){throw new UncheckedIOException(e);}
            });
            try(Socket client=new Socket(server.getInetAddress(),server.getLocalPort())){
                client.setSoTimeout(1500);
                boolean actual;
                try{actual=AdbProbe.check(client);}catch(IOException e){actual=false;}
                if(actual!=expected)throw new AssertionError("Unexpected probe result");
                sent.get(3,TimeUnit.SECONDS);
            }finally{worker.shutdownNow();}
        }
    }
    public static void main(String[] args)throws Exception {
        expect(response(0x48545541,1,new byte[20]),true);
        expect(response(0x4e584e43,0x01000000,"device::ro.product.model=TV\0".getBytes(StandardCharsets.US_ASCII)),true);
        expect("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.US_ASCII),false);
        expect(response(0x48545541,2,new byte[20]),false);
        expect(response(0x48545541,1,new byte[19]),false);
        byte[] corrupt=response(0x48545541,1,new byte[20]);corrupt[20]^=1;expect(corrupt,false);
        corrupt=response(0x48545541,1,new byte[20]);corrupt[24]=1;expect(corrupt,false);
        expect(response(0x4e584e43,0x01000000,"unrelated service".getBytes(StandardCharsets.US_ASCII)),false);
        expect(new byte[3],false);
        corrupt=response(0x48545541,1,new byte[20]);ByteBuffer.wrap(corrupt).order(ByteOrder.LITTLE_ENDIAN).putInt(12,65536);expect(corrupt,false);
        if(args.length==2){
            try(Socket socket=new Socket()){
                socket.connect(new InetSocketAddress(args[0],Integer.parseInt(args[1])),1500);
                socket.setSoTimeout(1500);
                if(!AdbProbe.check(socket))throw new AssertionError("Target did not return a valid ADB greeting");
                System.out.println("Physical target ADB probe passed");
            }
        }
        System.out.println("All ADB probe checks passed");
    }
}
