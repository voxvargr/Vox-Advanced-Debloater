package org.vox.vad;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Shared identity format for recovery and target-bound temporary uploads. */
final class DeviceIdentity {
    static final class Failure extends IOException {
        final String reason;
        Failure(String reason,String message){super(message);this.reason=reason;}
    }
    static String androidId(String reply)throws Failure {
        String id=reply==null?"":reply.trim();
        if(id.isEmpty()||id.equalsIgnoreCase("null"))throw new Failure("android_id_missing",
                "The box did not report an Android ID. Reconnect and export logs; VAD cannot safely bind recovery or upload cleanup to this box.");
        // Android IDs are 64-bit hexadecimal numbers; leading zeroes need not be printed.
        if(!id.matches("[0-9a-fA-F]{1,16}"))throw new Failure("android_id_invalid_format",
                "The box reported an unsupported Android ID format. Export logs; VAD stopped before uploading or changing packages.");
        return id;
    }
    static String key(String fingerprint,String reply)throws Exception {
        if(fingerprint==null||fingerprint.trim().isEmpty())throw new Failure("firmware_missing",
                "The box did not report its firmware fingerprint. Reconnect before making changes.");
        // Keep existing full-length IDs and their hashes byte-for-byte compatible.
        return hash(fingerprint+"\n"+androidId(reply));
    }
    static String hash(String text)throws Exception {
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        StringBuilder result=new StringBuilder();for(byte b:digest)result.append(String.format(Locale.ROOT,"%02x",b&255));return result.toString();
    }
}
