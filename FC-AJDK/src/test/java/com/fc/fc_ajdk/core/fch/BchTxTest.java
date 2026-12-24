package com.fc.fc_ajdk.core.fch;

import com.fc.fc_ajdk.data.fchData.Cash;
import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.Coin;
import org.bitcoinj.core.ECKey;
import org.bitcoinj.core.Sha256Hash;
import org.bitcoinj.core.Transaction;
import org.bitcoinj.core.TransactionOutput;
import org.bitcoinj.script.Script;
import org.bitcoinj.script.ScriptBuilder;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** BCH requests: what Safe refuses, and what it signs. */
class BchTxTest {
    static final byte[] PRIKEY = Hex.fromHex("1111111111111111111111111111111111111111111111111111111111111111");
    static final String TO = "bitcoincash:qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a";
    static final String TXID_A = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    static final String TXID_B = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    /**
     * MyCoins' independent signer ({@code signBchTransaction} in src/coins/utxo-common.ts) gave
     * these exact bytes for the same key, inputs and outputs (checked 2026-12-13): same digest,
     * same deterministic Schnorr nonce. Its own CashAddr encoder gives the same sender address.
     */
    static final String MYCOINS_SIGNED_HEX = "0200000002aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa0100000064417a733253a5" +
            "463df6d7c9f63b2d61c7952ed6239e8cbe3fbe0c00a3884bbf51d124b34c24981acaf4acd31c4e63e1fa791f7499bf5a" +
            "2c635b26940da0bb65f3bc4121034f355bdcb7cc0af728ef3cceb9615d90684bb5b2ca5f859ab0f0b704075871aaffff" +
            "ffffefcdab8967452301efcdab8967452301efcdab8967452301efcdab8967452301000000006441cba53e89cfab4421" +
            "87a24eecb5931f6d6b26afec056de0f9540b23f10d7354f327b1deac65c67a7e620022a5b8c8e9067136bb4f2e6b7faa" +
            "d8a46fb68a0a82404121034f355bdcb7cc0af728ef3cceb9615d90684bb5b2ca5f859ab0f0b704075871aaffffffff02" +
            "c0d40100000000001976a91476a04053bda0a88bda5177b86a15c3b29f55987388acc8730000000000001976a914fc72" +
            "50a211deddc70ee5a2738de5f07817351cef88ac00000000";
    static final String MYCOINS_FROM = "bitcoincash:qr78y59zz80dm3cwuk388r097pupwdguauvqmahfks";

    static String from() {
        return TxChain.BCH.hash160ToAddress(ECKey.fromPrivate(PRIKEY).getPubKeyHash());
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
        r.setChain("BCH");
        r.setSender(from());
        List<Cash> ins = new ArrayList<>();
        ins.add(input(TXID_A, 1, 100000));
        ins.add(input(TXID_B, 0, 50000));
        r.setInputs(ins);
        List<Cash> outs = new ArrayList<>();
        outs.add(output(TO, 120000));
        r.setOutputs(outs);
        r.setFeeRate(0.00001);
        return r;
    }

    @Test
    void chainNames() {
        assertEquals(TxChain.FCH, TxChain.of(null));
        assertEquals(TxChain.FCH, TxChain.of(""));
        assertEquals(TxChain.BCH, TxChain.of("bch"));
        assertNull(TxChain.of("ETH")); // not signed yet
    }

    @Test
    void fchAndBchShareTheRelayMinimum() {
        // A 546-satoshi FCH output was relayed and mined (block 3,580,473, tx 1d3b5434…af59).
        assertEquals(546, TxChain.FCH.minOutput());
        assertEquals(546, TxChain.BCH.minOutput());
    }

    @Test
    void parsesChainFromJson() {
        RawTxInfo r = RawTxInfo.fromJson("{\"ver\":\"2\",\"chain\":\"BCH\",\"sender\":\"" + from() + "\"}", RawTxInfo.class);
        assertEquals("BCH", r.getChain());
        assertEquals(TxChain.BCH, TxChain.of(r.getChain()));
    }

