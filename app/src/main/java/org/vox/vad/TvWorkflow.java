package org.vox.vad;

import java.io.IOException;
import java.util.*;

/** Generated, reviewed operations only. A durable intent record always precedes a change. */
final class TvWorkflow {
    interface Remote { String command(String command)throws Exception; }
    interface Store { Properties read()throws Exception; void write(Properties state)throws Exception; }
    interface Check { void check(String name)throws Exception; }
    interface Launcher { void run()throws Exception; }
    private final Remote remote;
    private final Store store;
    private final String fingerprint,identity;
    TvWorkflow(Remote remote,Store store,String fingerprint)throws Exception {
        this.remote=remote;this.store=store;this.fingerprint=fingerprint;
        if(fingerprint==null||fingerprint.trim().isEmpty())throw new IOException("Cannot identify target firmware; reconnect");
        verifyTarget();
        identity=DeviceIdentity.key(fingerprint,remote.command("settings --user 0 get secure android_id"));
    }
    static String hash(String text)throws Exception {
        return DeviceIdentity.hash(text);
    }
    private void verifyTarget()throws Exception {
        if(!remote.command("am get-current-user").trim().equals("0")||!remote.command("getprop ro.build.fingerprint").trim().equals(fingerprint))throw new IOException("Target or active user changed; reconnect");
    }
    private Properties load()throws Exception {
        Properties saved=store.read();
        if(!saved.isEmpty()&&(!identity.equals(saved.getProperty("identity"))||!fingerprint.equals(saved.getProperty("fingerprint"))))throw new IOException("Recovery record belongs to another device or firmware. Restore it on the original device.");
        return saved;
    }
    private static List<String> names(Properties saved)throws IOException {
        boolean disable=disablePlan(saved);
        String value=saved.getProperty("packages","");
        if(value.isEmpty())return new ArrayList<>();
        List<String> result=new ArrayList<>();
        for(String name:value.split(",",-1)){
            if(!Rules.packageName(name)||Rules.protectedPackage(name)||result.contains(name)
                    ||(disable?!Arrays.asList("0","1").contains(saved.getProperty(name+".enabled"))
                    :!TvPlan.PACKAGES.containsKey(name)||!TvPlan.mode(saved.getProperty(name+".mode"))))throw new IOException("Invalid debloat recovery record");
            result.add(name);
        }
        return result;
    }
    private static boolean disablePlan(Properties saved)throws IOException {
        String operation=saved.getProperty("operation","suspend"); // Existing TiVo receipts have no operation field.
        if(!operation.equals("suspend")&&!operation.equals("disable"))throw new IOException("Unknown recovery operation");
        if(operation.equals("disable")&&"true".equals(saved.getProperty("launcher.pending")))throw new IOException("Invalid launcher recovery record");
        return operation.equals("disable");
    }
    private static boolean pending(Properties saved)throws IOException {
        for(String p:names(saved))if(!"true".equals(saved.getProperty(p+".restored")))return true;
        return "true".equals(saved.getProperty("launcher.pending"));
    }
    String apply(List<String> selected,boolean replace,Check check,Launcher install)throws Exception {
        verifyTarget();
        Properties previous=load();
        if(pending(previous))throw new IOException("A debloat recovery record is active for this device. Restore that plan before applying another here.");
        boolean disable=!TvPlan.tivo(fingerprint);
        if(replace&&disable)throw new IOException("The bundled launcher supports TiVo SC.1272 only. Keep the current launcher on this device.");
        if(new HashSet<>(selected).size()!=selected.size())throw new IOException("Duplicate package");
        for(String p:selected){
            if(!Rules.packageName(p)||Rules.protectedPackage(p)||(!disable&&!TvPlan.PACKAGES.containsKey(p)))throw new IOException("Unreviewed or protected package");
            check.check(p);
        }
        if(selected.isEmpty()&&!replace)throw new IOException("Choose at least one package or the replacement launcher");
        if(replace&&Rules.packages(remote.command("pm list packages --user 0 "+TvPlan.LAUNCHER)).contains(TvPlan.LAUNCHER))throw new IOException("CleanYourTV launcher is already installed. VAD will not overwrite it.");
        Properties saved=new Properties();saved.setProperty("identity",identity);saved.setProperty("fingerprint",fingerprint);saved.setProperty("packages","");
        saved.setProperty("operation",disable?"disable":"suspend");
        saved.setProperty("launcher.pending",Boolean.toString(replace));
        store.write(saved);
        if(replace){verifyTarget();install.run();}
        int applied=0,skipped=0;
        for(String p:selected){
            check.check(p);verifyTarget();
            if(disable){
                int original=TvPlan.enabledState(remote.command("dumpsys package "+p));
                if(original>=2){skipped++;continue;}
                List<String> recorded=names(saved);recorded.add(p);saved.setProperty("packages",String.join(",",recorded));
                saved.setProperty(p+".enabled",Integer.toString(original));saved.setProperty(p+".restored","false");
                saved.setProperty(p+".disablePending","true");store.write(saved);
                remote.command("pm disable-user --user 0 "+p);
                if(TvPlan.enabledState(remote.command("dumpsys package "+p))!=3)throw new IOException("Disabling could not be verified. Use Restore debloat plan.");
                saved.setProperty(p+".applied","true");store.write(saved);applied++;continue;
            }
            if(TvPlan.suspended(remote.command("dumpsys package "+p))){skipped++;continue;}
            String mode=TvPlan.appopMode(remote.command("cmd appops get --user 0 "+p+" RUN_ANY_IN_BACKGROUND"));
            List<String> recorded=names(saved);recorded.add(p);saved.setProperty("packages",String.join(",",recorded));
            saved.setProperty(p+".mode",mode);saved.setProperty(p+".restored","false");saved.setProperty(p+".suspendPending","true");
            store.write(saved);
            remote.command("pm suspend --user 0 "+p);
            if(!TvPlan.suspended(remote.command("dumpsys package "+p)))throw new IOException("Suspension could not be verified. Use TV recovery.");
            saved.setProperty(p+".appopPending","true");store.write(saved);
            remote.command("cmd appops set --user 0 "+p+" RUN_ANY_IN_BACKGROUND ignore");
            if(!TvPlan.appopMode(remote.command("cmd appops get --user 0 "+p+" RUN_ANY_IN_BACKGROUND")).equals("ignore"))throw new IOException("Background restriction could not be verified. Use TV recovery.");
            remote.command("am force-stop --user 0 "+p);
            saved.setProperty(p+".applied","true");store.write(saved);applied++;
        }
        return applied+(disable?" package(s) disabled; ":" package(s) suspended and restricted; ")+skipped+" already inactive and left unchanged."
                +(replace?" CleanYourTV installed. Enable its Home-button helper in TV Accessibility settings, then test the physical Home button.":" Current launcher kept.")
                +" Debloat recovery is available. This does not remove APKs or guarantee storage savings.";
    }
    String restore(Check check,Launcher stopRedirect)throws Exception {
        verifyTarget();Properties saved=load();
        if(saved.isEmpty()||!pending(saved))return "No pending debloat changes recorded for this controller.";
        boolean disable=disablePlan(saved);
        int restored=0;
        for(String p:names(saved)){
            if("true".equals(saved.getProperty(p+".restored")))continue;
            check.check(p);verifyTarget();
            if(disable){
                if(!"true".equals(saved.getProperty(p+".disablePending")))throw new IOException("Invalid disable recovery record");
                int original=Integer.parseInt(saved.getProperty(p+".enabled"));
                remote.command("pm "+(original==0?"default-state":"enable")+" --user 0 "+p);
                if(TvPlan.enabledState(remote.command("dumpsys package "+p))!=original)throw new IOException("Enabled-state restore could not be verified; recovery record retained");
                saved.setProperty(p+".restored","true");store.write(saved);restored++;continue;
            }
            if("true".equals(saved.getProperty(p+".appopPending"))){
                String mode=saved.getProperty(p+".mode");
                remote.command("cmd appops set --user 0 "+p+" RUN_ANY_IN_BACKGROUND "+mode);
                if(!TvPlan.appopMode(remote.command("cmd appops get --user 0 "+p+" RUN_ANY_IN_BACKGROUND")).equals(mode))throw new IOException("Background-operation restore could not be verified");
            }
            if("true".equals(saved.getProperty(p+".suspendPending"))){
                remote.command("pm unsuspend --user 0 "+p);
                if(TvPlan.suspended(remote.command("dumpsys package "+p)))throw new IOException("Package still suspended; recovery record retained");
            }
            saved.setProperty(p+".restored","true");store.write(saved);restored++;
        }
        boolean redirected="true".equals(saved.getProperty("launcher.pending"));
        if(redirected){
            verifyTarget();stopRedirect.run();saved.setProperty("launcher.pending","false");store.write(saved);
        }
        return "Restored "+restored+" recorded package state(s). "
                +(redirected?"Launcher helper removed from the enabled list; stock Home remains available. An installed CleanYourTV APK is kept. ":"Current launcher kept. ")
                +"Previously running app sessions cannot be restored.";
    }
}
