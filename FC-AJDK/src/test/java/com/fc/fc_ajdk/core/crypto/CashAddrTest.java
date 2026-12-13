package com.fc.fc_ajdk.core.crypto;

import com.fc.fc_ajdk.utils.Hex;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** CashAddr against the examples in the spec (cashaddr.md, "Examples of address translation"). */
class CashAddrTest {
    private static final String[][] P2PKH = {
            {"76a04053bda0a88bda5177b86a15c3b29f559873", "bitcoincash:qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a"},
            {"cb481232299cd5743151ac4b2d63ae198e7bb0a9", "bitcoincash:qr95sy3j9xwd2ap32xkykttr4cvcu7as4y0qverfuy"},
            {"011f28e473c95f4013d7d53ec5fbc3b42df8ed10", "bitcoincash:qqq3728yw0y47sqn6l2na30mcw6zm78dzqre909m2r"},
    };
    private static final String[][] P2SH = {
            {"76a04053bda0a88bda5177b86a15c3b29f559873", "bitcoincash:ppm2qsznhks23z7629mms6s4cwef74vcwvn0h829pq"},
            {"011f28e473c95f4013d7d53ec5fbc3b42df8ed10", "bitcoincash:pqq3728yw0y47sqn6l2na30mcw6zm78dzq5ucqzc37"},
    };

    @Test
    void encodesSpecExamples() {
        for (String[] v : P2PKH) assertEquals(v[1], CashAddr.encode(CashAddr.TYPE_P2PKH, Hex.fromHex(v[0])));
        for (String[] v : P2SH) assertEquals(v[1], CashAddr.encode(CashAddr.TYPE_P2SH, Hex.fromHex(v[0])));
    }

    @Test
    void decodesSpecExamplesWithAndWithoutPrefix() {
        for (String[] v : P2PKH) {
            CashAddr.Decoded d = CashAddr.decode(v[1]);
            assertNotNull(d);
            assertEquals(CashAddr.TYPE_P2PKH, d.type);
            assertArrayEquals(Hex.fromHex(v[0]), d.hash);
            assertArrayEquals(Hex.fromHex(v[0]), CashAddr.decode(v[1].substring(12)).hash);
            assertArrayEquals(Hex.fromHex(v[0]), CashAddr.decode(v[1].toUpperCase()).hash);
        }
        for (String[] v : P2SH) assertEquals(CashAddr.TYPE_P2SH, CashAddr.decode(v[1]).type);
    }

    @Test
    void matchesTheOlderEncoder() {
        for (String[] v : P2PKH) {
            assertEquals(v[1].substring(12), KeyTools.hash160ToBchBech32Addr(Hex.fromHex(v[0])));
        }
    }

    @Test
    void refusesBadAddresses() {
        String good = P2PKH[0][1];
        // one character changed: checksum fails
        assertNull(CashAddr.decode(good.substring(0, good.length() - 1) + "q"));
        // mixed case
        assertNull(CashAddr.decode("bitcoincash:Qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a"));
        // other prefix
        assertNull(CashAddr.decode("bchtest:qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a"));
        // legacy and FCH addresses
        assertNull(CashAddr.decode("1BpEi6DfDAUFd7GtittLSdBeYJvcoaVggu"));
        assertNull(CashAddr.decode("FEk41Kqjar45fLDriztUDTUkdki7mmcjWK"));
        assertNull(CashAddr.decode(""));
        assertNull(CashAddr.decode(null));
    }
}
