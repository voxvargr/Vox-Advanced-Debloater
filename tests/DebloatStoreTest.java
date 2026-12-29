package org.vox.vad;

import java.io.*;
import java.util.*;

class DebloatStoreTest {
    static final String BUILD=TvWorkflowTest.BUILD,ID="1234567890abcdef";
    static void check(boolean value){if(!value)throw new AssertionError();}
    static class Files implements DebloatStore.Files {
        Map<String,byte[]> data=new HashMap<>();
        boolean failWrite;
        public byte[] read(String name)throws IOException {
            byte[] bytes=data.get(name);if(bytes==null)throw new FileNotFoundException(name);return bytes.clone();
        }
        public void write(String name,byte[] bytes)throws IOException {
            if(failWrite)throw new IOException("Disk full");data.put(name,bytes.clone());
        }
    }
    static Properties record(String build,String id)throws Exception {
        Properties p=new Properties();p.setProperty("identity",TvWorkflow.hash(build+"\n"+id));p.setProperty("fingerprint",build);
        p.setProperty("packages",TvWorkflowTest.PACKAGE);p.setProperty(TvWorkflowTest.PACKAGE+".mode","deny");return p;
    }
    static byte[] encode(Properties p)throws IOException {ByteArrayOutputStream out=new ByteArrayOutputStream();p.store(out,"");return out.toByteArray();}
    static TvWorkflow engine(Files files,TvWorkflowTest.Fixture target)throws Exception {
        DebloatStore store=new DebloatStore(files,target.build,target.id);
        return new TvWorkflow(target,new TvWorkflow.Store(){
            public Properties read()throws Exception{return store.read();}
            public void write(Properties state)throws Exception{store.write(state);target.saved=new Properties();target.saved.putAll(state);}
        },target.build);
    }
    public static void main(String[] args)throws Exception {
        Files files=new Files();DebloatStore original=new DebloatStore(files,BUILD,ID);
        check(original.read().isEmpty());
        Properties old=record(BUILD,ID);byte[] legacy=encode(old);files.data.put("tv-recovery.properties",legacy);
        check(original.read().equals(old));
        DebloatStore other=new DebloatStore(files,BUILD,"fedcba0987654321");check(other.read().isEmpty());
        DebloatStore newer=new DebloatStore(files,BUILD+"-new",ID);check(newer.read().isEmpty());
        Properties otherRecord=record(BUILD,"fedcba0987654321");other.write(otherRecord);
        check(original.read().equals(old));check(other.read().equals(otherRecord));check(files.data.size()==2);
        old.setProperty(TvWorkflowTest.PACKAGE+".restored","true");original.write(old);
        check(original.read().equals(old));check(Arrays.equals(legacy,files.data.get("tv-recovery.properties")));
        check(other.read().equals(otherRecord));
        // A migrated receipt wins over the retained legacy file, including after restoration.
        check(original.read().getProperty(TvWorkflowTest.PACKAGE+".restored").equals("true"));
        TvWorkflowTest.fails(()->other.write(old));check(other.read().equals(otherRecord));
        Properties huge=new Properties();huge.putAll(old);huge.setProperty("padding",String.join("",Collections.nCopies(65536,"x")));
        TvWorkflowTest.fails(()->original.write(huge));check(original.read().equals(old));
        files.failWrite=true;Properties next=new Properties();next.putAll(old);next.setProperty("extra","test");
        TvWorkflowTest.fails(()->original.write(next));check(original.read().equals(old));files.failWrite=false;
        String key="debloat-recovery-"+old.getProperty("identity")+".properties";
        files.data.put(key,encode(otherRecord));TvWorkflowTest.fails(original::read);
        files.data.put(key,new byte[65537]);TvWorkflowTest.fails(original::read);
        TvWorkflowTest.fails(()->new DebloatStore(files,"",ID));TvWorkflowTest.fails(()->new DebloatStore(files,BUILD,"null"));
        Files shared=new Files();TvWorkflowTest.Fixture first=TvWorkflowTest.other(),second=TvWorkflowTest.other();second.id="fedcba0987654321";
        engine(shared,first).apply(Collections.singletonList(first.pkg),false,p->{},()->{});
        engine(shared,second).apply(Collections.singletonList(second.pkg),false,p->{},()->{});
        check(first.enabled==3&&second.enabled==3&&shared.data.size()==2);
        engine(shared,first).restore(p->{},()->{});check(first.enabled==0&&second.enabled==3);
        engine(shared,second).restore(p->{},()->{});check(second.enabled==0);
        Files migration=new Files();TvWorkflowTest.Fixture tivo=new TvWorkflowTest.Fixture();tivo.mode="deny";
        tivo.engine().apply(Collections.singletonList(tivo.pkg),false,p->{},()->{});tivo.saved.remove("operation");
        byte[] oldReceipt=encode(tivo.saved);migration.data.put("tv-recovery.properties",oldReceipt);
        engine(migration,tivo).restore(p->{},()->{});check(!tivo.suspended&&tivo.mode.equals("deny"));
        check(migration.data.size()==2&&Arrays.equals(oldReceipt,migration.data.get("tv-recovery.properties")));
        int before=tivo.mutations;engine(migration,tivo).restore(p->{},()->{});check(tivo.mutations==before);
        Files shortRecords=new Files();
        for(boolean useTivo:new boolean[]{false,true}){
            TvWorkflowTest.Fixture shortId=useTivo?new TvWorkflowTest.Fixture():TvWorkflowTest.other();shortId.id="123456789abcdef";
            engine(shortRecords,shortId).apply(Collections.singletonList(shortId.pkg),false,p->{},()->{});
            check(useTivo?shortId.suspended:shortId.enabled==3);
            engine(shortRecords,shortId).restore(p->{},()->{});
            check(useTivo?!shortId.suspended:shortId.enabled==0);
        }
        Files shortShared=new Files();TvWorkflowTest.Fixture shortFirst=TvWorkflowTest.other(),shortSecond=TvWorkflowTest.other();
        shortFirst.id="1234";shortSecond.id="1235";
        engine(shortShared,shortFirst).apply(Collections.singletonList(shortFirst.pkg),false,p->{},()->{});
        engine(shortShared,shortSecond).apply(Collections.singletonList(shortSecond.pkg),false,p->{},()->{});
        engine(shortShared,shortFirst).restore(p->{},()->{});check(shortFirst.enabled==0&&shortSecond.enabled==3);
        engine(shortShared,shortSecond).restore(p->{},()->{});check(shortSecond.enabled==0);
        for(String invalid:new String[]{"null","","1234567890abcdef0","not-an-id"}){
            TvWorkflowTest.Fixture rejected=TvWorkflowTest.other();rejected.id=invalid;
            TvWorkflowTest.fails(()->engine(new Files(),rejected).apply(Collections.singletonList(rejected.pkg),false,p->{},()->{}));
            check(rejected.mutations==0);
        }
        System.out.println("Per-device recovery, legacy migration and failed-write checks passed");
    }
}
