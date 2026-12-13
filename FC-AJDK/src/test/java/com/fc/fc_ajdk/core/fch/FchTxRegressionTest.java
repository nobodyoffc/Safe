package com.fc.fc_ajdk.core.fch;

import com.fc.fc_ajdk.core.crypto.KeyTools;
import com.fc.fc_ajdk.data.fchData.Cash;
import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.ECKey;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** FCH requests (no {@code chain} field) sign exactly as they did before chains were added. */
class FchTxRegressionTest {
    static final byte[] PRIKEY = Hex.fromHex("2222222222222222222222222222222222222222222222222222222222222222");
    /** Signed by TxHandler before chains were added (master at ce7f96f), same key and request. */
    static final String EXPECTED = "0200000001bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb02000000644162d5cee0d8" +
            "2e07c22ae186b68190d8722b897a2816d749992fa90b9f22379f8897280fe42810ef8522f4bccf210863b2fa58c71029" +
            "932b6f23f07364da30c941412102466d7fcae563e5cb09a0d1870bb580344804617879a14949cf22285f1bae3f27ffff" +
            "ffff03000e2707000000001976a91418f157a9ff5c807664ae4a560a48371f4596e96388ac0c56a616000000001976a9" +
            "14531260aa2a199e228c537dfa42c82bea2c7c1f4d88ac0000000000000000106a0e6663682072656772657373696f6e" +
            "00000000";

    @Test
    void signsLikeBefore() {
        String from = KeyTools.hash160ToFchAddr(ECKey.fromPrivate(PRIKEY).getPubKeyHash());
        RawTxInfo r = new RawTxInfo();
        r.setSender(from);
        List<Cash> ins = new ArrayList<>();
        Cash a = new Cash();
        a.setBirthTxId("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        a.setBirthIndex(2);
        a.setValue(500000000L);
        a.setOwner(from);
        ins.add(a);
        r.setInputs(ins);
        List<Cash> outs = new ArrayList<>();
        Cash o = new Cash();
        o.setOwner("F86zoAvNaQxEuYyvQssV5WxEzapNaiDtTW");
        o.setValue(120000000L);
        outs.add(o);
        r.setOutputs(outs);
        r.setOpReturn("fch regression");
        String hex = new TxHandler().signTx(r, PRIKEY);
        assertEquals(EXPECTED, hex);
    }
}
