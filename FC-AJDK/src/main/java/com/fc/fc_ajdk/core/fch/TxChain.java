package com.fc.fc_ajdk.core.fch;

import com.fc.fc_ajdk.core.crypto.BtcAddress;
import com.fc.fc_ajdk.core.crypto.CashAddr;
import com.fc.fc_ajdk.core.crypto.DogeAddress;
import com.fc.fc_ajdk.core.crypto.KeyTools;

import org.bitcoinj.core.Address;
import org.bitcoinj.script.Script;
import org.bitcoinj.script.ScriptBuilder;

import java.util.Locale;

/**
 * The chain a {@link RawTxInfo} spends on, from its {@code chain} field. A request without one
 * is FCH, as every request was before. FCH keeps its own code paths in {@link TxHandler}; the
 * other chains are single-key spends whose addresses are parsed and shown in their own format.
 * The key's own address on a chain (the sender, its inputs, its change) is its "key address":
 * P2PKH on FCH, BCH and DOGE, native SegWit P2WPKH ({@code bc1q…}) on BTC.
 */
public enum TxChain {
    FCH("FCH", "F", "Freecash"),
    /** Signed like FCH: forkid digest (SIGHASH_ALL|FORKID) and BCH Schnorr. CashAddr addresses. */
    BCH("BCH", "BCH", "Bitcoin Cash"),
    /**
     * Native SegWit spends from the key's {@code bc1q…} address, signed with the BIP143 digest
     * and ECDSA (see {@link SegwitTx}). Pays 1…, 3… and bc1q… addresses; never bc1p….
     */
    BTC("BTC", "BTC", "Bitcoin"),
    /**
     * P2PKH spends from the key's {@code D…} address, signed with the legacy digest and ECDSA
     * like BTC's classic inputs. Every input comes with its previous TX, which proves its value.
     */
    DOGE("DOGE", "DOGE", "Dogecoin");

    /** Wire name in {@code RawTxInfo.chain}. */
    public final String name;
    /** Unit shown next to amounts. */
    public final String unit;
    /** Full name shown on the signing screen. */
    public final String displayName;

    TxChain(String name, String unit, String displayName) {
        this.name = name;
        this.unit = unit;
        this.displayName = displayName;
    }

    /** The chain named in a request: FCH when absent, null when Safe doesn't sign for it. */
    public static TxChain of(String chain) {
        if (chain == null || chain.trim().isEmpty()) return FCH;
        String c = chain.trim().toUpperCase(Locale.ROOT);
        for (TxChain t : values()) if (t.name.equals(c)) return t;
        return null;
    }

    /**
     * Smallest output Safe makes, in satoshi: a payment or change below it is dust, and change
     * below it goes to the fee. FCH, BCH and BTC nodes relay a P2PKH output of exactly 546 (dust is
     * below 546), so 546 itself is a valid output. On FCH a 546-satoshi output was relayed and
     * mined in block 3,580,473 (tx 1d3b5434…af59).
     */
    public long minOutput() {
        // Over 0.01 DOGE, as before: Dogecoin Core's limit at exactly 0.01 DOGE is not yet checked.
        if (this == DOGE) return 1_000_001;
        return 546;
    }

    /** Lowest fee rate nodes relay, in coin per KB. */
    public double minFeeRate() {
        if (this == DOGE) return 0.01; // 1000 koinu/byte, Dogecoin Core's default wallet fee
        return 0.00001; // 1 sat/byte
    }

    /** Highest fee rate Safe signs, in coin per KB (per 1000 vbytes on BTC); 0 for no limit (FCH, as before). */
    public double maxFeeRate() {
        if (this == FCH) return 0;
        if (this == BTC) return 0.002; // 200 sat/vbyte: room for busy blocks, a cap on mistakes
        if (this == DOGE) return 0.1; // 10x the default 0.01 DOGE/KB
        return 0.0005; // 50 sat/byte, far above what BCH needs
    }

    /**
     * Size of an input from {@code owner} for the fee: on BTC 68 vbytes for bc1q… (P2WPKH)
     * and 148 for a classic 1… (ECDSA P2PKH); 148 on DOGE; elsewhere 141 bytes (P2PKH, 65-byte Schnorr).
     */
    public long inputSize(String owner) {
        if (this == DOGE) return 148;
        if (this != BTC) return 141;
        return BtcAddress.p2wpkhHash(owner) != null ? 68 : 148;
    }

    /**
     * True if an input from {@code owner} is signed with the legacy digest, which doesn't commit
     * to its value, so it needs its previous TX: a classic 1… input on BTC, every input on DOGE.
     */
    public boolean isLegacyInput(String owner) {
        if (this == DOGE) return true;
        return this == BTC && BtcAddress.p2pkhHash(owner) != null;
    }

    /** Version, counts and locktime; on BTC also the SegWit marker and flag (half a vbyte, rounded up). */
    public long baseSize() {
        return this == BTC ? 11 : 10;
    }

