package org.vox.vad;

import java.util.*;

final class Rules {
    static String disableRestriction(String fingerprint) {
        return fingerprint!=null&&fingerprint.startsWith("eSTREAM4K/SEI400TV/SEI400TV:12/SC/1272:")
                ?"TiVo SC.1272 firmware is reported to reject package disabling. Use Debloat setup for reviewed suspension options instead."
                :"";
    }
    static boolean packageName(String p) { return p != null && p.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)*"); }
    static Set<String> packages(String text) {
        Set<String> result = new TreeSet<>();
        for (String line : text.split("\\R")) {
            String s = line.trim();
            if (s.startsWith("package:") && packageName(s.substring(8))) result.add(s.substring(8));
        }
        return result;
    }
    static boolean protectedPackage(String p) {
        String n = p.toLowerCase(Locale.ROOT);
        return n.equals("android") || n.equals("com.google.android.gms") || n.equals("com.google.android.gsf") || n.equals("com.android.vending") || n.equals("org.vox.vad") || n.matches(".*(launcher|systemui|permissioncontroller|packageinstaller|settings|telephony|providers\\.|inputmethod|keyboard|webview|setupwizard|framework|dialer|contacts|networkstack|wifi|bluetooth|credential|keychain|shell|security|emergency|devicepolicy|tvinput|tvprovider|lockscreen|biometric|accessibility|camera|updater|updateengine|fota|imsservice|phone).*" );
    }
    static boolean canDisable(String p, boolean system, boolean enabled, String rating, Set<String> extraProtected) {
        return packageName(p) && system && enabled && "Recommended".equalsIgnoreCase(rating) && !protectedPackage(p) && !extraProtected.contains(p);
    }
    static long ipv4(String s) {
        if (s == null || !s.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) throw new IllegalArgumentException("Enter a numeric IPv4 address");
        long out=0;
        for(String a:s.split("\\.")) { int n=Integer.parseInt(a); if(n>255 || (a.length()>1 && a.startsWith("0"))) throw new IllegalArgumentException("Invalid IPv4 address"); out=(out<<8)|n; }
        return out;
    }
    static boolean privateIp(long n) { return (n>>>24)==10 || (n>>>20)==0xac1 || (n>>>16)==0xc0a8; }
    static boolean sameLan(String local, int prefix, String remote) {
        long l=ipv4(local), r=ipv4(remote);
        if(prefix<1 || prefix>30 || !privateIp(l) || !privateIp(r) || l==r) return false;
        long mask=(0xffffffffL << (32-prefix)) & 0xffffffffL;
        return (l&mask)==(r&mask) && (r&~mask)!=0 && (r&~mask)!=(~mask&0xffffffffL);
    }
    // Bound active discovery to the controller's /24, intersected with its actual subnet.
    static List<String> legacyTargets(String local,int prefix) {
        long address=ipv4(local), base=address&0xffffff00L;
        List<String> targets=new ArrayList<>();
        for(int host=1;host<255;host++) {
            long n=base+host;
            String ip=(n>>>24)+"."+((n>>>16)&255)+"."+((n>>>8)&255)+"."+(n&255);
            if(sameLan(local,prefix,ip))targets.add(ip);
        }
        return targets;
    }
    static int port(String s) { if(s==null||!s.trim().matches("[0-9]{1,5}"))throw new IllegalArgumentException("Enter the port shown on the target device"); int p=Integer.parseInt(s.trim()); if(p<1 || p>65535) throw new IllegalArgumentException("Port must be 1–65535"); return p; }
}
