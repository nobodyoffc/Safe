package com.fc.fc_ajdk.core.eth;

import com.fc.fc_ajdk.core.crypto.Hash;
import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.ECKey;
import org.bitcoinj.core.Sha256Hash;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * An Ethereum mainnet EIP-1559 (type 2) transaction as MyCoins sends it to Safe: the unsigned
 * payload {@code 0x02 || rlp([chainId, nonce, maxPriorityFeePerGas, maxFeePerGas, gasLimit, to,
 * value, data, accessList])}. Everything Safe shows is read from these bytes, and Safe signs
 * their keccak256. Safe signs two kinds only (plan, rule 5):
 * <ul>
 *   <li>an ETH transfer: no data, a value above 0;</li>
 *   <li>a USDT or USDC transfer: {@code to} is the token contract, value 0, data is
 *       {@code transfer(address,uint256)} and nothing else.</li>
 * </ul>
 */
public final class EthTx {

    /** Wire name in {@code RawTxInfo.chain}; USDT and USDC transfers are ETH TXs too. */
    public static final String CHAIN = "ETH";
    public static final long CHAIN_ID = 1;
    public static final byte TYPE = 0x02;

    /** An ERC-20 token Safe knows: its symbol, contract and decimals. */
    public enum Token {
        USDT("USDT", "0xdAC17F958D2ee523a2206206994597C13D831ec7", 6),
        USDC("USDC", "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48", 6);

        public final String symbol;
        public final byte[] contract;
        public final int decimals;

        Token(String symbol, String contract, int decimals) {
            this.symbol = symbol;
            this.contract = EthAddress.parse(contract);
            this.decimals = decimals;
        }

        static Token of(byte[] contract) {
            for (Token t : values()) if (Arrays.equals(t.contract, contract)) return t;
            return null;
        }
    }

    /** transfer(address,uint256): the first 4 bytes of keccak256 of that signature. */
    static final byte[] TRANSFER = {(byte) 0xa9, 0x05, (byte) 0x9c, (byte) 0xbb};

    /** Gas limits Safe signs: an ETH transfer needs 21000, a token transfer ~35000–65000. */
    public static final long MIN_GAS = 21_000;
    public static final long MAX_GAS_ETH = 100_000;
    public static final long MAX_GAS_TOKEN = 200_000;
    /** The most a TX may cost in gas, gasLimit × maxFeePerGas: 0.05 ETH, a cap on mistakes. */
    public static final BigInteger MAX_FEE_WEI = new BigInteger("50000000000000000");

    /** Why Safe won't sign an ETH request. */
    public enum Problem {
        MALFORMED, WRONG_CHAIN, ACCESS_LIST, NO_RECIPIENT, ZERO_AMOUNT, UNKNOWN_CALL, GAS_LIMIT, BAD_FEE, FEE_TOO_HIGH
    }

    public final BigInteger chainId;
    public final BigInteger nonce;
    public final BigInteger maxPriorityFeePerGas;
    public final BigInteger maxFeePerGas;
    public final BigInteger gasLimit;
    /** The address the TX calls: the payee of ETH, or the token contract. */
    public final byte[] to;
    public final BigInteger value;
    public final byte[] data;
    private final List<Object> accessList;
    private final byte[] unsigned;

    private EthTx(List<Object> items, byte[] unsigned) {
        this.chainId = uint(items.get(0));
        this.nonce = uint(items.get(1));
        this.maxPriorityFeePerGas = uint(items.get(2));
        this.maxFeePerGas = uint(items.get(3));
        this.gasLimit = uint(items.get(4));
        this.to = bytes(items.get(5));
        this.value = uint(items.get(6));
        this.data = bytes(items.get(7));
        if (!(items.get(8) instanceof List)) throw new IllegalArgumentException("Access list is not a list");
        @SuppressWarnings("unchecked") List<Object> al = (List<Object>) items.get(8);
        this.accessList = al;
        this.unsigned = unsigned;
    }

