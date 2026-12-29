package org.vox.vad;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

class TvWorkflowTest {
    static final String BUILD="eSTREAM4K/SEI400TV/SEI400TV:12/SC/1272:user/release-keys";
    static final String PACKAGE="com.google.android.feedback";
    static final String OTHER_BUILD="vendor/model/device:13/BUILD/42:user/release-keys";
    static final String OTHER_PACKAGE="com.vendor.optionalapp";
    static void check(boolean value){if(!value)throw new AssertionError();}
    interface Work { void run()throws Exception; }
    static void fails(Work work)throws Exception{try{work.run();throw new AssertionError("Expected rejection");}catch(IOException|IllegalArgumentException expected){}}
    static class Fixture implements TvWorkflow.Remote,TvWorkflow.Store {
        Properties saved=new Properties();
        boolean suspended,failSave,failAppop,installed,ignoreDisable,ignoreRestore,failDisable,failRestore,unknownState;
        String mode="default",id="1234567890abcdef",build=BUILD,expectedBuild=BUILD,pkg=PACKAGE;
        int enabled;
        int mutations;
        TvWorkflow engine()throws Exception{return new TvWorkflow(this,this,expectedBuild);}
        public Properties read(){Properties copy=new Properties();copy.putAll(saved);return copy;}
        public void write(Properties state)throws IOException {
            if(failSave)throw new IOException("Storage unavailable");
            saved=new Properties();saved.putAll(state);
        }
        public String command(String cmd)throws Exception {
            if(cmd.equals("am get-current-user"))return "0";
            if(cmd.equals("getprop ro.build.fingerprint"))return build;
            if(cmd.equals("settings --user 0 get secure android_id"))return id;
            if(cmd.startsWith("pm list packages"))return installed?"package:"+TvPlan.LAUNCHER:"";
            if(cmd.equals("dumpsys package "+pkg))return "User 0: installed=true suspended="+suspended+" stopped=false"+(unknownState?"":" enabled="+enabled)+"\nUser 10: suspended=true enabled=3";
            if(cmd.equals("pm disable-user --user 0 "+pkg)){
                check(saved.getProperty(pkg+".disablePending").equals("true"));
                check(saved.getProperty("operation").equals("disable"));
                if(failDisable)throw new IOException("Simulated disable denial");
                if(!ignoreDisable)enabled=3;mutations++;return "";
            }
            if(cmd.equals("pm enable --user 0 "+pkg)||cmd.equals("pm default-state --user 0 "+pkg)){
                check(saved.getProperty(pkg+".disablePending").equals("true"));
                if(failRestore)throw new IOException("Simulated restore denial");
                if(!ignoreRestore)enabled=cmd.startsWith("pm enable ")?1:0;mutations++;return "";
            }
            if(cmd.equals("cmd appops get --user 0 "+PACKAGE+" RUN_ANY_IN_BACKGROUND"))return mode.equals("default")?"No operations.\nDefault mode: allow":"RUN_ANY_IN_BACKGROUND: "+mode+"; time=+1s";
            if(cmd.equals("pm suspend --user 0 "+PACKAGE)){
                check(saved.getProperty(PACKAGE+".suspendPending").equals("true"));
                check(TvPlan.mode(saved.getProperty(PACKAGE+".mode")));suspended=true;mutations++;return "";
            }
            if(cmd.startsWith("cmd appops set --user 0 "+PACKAGE+" RUN_ANY_IN_BACKGROUND ")){
                check(saved.getProperty(PACKAGE+".appopPending").equals("true"));
                if(failAppop)throw new IOException("Simulated denial");
                mode=cmd.substring(cmd.lastIndexOf(' ')+1);mutations++;return "";
            }
            if(cmd.equals("pm unsuspend --user 0 "+PACKAGE)){suspended=false;mutations++;return "";}
            if(cmd.equals("am force-stop --user 0 "+PACKAGE)){mutations++;return "";}
            throw new AssertionError("Unexpected command: "+cmd);
        }
    }
    public static void main(String[] args)throws Exception {
        Fixture success=new Fixture();success.mode="deny";
        success.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{throw new AssertionError();});
        check(success.suspended&&success.mode.equals("ignore")&&success.mutations==3);
        check(success.saved.getProperty(PACKAGE+".mode").equals("deny"));
        success.engine().restore(p->{},()->{throw new AssertionError();});
        check(!success.suspended&&success.mode.equals("deny"));
        check(success.saved.getProperty(PACKAGE+".restored").equals("true"));
        Fixture defaultMode=new Fixture();
        defaultMode.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{});
        defaultMode.engine().restore(p->{},()->{});check(defaultMode.mode.equals("default"));
        Fixture legacy=new Fixture();legacy.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{});
        legacy.saved.remove("operation");legacy.engine().restore(p->{},()->{});check(!legacy.suspended);
        Fixture diskFailure=new Fixture();diskFailure.failSave=true;
        fails(()->diskFailure.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{}));
        check(diskFailure.mutations==0);
        Fixture midFailure=new Fixture();midFailure.failAppop=true;
        fails(()->midFailure.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{}));
        check(midFailure.suspended&&midFailure.saved.getProperty(PACKAGE+".restored").equals("false"));
        midFailure.failAppop=false;midFailure.engine().restore(p->{},()->{});
        check(!midFailure.suspended&&midFailure.mode.equals("default"));
        Fixture prior=new Fixture();prior.suspended=true;
        prior.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{});
        prior.engine().restore(p->{},()->{});check(prior.suspended&&prior.mutations==0);
        Fixture wrongTv=new Fixture();wrongTv.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{});
        wrongTv.id="fedcba0987654321";int before=wrongTv.mutations;
        fails(()->wrongTv.engine().restore(p->{},()->{}));check(wrongTv.mutations==before);
        Fixture invalid=new Fixture();fails(()->invalid.engine().apply(Collections.singletonList("com.android.systemui"),false,p->{},()->{}));check(invalid.saved.isEmpty());
        fails(()->invalid.engine().apply(Collections.singletonList(PACKAGE),false,p->{throw new IOException("Protected");},()->{}));check(invalid.saved.isEmpty());
        Fixture freshGuard=new Fixture();int[] checks={0};
        fails(()->freshGuard.engine().apply(Collections.singletonList(PACKAGE),false,p->{if(++checks[0]==2)throw new IOException("Protection changed");},()->{}));
        check(freshGuard.mutations==0);
        Fixture launcher=new Fixture();
        launcher.engine().apply(Collections.emptyList(),true,p->{},()->{check(launcher.saved.getProperty("launcher.pending").equals("true"));launcher.installed=true;});
        check(launcher.installed);boolean[] stopped={false};
        launcher.engine().restore(p->{},()->stopped[0]=true);check(stopped[0]&&launcher.installed);
        Fixture existing=new Fixture();existing.installed=true;
        fails(()->existing.engine().apply(Collections.emptyList(),true,p->{},()->{throw new AssertionError();}));check(existing.saved.isEmpty());
        Fixture active=new Fixture();active.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{});
        before=active.mutations;fails(()->active.engine().apply(Collections.singletonList(PACKAGE),false,p->{},()->{}));check(active.mutations==before);
        Fixture changedBuild=new Fixture();changedBuild.build="different";fails(changedBuild::engine);
        check(TvPlan.suspended("User 0: installed=true suspended=true\nUser 1: suspended=false"));
        fails(()->TvPlan.suspended("User 10: suspended=true"));
        check(TvPlan.appopMode("No operations.\nDefault mode: allow").equals("default"));
        fails(()->TvPlan.appopMode("permission denied"));
        String other="com.other.reader/.Service";
        check(TvPlan.withoutHelper(other+":"+TvPlan.HELPER).equals(other));
        check(TvPlan.helperEnabled(TvPlan.HELPER));check(!TvPlan.helperEnabled("null"));
        check(!TvPlan.helperEnabled(other));
        fails(()->TvPlan.withoutHelper("bad;command"));
        check(!TvPlan.eligible("com.android.systemui",Collections.singleton("com.android.systemui"),Collections.singleton("com.android.systemui"),Collections.emptySet()));
        testOtherDevices();
        testRatingLists();
        testPush();
        System.out.println("All TV workflow, recovery and upload checks passed");
    }
    static Fixture other(){Fixture f=new Fixture();f.build=OTHER_BUILD;f.expectedBuild=OTHER_BUILD;f.pkg=OTHER_PACKAGE;return f;}
    static void testRatingLists()throws Exception {
        Set<String> packages=Collections.singleton(OTHER_PACKAGE),none=Collections.emptySet();
        for(String list:TvPlan.UAD_RATINGS){
            for(String rating:TvPlan.UAD_RATINGS){
                check(TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,none,none,rating,list)==rating.equals(list));
                check(TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,none,none,rating,TvPlan.ALL_RATINGS));
            }
            Fixture f=other();
            f.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{
                if(!TvPlan.eligible(f.build,p,packages,packages,none,none,list,list))throw new IOException("List mismatch");
            },()->{});
            check(f.enabled==3);f.engine().restore(p->{},()->{});check(f.enabled==0);
        }
        for(String rating:Arrays.asList("Unknown","",null,"recommended","Other")){
            check(!TvPlan.ratingMatches(TvPlan.ALL_RATINGS,rating));
            check(!TvPlan.ratingMatches(rating,rating));
        }
        check(!TvPlan.ratingMatches("Unknown list","Advanced"));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,none,none,"Advanced",TvPlan.TIVO_PROFILE));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,none,packages,"Unsafe",TvPlan.ALL_RATINGS));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,packages,none,"Unsafe","Unsafe"));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,none,none,none,"Expert",TvPlan.ALL_RATINGS));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,none,packages,none,none,"Expert","Expert"));
        Set<String> protectedApp=Collections.singleton("com.android.systemui");
        check(!TvPlan.eligible(OTHER_BUILD,"com.android.systemui",protectedApp,protectedApp,none,none,"Unsafe",TvPlan.ALL_RATINGS));
        check(!TvPlan.eligible(BUILD,OTHER_PACKAGE,packages,packages,none,none,"Advanced",TvPlan.ALL_RATINGS));
        Set<String> reviewed=Collections.singleton(PACKAGE);
        check(TvPlan.eligible(BUILD,PACKAGE,reviewed,reviewed,none,none,"Advanced","Advanced"));
        check(!TvPlan.eligible(BUILD,PACKAGE,reviewed,reviewed,none,none,"Advanced","Recommended"));
        check(TvPlan.eligible(BUILD,PACKAGE,reviewed,reviewed,none,none,"Unknown",TvPlan.TIVO_PROFILE));
        Fixture changed=other();int[] calls={0};
        fails(()->changed.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{
            String rating=++calls[0]==1?"Advanced":"Unsafe";
            if(!TvPlan.eligible(changed.build,p,packages,packages,none,none,rating,"Advanced"))throw new IOException("Rating changed");
        },()->{}));check(changed.mutations==0);
        check(!Rules.canDisable(OTHER_PACKAGE,true,true,"Unsafe",none));
        System.out.println("UAD rating-list selection, apply, recovery and protection checks passed");
    }
    static void testOtherDevices()throws Exception {
        Set<String> packages=Collections.singleton(OTHER_PACKAGE);
        check(!TvPlan.tivo(OTHER_BUILD));check(TvPlan.tivo(BUILD));
        check(TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,Collections.emptySet(),Collections.emptySet(),"Recommended"));
        for(String rating:Arrays.asList("Advanced","Expert","Unsafe","Unknown","Unlisted"))
            check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,Collections.emptySet(),Collections.emptySet(),rating));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,packages,Collections.emptySet(),"Recommended"));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,packages,Collections.emptySet(),packages,"Recommended"));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,packages,Collections.emptySet(),Collections.emptySet(),Collections.emptySet(),"Recommended"));
        check(!TvPlan.eligible(OTHER_BUILD,OTHER_PACKAGE,Collections.emptySet(),packages,Collections.emptySet(),Collections.emptySet(),"Recommended"));
        check(!TvPlan.eligible(BUILD,OTHER_PACKAGE,packages,packages,Collections.emptySet(),Collections.emptySet(),"Recommended"));
        for(int state:new int[]{0,1}){
            Fixture f=other();f.enabled=state;
            f.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{throw new AssertionError();});
            check(f.enabled==3&&f.mutations==1&&!f.suspended&&f.mode.equals("default"));
            check(f.saved.getProperty(OTHER_PACKAGE+".enabled").equals(Integer.toString(state)));
            fails(()->f.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{}));
            // Recovery does not require the downloaded catalog or an enabled package.
            f.engine().restore(p->{},()->{throw new AssertionError();});check(f.enabled==state);
            check(f.saved.getProperty(OTHER_PACKAGE+".restored").equals("true"));
            int before=f.mutations;f.engine().restore(p->{},()->{});check(f.mutations==before);
        }
        Fixture disk=other();disk.failSave=true;
        fails(()->disk.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{}));check(disk.mutations==0);
        Fixture rejected=other();
        fails(()->rejected.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{throw new IOException("Protection changed");},()->{}));check(rejected.saved.isEmpty());
        Fixture protectedPackage=other();
        fails(()->protectedPackage.engine().apply(Collections.singletonList("com.android.systemui"),false,p->{},()->{}));check(protectedPackage.saved.isEmpty());
        fails(()->protectedPackage.engine().apply(Collections.singletonList("bad;command"),false,p->{},()->{}));
        for(int state:new int[]{2,3,4}){
            Fixture inactive=other();inactive.enabled=state;inactive.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{});
            inactive.engine().restore(p->{},()->{});check(inactive.enabled==state&&inactive.mutations==0);
        }
        Fixture unknown=other();unknown.unknownState=true;
        fails(()->unknown.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{}));check(unknown.mutations==0);
        Fixture ignored=other();ignored.ignoreDisable=true;
        fails(()->ignored.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{}));
        check(ignored.saved.getProperty(OTHER_PACKAGE+".restored").equals("false"));
        ignored.engine().restore(p->{},()->{});check(ignored.enabled==0);
        Fixture denied=other();denied.failDisable=true;
        fails(()->denied.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{}));
        check(denied.saved.getProperty(OTHER_PACKAGE+".disablePending").equals("true"));
        denied.failDisable=false;denied.engine().restore(p->{},()->{});
        Fixture recovery=other();recovery.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{});
        recovery.failRestore=true;fails(()->recovery.engine().restore(p->{},()->{}));
        check(recovery.saved.getProperty(OTHER_PACKAGE+".restored").equals("false"));
        recovery.failRestore=false;recovery.ignoreRestore=true;fails(()->recovery.engine().restore(p->{},()->{}));
        recovery.ignoreRestore=false;recovery.engine().restore(p->{},()->{});check(recovery.enabled==0);
        Fixture identity=other();identity.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{});
        int before=identity.mutations;identity.id="fedcba0987654321";fails(()->identity.engine().restore(p->{},()->{}));check(identity.mutations==before);
        Fixture launcher=other();fails(()->launcher.engine().apply(Collections.emptyList(),true,p->{},()->{throw new AssertionError();}));check(launcher.saved.isEmpty());
        Fixture invalid=other();invalid.engine().apply(Collections.singletonList(OTHER_PACKAGE),false,p->{},()->{});
        before=invalid.mutations;invalid.saved.setProperty(OTHER_PACKAGE+".enabled","3");fails(()->invalid.engine().restore(p->{},()->{}));check(invalid.mutations==before);
        invalid.saved.setProperty(OTHER_PACKAGE+".enabled","0");invalid.saved.setProperty("operation","unknown");fails(()->invalid.engine().restore(p->{},()->{}));
        check(TvPlan.enabledState("User 10: enabled=3\n  User 0: installed=true enabled=1 stopped=false")==1);
        fails(()->TvPlan.enabledState("User 10: enabled=1"));
        fails(()->TvPlan.enabledState("User 0: enabled=30"));
        System.out.println("Other-device selection, disable and recovery checks passed");
    }
    static void testPush()throws Exception {
        byte[] apk=new byte[100000];new Random(12).nextBytes(apk);
        ByteArrayOutputStream sent=new ByteArrayOutputStream();
        byte[] okay=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put("OKAY".getBytes(StandardCharsets.US_ASCII)).putInt(0).array();
        String path="/data/local/tmp/vad-clean-0123456789abcdef0123456789abcdef.apk";
        SyncPush.send(new ByteArrayInputStream(apk),new ByteArrayInputStream(okay),sent,path);
        ByteBuffer frames=ByteBuffer.wrap(sent.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        ByteArrayOutputStream received=new ByteArrayOutputStream();
        while(frames.hasRemaining()){
            byte[] tag=new byte[4];frames.get(tag);int length=frames.getInt();String name=new String(tag,StandardCharsets.US_ASCII);
            if(name.equals("DONE"))break;
            byte[] body=new byte[length];frames.get(body);
            if(name.equals("DATA"))received.write(body);
            else check(name.equals("SEND")&&new String(body,StandardCharsets.US_ASCII).equals(path+",33188"));
        }
        check(Arrays.equals(apk,received.toByteArray()));
        fails(()->SyncPush.send(new ByteArrayInputStream(apk),new ByteArrayInputStream(okay),new ByteArrayOutputStream(),"/data/local/tmp/other.apk"));
        fails(()->SyncPush.send(new ByteArrayInputStream(apk),new ByteArrayInputStream(new byte[8]),new ByteArrayOutputStream(),path));
    }
}
