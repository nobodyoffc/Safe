package com.fc.fc_ajdk.core.fch;

import com.fc.fc_ajdk.core.crypto.DogeAddress;
import com.fc.fc_ajdk.data.fchData.Cash;
import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.ECKey;
import org.bitcoinj.core.Sha256Hash;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DOGE requests: P2PKH spends from the key's D… address, signed with the legacy digest like
 * BTC's classic inputs. Every input comes with its previous TX, which proves its value.
 */
class DogeTxTest {
    static final byte[] PRIKEY = Hex.fromHex("1111111111111111111111111111111111111111111111111111111111111111");
    static final String FROM = "DU9umLs2Ze8eNRo69wbSj5HeufphJawFPh"; // key 0x11…11
    static final String TO = "DCiLe5VAcdLpGXURTDsaoryMWdMVBP9NoN"; // key 0x22…22

    /** Pays 1 DOGE to TO at index 0 and 30 DOGE to FROM at index 1. */
    static final String PREV_A = "0200000001aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa0000000000ffffffff0200" +
            "e1f505000000001976a914531260aa2a199e228c537dfa42c82bea2c7c1f4d88ac005ed0b2000000001976a914fc7250" +
            "a211deddc70ee5a2738de5f07817351cef88ac00000000";
    static final String PREV_A_TXID = "75a3dd3e292c0699d8e2d61b661197dc71f380b643973e1688cfba8741428183";
    /** Pays 25 DOGE to FROM at index 0. */
    static final String PREV_B = "0200000001bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb0000000000ffffffff0100" +
            "f90295000000001976a914fc7250a211deddc70ee5a2738de5f07817351cef88ac00000000";
    static final String PREV_B_TXID = "d1ee5350f4636ab5e98ca7367cd325759a6e1f859f53208668cc78f18ac09b96";

    /**
     * MyCoins' own DOGE signer ({@code buildDogeTransaction}, __tests__/coins/doge-safe.test.ts)
     * gave these bytes for the same coins: 40 DOGE to TO, fee 374 bytes x 1000 koinu, change back.
     */
    static final String MYCOINS_SIGNED = "02000000028381424187bacf88163e9743b680f371dc9711661bd6e2d899062c293edda375010000006b483045022100" +
            "ea396da04ba67075158b60a9deb3352433b9a5a86e0661ad0543b06a32e38a4702201dbdec66a7bba7b107a9c2622c84" +
            "6c97917547d5055c178c9d0a9a2f385e943d0121034f355bdcb7cc0af728ef3cceb9615d90684bb5b2ca5f859ab0f0b7" +
            "04075871aaffffffff969bc08af178cc688620539f851f6e9a7525d37c36a78ce9b56a63f45053eed1000000006a4730" +
            "4402202fdeaf8801288c6e19ac08bb24febe5264481ae47fd0102ec1569289ab0e436a02207cc7a6ffa3951aec797098" +
            "ca9eff78a15c3de8070ae8dc20bec61ac2d04a9af50121034f355bdcb7cc0af728ef3cceb9615d90684bb5b2ca5f859a" +
            "b0f0b704075871aaffffffff0200286bee000000001976a914531260aa2a199e228c537dfa42c82bea2c7c1f4d88ac10" +
            "7a6259000000001976a914fc7250a211deddc70ee5a2738de5f07817351cef88ac00000000";
    static final String MYCOINS_TXID = "c340118efd34551c79f595bd15a0192d4c1ab17313c52a91383bb1be6e9d9347";