    /** Parses the unsigned payload; throws IllegalArgumentException if it isn't one. */
    public static EthTx parseUnsigned(String hex) {
        byte[] b = fromHex(hex);
        if (b.length < 2 || b[0] != TYPE) throw new IllegalArgumentException("Not an EIP-1559 (type 2) TX");
        Object item = Rlp.decode(Arrays.copyOfRange(b, 1, b.length));
        if (!(item instanceof List) || ((List<?>) item).size() != 9) {
            throw new IllegalArgumentException("An unsigned EIP-1559 TX has 9 fields");
        }
        @SuppressWarnings("unchecked") List<Object> items = (List<Object>) item;
        return new EthTx(items, b);
    }

    /** The unsigned payload of a signed type-2 TX (its first 9 fields); throws if it isn't one. */
    public static String unsignedOf(String signedHex) {
        byte[] b = fromHex(signedHex);
        if (b.length < 2 || b[0] != TYPE) throw new IllegalArgumentException("Not an EIP-1559 (type 2) TX");
        Object item = Rlp.decode(Arrays.copyOfRange(b, 1, b.length));
        if (!(item instanceof List) || ((List<?>) item).size() != 12) {
            throw new IllegalArgumentException("A signed EIP-1559 TX has 12 fields");
        }
        @SuppressWarnings("unchecked") List<Object> items = (List<Object>) item;
        byte[] rlp = Rlp.encode(new ArrayList<>(items.subList(0, 9)));
        return Hex.toHex(withType(rlp));
    }

    /** Null if Safe signs it, else why not. */
    public Problem check() {
        if (!BigInteger.valueOf(CHAIN_ID).equals(chainId)) return Problem.WRONG_CHAIN;
        if (!accessList.isEmpty()) return Problem.ACCESS_LIST;
        if (to.length != 20) return Problem.NO_RECIPIENT; // empty `to` would create a contract
        Token token = token();
        long maxGas;
        if (data.length == 0) {
            if (value.signum() <= 0) return Problem.ZERO_AMOUNT;
            if (isZero(to)) return Problem.NO_RECIPIENT;
            maxGas = MAX_GAS_ETH;
        } else {
            if (token == null || value.signum() != 0 || data.length != 68) return Problem.UNKNOWN_CALL;
            if (!Arrays.equals(Arrays.copyOfRange(data, 0, 4), TRANSFER)) return Problem.UNKNOWN_CALL;
            for (int i = 4; i < 16; i++) if (data[i] != 0) return Problem.UNKNOWN_CALL; // address is 20 bytes
            if (isZero(recipient())) return Problem.NO_RECIPIENT;
            if (amount().signum() <= 0) return Problem.ZERO_AMOUNT;
            maxGas = MAX_GAS_TOKEN;
        }
        if (gasLimit.compareTo(BigInteger.valueOf(MIN_GAS)) < 0 || gasLimit.compareTo(BigInteger.valueOf(maxGas)) > 0) {
            return Problem.GAS_LIMIT;
        }
        if (maxFeePerGas.signum() <= 0 || maxPriorityFeePerGas.compareTo(maxFeePerGas) > 0) return Problem.BAD_FEE;
        if (maxFee().compareTo(MAX_FEE_WEI) > 0) return Problem.FEE_TOO_HIGH;
        return null;
    }

    /** USDT or USDC when this is a token transfer, else null. */
    public Token token() {
        return data.length == 0 ? null : Token.of(to);
    }

    /** Who gets paid: {@code to} for ETH, the transfer's address for a token. */
    public byte[] recipient() {
        return data.length == 0 ? to : Arrays.copyOfRange(data, 16, 36);
    }

    /** What is paid, in wei for ETH or the token's smallest unit. */
    public BigInteger amount() {
        return data.length == 0 ? value : new BigInteger(1, Arrays.copyOfRange(data, 36, 68));
    }

    /** "0.5 ETH" or "12.34 USDT", without trailing zeros. */
    public String amountText() {
        Token t = token();
        return t == null ? ether(value) + " ETH" : units(amount(), t.decimals) + " " + t.symbol;
    }

    /** The most this TX can cost in gas, in wei: gasLimit × maxFeePerGas. */
    public BigInteger maxFee() {
        return gasLimit.multiply(maxFeePerGas);
    }

    public static String ether(BigInteger wei) {
        return units(wei, 18);
    }

