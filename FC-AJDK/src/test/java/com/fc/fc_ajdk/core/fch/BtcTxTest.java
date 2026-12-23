package com.fc.fc_ajdk.core.fch;

import com.fc.fc_ajdk.core.crypto.BtcAddress;
import com.fc.fc_ajdk.data.fchData.Cash;
import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.ECKey;
import org.bitcoinj.core.Sha256Hash;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** BTC requests: native SegWit (bc1q…) spends signed with BIP143. */
class BtcTxTest {
    static final byte[] PRIKEY = Hex.fromHex("1111111111111111111111111111111111111111111111111111111111111111");
    static final String TXID_A = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    static final String TXID_B = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    static final String TO_BC1Q = "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4";
    static final String TO_1 = "1BvBMSEYstWetqTFn5Au4m4GFg7xJaNVN2";
    static final String TO_3 = "3J98t1WpEZ73CNmQviecrnyiWrnqRhWNLy";

    /**
     * MyCoins' independent signer ({@code signBtcSegwitTransaction} in src/coins/btc/segwit.ts)
     * gave these exact bytes for the same key, inputs and outputs (checked 2026-12-13), with
     * change 39725 = 150000 - 110000 - 275 vbytes at 1 sat/vB, as Safe works it out.
     */
    static final String MYCOINS_FROM = "bc1ql3e9pgs3mmwuwrh95fecme0s0qtn2880lsvsd5";
    static final String MYCOINS_TXID = "9325f492b29f83affbc4e3b882e391e417d39f73a1df6fd2a3e0d4207560735e";
    static final String MYCOINS_SIGNED_HEX = "02000000000102aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa0100000000ffffffff" +
            "efcdab8967452301efcdab8967452301efcdab8967452301efcdab89674523010000000000ffffffff0460ea00000000" +
            "0000160014751e76e8199196d454941c45d1b3a323f1433bd6204e0000000000001976a91477bff20c60e522dfaa3350" +
            "c39b030a5d004e839a88ac307500000000000017a914b472a266d0bd89c13706a4132ccfb16f7c3b9fcb872d9b000000" +
            "000000160014fc7250a211deddc70ee5a2738de5f07817351cef02473044022046fde6ecf10307ad8a46e23d3e3d7dac" +
            "3b1568a722e4c4b73932aa1ac0a29d1c022022ca0b62e78c34a7002fe8f4735cfb708940c911f35816177dca8d7f44e5" +
            "19770121034f355bdcb7cc0af728ef3cceb9615d90684bb5b2ca5f859ab0f0b704075871aa0247304402204379bae82d" +
            "9ed1cf26f2c91c0a05e0ff0f77046720094cd8cd353023801322ea02200f7e7f1073dc47ebdfd252c4a85cfaab5b748c" +
            "7400b895139033c4c8dddd681a0121034f355bdcb7cc0af728ef3cceb9615d90684bb5b2ca5f859ab0f0b704075871aa" +
            "00000000";

    static String from() {
        return TxChain.BTC.hash160ToAddress(ECKey.fromPrivate(PRIKEY).getPubKeyHash());
    }

    static Cash input(String txid, int index, long value) {
        Cash c = new Cash();
        c.setBirthTxId(txid);
        c.setBirthIndex(index);
        c.setValue(value);
        c.setOwner(from());
        return c;
    }

    static Cash output(String owner, long value) {
        Cash c = new Cash();
        c.setOwner(owner);
        c.setValue(value);
        return c;
    }

    static RawTxInfo request() {
        RawTxInfo r = new RawTxInfo();
        r.setChain("BTC");
        r.setSender(from());
        List<Cash> ins = new ArrayList<>();
        ins.add(input(TXID_A, 1, 100000));
        ins.add(input(TXID_B, 0, 50000));
        r.setInputs(ins);
        List<Cash> outs = new ArrayList<>();
        outs.add(output(TO_BC1Q, 60000));
        outs.add(output(TO_1, 20000));
        outs.add(output(TO_3, 30000));
        r.setOutputs(outs);
        r.setFeeRate(0.00001);
        return r;
    }

    // ---- Addresses ----

