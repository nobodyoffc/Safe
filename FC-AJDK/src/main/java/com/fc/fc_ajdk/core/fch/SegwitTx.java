package com.fc.fc_ajdk.core.fch;

import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.ECKey;
import org.bitcoinj.core.Sha256Hash;
import org.bitcoinj.core.Utils;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A UTXO transaction read and written with or without SegWit witnesses (BIP144), and the
 * BIP143 digest that signs native SegWit (P2WPKH) inputs. freecashj's Transaction knows
 * neither, so BTC spends are signed here: {@link TxHandler} builds the unsigned TX as for
 * the other chains, and {@link #signP2wpkh} signs every input as the key's P2WPKH coin.
 *
 * Without witnesses the serialization is the legacy one, which is also how FCH and BCH
 * transactions are read.
 */
public final class SegwitTx {

    public static final int SIGHASH_ALL = 0x01;

    public static final class Input {
        /** The previous TX hash as serialized (byte-reversed txid). */
        public final byte[] prevHash;
        public final long index;
        public byte[] scriptSig;
        public final long sequence;
        public List<byte[]> witness = new ArrayList<>();

        Input(byte[] prevHash, long index, byte[] scriptSig, long sequence) {
            this.prevHash = prevHash;
            this.index = index;
            this.scriptSig = scriptSig;
            this.sequence = sequence;
        }

        /** The previous TX id, as shown and as RawTxInfo's birthTxId. */
        public String prevTxId() {
            return Hex.toHex(reversed(prevHash));
        }
    }

    public static final class Output {
        public final long value;
        public final byte[] script;

        Output(long value, byte[] script) {
            this.value = value;
            this.script = script;
        }
    }

    public long version;
    public final List<Input> inputs = new ArrayList<>();
    public final List<Output> outputs = new ArrayList<>();
    public long locktime;

    private SegwitTx() {}

    // ---- Reading ----

    /** Reads exactly one TX, with or without witnesses; throws IllegalArgumentException otherwise. */
    public static SegwitTx parse(byte[] bytes) {
        Reader r = new Reader(bytes);
        SegwitTx tx = new SegwitTx();
        tx.version = r.u32();
        boolean segwit = false;
        if (r.remaining() >= 2 && bytes[r.p] == 0 && bytes[r.p + 1] == 1) {
            segwit = true;
            r.p += 2;
        }
        long nIn = r.varInt();
        if (nIn == 0) throw new IllegalArgumentException("No inputs");
        for (long i = 0; i < nIn; i++) {
            byte[] hash = r.take(32);
            long index = r.u32();
            byte[] script = r.take(r.varLen());
            long sequence = r.u32();
            tx.inputs.add(new Input(hash, index, script, sequence));
        }
        long nOut = r.varInt();
        for (long i = 0; i < nOut; i++) {
            long value = r.u64();
            tx.outputs.add(new Output(value, r.take(r.varLen())));
        }
        if (segwit) {
            boolean any = false;
            for (Input in : tx.inputs) {
                long n = r.varInt();
                for (long j = 0; j < n; j++) in.witness.add(r.take(r.varLen()));
                if (n > 0) any = true;
            }
            // BIP144: a TX with the marker must carry some witness data.
            if (!any) throw new IllegalArgumentException("SegWit marker without witnesses");
        }
        tx.locktime = r.u32();
        if (r.remaining() != 0) throw new IllegalArgumentException("Extra bytes after the transaction");
        return tx;
    }

    public static SegwitTx parse(String hex) {
        if (hex == null || !Hex.isHexString(hex.trim())) throw new IllegalArgumentException("Not hex");
        return parse(Hex.fromHex(hex.trim()));
    }

    // ---- Writing ----

    public boolean hasWitness() {
        for (Input in : inputs) if (!in.witness.isEmpty()) return true;
        return false;
    }

    /** The serialization: BIP144 with marker, flag and witnesses when {@code withWitness} and there are any. */
    public byte[] serialize(boolean withWitness) {
        boolean w = withWitness && hasWitness();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        u32(out, version);
        if (w) {
            out.write(0);
            out.write(1);
        }
        varInt(out, inputs.size());
        for (Input in : inputs) {
            out.write(in.prevHash, 0, 32);
            u32(out, in.index);
            varBytes(out, in.scriptSig);
            u32(out, in.sequence);
        }
        varInt(out, outputs.size());
        for (Output o : outputs) {
            u64(out, o.value);
            varBytes(out, o.script);
        }
        if (w) {
            for (Input in : inputs) {
                varInt(out, in.witness.size());
                for (byte[] item : in.witness) varBytes(out, item);
            }
        }
        u32(out, locktime);
        return out.toByteArray();
    }

    /** The TX id: the hash of the serialization without witnesses, byte-reversed, as hex. */
    public String txid() {
        return Hex.toHex(reversed(Sha256Hash.hashTwice(serialize(false))));
    }

    /** This TX with every scriptSig and witness emptied: a signed TX becomes the TX that was signed. */
    public byte[] withoutSignatures() {
        SegwitTx copy = parse(serialize(false));
        for (Input in : copy.inputs) {
            in.scriptSig = new byte[0];
            in.witness = new ArrayList<>();
        }
        return copy.serialize(false);
    }

    // ---- BIP143 ----

    /** The BIP143 digest of input {@code index}, spending {@code amount} satoshi with {@code scriptCode}. */
    public byte[] bip143Digest(int index, byte[] scriptCode, long amount, int sighashType) {
        ByteArrayOutputStream prevouts = new ByteArrayOutputStream();
        ByteArrayOutputStream sequences = new ByteArrayOutputStream();
        for (Input in : inputs) {
            prevouts.write(in.prevHash, 0, 32);
            u32(prevouts, in.index);
            u32(sequences, in.sequence);
        }
        ByteArrayOutputStream outs = new ByteArrayOutputStream();
        for (Output o : outputs) {
            u64(outs, o.value);
            varBytes(outs, o.script);
        }

        Input in = inputs.get(index);
        ByteArrayOutputStream pre = new ByteArrayOutputStream();
        u32(pre, version);
        write(pre, Sha256Hash.hashTwice(prevouts.toByteArray()));
        write(pre, Sha256Hash.hashTwice(sequences.toByteArray()));
        pre.write(in.prevHash, 0, 32);
        u32(pre, in.index);
        varBytes(pre, scriptCode);
        u64(pre, amount);
        u32(pre, in.sequence);
        write(pre, Sha256Hash.hashTwice(outs.toByteArray()));
        u32(pre, locktime);
        u32(pre, sighashType & 0xffffffffL);
        return Sha256Hash.hashTwice(pre.toByteArray());
    }

    /** The P2PKH script of a 20-byte hash: the scriptCode of a P2WPKH input (BIP143). */
    public static byte[] p2pkhScript(byte[] hash160) {
        byte[] s = new byte[25];
        s[0] = 0x76;
        s[1] = (byte) 0xa9;
        s[2] = 20;
        System.arraycopy(hash160, 0, s, 3, 20);
        s[23] = (byte) 0x88;
        s[24] = (byte) 0xac;
        return s;
    }

    /** The P2WPKH output script of a 20-byte hash: OP_0 &lt;hash&gt;. */
    public static byte[] p2wpkhScript(byte[] hash160) {
        byte[] s = new byte[22];
        s[0] = 0x00;
        s[1] = 20;
        System.arraycopy(hash160, 0, s, 2, 20);
        return s;
    }

    /** The legacy (pre-SegWit) digest of input {@code index}, locked by {@code scriptCode}. */
    public byte[] legacyDigest(int index, byte[] scriptCode, int sighashType) {
        SegwitTx copy = parse(serialize(false));
        for (int j = 0; j < copy.inputs.size(); j++) {
            Input in = copy.inputs.get(j);
            in.scriptSig = j == index ? scriptCode : new byte[0];
            in.witness = new ArrayList<>();
        }
        ByteArrayOutputStream pre = new ByteArrayOutputStream();
        write(pre, copy.serialize(false));
        u32(pre, sighashType & 0xffffffffL);
        return Sha256Hash.hashTwice(pre.toByteArray());
    }

    /** Signs every input of {@code unsignedTx} as a P2WPKH coin of {@code prikey}; see {@link #signBtc}. */
    public static String signP2wpkh(byte[] unsignedTx, long[] amounts, byte[] prikey) {
        return signBtc(unsignedTx, amounts, null, prikey);
    }

    /**
     * Signs every input of {@code unsignedTx} as a coin of {@code prikey}, with SIGHASH_ALL and
     * deterministic (RFC 6979) low-S ECDSA in DER:
     * a P2WPKH (bc1q…) input with the BIP143 digest and the witness {@code [signature, pubkey]};
     * a classic P2PKH (1…) input, where {@code legacy[i]}, with the legacy digest and the
     * scriptSig {@code <signature> <pubkey>}. {@code amounts} are the inputs' values in satoshi,
     * in order; BIP143 commits to them, the legacy digest doesn't (check them before).
     * Returns the hex, BIP144 when any input is SegWit.
     */
    public static String signBtc(byte[] unsignedTx, long[] amounts, boolean[] legacy, byte[] prikey) {
        SegwitTx tx = parse(unsignedTx);
        int n = tx.inputs.size();
        if (amounts == null || amounts.length != n || (legacy != null && legacy.length != n)) {
            throw new IllegalArgumentException("One amount and kind per input is needed");
        }
        ECKey key = ECKey.fromPrivate(prikey, true);
        byte[] pubkey = key.getPubKey();
        byte[] scriptCode = p2pkhScript(Utils.sha256hash160(pubkey));
        // Every digest is of the unsigned TX: signing one input never changes another's.
        SegwitTx unsigned = parse(unsignedTx);
        for (int i = 0; i < n; i++) {
            if (amounts[i] <= 0) throw new IllegalArgumentException("Input " + i + " has no amount");
            boolean classic = legacy != null && legacy[i];
            byte[] digest = classic
                    ? unsigned.legacyDigest(i, scriptCode, SIGHASH_ALL)
                    : unsigned.bip143Digest(i, scriptCode, amounts[i], SIGHASH_ALL);
            byte[] der = key.sign(Sha256Hash.wrap(digest)).encodeToDER();
            byte[] sig = Arrays.copyOf(der, der.length + 1);
            sig[der.length] = SIGHASH_ALL;
            Input in = tx.inputs.get(i);
            in.witness = new ArrayList<>();
            if (classic) {
                ByteArrayOutputStream ss = new ByteArrayOutputStream();
                varBytes(ss, sig);    // pushes of up to 75 bytes: the length is the opcode
                varBytes(ss, pubkey);
                in.scriptSig = ss.toByteArray();
            } else {
                in.scriptSig = new byte[0];
                in.witness.add(sig);
                in.witness.add(pubkey);
            }
        }
        return Hex.toHex(tx.serialize(true));
    }

    // ---- Bytes ----

    static byte[] reversed(byte[] b) {
        byte[] r = new byte[b.length];
        for (int i = 0; i < b.length; i++) r[i] = b[b.length - 1 - i];
        return r;
    }

    private static void write(ByteArrayOutputStream out, byte[] b) {
        out.write(b, 0, b.length);
    }

    private static void u32(ByteArrayOutputStream out, long v) {
        for (int i = 0; i < 4; i++) out.write((int) (v >>> (8 * i)) & 0xff);
    }

    private static void u64(ByteArrayOutputStream out, long v) {
        for (int i = 0; i < 8; i++) out.write((int) (v >>> (8 * i)) & 0xff);
    }

    private static void varInt(ByteArrayOutputStream out, long n) {
        if (n < 0xfd) {
            out.write((int) n);
        } else if (n <= 0xffff) {
            out.write(0xfd);
            out.write((int) n & 0xff);
            out.write((int) (n >>> 8) & 0xff);
        } else {
            out.write(0xfe);
            u32(out, n);
        }
    }

    private static void varBytes(ByteArrayOutputStream out, byte[] b) {
        varInt(out, b.length);
        write(out, b);
    }

    private static final class Reader {
        final byte[] b;
        int p;

        Reader(byte[] b) {
            this.b = b;
        }

        int remaining() {
            return b.length - p;
        }

        void need(long n) {
            if (n < 0 || n > remaining()) throw new IllegalArgumentException("Transaction is incomplete");
        }

        byte[] take(long n) {
            need(n);
            byte[] r = Arrays.copyOfRange(b, p, p + (int) n);
            p += (int) n;
            return r;
        }

        long u32() {
            need(4);
            long v = (b[p] & 0xffL) | (b[p + 1] & 0xffL) << 8 | (b[p + 2] & 0xffL) << 16 | (b[p + 3] & 0xffL) << 24;
            p += 4;
            return v;
        }

        long u64() {
            long lo = u32();
            long hi = u32();
            if (hi >= 0x80000000L) throw new IllegalArgumentException("Value out of range");
            return lo | hi << 32;
        }

        long varInt() {
            need(1);
            int first = b[p++] & 0xff;
            if (first < 0xfd) return first;
            if (first == 0xfd) {
                need(2);
                long v = (b[p] & 0xffL) | (b[p + 1] & 0xffL) << 8;
                p += 2;
                return v;
            }
            if (first == 0xfe) return u32();
            throw new IllegalArgumentException("Count too large");
        }

        /** A length that must fit in what is left. */
        long varLen() {
            long n = varInt();
            need(n);
            return n;
        }
    }
}
