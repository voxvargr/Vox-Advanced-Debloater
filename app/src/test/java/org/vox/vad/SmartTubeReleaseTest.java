package org.vox.vad;

import org.json.*;
import org.junit.Test;
import java.io.*;
import java.net.URL;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.CancellationException;
import static org.junit.Assert.*;

public class SmartTubeReleaseTest {
    private static final byte[] APK="fixture APK bytes".getBytes(StandardCharsets.UTF_8);
    private static JSONObject release()throws Exception {
        JSONObject asset=new JSONObject().put("name","SmartTube_stable_32.99_arm64-v8a.apk").put("state","uploaded").put("size",APK.length)
                .put("digest","sha256:"+SmartTubeRelease.hex(MessageDigest.getInstance("SHA-256").digest(APK)))
                .put("browser_download_url",SmartTubeRelease.REPO+"/releases/download/32.99s/SmartTube_stable_32.99_arm64-v8a.apk");
        return new JSONObject().put("draft",false).put("prerelease",false).put("tag_name","32.99s")
                .put("assets",new JSONArray().put(asset));
    }
    private static JSONObject asset(JSONObject release)throws Exception{return release.getJSONArray("assets").getJSONObject(0);}
    private static SmartTubeRelease parse(String json)throws Exception {return SmartTubeRelease.parse(json,"arm64-v8a");}
    private interface Work {void run()throws Exception;}
    private static void rejected(Work work)throws Exception {
        try{work.run();fail("Expected rejection");}catch(IOException|JSONException expected){}
    }
    @Test public void selectsOnlyOfficialApkAmongOtherAssets()throws Exception {
        JSONObject json=release();json.getJSONArray("assets").put(new JSONObject().put("name","source.zip"));
        SmartTubeRelease found=parse(json.toString());
        assertEquals("32.99s",found.tag);assertEquals(APK.length,found.size);
        assertEquals("32.99",found.version);assertEquals("arm64-v8a",found.abi);
    }
    @Test public void selectsApkForTargetArchitecture()throws Exception {
        assertEquals("arm64-v8a",SmartTubeRelease.selectAbi("arm64-v8a,armeabi-v7a"));
        assertEquals("armeabi-v7a",SmartTubeRelease.selectAbi("armeabi-v7a,armeabi"));
        assertEquals("x86",SmartTubeRelease.selectAbi("x86_64,x86"));
        rejected(()->SmartTubeRelease.selectAbi("x86_64"));
        rejected(()->SmartTubeRelease.selectAbi(""));
        JSONObject json=release();
        JSONObject x86=new JSONObject(asset(json).toString()).put("name","SmartTube_stable_32.99_x86.apk")
                .put("browser_download_url",SmartTubeRelease.REPO+"/releases/download/32.99s/SmartTube_stable_32.99_x86.apk");
        json.getJSONArray("assets").put(x86);
        assertEquals("x86",SmartTubeRelease.parse(json.toString(),"x86").abi);
        rejected(()->SmartTubeRelease.parse(json.toString(),"armeabi-v7a"));
        rejected(()->SmartTubeRelease.parse(json.toString(),"arm64-v8a;id"));
        rejected(()->parse(json.toString()).requireSame(SmartTubeRelease.parse(json.toString(),"x86")));
    }
    @Test public void rejectsBetaEvenIfMarkedStableByGithub()throws Exception {
        rejected(()->parse(release().put("tag_name","32.99").toString()));
        rejected(()->parse(release().put("tag_name","32.99b").toString()));
    }
    @Test public void rejectsUnpublishedOrPrereleaseVersions()throws Exception {
        rejected(()->parse(release().put("draft",true).toString()));
        rejected(()->parse(release().put("prerelease",true).toString()));
        JSONObject json=release();asset(json).put("state","new");
        rejected(()->parse(json.toString()));
    }
    @Test public void rejectsMissingDuplicateOrRenamedApks()throws Exception {
        rejected(()->parse(release().put("assets",new JSONArray()).toString()));
        JSONObject json=release();json.getJSONArray("assets").put(asset(json));
        rejected(()->parse(json.toString()));
        JSONObject renamed=release();asset(renamed).put("name","smarttube-debug.apk");
        rejected(()->parse(renamed.toString()));
    }
    @Test public void rejectsForeignRepositoriesAndTagInjection()throws Exception {
        JSONObject json=release();asset(json).put("browser_download_url","https://github.com/other/smarttube/releases/download/32.99s/SmartTube_stable_32.99_arm64-v8a.apk");
        rejected(()->parse(json.toString()));
        rejected(()->parse(release().put("tag_name","32.99s; rm -rf /").toString()));
    }
    @Test public void requiresPublishedDigestAndBoundedSize()throws Exception {
        for(String digest:new String[]{"","null","md5:abc","sha256:1234"}){
            JSONObject json=release();asset(json).put("digest",digest);rejected(()->parse(json.toString()));
        }
        for(long size:new long[]{0,-1,SmartTubeRelease.MAX_APK+1L}){
            JSONObject json=release();asset(json).put("size",size);rejected(()->parse(json.toString()));
        }
    }
    @Test public void releaseMustStillMatchAtInstallation()throws Exception {
        SmartTubeRelease reviewed=parse(release().toString());
        reviewed.requireSame(parse(release().toString()));
        JSONObject newer=release().put("tag_name","33.00s");
        asset(newer).put("name","SmartTube_stable_33.00_arm64-v8a.apk");
        asset(newer).put("browser_download_url",SmartTubeRelease.REPO+"/releases/download/33.00s/SmartTube_stable_33.00_arm64-v8a.apk");
        rejected(()->reviewed.requireSame(parse(newer.toString())));
        JSONObject replaced=release();asset(replaced).put("digest","sha256:"+"0".repeat(64));
        rejected(()->reviewed.requireSame(parse(replaced.toString())));
        JSONObject resized=release();asset(resized).put("size",APK.length+1);
        rejected(()->reviewed.requireSame(parse(resized.toString())));
    }
    @Test public void verifiesActualDownloadAndRejectsCorruptionOrTruncation()throws Exception {
        SmartTubeRelease release=parse(release().toString());
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        release.copyVerified(new ByteArrayInputStream(APK),out,()->false);assertArrayEquals(APK,out.toByteArray());
        rejected(()->release.copyVerified(new ByteArrayInputStream(new byte[APK.length]),new ByteArrayOutputStream(),()->false));
        rejected(()->release.copyVerified(new ByteArrayInputStream(new byte[APK.length-1]),new ByteArrayOutputStream(),()->false));
        rejected(()->release.copyVerified(new ByteArrayInputStream(new byte[APK.length+1]),new ByteArrayOutputStream(),()->false));
    }
    @Test public void cancelledDownloadStopsBeforeWriting()throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try{parse(release().toString()).copyVerified(new ByteArrayInputStream(APK),out,()->true);fail();}
        catch(CancellationException expected){assertEquals(0,out.size());}
    }
    @Test public void redirectsStayOnHttpsGithubDownloadHosts()throws Exception {
        assertTrue(SmartTubeSource.allowed(new URL("https://release-assets.githubusercontent.com/asset?token=example")));
        for(String address:new String[]{"http://github.com/file","https://github.com.evil.test/file","https://evil.test/file","https://github.com:8443/file","https://user@github.com/file","https://github.com/file#fragment"})
            assertFalse(address,SmartTubeSource.allowed(new URL(address)));
    }
    @Test public void installedVersionMustBePresentAndParseable()throws Exception {
        assertEquals(45,SmartTubeRelease.installedVersion("Packages:\n  Package [org.smarttube.stable]:\n    versionCode=45 minSdk=25 targetSdk=34\n"));
        rejected(()->SmartTubeRelease.installedVersion("Unable to find package: org.smarttube.stable"));
        rejected(()->SmartTubeRelease.installedVersion("versionCode=invalid"));
    }
    @Test public void smarttubeUploadSupportsLargerApksAndPreservesLauncherLimit()throws Exception {
        byte[] apk=new byte[3*1024*1024];
        byte[] okay=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put("OKAY".getBytes(StandardCharsets.US_ASCII)).putInt(0).array();
        String token="0123456789abcdef0123456789abcdef";
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        SyncPush.send(new ByteArrayInputStream(apk),new ByteArrayInputStream(okay),out,"/data/local/tmp/vad-smarttube-"+token+".apk");
        assertTrue(out.size()>apk.length);
        rejected(()->SyncPush.send(new ByteArrayInputStream(apk),new ByteArrayInputStream(okay),new ByteArrayOutputStream(),"/data/local/tmp/vad-clean-"+token+".apk"));
        rejected(()->SyncPush.send(new ByteArrayInputStream(apk),new ByteArrayInputStream(okay),new ByteArrayOutputStream(),"/data/local/tmp/vad-smarttube-"+token+".apk;id"));
    }
}