    @Test
    void bip173Vectors() {
        assertEquals("0014751e76e8199196d454941c45d1b3a323f1433bd6", Hex.toHex(BtcAddress.outputScript(TO_BC1Q)));
        assertEquals("0014751e76e8199196d454941c45d1b3a323f1433bd6",
                Hex.toHex(BtcAddress.outputScript("BC1QW508D6QEJXTDG4Y5R3ZARVARY0C5XW7KV8F3T4")));
        assertEquals("00201863143c14c5166804bd19203356da136c985678cd4d27a1b8c6329604903262",
                Hex.toHex(BtcAddress.outputScript("bc1qrp33g0q5c5txsp9arysrx4k6zdkfs4nce4xj0gdcccefvpysxf3qccfmv3")));
        assertEquals(TO_BC1Q, BtcAddress.fromScript(BtcAddress.outputScript(TO_BC1Q)));
        assertEquals("bc1qrp33g0q5c5txsp9arysrx4k6zdkfs4nce4xj0gdcccefvpysxf3qccfmv3",
                BtcAddress.fromScript(Hex.fromHex("00201863143c14c5166804bd19203356da136c985678cd4d27a1b8c6329604903262")));
    }

    @Test
    void refusesTaprootTestnetAndBadAddresses() {
        // BIP350 Taproot (Bech32m) and a BIP173-encoded v1 address: both refused.
        assertNull(BtcAddress.outputScript("bc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vqzk5jj0"));
        assertNull(BtcAddress.outputScript("bc1pw508d6qejxtdg4y5r3zarvary0c5xw7kw508d6qejxtdg4y5r3zarvary0c5xw7k7grplx"));
        assertNull(BtcAddress.outputScript("tb1qw508d6qejxtdg4y5r3zarvary0c5xw7kxpjzsx"));
        assertNull(BtcAddress.outputScript("bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t5")); // checksum
        assertNull(BtcAddress.outputScript("bc1qW508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4")); // mixed case
        assertNull(BtcAddress.outputScript("1BvBMSEYstWetqTFn5Au4m4GFg7xJaNVN3"));      // checksum
        assertNull(BtcAddress.outputScript("FEk41Kqjar45fLDriztUDTUkdki7mmcjWK"));       // FCH
        assertNull(BtcAddress.outputScript(""));
        assertNull(TxChain.BTC.outputScript("bc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vqzk5jj0"));
    }

    @Test
    void classicAddresses() {
        assertEquals("76a91477bff20c60e522dfaa3350c39b030a5d004e839a88ac", Hex.toHex(BtcAddress.outputScript(TO_1)));
        assertEquals("a914b472a266d0bd89c13706a4132ccfb16f7c3b9fcb87", Hex.toHex(BtcAddress.outputScript(TO_3)));
        assertEquals(TO_1, BtcAddress.fromScript(BtcAddress.outputScript(TO_1)));
        assertEquals(TO_3, BtcAddress.fromScript(BtcAddress.outputScript(TO_3)));
        assertEquals(34, TxChain.BTC.outputSize(TO_1));
        assertEquals(32, TxChain.BTC.outputSize(TO_3));
        assertEquals(31, TxChain.BTC.outputSize(TO_BC1Q));
    }

    @Test
    void keyAddressIsBc1q() {
        assertEquals(MYCOINS_FROM, from());
        assertTrue(TxChain.BTC.isKeyAddress(from()));
        assertFalse(TxChain.BTC.isKeyAddress(TO_1));
        assertFalse(TxChain.BTC.isKeyAddress(TO_3));
        byte[] h = ECKey.fromPrivate(PRIKEY).getPubKeyHash();
        assertArrayEquals(h, TxChain.BTC.keyHash160(from()));
        // The classic address of the same key counts as the sender's for the change mark.
        assertArrayEquals(h, TxChain.BTC.anyKeyHash160(BtcAddress.p2pkhAddress(h)));
        assertNull(TxChain.BTC.keyHash160(BtcAddress.p2pkhAddress(h)));
        assertEquals(TxChain.BTC, TxChain.of("btc"));
    }

    // ---- BIP143 ----

    /** The native P2WPKH example of BIP143: the digest of input 1. */
    @Test
    void bip143Digest() {
        String unsigned = "0100000002fff7f7881a8099afa6940d42d1e7f6362bec38171ea3edf433541db4e4ad969f0000000000eeffffff" +
                "ef51e1b804cc89d182d279655c3aa89e815b1b309fe287d9b2b55d57b90ec68a0100000000ffffffff02202cb206000000" +
                "001976a9148280b37df378db99f66f85c95a783a76ac7a6d5988ac9093510d000000001976a9143bde42dbee7e4dbe6a21" +
                "b2d50ce2f0167faa815988ac11000000";
        SegwitTx tx = SegwitTx.parse(unsigned);
        byte[] scriptCode = SegwitTx.p2pkhScript(Hex.fromHex("1d0f172a0ecb48aee1be1f2687d2963ae33f71a1"));
        byte[] digest = tx.bip143Digest(1, scriptCode, 600000000L, SegwitTx.SIGHASH_ALL);
        assertEquals("c37af31116d1b27caf68aae9e3ac82f1477929014d5b917657d0eb49478cb670", Hex.toHex(digest));
        assertEquals(unsigned, Hex.toHex(tx.serialize(true))); // no witness: legacy form
    }

