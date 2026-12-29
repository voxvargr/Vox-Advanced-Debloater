package org.vox.vad;

import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CancellationException;
import static org.junit.Assert.*;

public class TvFileTransferTest {
    @Rule public TemporaryFolder folder=new TemporaryFolder();
    private static final String TOKEN="0123456789abcdef0123456789abcdef";
    private static final byte[] BYTES="https://www.youtube.com/@example\n".getBytes(StandardCharsets.UTF_8);
    private interface Work {void run()throws Exception;}
    private static void rejected(Work work)throws Exception {
        try{work.run();fail("Expected transfer to stop");}catch(IOException|CancellationException expected){}
    }
    private TvFileTransfer.Upload stage()throws Exception {
        return TvFileTransfer.stage(new ByteArrayInputStream(BYTES),folder.getRoot(),"channel-list.txt",()->false);
    }
    private static final class Remote implements TvFileTransfer.Remote {
        final TvFileTransfer.Upload upload;
        final List<String> commands=new ArrayList<>();
        byte[] received;
        boolean pushed,moved,cleaned,collision,refuseMove,corruptPartial,corruptFinal,denyDirectory;
        Remote(TvFileTransfer.Upload upload){this.upload=upload;}
        public String command(String command)throws Exception {
            commands.add(command);
            if(command.startsWith("test ! -L /sdcard/Download")){
                if(denyDirectory)throw new IOException("Storage unavailable");return "";
            }
            if(command.startsWith("test ! -e "+upload.destination+" &&")){
                if(collision)throw new IOException("File already exists");return "";
            }
            if(command.equals("sha256sum "+upload.partial()))return (corruptPartial?"bad":upload.sha256)+"  "+upload.partial();
            if(command.equals("sha256sum "+upload.destination))return (corruptFinal?"bad":upload.sha256)+"  "+upload.destination;
            if(command.equals("mv -n "+upload.partial()+" "+upload.destination)){assertTrue(pushed);if(!refuseMove)moved=true;return "";}
            if(command.equals("test ! -e "+upload.partial())){if(!moved)throw new IOException("Not moved; existing file preserved");return "";}
            if(command.equals("rm -f "+upload.partial())){cleaned=true;return "";}
            throw new AssertionError("Unexpected command: "+command);
        }
        public void push(InputStream input,String path)throws Exception {
            assertEquals(upload.partial(),path);received=input.readAllBytes();pushed=true;
        }
    }
    @Test public void copiesExactBytesAndPreservesTextExtension()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);int[] checks={0};
        assertEquals(BYTES.length,upload.size);assertTrue(upload.destination.endsWith(".txt"));
        TvFileTransfer.send(upload,remote,()->checks[0]++,()->false);
        assertArrayEquals(BYTES,remote.received);assertEquals(2,checks[0]);assertTrue(remote.moved&&remote.cleaned);
        assertTrue(remote.commands.stream().noneMatch(c->c.equals("rm -f "+upload.destination)));
    }
    @Test public void generatedPathsCannotEscapeDownloadsOrInjectShell()throws Exception {
        for(String name:new String[]{"../../list.txt","C:\\files\\list.txt","'; touch hacked; #.txt","\n\r","...","","☃.txt","a".repeat(500)+".json"}){
            String path=TvFileTransfer.destination(name,TOKEN);
            assertTrue(name,SyncPush.sharedPath(path,false));assertTrue(SyncPush.sharedPath(path+".part",true));
            assertFalse(path.contains("/../"));assertTrue(path.length()<160);
        }
        for(String path:new String[]{"/data/local/tmp/arbitrary.txt",SyncPush.SHARED_ROOT+"../escape-"+TOKEN+".txt",SyncPush.SHARED_ROOT+"file-"+TOKEN+".txt;id",SyncPush.SHARED_ROOT+"file-"+TOKEN+".txt/child"})
            assertFalse(SyncPush.sharedPath(path,false));
    }
    @Test public void rejectsEmptyOversizeAndCancelledFilesWithoutCacheLeaks()throws Exception {
        rejected(()->TvFileTransfer.stage(new ByteArrayInputStream(new byte[0]),folder.getRoot(),"empty.txt",()->false));
        rejected(()->TvFileTransfer.stage(new ByteArrayInputStream(BYTES),folder.getRoot(),"cancel.txt",()->true));
        InputStream huge=new InputStream(){
            long left=SyncPush.MAX_SIDELOAD+1L;
            public int read(){if(left==0)return -1;left--;return 0;}
            public int read(byte[] b,int off,int len){if(left==0)return -1;int n=(int)Math.min(left,len);Arrays.fill(b,off,off+n,(byte)0);left-=n;return n;}
        };
        rejected(()->TvFileTransfer.stage(huge,folder.getRoot(),"huge.bin",()->false));
        assertEquals(0,Objects.requireNonNull(folder.getRoot().listFiles()).length);
    }
    @Test public void changedReviewedFileStopsBeforeAnyRemoteCommands()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);
        try(FileOutputStream out=new FileOutputStream(upload.local)){out.write(new byte[BYTES.length]);}
        rejected(()->TvFileTransfer.send(upload,remote,()->{},()->false));
        assertTrue(remote.commands.isEmpty());assertFalse(remote.pushed);
    }
    @Test public void connectionGuardFailureStopsBeforeWriting()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);
        rejected(()->TvFileTransfer.send(upload,remote,()->{throw new IOException("Target session changed");},()->false));
        assertTrue(remote.commands.isEmpty());assertFalse(remote.pushed);
    }
    @Test public void unavailableStorageAndExistingDestinationsArePreserved()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);remote.denyDirectory=true;
        rejected(()->TvFileTransfer.send(upload,remote,()->{},()->false));assertFalse(remote.pushed||remote.cleaned);
        Remote existing=new Remote(upload);existing.collision=true;
        rejected(()->TvFileTransfer.send(upload,existing,()->{},()->false));assertFalse(existing.pushed||existing.cleaned);
    }
    @Test public void corruptedUploadIsNeverPublished()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);remote.corruptPartial=true;
        rejected(()->TvFileTransfer.send(upload,remote,()->{},()->false));
        assertTrue(remote.pushed&&remote.cleaned);assertFalse(remote.moved);
    }
    @Test public void cancellationAfterUploadDoesNotPublish()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);
        rejected(()->TvFileTransfer.send(upload,remote,()->{},()->remote.pushed));
        assertTrue(remote.cleaned);assertFalse(remote.moved);
    }
    @Test public void guardIsRecheckedBeforePublishing()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);int[] checks={0};
        rejected(()->TvFileTransfer.send(upload,remote,()->{if(++checks[0]==2)throw new IOException("Active user changed");},()->false));
        assertTrue(remote.pushed&&remote.cleaned);assertFalse(remote.moved);
    }
    @Test public void lateCollisionRefusesOverwriteAndCleansOnlyPartial()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);remote.refuseMove=true;
        rejected(()->TvFileTransfer.send(upload,remote,()->{},()->false));
        assertTrue(remote.cleaned);assertFalse(remote.moved);
        assertTrue(remote.commands.stream().noneMatch(c->c.equals("rm -f "+upload.destination)));
    }
    @Test public void finalChecksumFailureIsNotReportedAsSuccess()throws Exception {
        TvFileTransfer.Upload upload=stage();Remote remote=new Remote(upload);remote.corruptFinal=true;
        rejected(()->TvFileTransfer.send(upload,remote,()->{},()->false));
        assertTrue(remote.moved&&remote.cleaned);
    }
    @Test public void syncProtocolAcceptsOnlySharedStagingPaths()throws Exception {
        byte[] okay=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).put("OKAY".getBytes(StandardCharsets.US_ASCII)).putInt(0).array();
        String path=TvFileTransfer.destination("list.txt",TOKEN);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        SyncPush.send(new ByteArrayInputStream(BYTES),new ByteArrayInputStream(okay),out,path+".part");
        ByteBuffer frames=ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
        byte[] tag=new byte[4];frames.get(tag);assertEquals("SEND",new String(tag,StandardCharsets.US_ASCII));
        int length=frames.getInt();byte[] name=new byte[length];frames.get(name);
        assertEquals(path+".part,33188",new String(name,StandardCharsets.US_ASCII));
        frames.get(tag);assertEquals("DATA",new String(tag,StandardCharsets.US_ASCII));
        length=frames.getInt();byte[] received=new byte[length];frames.get(received);assertArrayEquals(BYTES,received);
        rejected(()->SyncPush.send(new ByteArrayInputStream(BYTES),new ByteArrayInputStream(okay),new ByteArrayOutputStream(),path));
    }
}
