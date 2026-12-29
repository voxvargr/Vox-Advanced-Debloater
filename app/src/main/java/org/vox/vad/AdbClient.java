package org.vox.vad;

import android.content.Context;
import android.os.Build;
import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import javax.security.auth.x500.X500Principal;
import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.*;
import java.util.concurrent.*;
import android.util.AtomicFile;

final class AdbClient extends AbsAdbConnectionManager {
    private final PrivateKey key;
    private final Certificate cert;
    private final Context context;
    private String host;
    AdbClient(Context ctx) throws Exception {
        context=ctx.getApplicationContext();
        setApi(Build.VERSION.SDK_INT); setTimeout(20,TimeUnit.SECONDS);
        AtomicFile file=new AtomicFile(new File(ctx.getNoBackupFilesDir(),"adb-identity.bin"));
        if(file.getBaseFile().exists()) {
            try(DataInputStream in=new DataInputStream(file.openRead())) {
                int size=in.readInt(); if(size<1 || size>8192) throw new IOException("Invalid saved key");
                byte[] bytes=new byte[size]; in.readFully(bytes);
                key=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(bytes));
                cert=CertificateFactory.getInstance("X.509").generateCertificate(in);
            }
        } else {
            KeyPairGenerator g=KeyPairGenerator.getInstance("RSA"); g.initialize(2048); KeyPair kp=g.generateKeyPair(); key=kp.getPrivate();
            long now=System.currentTimeMillis(); X500Principal name=new X500Principal("CN=Vox Advanced Debloater");
            cert=new JcaX509CertificateConverter().getCertificate(new JcaX509v3CertificateBuilder(name,new BigInteger(120,new SecureRandom()).add(BigInteger.ONE),new Date(now-86400000L),new Date(now+315360000000L),name,kp.getPublic()).build(new JcaContentSignerBuilder("SHA256withRSA").build(key)));
            FileOutputStream raw=file.startWrite();
            try { DataOutputStream out=new DataOutputStream(raw); byte[] b=key.getEncoded(); out.writeInt(b.length); out.write(b); out.write(cert.getEncoded()); out.flush(); file.finishWrite(raw); }
            catch(Exception e){ file.failWrite(raw); throw e; }
        }
    }
    @Override protected PrivateKey getPrivateKey(){return key;}
    @Override protected Certificate getCertificate(){return cert;}
    @Override protected String getDeviceName(){return "VAD";}
    void pairLan(String ip,int port,String code) throws Exception { Lan.check(context,ip); if(!code.matches("[0-9]{6}"))throw new IllegalArgumentException("Enter the six-digit code"); if(!pair(ip,port,code))throw new IOException("Pairing rejected"); }
    void connectLan(String ip,int port) throws Exception { Lan.check(context,ip); disconnect(); host=null; if(!connect(ip,port))throw new IOException("Connection rejected or timed out"); host=ip; }
    void closeLan() throws IOException {host=null;disconnect();}
    void pushLauncher(InputStream input,String path)throws Exception {
        if(!path.matches("/data/local/tmp/vad-clean-[a-f0-9]{32}\\.apk"))throw new IOException("Invalid launcher path");
        pushApk(input,path);
    }
    void pushApk(InputStream input,String path)throws Exception {
        if(!path.matches("/data/local/tmp/vad-(?:clean|smarttube)-[a-f0-9]{32}\\.apk"))throw new IOException("Invalid APK upload path");
        pushFile(input,path);
    }
    void pushFile(InputStream input,String path)throws Exception {
        if(host==null||!isConnected())throw new IOException("Connect first");
        Lan.check(context,host);
        try(AdbStream stream=openStream("sync:")){
            SyncPush.send(input,stream.openInputStream(),stream.openOutputStream(),path);
        }
    }
    String command(String command,java.util.function.Consumer<String> record) throws Exception {
        if(host==null || !isConnected())throw new IOException("Connect to a device first"); Lan.check(context,host);
        String token="VAD_EXIT_"+UUID.randomUUID().toString().replace("-","");
        // Commands are generated internally, never sourced from downloaded data.
        try(AdbStream stream=openStream("shell:"+command+"; printf '\\n"+token+"%s\\n' $?")) {
            record.accept("Shell stream opened");
            String reply=ShellReply.read(bytes -> stream.read(bytes,0,bytes.length),token);
            record.accept("Shell status received");
            return reply;
        }
    }
}