    // ---- Requests ----

    @Test
    void signsMyCoinsBytes() {
        RawTxInfo r = request();
        assertNull(TxHandler.checkChainRequest(r));
        String signed = new TxHandler().signTx(r, PRIKEY);
        assertEquals(MYCOINS_SIGNED_HEX, signed);

        SegwitTx tx = SegwitTx.parse(signed);
        assertEquals(MYCOINS_TXID, tx.txid());
        assertEquals(TXID_A, tx.inputs.get(0).prevTxId());
        assertEquals(39725, tx.outputs.get(3).value);

        // What the screen shows is what gets signed.
        String unsigned = new TxHandler().createTxHex(request());
        assertEquals(unsigned, ChainTxDecoder.withoutSignatures(signed));
        assertTrue(ChainTxDecoder.allInputsSigned(signed));
        assertFalse(ChainTxDecoder.allInputsSigned(unsigned));
    }

    @Test
    void signaturesVerifyAndAreLowS() throws Exception {
        String signed = new TxHandler().signTx(request(), PRIKEY);
        SegwitTx tx = SegwitTx.parse(signed);
        ECKey key = ECKey.fromPrivate(PRIKEY);
        long[] amounts = {100000, 50000};
        byte[] scriptCode = SegwitTx.p2pkhScript(key.getPubKeyHash());
        for (int i = 0; i < 2; i++) {
            byte[] sig = tx.inputs.get(i).witness.get(0);
            assertEquals(SegwitTx.SIGHASH_ALL, sig[sig.length - 1]);
            ECKey.ECDSASignature s = ECKey.ECDSASignature.decodeFromDER(Arrays.copyOf(sig, sig.length - 1));
            assertTrue(s.isCanonical());
            byte[] digest = tx.bip143Digest(i, scriptCode, amounts[i], SegwitTx.SIGHASH_ALL);
            assertTrue(key.verify(Sha256Hash.wrap(digest), s));
            assertArrayEquals(key.getPubKey(), tx.inputs.get(i).witness.get(1));
            assertEquals(0, tx.inputs.get(i).scriptSig.length);
        }
    }

    @Test
    void decodesOutputsForTheScreen() {
        List<ChainTxDecoder.Output> outs = ChainTxDecoder.outputs(MYCOINS_SIGNED_HEX, TxChain.BTC);
        assertEquals(4, outs.size());
        assertEquals(TO_BC1Q, outs.get(0).address);
        assertEquals(TO_1, outs.get(1).address);
        assertEquals(TO_3, outs.get(2).address);
        assertEquals(MYCOINS_FROM, outs.get(3).address);
        assertEquals(60000, outs.get(0).value);
    }

    @Test
    void feeIsVirtualSize() {
        // 11 + 2 x 68 + 31 + 34 + 32 + 31 (change) = 275 vbytes; 7 sat/vB is 7, not 6.
        RawTxInfo r = request();
        r.setFeeRate(0.00007);
        String signed = new TxHandler().signTx(r, PRIKEY);
        SegwitTx tx = SegwitTx.parse(signed);
        long out = 0;
        for (SegwitTx.Output o : tx.outputs) out += o.value;
        assertEquals(275 * 7, 150000 - out);
    }

    @Test
    void refusesWhatItCannotSign() {
        RawTxInfo r = request();
        r.getOutputs().get(0).setOwner("bc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vqzk5jj0");
        assertEquals(TxHandler.ChainProblem.BAD_OUTPUT_ADDRESS, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));

