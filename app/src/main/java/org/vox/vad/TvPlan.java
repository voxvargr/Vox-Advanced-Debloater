package org.vox.vad;

import java.util.*;
import java.util.regex.*;

/** Reviewed TiVo subset from CleanYourTV at 2e51b2920d3c1162cdc1cbbcb760ff745a34e29a. */
final class TvPlan {
    static final List<String> UAD_RATINGS=Collections.unmodifiableList(Arrays.asList("Recommended","Advanced","Expert","Unsafe","Unlisted"));
    static final String ALL_RATINGS="All UAD ratings",TIVO_PROFILE="TiVo reviewed profile";
    static final String LAUNCHER="com.gathin.tvhome";
    static final String HELPER=LAUNCHER+"/.HomeKeyService";
    static final String SOURCE="https://github.com/Gathin23/cleanyourtv/tree/2e51b2920d3c1162cdc1cbbcb760ff745a34e29a/examples/tivo-stream-4k";
    static final Map<String,String> PACKAGES;
    static {
        Map<String,String> entries=new LinkedHashMap<>();
        entries.put("com.google.android.feedback","Google feedback");
        entries.put("com.google.android.partnersetup","Google partner attribution");
        entries.put("com.nes.tvbugtracker","NES bug tracker");
        entries.put("com.nes.coreservice","NES app management — may affect sideload management; boot receiver may still run");
        entries.put("com.nes.daemon","NES daemon — persistent; may restart");
        entries.put("com.tivo.sageservice","TiVo service — keep if you use TiVo integration");
        entries.put("com.google.android.tvrecommendations","TV recommendations — removes content suggestions");
        entries.put("android.autoinstalls.config.sei","SEI partner auto-install configuration");
        entries.put("com.android.printspooler","Printing — keep if needed");
        PACKAGES=Collections.unmodifiableMap(entries);
    }
    static boolean eligible(String p,Set<String> installed,Set<String> system,Set<String> protectedNow) {
        return PACKAGES.containsKey(p)&&installed.contains(p)&&system.contains(p)
                &&!Rules.protectedPackage(p)&&!protectedNow.contains(p);
    }
    static boolean tivo(String fingerprint){return !Rules.disableRestriction(fingerprint).isEmpty();}
    static boolean eligible(String fingerprint,String p,Set<String> installed,Set<String> system,Set<String> disabled,Set<String> protectedNow,String rating){
        return eligible(fingerprint,p,installed,system,disabled,protectedNow,rating,tivo(fingerprint)?TIVO_PROFILE:"Recommended");
    }
    static boolean ratingMatches(String selectedList,String rating){
        return UAD_RATINGS.contains(rating)&&(ALL_RATINGS.equals(selectedList)||rating.equals(selectedList));
    }
    static boolean eligible(String fingerprint,String p,Set<String> installed,Set<String> system,Set<String> disabled,Set<String> protectedNow,String rating,String selectedList){
        if(!Rules.packageName(p)||!installed.contains(p)||!system.contains(p)||disabled.contains(p)
                ||Rules.protectedPackage(p)||protectedNow.contains(p))return false;
        if(tivo(fingerprint))return PACKAGES.containsKey(p)&&(TIVO_PROFILE.equals(selectedList)||ratingMatches(selectedList,rating));
        return ratingMatches(selectedList,rating);
    }
    static int enabledState(String dump){
        Matcher user=Pattern.compile("(?m)^\\s*User 0:[^\\r\\n]*\\benabled=([0-4])(?:\\s|$)").matcher(dump);
        if(!user.find())throw new IllegalArgumentException("Target did not report user 0 enabled state");
        return Integer.parseInt(user.group(1));
    }
    static boolean suspended(String dump) {
        Matcher user=Pattern.compile("(?m)^\\s*User 0:[^\\r\\n]*\\bsuspended=(true|false)\\b").matcher(dump);
        if(!user.find())throw new IllegalArgumentException("Target did not report user 0 suspension state");
        return user.group(1).equals("true");
    }
    static String appopMode(String reply) {
        if(reply.trim().startsWith("No operations."))return "default";
        Matcher mode=Pattern.compile("(?m)^\\s*RUN_ANY_IN_BACKGROUND:\\s*(allow|ignore|deny|default|foreground)\\b").matcher(reply);
        if(!mode.find())throw new IllegalArgumentException("Target did not report background-operation state");
        return mode.group(1);
    }
    static boolean mode(String mode){return Arrays.asList("allow","ignore","deny","default","foreground").contains(mode);}
    static String withoutHelper(String services) {
        if(services.trim().equals("null")||services.trim().isEmpty())return "";
        List<String> keep=new ArrayList<>();
        for(String component:services.trim().split(":")){
            if(!component.matches("[A-Za-z][A-Za-z0-9_.]*/[A-Za-z0-9_.$]+"))throw new IllegalArgumentException("Unexpected accessibility service list");
            if(!component.equals(HELPER)&&!component.equals(LAUNCHER+"/"+LAUNCHER+".HomeKeyService"))keep.add(component);
        }
        return String.join(":",keep);
    }
    static boolean helperEnabled(String services){return !services.trim().equals(withoutHelper(services))&&!services.trim().equals("null");}
}
