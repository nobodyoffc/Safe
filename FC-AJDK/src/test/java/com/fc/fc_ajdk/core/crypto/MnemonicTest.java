package com.fc.fc_ajdk.core.crypto;

import com.fc.fc_ajdk.utils.Hex;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BIP39 / BIP32 / BIP44-49-84 against the published test vectors, so a key ported
 * from another wallet's phrase is the key that wallet holds.
 */
class MnemonicTest {
    private static final String ABOUT =
            "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about";

    private static byte[] pubkeyAt(String mnemonic, String path) throws Exception {
        byte[] seed = KeyTools.mnemonicToSeed(mnemonic, "");
        byte[] prikey = KeyTools.bip32PrikeyFromSeed(seed, KeyTools.parseBip32Path(path));
        return KeyTools.prikeyToPubkey(prikey);
    }

    @Test
    void seedMatchesBip39Vector() throws Exception {
        byte[] seed = KeyTools.mnemonicToSeed(ABOUT, "TREZOR");
        assertEquals("c55257c360c07c72029aebc1b53c05ed0362ada38ead3e3e9efa3708e53495531f09a6987599d18264c1e1c92f2cf141630c7a3c4ab7c81b2f001698e7463b04",
                Hex.toHex(seed));
    }

    @Test
    void messyWhitespaceAndCaseGiveTheSameSeed() throws Exception {
        String messy = "  Abandon abandon\nabandon  abandon abandon abandon abandon abandon abandon abandon abandon ABOUT \n";
        assertArrayEquals(KeyTools.mnemonicToSeed(ABOUT, "x"), KeyTools.mnemonicToSeed(messy, "x"));
        assertEquals(ABOUT, KeyTools.normalizeMnemonic(messy));
    }

    @Test
    void checksumAndWordsAreChecked() throws Exception {
        assertEquals(16, KeyTools.mnemonicToBytes(ABOUT).length);
        String twelveAbandons = ABOUT.replace("about", "abandon");
        assertThrows(IllegalArgumentException.class, () -> KeyTools.mnemonicToBytes(twelveAbandons));
        assertThrows(IllegalArgumentException.class, () -> KeyTools.mnemonicToBytes(ABOUT.replace("about", "aboutt")));
        assertThrows(IllegalArgumentException.class, () -> KeyTools.mnemonicToBytes("abandon abandon about"));
    }

    @Test
    void allBip39LengthsRoundTrip() throws Exception {
        for (int len = 16; len <= 32; len += 4) {
            byte[] entropy = new byte[len];
            for (int i = 0; i < len; i++) entropy[i] = (byte) (i * 37 + len);
            String mnemonic = KeyTools.bytesToMnemonic(entropy);
            assertEquals(len * 3 / 4, mnemonic.split(" ").length);
            assertArrayEquals(entropy, KeyTools.mnemonicToBytes(mnemonic));
        }
        // BIP39 vector: 24 words of 0x00 entropy
        assertEquals("abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon "
                        + "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon art",
                KeyTools.bytesToMnemonic(new byte[32]));
    }

    @Test
    void bip44BitcoinAddress() throws Exception {
        assertEquals("1LqBGSKuX5yYUonjxT5qGfpUsXKYYWeabA",
                KeyTools.pubkeyToBtcAddr(pubkeyAt(ABOUT, "m/44'/0'/0'/0/0")));
    }

    @Test
    void bip49NestedSegwitAddress() throws Exception {
        assertEquals("37VucYSaXLCAsxYyAPfbSi9eh4iEcbShgf",
                KeyTools.pubkeyToBtcP2shP2wpkhAddr(pubkeyAt(ABOUT, "m/49'/0'/0'/0/0")));
    }

    @Test
    void bip84NativeSegwitAddress() throws Exception {
        // The BIP84 spec's own vector
        assertEquals("bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu",
                KeyTools.pubkeyToBtcP2wpkhAddr(pubkeyAt(ABOUT, "m/84'/0'/0'/0/0")));
    }

    @Test
    void ethereumAddress() throws Exception {
        assertEquals("0x9858EfFD232B4033E47d90003D41EC34EcaEda94",
                KeyTools.toEip55Address(KeyTools.pubkeyToEthAddr(pubkeyAt(ABOUT, "m/44'/60'/0'/0/0"))));
        // EIP-55 spec vector
        assertEquals("0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed",
                KeyTools.toEip55Address("0x5aaeb6053f3e94c9b9a09f33669435e7ef1beaed"));
    }

    @Test
    void dogecoinAddress() throws Exception {
        assertEquals("DBus3bamQjgJULBJtYXpEzDWQRwF5iwxgC",
                KeyTools.pubkeyToDogeAddr(pubkeyAt(ABOUT, "m/44'/3'/0'/0/0")));
    }

    @Test
    void litecoinAddress() throws Exception {
        assertEquals("LUWPbpM43E2p7ZSh8cyTBEkvpHmr3cB8Ez",
                KeyTools.pubkeyToLtcAddr(pubkeyAt(ABOUT, "m/44'/2'/0'/0/0")));
    }

    @Test
    void tronAddress() throws Exception {
        assertEquals("TUEZSdKsoDHQMeZwihtdoBiN46zxhGWYdH",
                KeyTools.pubkeyToTrxAddr(Hex.toHex(pubkeyAt(ABOUT, "m/44'/195'/0'/0/0"))));
    }

    @Test
    void pathsParseAndFormat() {
        int[] path = KeyTools.parseBip32Path("m/44'/0h/7H/0/12");
        assertArrayEquals(new int[]{0x8000002C, 0x80000000, 0x80000007, 0, 12}, path);
        assertEquals("m/44'/0'/7'/0/12", KeyTools.formatBip32Path(path));
        assertEquals(0, KeyTools.parseBip32Path("m").length);
        assertThrows(IllegalArgumentException.class, () -> KeyTools.parseBip32Path("44'/0'"));
        assertThrows(IllegalArgumentException.class, () -> KeyTools.parseBip32Path("m/44'//0"));
        assertThrows(IllegalArgumentException.class, () -> KeyTools.parseBip32Path("m/2147483648"));
        assertThrows(IllegalArgumentException.class, () -> KeyTools.parseBip32Path("m/-1"));
    }
}
