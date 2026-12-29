package org.vox.vad;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.net.ssl.HttpsURLConnection;

final class SmartTubeSource {
    static final String LATEST="https://api.github.com/repos/yuliskov/SmartTube/releases/latest";
    private final BooleanSupplier cancelled;
    SmartTubeSource(BooleanSupplier cancelled){this.cancelled=cancelled;}
    SmartTubeRelease latest(String abi)throws Exception {
        HttpsURLConnection connection=open(LATEST);
        try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] chunk=new byte[8192];int n;long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
            while((n=in.read(chunk))!=-1){
                check(end);
                if(out.size()+n>1024*1024)throw new IOException("SmartTube release metadata too large");
                out.write(chunk,0,n);
            }
            return SmartTubeRelease.parse(new String(out.toByteArray(),StandardCharsets.UTF_8),abi);
        }finally{connection.disconnect();}
    }
    void download(SmartTubeRelease release,File file)throws Exception {
        HttpsURLConnection connection=open(release.url);
        long end=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);
        try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(file)){
            release.copyVerified(in,out,()->{check(end);return false;});
            out.getFD().sync();
        }finally{connection.disconnect();}
    }
    private void check(long end){
        if(cancelled.getAsBoolean())throw new CancellationException();
        if(System.nanoTime()>end)throw new IllegalStateException("SmartTube download timed out; retry");
    }
    static boolean allowed(URL url){
        String host=url.getHost();
        return url.getProtocol().equals("https")&&(url.getPort()==-1||url.getPort()==443)
                &&url.getUserInfo()==null&&url.getRef()==null
                &&(host.equals("api.github.com")||host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com"));
    }
    private HttpsURLConnection open(String address)throws IOException {
        URL url=new URL(address);
        for(int redirects=0;redirects<5;redirects++){
            if(cancelled.getAsBoolean())throw new CancellationException();
            if(!allowed(url))throw new IOException("Unexpected SmartTube download redirect");
            HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(15000);connection.setReadTimeout(20000);
            connection.setRequestProperty("Cache-Control","no-cache");
            connection.setRequestProperty("User-Agent","VoxAdvancedDebloater");
            connection.setRequestProperty("Accept",url.getHost().equals("api.github.com")?"application/vnd.github+json":"application/octet-stream");
            try{
                int code=connection.getResponseCode();
                if(code==200)return connection;
                if(code==301||code==302||code==303||code==307||code==308){
                    String next=connection.getHeaderField("Location");
                    if(next==null)throw new IOException("Missing GitHub redirect");
                    url=new URL(url,next);
                }else throw new IOException("GitHub HTTP "+code+". Cannot check / download the newest SmartTube; retry later.");
            }catch(IOException|RuntimeException e){connection.disconnect();throw e;}
            connection.disconnect();
        }
        throw new IOException("Too many GitHub redirects");
    }
}
