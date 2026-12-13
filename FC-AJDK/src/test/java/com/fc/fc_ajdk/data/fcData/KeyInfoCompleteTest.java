package com.fc.fc_ajdk.data.fcData;

import com.fc.fc_ajdk.core.crypto.Encryptor;
import com.fc.fc_ajdk.core.crypto.KeyTools;
import com.fc.fc_ajdk.utils.Hex;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Keys saved without their pubkey (backups, older versions) get it, and the addresses, back. */
class KeyInfoCompleteTest {
    static final byte[] PRIKEY = Hex.fromHex("1111111111111111111111111111111111111111111111111111111111111111");
    static final byte[] SYMKEY = Hex.fromHex("00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff");
    static final String PUBKEY = Hex.toHex(KeyTools.prikeyToPubkey(PRIKEY));
    static final String FID = KeyTools.prikeyToFid(PRIKEY);

    static void assertComplete(KeyInfo k) {
        assertEquals(PUBKEY, k.getPubkey());
        assertEquals(FID, k.getId());
        assertEquals("bitcoincash:qr78y59zz80dm3cwuk388r097pupwdguauvqmahfks",
                "bitcoincash:" + k.getBchAddr().replace("bitcoincash:", ""));
        assertNotNull(k.getBtcAddr());
        assertNotNull(k.getEthAddr());
        assertNotNull(k.getDogeAddr());
    }

    @Test
    void fromCipherOnlyLikeARestoredBackup() {
        KeyInfo k = new KeyInfo();
        k.setId(FID);
        k.setPrikeyCipher(Encryptor.encryptBySymkeyToJson(PRIKEY, SYMKEY));
        assertTrue(k.completeDerivedFields(SYMKEY));
        assertComplete(k);
        assertFalse(k.completeDerivedFields(SYMKEY), "nothing left to add");
    }

    @Test
    void fromPlainKeyWithoutId() {
        KeyInfo k = new KeyInfo();
        k.setPrikeyBytes(PRIKEY.clone());
        assertTrue(k.completeDerivedFields(null));
        assertComplete(k);
    }

    @Test
    void addressesFromAStoredPubkey() {
        KeyInfo k = new KeyInfo();
        k.setId(FID);
        k.setPubkey(PUBKEY);
        assertTrue(k.completeDerivedFields(null));
        assertComplete(k);
    }

    @Test
    void leavesAKeyWhosePrivateKeyIsAnotherFid() {
        KeyInfo k = new KeyInfo();
        k.setId("FEk41Kqjar45fLDriztUDTUkdki7mmcjWK");
        k.setPrikeyCipher(Encryptor.encryptBySymkeyToJson(PRIKEY, SYMKEY));
        k.completeDerivedFields(SYMKEY);
        assertNull(k.getPubkey());
        assertEquals("FEk41Kqjar45fLDriztUDTUkdki7mmcjWK", k.getId());
    }

    @Test
    void wrongSymkeyChangesNothingSecret() {
        KeyInfo k = new KeyInfo();
        k.setId(FID);
        k.setPrikeyCipher(Encryptor.encryptBySymkeyToJson(PRIKEY, SYMKEY));
        k.completeDerivedFields(new byte[32]);
        assertNull(k.getPubkey());
    }

    @Test
    void watchOnlyFidGetsHashAddresses() {
        KeyInfo k = KeyInfo.newFromFid(FID, null);
        k.setBtcAddr(null);
        k.setBchAddr(null);
        assertTrue(k.completeDerivedFields(null));
        assertNotNull(k.getBtcAddr());
        assertNull(k.getPubkey());
    }

    @Test
    void stillSerializesWithoutThePlainKey() {
        KeyInfo k = new KeyInfo();
        k.setId(FID);
        k.setPrikeyCipher(Encryptor.encryptBySymkeyToJson(PRIKEY, SYMKEY));
        k.completeDerivedFields(SYMKEY);
        assertFalse(k.toJson().contains("1111111111111111111111111111111111111111111111111111111111111111"));
    }
}