    @Test
    void acceptsAPlainRequest() {
        assertNull(TxHandler.checkChainRequest(request()));
    }

    @Test
    void refusesWhatItCannotSign() {
        RawTxInfo r = request();
        r.setChain("LTC");
        assertEquals(TxHandler.ChainProblem.UNKNOWN_CHAIN, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));

        r = request();
        r.getOutputs().get(0).setOwner("FEk41Kqjar45fLDriztUDTUkdki7mmcjWK");
        assertEquals(TxHandler.ChainProblem.BAD_OUTPUT_ADDRESS, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));

        r = request();
        r.getOutputs().get(0).setOwner("1BpEi6DfDAUFd7GtittLSdBeYJvcoaVggu"); // legacy form: refused
        assertEquals(TxHandler.ChainProblem.BAD_OUTPUT_ADDRESS, TxHandler.checkChainRequest(r));

        r = request();
        r.getOutputs().get(0).setValue(545L);
        assertEquals(TxHandler.ChainProblem.DUST_OUTPUT, TxHandler.checkChainRequest(r));
        r = request();
        r.getOutputs().get(0).setValue(546L); // BCH nodes relay 546: dust is below it
        assertNull(TxHandler.checkChainRequest(r));

        r = request();
        r.setChangeTo("bitcoincash:ppm2qsznhks23z7629mms6s4cwef74vcwvn0h829pq");
        assertEquals(TxHandler.ChainProblem.BAD_CHANGE_ADDRESS, TxHandler.checkChainRequest(r));

        r = request();
        r.setFeeRate(0.001);
        assertEquals(TxHandler.ChainProblem.FEE_TOO_HIGH, TxHandler.checkChainRequest(r));
        assertNull(new TxHandler().signTx(r, PRIKEY));

        r = request();
        r.setFeeRate(0.000001);
        assertEquals(TxHandler.ChainProblem.FEE_TOO_LOW, TxHandler.checkChainRequest(r));

        r = request();
        r.getInputs().get(0).setRedeemScript("51");
        assertEquals(TxHandler.ChainProblem.SCRIPT_INPUT, TxHandler.checkChainRequest(r));

        r = request();
        r.getInputs().get(0).setBirthTxId("abc");
        assertEquals(TxHandler.ChainProblem.BAD_INPUT, TxHandler.checkChainRequest(r));

        r = request();
        r.getOutputs().get(0).setValue(150000L);
        assertEquals(TxHandler.ChainProblem.NOT_ENOUGH, TxHandler.checkChainRequest(r));
    }

    @Test
    void signsAValidForkidSchnorrSpend() {
        RawTxInfo r = request();
        String signedHex = new TxHandler().signTx(r, PRIKEY);
        assertNotNull(signedHex);
        Transaction tx = new Transaction(FchMainNetwork.MAINNETWORK, Hex.fromHex(signedHex));

        // Outputs: the recipient, then change to the sender, as CashAddr scripts.
        assertEquals(2, tx.getOutputs().size());
        TransactionOutput pay = tx.getOutput(0);
        assertEquals(120000, pay.getValue().value);
        assertEquals(TO, TxChain.BCH.scriptToAddress(pay.getScriptBytes()));
        TransactionOutput change = tx.getOutput(1);
        assertEquals(from(), TxChain.BCH.scriptToAddress(change.getScriptBytes()));

        // Fee: 2 inputs x 141 + 2 outputs x 34 + 10 = 360 bytes at 1 sat/byte.
        assertEquals(150000 - 120000 - 360, change.getValue().value);

        // Every input carries a 65-byte Schnorr signature with SIGHASH_ALL|FORKID that
        // verifies against the BIP143-style digest for its own value.
        ECKey key = ECKey.fromPrivate(PRIKEY);
        Script scriptCode = ScriptBuilder.createP2PKHOutputScript(key.getPubKeyHash());
        long[] values = {100000, 50000};
        for (int i = 0; i < 2; i++) {
            List<org.bitcoinj.script.ScriptChunk> chunks = tx.getInput(i).getScriptSig().getChunks();
            byte[] sig = chunks.get(0).data;
            assertEquals(65, sig.length);
            assertEquals(0x41, sig[64] & 0xff);
            assertArrayEquals(key.getPubKey(), chunks.get(1).data);
            Sha256Hash digest = tx.hashForSignatureWitness(i, scriptCode, Coin.valueOf(values[i]),
                    Transaction.SigHash.ALL, false);
            byte[] rs = new byte[64];
            System.arraycopy(sig, 0, rs, 0, 64);
            assertTrue(SchnorrSignature.schnorr_verify(digest.getBytes(), key.getPubKey(), rs), "input " + i);
        }
        assertEquals(MYCOINS_FROM, from());
        assertEquals(MYCOINS_SIGNED_HEX, signedHex);
    }

    @Test
    void keepsChangeOfExactly546() {
        // 150,000 in, two inputs and two outputs: 10 + 2 * 141 + 2 * 34 = 360 bytes at 1 sat/byte.
        RawTxInfo r = request();
        r.getOutputs().get(0).setValue(150000L - 360 - 546);
        assertEquals(360L, TxHandler.calcFee(r).fee());
        List<ChainTxDecoder.Output> outs = ChainTxDecoder.outputs(new TxHandler().createTxHex(r), TxChain.BCH);
        assertEquals(2, outs.size());
        assertEquals(546, outs.get(1).value);
        // One satoshi less change is dust: no change output, the rest goes to the fee.
        r.getOutputs().get(0).setValue(150000L - 360 - 545);
        assertEquals(10L + 2 * 141 + 34, TxHandler.calcFee(r).fee());
        assertEquals(1, ChainTxDecoder.outputs(new TxHandler().createTxHex(r), TxChain.BCH).size());
    }

    @Test
    void decoderShowsWhatIsSigned() {
        RawTxInfo r = request();
        r.setOpReturn("hello BCH");
        String unsigned = new TxHandler().createTxHex(r);
        List<ChainTxDecoder.Output> outs = ChainTxDecoder.outputs(unsigned, TxChain.BCH);
        assertEquals(3, outs.size());
        assertEquals(TO, outs.get(0).address);
        assertEquals(120000, outs.get(0).value);
        assertEquals(from(), outs.get(1).address);
        assertNull(outs.get(2).address);
        assertEquals("hello BCH", outs.get(2).data);
        assertEquals(0, outs.get(2).value);

        String signed = new TxHandler().signTx(request(), PRIKEY);
        assertEquals(new TxHandler().createTxHex(request()), ChainTxDecoder.withoutSignatures(signed));
    }

    /** The request MyCoins' buildSafeRequest writes for the same send (offline-sign.test.ts). */
    static final String MYCOINS_REQUEST = "{\"ver\":\"2\",\"chain\":\"BCH\",\"sender\":\"bitcoincash:qr78y59zz80dm3cwuk388r097pupwdguauvqmahfks\"" +
            ",\"inputs\":[{\"birthTxId\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\"" +
            ",\"birthIndex\":1,\"value\":100000,\"owner\":\"bitcoincash:qr78y59zz80dm3cwuk388r097pupwdguauvqma" +
            "hfks\"},{\"birthTxId\":\"0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef\",\"bi" +
            "rthIndex\":0,\"value\":50000,\"owner\":\"bitcoincash:qr78y59zz80dm3cwuk388r097pupwdguauvqmahfks\"" +
            "}],\"outputs\":[{\"owner\":\"bitcoincash:qpm2qsznhks23z7629mms6s4cwef74vcwvy22gdx6a\",\"value\":12" +
            "0000}],\"changeTo\":\"bitcoincash:qr78y59zz80dm3cwuk388r097pupwdguauvqmahfks\",\"feeRate\":0.000" +
            "01}";

    @Test
    void signsMyCoinsRequestJson() {
        RawTxInfo r = RawTxInfo.fromJson(MYCOINS_REQUEST, RawTxInfo.class);
        assertNull(TxHandler.checkChainRequest(r));
        assertEquals(MYCOINS_SIGNED_HEX, new TxHandler().signTx(r, PRIKEY));
    }
}
