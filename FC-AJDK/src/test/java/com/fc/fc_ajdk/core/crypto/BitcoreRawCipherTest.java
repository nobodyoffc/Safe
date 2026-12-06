package com.fc.fc_ajdk.core.crypto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.fc.fc_ajdk.core.crypto.Algorithm.Bitcore;
import com.fc.fc_ajdk.data.fcData.AlgorithmId;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * A raw Bitcore ECIES encbuf (EC point || iv || cipher || HMAC), base64, with no FC bundle
 * prefix. The test key was published on chain for testing.
 */
public class BitcoreRawCipherTest {
    private static final String CIPHER =
            "AjQ321DsRxzknCSTXXwv03kEtdf5foM6J26GgqZzCFCQV5+m2Z93aX5k6oJypc1JnEroQUfuSmZPW74iluhxt3OZdmpnCF8JDJsJW2CDacPBFE/ufnGsP3U+YfhBLWSGGg==";
    private static final String PRIKEY_WIF = "L2bHRej6Fxxipvb4TiR5bu1rkT3tRp8yWEsUy4R1Zb8VMm2x7sd8";

    @Test
    public void decryptScreenPath() {
        byte[] bundle = Base64.getDecoder().decode(CIPHER);
        assertNull(CryptoDataByte.fromBundle(bundle));
        CryptoDataByte c = Bitcore.cipherToCryptoDataByte(bundle);
        assertNotNull(c);
        assertEquals(AlgorithmId.BitCore_EccAes256, c.getAlg());
        Decryptor.decryptByAsyKey(c, KeyTools.getPrikey32(PRIKEY_WIF));
        assertEquals(Integer.valueOf(0), c.getCode());
        assertEquals("hello", new String(c.getData(), StandardCharsets.UTF_8));
    }

    @Test
    public void genericDecryptRoutesBitcore() {
        CryptoDataByte c = Bitcore.cipherToCryptoDataByte(Base64.getDecoder().decode(CIPHER));
        c.setPrikeyB(KeyTools.getPrikey32(PRIKEY_WIF));
        new Decryptor().decrypt(c);
        assertEquals("hello", new String(c.getData(), StandardCharsets.UTF_8));
    }

    @Test
    public void decryptTryPath() {
        CryptoDataByte c = Decryptor.decryptTry(CIPHER, KeyTools.getPrikey32(PRIKEY_WIF), null, null);
        assertEquals("hello", new String(c.getData(), StandardCharsets.UTF_8));
    }
}