    /** The JSON MyCoins' buildSafeRequest + attachPrevTxs writes for that send. */
    static String requestJson() {
        return "{\"ver\":\"2\",\"chain\":\"DOGE\",\"sender\":\"" + FROM + "\","
                + "\"inputs\":[{\"birthTxId\":\"" + PREV_A_TXID + "\",\"birthIndex\":1,\"value\":3000000000,\"owner\":\"" + FROM + "\"},"
                + "{\"birthTxId\":\"" + PREV_B_TXID + "\",\"birthIndex\":0,\"value\":2500000000,\"owner\":\"" + FROM + "\"}],"
                + "\"outputs\":[{\"owner\":\"" + TO + "\",\"value\":4000000000}],"
                + "\"changeTo\":\"" + FROM + "\",\"feeRate\":0.01,"
                + "\"prevTxs\":{\"" + PREV_A_TXID + "\":\"" + PREV_A + "\",\"" + PREV_B_TXID + "\":\"" + PREV_B + "\"}}";
    }

    static RawTxInfo request() {
        return RawTxInfo.fromJson(requestJson(), RawTxInfo.class);
    }

    @Test
    void addresses() {
        byte[] h = ECKey.fromPrivate(PRIKEY).getPubKeyHash();
        assertEquals(FROM, TxChain.DOGE.hash160ToAddress(h));
        assertArrayEquals(h, TxChain.DOGE.keyHash160(FROM));
        assertTrue(TxChain.DOGE.isKeyAddress(FROM));
        assertEquals(TxChain.DOGE, TxChain.of("doge"));

        assertEquals("76a914" + Hex.toHex(h) + "88ac", Hex.toHex(TxChain.DOGE.outputScript(FROM).getProgram()));
        String p2sh = DogeAddress.p2shAddress(h);
        assertTrue(p2sh.startsWith("A") || p2sh.startsWith("9"));
        assertEquals("a914" + Hex.toHex(h) + "87", Hex.toHex(TxChain.DOGE.outputScript(p2sh).getProgram()));
        assertFalse(TxChain.DOGE.isKeyAddress(p2sh));
        assertEquals(32, TxChain.DOGE.outputSize(p2sh));
        assertEquals(34, TxChain.DOGE.outputSize(TO));

        // Other chains' addresses of the same key are not DOGE addresses.
        assertNull(TxChain.DOGE.outputScript("1Q1pE5vPGEEMqRcVRMbtBK842Y6Pzo6nK9"));
        assertNull(TxChain.DOGE.outputScript("bc1ql3e9pgs3mmwuwrh95fecme0s0qtn2880lsvsd5"));
        assertNull(TxChain.DOGE.outputScript("bitcoincash:qr78y59zz80dm3cwuk388r097pupwdguauvqmahfks"));
        assertNull(TxChain.DOGE.outputScript(FROM.substring(0, FROM.length() - 1) + "j")); // bad checksum
    }

    @Test
    void signsMyCoinsRequestJson() throws Exception {
        RawTxInfo r = request();
        assertNull(TxHandler.checkChainRequest(r));
        String signed = new TxHandler().signTx(r, PRIKEY);
        assertEquals(MYCOINS_SIGNED, signed);

        SegwitTx tx = SegwitTx.parse(signed);
        assertEquals(MYCOINS_TXID, tx.txid());
        assertFalse(tx.hasWitness());
        // Each signature verifies against the legacy digest of the unsigned TX, with SIGHASH_ALL.
        SegwitTx unsigned = SegwitTx.parse(tx.withoutSignatures());
        ECKey key = ECKey.fromPrivate(PRIKEY);
        byte[] scriptCode = SegwitTx.p2pkhScript(key.getPubKeyHash());
        for (int i = 0; i < tx.inputs.size(); i++) {
            byte[] scriptSig = tx.inputs.get(i).scriptSig;
            int sigLen = scriptSig[0] & 0xff;
            assertEquals(SegwitTx.SIGHASH_ALL, scriptSig[sigLen] & 0xff);
            byte[] der = java.util.Arrays.copyOfRange(scriptSig, 1, sigLen);
            ECKey.ECDSASignature sig = ECKey.ECDSASignature.decodeFromDER(der);
            assertTrue(sig.isCanonical());
            byte[] digest = unsigned.legacyDigest(i, scriptCode, SegwitTx.SIGHASH_ALL);
            assertTrue(key.verify(Sha256Hash.wrap(digest), sig));
        }
    }

