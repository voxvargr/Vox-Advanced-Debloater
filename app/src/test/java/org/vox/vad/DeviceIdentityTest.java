package org.vox.vad;

import org.junit.Test;
import static org.junit.Assert.*;

public class DeviceIdentityTest {
    private static final String BUILD="eSTREAM4K/SEI400TV/SEI400TV:12/SC/1272:user/release-keys";
    @Test public void existingFullLengthRecoveryAndUploadKeysAreUnchanged()throws Exception {
        assertEquals("7ab67339d53af7eec8f547355d6581fed38f307269ad90ddfaf49f7f1c15f20f",
                DeviceIdentity.key(BUILD,"1234567890abcdef"));
    }
    @Test public void acceptsHexIdsFromOneToSixteenDigits()throws Exception {
        for(int length=1;length<=16;length++){
            String id="123456789abcdef0".substring(0,length);
            assertEquals(id,DeviceIdentity.androidId(id));
            assertEquals(id,DeviceIdentity.androidId(" \r\n"+id+"\r\n"));
            assertTrue(DeviceIdentity.key(BUILD,id).matches("[0-9a-f]{64}"));
        }
        assertEquals("0",DeviceIdentity.androidId("0"));
        assertEquals("ABCDEF",DeviceIdentity.androidId("ABCDEF"));
    }
    @Test public void missingIdsHaveSafeActionableReasons()throws Exception {
        for(String input:new String[]{null,""," ","null","NULL"}){
            try{DeviceIdentity.key(BUILD,input);fail("Expected rejection");}
            catch(DeviceIdentity.Failure failure){
                assertEquals("android_id_missing",failure.reason);
                assertTrue(failure.getMessage().contains("Reconnect"));
            }
        }
    }
    @Test public void malformedIdsAreRejectedWithoutExposingTheirContents()throws Exception {
        for(String input:new String[]{"1234567890abcdef0","private-identifier","0x1234","1234\n5678","-1","Error: access denied"}){
            try{DeviceIdentity.key(BUILD,input);fail("Expected rejection");}
            catch(DeviceIdentity.Failure failure){
                assertEquals("android_id_invalid_format",failure.reason);
                assertFalse(failure.getMessage().contains(input));
                assertFalse(failure.reason.contains(input));
            }
        }
    }
    @Test public void missingFirmwareNeverCreatesAnIdentity()throws Exception {
        for(String input:new String[]{null,""," "}){
            try{DeviceIdentity.key(input,"1234");fail("Expected rejection");}
            catch(DeviceIdentity.Failure failure){assertEquals("firmware_missing",failure.reason);}
        }
    }
    @Test public void distinctTargetsAndFirmwareRemainSeparate()throws Exception {
        assertNotEquals(DeviceIdentity.key(BUILD,"1234"),DeviceIdentity.key(BUILD,"1235"));
        assertNotEquals(DeviceIdentity.key(BUILD,"1234"),DeviceIdentity.key(BUILD+"-new","1234"));
        assertNotEquals(DeviceIdentity.key(BUILD,"1234"),DeviceIdentity.key(BUILD,"0000000000001234"));
    }
}
