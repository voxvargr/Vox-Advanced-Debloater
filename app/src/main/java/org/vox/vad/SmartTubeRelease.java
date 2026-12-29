package org.vox.vad;

import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.regex.*;

/** Only the official, published stable release and its signed APK are eligible. */
final class SmartTubeRelease {
    static final String REPO="https://github.com/yuliskov/SmartTube";
    static final String PACKAGE="org.smarttube.stable";
    static final int MAX_APK=SyncPush.MAX_SIDELOAD;
    final String tag,version,abi,url,sha256;
    final long size;
    private SmartTubeRelease(String tag,String version,String abi,String url,String sha256,long size){
        this.tag=tag;this.version=version;this.abi=abi;this.url=url;this.sha256=sha256;this.size=size;
    }
    static String selectAbi(String supported)throws IOException {
        for(String abi:supported.split(",")){
            abi=abi.trim();
            if(abi.equals("arm64-v8a")||abi.equals("armeabi-v7a")||abi.equals("x86"))return abi;
        }
        throw new IOException("No supported SmartTube APK architecture for this TV");
    }
    static SmartTubeRelease parse(String json,String abi)throws Exception {
        if(!abi.equals(selectAbi(abi)))throw new IOException("Unsupported SmartTube architecture");
        JSONObject release=new JSONObject(json);
        if(release.getBoolean("draft")||release.getBoolean("prerelease"))throw new IOException("SmartTube release is not stable");
        String tag=release.getString("tag_name");
        if(!tag.matches("v?[0-9]+(?:\\.[0-9]+){1,3}s"))throw new IOException("Unsupported SmartTube stable release tag");
        String version=tag.replaceFirst("^v","").replaceFirst("s$","");
        String assetName="SmartTube_stable_"+version+"_"+abi+".apk";
        JSONArray assets=release.getJSONArray("assets");
        JSONObject apk=null;
        for(int i=0;i<assets.length();i++){
            JSONObject item=assets.getJSONObject(i);
            if(assetName.equals(item.optString("name"))){
                if(apk!=null)throw new IOException("Ambiguous SmartTube APK assets");
                apk=item;
            }
        }
        if(apk==null)throw new IOException("Latest SmartTube release has no stable APK for "+abi);
        String url=apk.getString("browser_download_url"),digest=apk.optString("digest","");
        long size=apk.getLong("size");
        if(!url.equals(REPO+"/releases/download/"+tag+"/"+assetName))throw new IOException("Unexpected SmartTube download source");
        if(!"uploaded".equals(apk.optString("state")))throw new IOException("SmartTube APK is not ready");
        if(size<=0||size>MAX_APK)throw new IOException("SmartTube APK size is unsupported");
        if(!digest.matches("sha256:[a-fA-F0-9]{64}"))throw new IOException("Latest SmartTube APK has no GitHub SHA-256; installation stopped");
        return new SmartTubeRelease(tag,version,abi,url,digest.substring(7).toLowerCase(Locale.ROOT),size);
    }
    void requireSame(SmartTubeRelease latest)throws IOException {
        if(!tag.equals(latest.tag)||!abi.equals(latest.abi)||!url.equals(latest.url)||!sha256.equals(latest.sha256)||size!=latest.size)
            throw new IOException("SmartTube release changed. Check latest version again and review before installing.");
    }
    void copyVerified(InputStream in,OutputStream out,BooleanSupplier cancelled)throws Exception {
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        byte[] chunk=new byte[32768];long total=0;int n;
        while(true){
            if(cancelled.getAsBoolean())throw new CancellationException();
            n=in.read(chunk);if(n==-1)break;
            total+=n;if(total>size)throw new IOException("SmartTube download exceeds the published size");
            digest.update(chunk,0,n);out.write(chunk,0,n);
        }
        if(total!=size||!sha256.equals(hex(digest.digest())))throw new IOException("SmartTube APK failed size / SHA-256 verification");
    }
    static String hex(byte[] bytes){
        StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();
    }
    static long installedVersion(String dump)throws IOException {
        Matcher m=Pattern.compile("(?m)^\\s*versionCode=([0-9]+)\\b").matcher(dump);
        if(!m.find())throw new IOException("Cannot verify installed SmartTube version");
        try{return Long.parseLong(m.group(1));}catch(NumberFormatException e){throw new IOException("Invalid installed SmartTube version",e);}
    }
}
