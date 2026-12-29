package org.vox.vad;

import java.io.*;
import java.util.Properties;

/** One atomic receipt per device and firmware; preserves pre-0.1.9 TiVo recovery. */
final class DebloatStore implements TvWorkflow.Store {
    interface Files {
        byte[] read(String name)throws IOException;
        void write(String name,byte[] bytes)throws IOException;
    }
    private final Files files;
    private final String identity,fingerprint,name;
    DebloatStore(Files files,String fingerprint,String id)throws Exception {
        this.files=files;this.fingerprint=fingerprint;
        identity=DeviceIdentity.key(fingerprint,id);
        name="debloat-recovery-"+identity+".properties";
    }
    private static Properties decode(byte[] bytes)throws IOException {
        if(bytes.length>65536)throw new IOException("Debloat recovery record too large");
        Properties state=new Properties();state.load(new ByteArrayInputStream(bytes));return state;
    }
    private boolean matches(Properties state){return identity.equals(state.getProperty("identity"))&&fingerprint.equals(state.getProperty("fingerprint"));}
    public Properties read()throws IOException {
        try{
            Properties state=decode(files.read(name));
            if(!matches(state))throw new IOException("Debloat recovery record does not match this device");
            return state;
        }catch(FileNotFoundException absent){
            try{
                Properties legacy=decode(files.read("tv-recovery.properties"));
                if(matches(legacy))return legacy;
            }catch(FileNotFoundException noLegacy){/* No receipt from an older VAD. */}
            return new Properties();
        }
    }
    public void write(Properties state)throws IOException {
        if(!matches(state))throw new IOException("Refusing recovery record for another device");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        state.store(bytes,"VAD debloat recovery; keep until restored");
        // Reject before touching the last valid receipt or changing the next package.
        if(bytes.size()>65536)throw new IOException("Debloat plan too large; recovery record retained");
        files.write(name,bytes.toByteArray());
    }
}
