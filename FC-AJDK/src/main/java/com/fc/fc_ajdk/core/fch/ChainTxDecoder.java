package com.fc.fc_ajdk.core.fch;

import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.Transaction;
import org.bitcoinj.core.TransactionInput;
import org.bitcoinj.core.TransactionOutput;

import java.util.ArrayList;
import java.util.List;

/** Reads a serialized UTXO transaction for the signing screen, which shows only what it reads. */
public final class ChainTxDecoder {

    private ChainTxDecoder() {}

    public static final class Output {
        /** The address paid in the chain's own format, or null for a data (OP_RETURN) or other script. */
        public final String address;
        public final long value;
        public final String scriptHex;
        /** For an OP_RETURN output, its pushed data as UTF-8 text; else null. */
        public final String data;

        Output(String address, long value, String scriptHex, String data) {
            this.address = address;
            this.value = value;
            this.scriptHex = scriptHex;
            this.data = data;
        }
    }

    /** The outputs of {@code txHex}, in order. */
    public static List<Output> outputs(String txHex, TxChain chain) {
        Transaction tx = new Transaction(FchMainNetwork.MAINNETWORK, Hex.fromHex(txHex));
        List<Output> out = new ArrayList<>();
        for (TransactionOutput o : tx.getOutputs()) {
            byte[] script = o.getScriptBytes();
            out.add(new Output(chain.scriptToAddress(script), o.getValue().value, Hex.toHex(script), opReturnText(script)));
        }
        return out;
    }

    /** The data an {@code OP_RETURN <push>} script carries, as UTF-8, or null for other scripts. */
    static String opReturnText(byte[] script) {
        if (script == null || script.length < 2 || (script[0] & 0xff) != 0x6a) return null;
        int op = script[1] & 0xff;
        int start;
        int len;
        if (op <= 75) { start = 2; len = op; }
        else if (op == 0x4c && script.length >= 3) { start = 3; len = script[2] & 0xff; }
        else if (op == 0x4d && script.length >= 4) { start = 4; len = (script[2] & 0xff) | ((script[3] & 0xff) << 8); }
        else return null;
        if (start + len != script.length) return null;
        return new String(script, start, len, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** {@code txHex} with every unlocking script emptied: a signed TX becomes the TX that was signed. */
    public static String withoutSignatures(String txHex) {
        Transaction tx = new Transaction(FchMainNetwork.MAINNETWORK, Hex.fromHex(txHex));
        for (TransactionInput in : tx.getInputs()) in.clearScriptBytes();
        return Hex.toHex(tx.bitcoinSerialize());
    }
}