        // A classic input needs its previous TX.
        r = request();
        byte[] h = ECKey.fromPrivate(PRIKEY).getPubKeyHash();
        r.getInputs().get(0).setOwner(BtcAddress.p2pkhAddress(h));
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISSING, TxHandler.checkChainRequest(r));

        r = request();
        r.getInputs().get(1).setOwner(null);
        assertEquals(TxHandler.ChainProblem.BAD_INPUT, TxHandler.checkChainRequest(r));

        r = request();
        r.setOpReturn("hello");
        assertEquals(TxHandler.ChainProblem.SCRIPT_OUTPUT, TxHandler.checkChainRequest(r));

        r = request();
        r.setFeeRate(0.0021);
        assertEquals(TxHandler.ChainProblem.FEE_TOO_HIGH, TxHandler.checkChainRequest(r));
        r.setFeeRate(0.002);
        assertNull(TxHandler.checkChainRequest(r));

        r = request();
        r.setChangeTo(TO_1);
        assertEquals(TxHandler.ChainProblem.BAD_CHANGE_ADDRESS, TxHandler.checkChainRequest(r));

        r = request();
        r.getOutputs().get(0).setValue(545L);
        assertEquals(TxHandler.ChainProblem.DUST_OUTPUT, TxHandler.checkChainRequest(r));
        r = request();
        r.getOutputs().get(0).setValue(546L); // Bitcoin Core relays 546 to P2PKH: dust is below it
        assertNull(TxHandler.checkChainRequest(r));
    }

    // ---- Classic 1… inputs ----

    /** A previous TX paying the key's classic address 50000 sat at index 0. */
    static final String PREV_HEX = "0200000001cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc0300000000ffffffff" +
            "0150c30000000000001976a914fc7250a211deddc70ee5a2738de5f07817351cef88ac00000000";
    static final String PREV_TXID = "db43c10bfd7db2f6b192ee801a5e525abf169e7543bfa50ef501e1a66e390a68";
    /** The same shape, paying 1BvBM… instead. */
    static final String OTHER_PREV_HEX = "0200000001dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd0000000000ffffffff0150c30000000000001976a91477bff20c60e522dfaa3350c39b030a5d004e839a88ac00000000";
    static final String OTHER_PREV_TXID = "4b95cdbaf5a37237db18b0971fb8154e9865fb346b50280b9c3ff2cfb2059f86";

    /**
     * MyCoins' signer, for a bc1q… input and the classic input above (checked 2026-12-13); its
     * legacy digest is the one MyCoins' classic sends have used on mainnet. Change 39645 =
     * 150000 - 110000 - 355 vbytes (11 + 68 + 148 + 31 + 34 + 32 + 31).
     */
    static final String MYCOINS_MIXED_TXID = "76a78bca0b4800e9d9057b0398ca35824d6d7133e5362b26c2bca8e5705b0e14";
    static final String MYCOINS_MIXED_HEX = "02000000000102aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa0100000000ffffffff" +
            "680a396ea6e101f50ea5bf43759e16bf5a525e1a80ee92b1f6b27dfd0bc143db000000006b4830450221008f1d39440d" +
            "e4b2764c9c951a193cb48dac796b7c1cf527a866637353ea8e2d940220758653e41eeb579f57c497bf4155c9c5c62327" +
            "d387f08b636fc67996a2e9910f0121034f355bdcb7cc0af728ef3cceb9615d90684bb5b2ca5f859ab0f0b704075871aa" +
            "ffffffff0460ea000000000000160014751e76e8199196d454941c45d1b3a323f1433bd6204e0000000000001976a914" +
            "77bff20c60e522dfaa3350c39b030a5d004e839a88ac307500000000000017a914b472a266d0bd89c13706a4132ccfb1" +
            "6f7c3b9fcb87dd9a000000000000160014fc7250a211deddc70ee5a2738de5f07817351cef02473044022047f94167d2" +
            "db486b93beb46dd8aea056ef05183cbd2823be8801776ba942b3ea0220111682d0b6f46cd97aa47b5873b130ebb3cad2" +
            "6b6cc54d4be65a709a5526f1f10121034f355bdcb7cc0af728ef3cceb9615d90684bb5b2ca5f859ab0f0b704075871aa" +
            "0000000000";

    static String classicFrom() {
        return BtcAddress.p2pkhAddress(ECKey.fromPrivate(PRIKEY).getPubKeyHash());
    }

    static RawTxInfo mixedRequest() {
        RawTxInfo r = request();
        Cash classic = input(PREV_TXID, 0, 50000);
        classic.setOwner(classicFrom());
        r.getInputs().set(1, classic);
        java.util.Map<String, String> prev = new java.util.HashMap<>();
        prev.put(PREV_TXID, PREV_HEX);
        r.setPrevTxs(prev);
        return r;
    }

    @Test
    void signsClassicInputsWithTheirPreviousTx() {
        RawTxInfo r = mixedRequest();
        assertNull(TxHandler.checkChainRequest(r));
        String signed = new TxHandler().signTx(r, PRIKEY);
        assertEquals(MYCOINS_MIXED_HEX, signed);
        SegwitTx tx = SegwitTx.parse(signed);
        assertEquals(MYCOINS_MIXED_TXID, tx.txid());
        assertTrue(tx.inputs.get(1).witness.isEmpty());
        assertTrue(tx.inputs.get(1).scriptSig.length > 0);
        assertTrue(ChainTxDecoder.allInputsSigned(signed));
        assertEquals(new TxHandler().createTxHex(mixedRequest()), ChainTxDecoder.withoutSignatures(signed));
    }

    @Test
    void classicOnlyHasNoWitness() throws Exception {
        RawTxInfo r = mixedRequest();
        r.getInputs().remove(0);
        r.getOutputs().subList(1, 3).clear(); // 50000 in: 30000 to bc1q…, change back
        r.getOutputs().get(0).setValue(30000L);
        String signed = new TxHandler().signTx(r, PRIKEY);
        assertNotNull(signed);
        SegwitTx tx = SegwitTx.parse(signed);
        assertFalse(tx.hasWitness());
        assertFalse(signed.startsWith("020000000001"));
        ECKey key = ECKey.fromPrivate(PRIKEY);
        byte[] ss = tx.inputs.get(0).scriptSig;
        byte[] sig = Arrays.copyOfRange(ss, 1, 1 + ss[0]);
        byte[] digest = SegwitTx.parse(new TxHandler().createTxHex(r))
                .legacyDigest(0, SegwitTx.p2pkhScript(key.getPubKeyHash()), SegwitTx.SIGHASH_ALL);
        assertTrue(key.verify(digest, Arrays.copyOf(sig, sig.length - 1)));
    }

    @Test
    void refusesClassicInputsWithoutTheRightPreviousTx() {
        RawTxInfo r = mixedRequest();
        r.setPrevTxs(null);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISSING, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));

        r = mixedRequest(); // claims more than the coin holds: the legacy digest wouldn't notice
        r.getInputs().get(1).setValue(60000L);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));

        r = mixedRequest();
        r.getInputs().get(1).setBirthIndex(1);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));

        r = mixedRequest(); // altered previous TX: its hash is no longer the txid
        r.getPrevTxs().put(PREV_TXID, PREV_HEX.replace("50c3", "60ea"));
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));

        r = mixedRequest(); // a real previous TX, but its coin isn't this key's
        Cash in = r.getInputs().get(1);
        in.setBirthTxId(OTHER_PREV_TXID);
        r.getPrevTxs().put(OTHER_PREV_TXID, OTHER_PREV_HEX);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));

        r = mixedRequest(); // another key's classic address
        r.getInputs().get(1).setOwner(TO_1);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));
    }

    /** The JSON MyCoins' buildSafeRequest + attachPrevTxs writes for the mixed request. */
    @Test
    void signsMyCoinsRequestJson() {
        String json = "{\"ver\":\"2\",\"chain\":\"BTC\",\"sender\":\"" + MYCOINS_FROM + "\","
                + "\"inputs\":[{\"birthTxId\":\"" + TXID_A + "\",\"birthIndex\":1,\"value\":100000,\"owner\":\"" + MYCOINS_FROM + "\"},"
                + "{\"birthTxId\":\"" + PREV_TXID + "\",\"birthIndex\":0,\"value\":50000,\"owner\":\"1Q1pE5vPGEEMqRcVRMbtBK842Y6Pzo6nK9\"}],"
                + "\"outputs\":[{\"owner\":\"" + TO_BC1Q + "\",\"value\":60000},{\"owner\":\"" + TO_1 + "\",\"value\":20000},"
                + "{\"owner\":\"" + TO_3 + "\",\"value\":30000}],"
                + "\"changeTo\":\"" + MYCOINS_FROM + "\",\"feeRate\":0.00001,"
                + "\"prevTxs\":{\"" + PREV_TXID + "\":\"" + PREV_HEX + "\"}}";
        RawTxInfo r = RawTxInfo.fromJson(json, RawTxInfo.class);
        assertEquals(classicFrom(), r.getInputs().get(1).getOwner());
        assertNull(TxHandler.checkChainRequest(r));
        assertEquals(MYCOINS_MIXED_HEX, new TxHandler().signTx(r, PRIKEY));
    }

    @Test
    void parserRejectsJunk() {
        assertThrows(IllegalArgumentException.class, () -> SegwitTx.parse(MYCOINS_SIGNED_HEX + "00"));
        assertThrows(IllegalArgumentException.class,
                () -> SegwitTx.parse(MYCOINS_SIGNED_HEX.substring(0, MYCOINS_SIGNED_HEX.length() - 2)));
        assertThrows(IllegalArgumentException.class, () -> SegwitTx.parse("zz"));
    }
}
