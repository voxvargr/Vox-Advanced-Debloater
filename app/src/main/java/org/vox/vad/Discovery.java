package org.vox.vad;
import android.content.Context;
import android.net.nsd.*;
import android.os.*;
import java.net.Inet4Address;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@SuppressWarnings("deprecation")
final class Discovery {
    interface Callback { void found(String name,String ip,int port,boolean pairing); void status(String msg); }
    private final Context context;
    private final NsdManager nsd;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Callback cb;
    private final List<NsdManager.DiscoveryListener> listeners=new ArrayList<>();
    private final ArrayDeque<NsdServiceInfo> queue=new ArrayDeque<>();
    private final Set<String> seen=new HashSet<>();
    private volatile boolean running;
    private boolean resolving;
    private volatile int generation;
    private ExecutorService legacyPool;
    private final Set<Socket> probes=ConcurrentHashMap.newKeySet();
    Discovery(Context c,Callback cb){context=c;nsd=c.getSystemService(NsdManager.class);this.cb=cb;}
    void start(){stop();running=true;int g=++generation;seen.clear();cb.status("Scanning advertised ADB services for 20 seconds…");
        browse("_adb-tls-pairing._tcp.",g);browse("_adb-tls-connect._tcp.",g);browse("_adb._tcp.",g);
        main.postDelayed(()->{if(generation==g){stop();cb.status("Advertised scan finished. For older TVs, try Find TVs / legacy ADB or enter the IP/port.");}},20000);
    }
    void startLegacy(){
        stop();
        final List<String> targets;
        try{targets=Lan.legacyTargets(context);}catch(Exception e){cb.status(e.getMessage());return;}
        running=true;int g=++generation;
        cb.status("Checking "+targets.size()+" nearby Wi-Fi addresses for ADB on port 5555…");
        AtomicInteger remaining=new AtomicInteger(targets.size()),found=new AtomicInteger();
        main.postDelayed(()->{if(running&&generation==g){stop();cb.status("TV scan time limit reached: "+found.get()+" ADB device(s). Select a result or enter the TV IP manually.");}},50000);
        legacyPool=Executors.newFixedThreadPool(8);
        for(String ip:targets)legacyPool.execute(()->{
            try(Socket socket=new Socket()){
                probes.add(socket);
                if(!running||generation!=g||Thread.currentThread().isInterrupted())return;
                Lan.check(context,ip);
                socket.connect(new InetSocketAddress(ip,5555),500);
                socket.setSoTimeout(1000);
                if(running&&generation==g&&AdbProbe.check(socket))main.post(()->{
                    if(!running||generation!=g)return;
                    found.incrementAndGet();
                    cb.found("Legacy ADB • approve debugging on the target",ip,5555,false);
                });
            }catch(Exception ignored){}finally{
                probes.removeIf(Socket::isClosed);
                int left=remaining.decrementAndGet();
                main.post(()->{
                    if(!running||generation!=g)return;
                    if(left==0){stop();cb.status("TV scan finished: "+found.get()+" ADB device(s). Select one, then Connect. For other addresses or ports, enter them manually.");}
                });
            }
        });
    }
    void stop(){running=false;generation++;queue.clear();if(legacyPool!=null){legacyPool.shutdownNow();legacyPool=null;}for(Socket socket:probes){try{socket.close();}catch(Exception ignored){}}probes.clear();for(NsdManager.DiscoveryListener l:listeners){try{nsd.stopServiceDiscovery(l);}catch(Exception ignored){}}listeners.clear();}
    private void browse(String type,int g){NsdManager.DiscoveryListener l=new NsdManager.DiscoveryListener(){
        public void onDiscoveryStarted(String t){}
        public void onDiscoveryStopped(String t){}
        public void onStartDiscoveryFailed(String t,int e){main.post(()->{if(generation==g)cb.status("Discovery error "+e+" ("+t+"); manual entry remains available.");});}
        public void onStopDiscoveryFailed(String t,int e){}
        public void onServiceLost(NsdServiceInfo s){}
        public void onServiceFound(NsdServiceInfo s){main.post(()->{if(!running||generation!=g)return;if(seen.add(s.getServiceType()+s.getServiceName())){queue.add(s);resolveNext();}});}
    };listeners.add(l);try{nsd.discoverServices(type,NsdManager.PROTOCOL_DNS_SD,l);}catch(Exception e){cb.status("Discovery unavailable: "+e.getMessage());}}
    private void resolveNext(){if(!running||resolving||queue.isEmpty())return;NsdServiceInfo s=queue.remove();int g=generation;resolving=true;
        try{nsd.resolveService(s,new NsdManager.ResolveListener(){
            public void onResolveFailed(NsdServiceInfo service,int error){main.post(()->{resolving=false;resolveNext();});}
            public void onServiceResolved(NsdServiceInfo info){main.post(()->{resolving=false;if(running&&generation==g&&info.getHost() instanceof Inet4Address){String ip=info.getHost().getHostAddress();try{Lan.check(context,ip);cb.found(info.getServiceName(),ip,info.getPort(),s.getServiceType().contains("pairing"));}catch(Exception ignored){}}resolveNext();});}
        });}catch(Exception e){resolving=false;resolveNext();}
    }
}
