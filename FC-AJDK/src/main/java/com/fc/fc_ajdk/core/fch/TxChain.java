package com.fc.fc_ajdk.core.fch;

import com.fc.fc_ajdk.constants.Constants;
import com.fc.fc_ajdk.core.crypto.CashAddr;
import com.fc.fc_ajdk.core.crypto.KeyTools;

import org.bitcoinj.core.Address;
import org.bitcoinj.script.Script;
import org.bitcoinj.script.ScriptBuilder;

import java.util.Locale;

/**
 * The chain a {@link RawTxInfo} spends on, from its {@code chain} field. A request without one
 * is FCH, as every request was before. FCH keeps its own code paths in {@link TxHandler}; the
 * other chains are P2PKH-only spends whose addresses are parsed and shown in their own format.
 */
public enum TxChain {
    FCH("FCH", "F", "Freecash"),
    /** Signed like FCH: forkid digest (SIGHASH_ALL|FORKID) and BCH Schnorr. CashAddr addresses. */
    BCH("BCH", "BCH", "Bitcoin Cash");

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

    /** Outputs at or below this many satoshi are not made: change below it goes to the fee. */
    public long dust() {
        return this == FCH ? Constants.DustInSatoshi : 546;
    }

    /** Lowest fee rate nodes relay, in coin per KB. */
    public double minFeeRate() {
        return 0.00001; // 1 sat/byte
    }

    /** Highest fee rate Safe signs, in coin per KB; 0 for no limit (FCH, as before). */
    public double maxFeeRate() {
        return this == FCH ? 0 : 0.0005; // 50 sat/byte, far above what BCH needs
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
        CashAddr.Decoded d = CashAddr.decode(address);
        if (d == null) return null;
        return d.type == CashAddr.TYPE_P2SH
                ? ScriptBuilder.createP2SHOutputScript(d.hash)
                : ScriptBuilder.createP2PKHOutputScript(d.hash);
    }

    /** Serialized size of an output paying {@code address}: 34 for P2PKH, 32 for P2SH. */
    public long outputSize(String address) {
        if (this == FCH) return address != null && address.startsWith("3") ? 32 : 34;
        CashAddr.Decoded d = CashAddr.decode(address);
        return d != null && d.type == CashAddr.TYPE_P2SH ? 32 : 34;
    }

    /** True if {@code address} is a pay-to-public-key-hash address of this chain. */
    public boolean isP2pkh(String address) {
        if (this == FCH) return address != null && address.startsWith("F") && KeyTools.isGoodFid(address);
        CashAddr.Decoded d = CashAddr.decode(address);
        return d != null && d.type == CashAddr.TYPE_P2PKH;
    }

    /** The P2PKH address of a 20-byte public key hash on this chain. */
    public String hash160ToAddress(byte[] hash160) {
        if (this == FCH) return KeyTools.hash160ToFchAddr(hash160);
        return CashAddr.encode(CashAddr.TYPE_P2PKH, hash160);
    }

    /** The 20-byte public key hash of a P2PKH address of this chain, or null. */
    public byte[] p2pkhHash160(String address) {
        if (this == FCH) {
            if (!isP2pkh(address)) return null;
            return KeyTools.addrToHash160(address);
        }
        CashAddr.Decoded d = CashAddr.decode(address);
        return d != null && d.type == CashAddr.TYPE_P2PKH ? d.hash : null;
    }

    /**
     * The address an output script pays on this chain (P2PKH or P2SH), or null for
     * anything else, such as OP_RETURN.
     */
    public String scriptToAddress(byte[] script) {
        if (script == null) return null;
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