    public static String gwei(BigInteger wei) {
        return units(wei, 9);
    }

    static String units(BigInteger v, int decimals) {
        return new BigDecimal(v).movePointLeft(decimals).stripTrailingZeros().toPlainString();
    }

    /** The unsigned payload, as parsed. */
    public String unsignedHex() {
        return Hex.toHex(unsigned);
    }

    /**
     * Signs keccak256 of the unsigned payload (RFC 6979, low-S) and returns the signed TX hex:
     * {@code 0x02 || rlp([...9 fields, yParity, r, s])}.
     */
    public String sign(byte[] prikey) {
        ECKey key = ECKey.fromPrivate(prikey);
        Sha256Hash hash = Sha256Hash.wrap(Hash.sha3(unsigned));
        ECKey.ECDSASignature sig = key.sign(hash); // canonical: low S
        int recId = -1;
        for (int i = 0; i < 2; i++) {
            ECKey k = ECKey.recoverFromSignature(i, sig, hash, true);
            if (k != null && Arrays.equals(k.getPubKey(), key.getPubKey())) {
                recId = i;
                break;
            }
        }
        if (recId < 0) throw new IllegalStateException("No recovery id for the signature");
        @SuppressWarnings("unchecked")
        List<Object> items = new ArrayList<>((List<Object>) Rlp.decode(Arrays.copyOfRange(unsigned, 1, unsigned.length)));
        items.add(minimal(BigInteger.valueOf(recId)));
        items.add(minimal(sig.r));
        items.add(minimal(sig.s));
        return Hex.toHex(withType(Rlp.encode(items)));
    }

    /** The address that signed a type-2 TX, recovered from its signature; null if it doesn't recover. */
    public static byte[] signer(String signedHex) {
        byte[] b = fromHex(signedHex);
        Object item = Rlp.decode(Arrays.copyOfRange(b, 1, b.length));
        @SuppressWarnings("unchecked") List<Object> items = (List<Object>) item;
        int recId = uint(items.get(9)).intValue();
        BigInteger r = uint(items.get(10));
        BigInteger s = uint(items.get(11));
        if (recId < 0 || recId > 1) return null;
        Sha256Hash hash = Sha256Hash.wrap(Hash.sha3(fromHex(unsignedOf(signedHex))));
        ECKey k = ECKey.recoverFromSignature(recId, new ECKey.ECDSASignature(r, s), hash, false);
        return k == null ? null : EthAddress.fromPubkey(k.getPubKey());
    }

    /** The TX hash: keccak256 of the signed TX. */
    public static String txHash(String signedHex) {
        return "0x" + Hex.toHex(Hash.sha3(fromHex(signedHex)));
    }

    private static byte[] withType(byte[] rlp) {
        byte[] out = new byte[rlp.length + 1];
        out[0] = TYPE;
        System.arraycopy(rlp, 0, out, 1, rlp.length);
        return out;
    }

    private static byte[] fromHex(String hex) {
        if (hex == null) throw new IllegalArgumentException("No TX");
        String h = hex.trim();
        if (h.startsWith("0x") || h.startsWith("0X")) h = h.substring(2);
        if (!h.matches("([0-9a-fA-F]{2})+")) throw new IllegalArgumentException("Not hex");
        return Hex.fromHex(h);
    }

    private static byte[] bytes(Object item) {
        if (!(item instanceof byte[])) throw new IllegalArgumentException("Expected a byte string");
        return (byte[]) item;
    }

    /** A canonical RLP integer: big-endian, no leading zero byte, at most 32 bytes. */
    private static BigInteger uint(Object item) {
        byte[] b = bytes(item);
        if (b.length > 32) throw new IllegalArgumentException("Integer is too large");
        if (b.length > 0 && b[0] == 0) throw new IllegalArgumentException("Integer has a leading zero");
        return new BigInteger(1, b);
    }

    private static byte[] minimal(BigInteger v) {
        if (v.signum() == 0) return new byte[0];
        byte[] b = v.toByteArray();
        return b[0] == 0 ? Arrays.copyOfRange(b, 1, b.length) : b;
    }

    private static boolean isZero(byte[] b) {
        for (byte x : b) if (x != 0) return false;
        return true;
    }
}
