package org.vox.vad;
import android.content.Context;
import android.net.*;
import java.net.Inet4Address;
import java.util.List;

final class Lan {
    static List<String> legacyTargets(Context c) {
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        Network net=cm.getActiveNetwork();
        NetworkCapabilities caps=net==null?null:cm.getNetworkCapabilities(net);
        if(caps==null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))throw new IllegalStateException("Connect to local Wi-Fi and turn off VPN/Tailscale for this alpha.");
        LinkProperties lp=cm.getLinkProperties(net);
        if(lp!=null)for(LinkAddress a:lp.getLinkAddresses())if(a.getAddress() instanceof Inet4Address){
            List<String> targets=Rules.legacyTargets(a.getAddress().getHostAddress(),a.getPrefixLength());
            if(!targets.isEmpty())return targets;
        }
        throw new IllegalStateException("No supported private Wi-Fi subnet. Enter the TV address manually.");
    }
    static void check(Context c, String ip) {
        Rules.ipv4(ip);
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        Network net=cm.getActiveNetwork();
        NetworkCapabilities caps=net==null?null:cm.getNetworkCapabilities(net);
        if(caps==null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) throw new IllegalStateException("Connect to local Wi-Fi and turn off VPN/Tailscale for this alpha.");
        LinkProperties lp=cm.getLinkProperties(net);
        if(lp!=null) for(LinkAddress a:lp.getLinkAddresses()) if(a.getAddress() instanceof Inet4Address && Rules.sameLan(a.getAddress().getHostAddress(),a.getPrefixLength(),ip)) return;
        throw new IllegalArgumentException("Target must be a different private IPv4 host on your Wi-Fi subnet.");
    }
}