    /** "sat/byte", "sat/vB" on BTC where sizes are virtual, "koinu/byte" on DOGE. */
    public String feeRateUnit() {
        if (this == DOGE) return "koinu/byte";
        return this == BTC ? "sat/vB" : "sat/byte";
    }

    /** The output script paying {@code address}, or null if it isn't an address of this chain. */
    public Script outputScript(String address) {
        if (address == null) return null;
        if (this == FCH) {
            try {
                return ScriptBuilder.createOutputScript(Address.fromBase58(FchMainNetwork.MAINNETWORK, address));
            } catch (Exception e) {
                return null;
            }
        }
        if (this == BTC || this == DOGE) {
            byte[] script = this == BTC ? BtcAddress.outputScript(address) : DogeAddress.outputScript(address);
            return script == null ? null : new Script(script);
        }
        CashAddr.Decoded d = CashAddr.decode(address);
        if (d == null) return null;
        return d.type == CashAddr.TYPE_P2SH
                ? ScriptBuilder.createP2SHOutputScript(d.hash)
                : ScriptBuilder.createP2PKHOutputScript(d.hash);
    }

    /** Serialized size of an output paying {@code address}: 34 for P2PKH, 32 for P2SH, 31/43 for bc1q. */
    public long outputSize(String address) {
        if (this == FCH) return address != null && address.startsWith("3") ? 32 : 34;
        if (this == BTC) return BtcAddress.outputSize(address);
        if (this == DOGE) {
            byte[] script = DogeAddress.outputScript(address);
            return script == null ? 34 : 8 + 1 + script.length;
        }
        CashAddr.Decoded d = CashAddr.decode(address);
        return d != null && d.type == CashAddr.TYPE_P2SH ? 32 : 34;
    }

    /** True if {@code address} is a key address of this chain: P2PKH, or P2WPKH on BTC. */
    public boolean isKeyAddress(String address) {
        if (this == FCH) return address != null && address.startsWith("F") && KeyTools.isGoodFid(address);
        if (this == BTC) return BtcAddress.p2wpkhHash(address) != null;
        if (this == DOGE) return DogeAddress.p2pkhHash(address) != null;
        CashAddr.Decoded d = CashAddr.decode(address);
        return d != null && d.type == CashAddr.TYPE_P2PKH;
    }

    /** The key address of a 20-byte public key hash on this chain (bc1q… on BTC). */
    public String hash160ToAddress(byte[] hash160) {
        if (this == FCH) return KeyTools.hash160ToFchAddr(hash160);
        if (this == BTC) return BtcAddress.segwitV0(hash160);
        if (this == DOGE) return DogeAddress.p2pkhAddress(hash160);
        return CashAddr.encode(CashAddr.TYPE_P2PKH, hash160);
    }

    /** The 20-byte public key hash of a key address of this chain, or null. */
    public byte[] keyHash160(String address) {
        if (this == FCH) {
            if (!isKeyAddress(address)) return null;
            return KeyTools.addrToHash160(address);
        }
        if (this == BTC) return BtcAddress.p2wpkhHash(address);
        if (this == DOGE) return DogeAddress.p2pkhHash(address);
        CashAddr.Decoded d = CashAddr.decode(address);
        return d != null && d.type == CashAddr.TYPE_P2PKH ? d.hash : null;
    }

    /**
     * The public key hash of any single-key address of this chain: the key address, and on BTC
     * also a classic 1… address. Used to mark outputs that go back to the sender's key.
     */
    public byte[] anyKeyHash160(String address) {
        byte[] h = keyHash160(address);
        if (h == null && this == BTC) h = BtcAddress.p2pkhHash(address);
        return h;
    }

    /**
     * The address an output script pays on this chain (P2PKH or P2SH; on BTC also bc1q…),
     * or null for anything else, such as OP_RETURN.
     */
    public String scriptToAddress(byte[] script) {
        if (script == null) return null;
        if (this == BTC) return BtcAddress.fromScript(script);
        if (this == DOGE) return DogeAddress.fromScript(script);
        if (script.length == 25 && (script[0] & 0xff) == 0x76 && (script[1] & 0xff) == 0xa9
                && script[2] == 20 && (script[23] & 0xff) == 0x88 && (script[24] & 0xff) == 0xac) {
            byte[] h = new byte[20];
            System.arraycopy(script, 3, h, 0, 20);
            return hash160ToAddress(h);
        }
        if (script.length == 23 && (script[0] & 0xff) == 0xa9 && script[1] == 20 && (script[22] & 0xff) == 0x87) {
            byte[] h = new byte[20];
            System.arraycopy(script, 2, h, 0, 20);
            if (this == FCH) return KeyTools.hash160ToMultiAddr(h);
            return CashAddr.encode(CashAddr.TYPE_P2SH, h);
        }
        return null;
    }
}
