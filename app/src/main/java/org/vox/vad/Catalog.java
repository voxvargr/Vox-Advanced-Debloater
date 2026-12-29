package org.vox.vad;
import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

final class Catalog {
    static final String UAD="https://raw.githubusercontent.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation/main/resources/assets/uad_lists.json";
    static final String TV="https://raw.githubusercontent.com/Gathin23/cleanyourtv/main/README.md";
    static final int MAX=8*1024*1024;
    private final AtomicFile cache;
    JSONObject data=new JSONObject();
    Catalog(Context c){cache=new AtomicFile(new File(c.getFilesDir(),"uad.json"));}
    void load() throws Exception {if(cache.getBaseFile().exists()) data=parse(cache.readFully());}
    static byte[] download(String url,int limit) throws Exception {
        HttpsURLConnection c=(HttpsURLConnection)new URL(url).openConnection(); c.setInstanceFollowRedirects(false); c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestProperty("User-Agent","VAD/0.1");
        try{if(c.getResponseCode()!=200)throw new IOException("GitHub HTTP "+c.getResponseCode()); try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>limit)throw new IOException("Download too large");out.write(b,0,n);}return out.toByteArray();}}finally{c.disconnect();}
    }
    static JSONObject parse(byte[] b) throws Exception {
        if(b.length>MAX)throw new IOException("Catalog too large"); JSONObject o=new JSONObject(new String(b,StandardCharsets.UTF_8));
        if(o.length()<100)throw new IOException("Unexpected catalog schema or size"); Iterator<String> keys=o.keys(); while(keys.hasNext()){String k=keys.next();JSONObject entry=o.optJSONObject(k);if(entry==null || !entry.has("description") || !entry.has("removal"))throw new IOException("Invalid entry: "+k);}
        return o;
    }
    void update() throws Exception {byte[] b=download(UAD,MAX);JSONObject parsed=parse(b);FileOutputStream out=cache.startWrite();try{out.write(b);cache.finishWrite(out);}catch(Exception e){cache.failWrite(out);throw e;}data=parsed;}
    JSONObject entry(String p){JSONObject o=data.optJSONObject(p);return o==null?new JSONObject():o;}
    String rating(String p){String s=entry(p).optString("removal","Unknown");return Arrays.asList("Recommended","Advanced","Expert","Unsafe","Unlisted").contains(s)?s:"Unknown";}
    String describe(String p){JSONObject o=entry(p);return rating(p)+" • "+o.optString("list","Unknown")+"\n\n"+o.optString("description","No upstream description available.")+"\n\nDependencies: "+o.optString("dependencies","unknown")+"\nNeeded by: "+o.optString("neededBy","unknown")+"\n\nSource: UAD-NG (cached community data; not a guarantee of safety).";}
}
