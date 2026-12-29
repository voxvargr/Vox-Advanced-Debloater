package org.vox.vad;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

final class Storage {
    static String settingsCommand(String name) {
        if (!Rules.packageName(name)) throw new IllegalArgumentException("Invalid package");
        return "am start --user 0 -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:"+name;
    }

    static String size(long bytes) {
        if (bytes < 0) throw new IllegalArgumentException("Invalid size");
        String[] units = {"B", "KiB", "MiB", "GiB", "TiB", "PiB"};
        int unit = 0;
        double value = bytes;
        while (value >= 1024 && unit < units.length - 1) {
            unit++;
            value /= 1024;
        }
        return String.format(Locale.ROOT, "%.2f %s", value, units[unit]);
    }

    static String capacity(String df) {
        for (String row : df.split("\\r?\\n")) {
            String[] cols = row.trim().split("\\s+");
            if (cols.length < 6 || !cols[cols.length-1].matches("/data(/user/0)?")) continue;
            int n = cols.length;
            long total = Math.multiplyExact(Long.parseLong(cols[n-5]), 1024L);
            long used = Math.multiplyExact(Long.parseLong(cols[n-4]), 1024L);
            long available = Math.multiplyExact(Long.parseLong(cols[n-3]), 1024L);
            if (total <= 0 || used < 0 || available < 0 || used > total || available > total-used) break;
            long unavailable = total-used-available;
            return size(available)+" available to apps\n"
                    +"Data partition: "+size(total)+" total\n"
                    +"Used: "+size(used)+"\n"
                    +"Reserved / unavailable: "+size(unavailable)
                    +(unavailable>0?"\nAndroid reports this space outside both used and app-available storage. It is not an app-cache estimate.":"");
        }
        throw new IllegalArgumentException("Target did not report internal storage capacity");
    }

    private static String[] array(String report, String label) {
        for (String line : report.split("\\r?\\n")) {
            if (!line.trim().startsWith(label+":")) continue;
            String value = line.substring(line.indexOf(':')+1).trim();
            if (!value.startsWith("[") || !value.endsWith("]")) break;
            return value.substring(1,value.length()-1).split(",", -1);
        }
        return new String[0];
    }

    static Map<String,Long> caches(String report) {
        Map<String,Long> result = new TreeMap<>();
        String[] packages = array(report,"Package Names");
        String[] sizes = array(report,"Cache Sizes");
        if (sizes.length == 0) sizes = array(report,"App Cache Sizes");
        if (packages.length != sizes.length) return result;
        for (int i=0; i<packages.length; i++) {
            String name = packages[i].trim();
            if (name.startsWith("\"") && name.endsWith("\"") && name.length()>1)
                name = name.substring(1,name.length()-1);
            if (!Rules.packageName(name)) continue;
            try {
                long bytes = Long.parseLong(sizes[i].trim());
                if (bytes >= 0) result.put(name,bytes);
            } catch (NumberFormatException ignored) {}
        }
        return result;
    }
}