    @Test
    void reviewScreenDecodesIt() {
        List<ChainTxDecoder.Output> outs = ChainTxDecoder.outputs(MYCOINS_SIGNED, TxChain.DOGE);
        assertEquals(2, outs.size());
        assertEquals(TO, outs.get(0).address);
        assertEquals(4_000_000_000L, outs.get(0).value);
        assertEquals(FROM, outs.get(1).address);
        assertEquals(5_500_000_000L - 4_000_000_000L - 374_000L, outs.get(1).value);
        assertTrue(ChainTxDecoder.allInputsSigned(MYCOINS_SIGNED));
        assertEquals(new TxHandler().createTxHex(request()), ChainTxDecoder.withoutSignatures(MYCOINS_SIGNED));
    }

    @Test
    void refusesInputsWithoutTheRightPreviousTx() {
        RawTxInfo r = request();
        r.setPrevTxs(null);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISSING, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));

        r = request(); // one of the two missing
        r.getPrevTxs().remove(PREV_B_TXID);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISSING, TxHandler.checkChainRequest(r));

        r = request(); // claims more than the coin holds: the legacy digest wouldn't notice
        r.getInputs().get(0).setValue(3_100_000_000L);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));

        r = request(); // index 0 of PREV_A pays someone else
        r.getInputs().get(0).setBirthIndex(0);
        r.getInputs().get(0).setValue(100_000_000L);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));

        r = request(); // altered previous TX: its hash is no longer the txid
        r.getPrevTxs().put(PREV_B_TXID, PREV_B.replace("00f90295", "00f90296"));
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));

        r = request(); // the previous TX of another coin under this txid
        r.getPrevTxs().put(PREV_B_TXID, PREV_A);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));

        r = request(); // a coin of another key
        r.getInputs().get(0).setOwner(TO);
        assertEquals(TxHandler.ChainProblem.PREV_TX_MISMATCH, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));

        r = request(); // an input that doesn't say whose it is
        r.getInputs().get(0).setOwner(null);
        assertEquals(TxHandler.ChainProblem.BAD_INPUT, TxHandler.checkChainRequest(r));
    }

    @Test
    void refusesOtherBadRequests() {
        RawTxInfo r = request();
        r.setFeeRate(0.009);
        assertEquals(TxHandler.ChainProblem.FEE_TOO_LOW, TxHandler.checkChainRequest(r));

        r = request();
        r.setFeeRate(0.11);
        assertEquals(TxHandler.ChainProblem.FEE_TOO_HIGH, TxHandler.checkChainRequest(r));

        r = request(); // 0.01 DOGE is dust
        r.getOutputs().get(0).setValue(1_000_000L);
        assertEquals(TxHandler.ChainProblem.DUST_OUTPUT, TxHandler.checkChainRequest(r));

        r = request();
        r.getOutputs().get(0).setOwner("1Q1pE5vPGEEMqRcVRMbtBK842Y6Pzo6nK9");
        assertEquals(TxHandler.ChainProblem.BAD_OUTPUT_ADDRESS, TxHandler.checkChainRequest(r));

        r = request();
        r.setOpReturn("hello");
        assertEquals(TxHandler.ChainProblem.SCRIPT_OUTPUT, TxHandler.checkChainRequest(r));

        r = request(); // change to a P2SH address is not the key's
        r.setChangeTo(DogeAddress.p2shAddress(ECKey.fromPrivate(PRIKEY).getPubKeyHash()));
        assertEquals(TxHandler.ChainProblem.BAD_CHANGE_ADDRESS, TxHandler.checkChainRequest(r));
    }

    @Test
    void feeMatchesMyCoinsEstimate() {
        // 10 + 2 x 148 + 34 + 34 change = 374 bytes at 1000 koinu/byte.
        assertEquals(374_000L, (long) TxHandler.calcFee(request()).fee());
    }
}
