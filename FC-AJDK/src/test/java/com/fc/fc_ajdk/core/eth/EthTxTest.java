package com.fc.fc_ajdk.core.eth;

import com.fc.fc_ajdk.core.fch.RawTxInfo;
import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.ECKey;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ETH, USDT and USDC requests: unsigned EIP-1559 TXs from MyCoins. The signed bytes below are
 * from MyCoins' own signer ({@code signEthTransaction}, __tests__/coins/eth-safe.test.ts) for
 * the same key and TX; Safe must produce exactly them.
 */
class EthTxTest {
    static final byte[] PRIKEY = Hex.fromHex("1111111111111111111111111111111111111111111111111111111111111111");
    static final String FROM = "0x19E7E376E7C213B7E7e7e46cc70A5dD086DAff2A";
    static final String TO = "0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed";
    static final String ETH_HASH = "0x69ee37663e64bebd816e7c42a3f7d6a2239fe1d6036f847727a0e55c6aa6c83e";
    static final String USDT_HASH = "0xca788c4925d1abef9f6db5d6a185e89c98385ce2a148508fa8ea31f3c6188dc1";
    static final String ETH_UNSIGNED = "02ef01078459682f008509502f9000825208945aaeb6053f3e94c9b9a09f33669435e7ef1beaed872bb2c8eabcc00080" +
            "c0";
    static final String ETH_SIGNED = "02f87201078459682f008509502f9000825208945aaeb6053f3e94c9b9a09f33669435e7ef1beaed872bb2c8eabcc000" +
            "80c080a050992aab431d0bd35563d2af032fee9e0bedab5b427e1640cef80310b3f833c6a038ee8195070c4f5c873737" +
            "598d6667ffb10065fd020aab793c2231101ea4b5d9";
    static final String USDT_UNSIGNED = "02f86d01088459682f008509502f900082fde894dac17f958d2ee523a2206206994597c13d831ec780b844a9059cbb00" +
            "00000000000000000000005aaeb6053f3e94c9b9a09f33669435e7ef1beaed0000000000000000000000000000000000" +
            "000000000000000000000000bc4b20c0";
    static final String USDT_SIGNED = "02f8b001088459682f008509502f900082fde894dac17f958d2ee523a2206206994597c13d831ec780b844a9059cbb00" +
            "00000000000000000000005aaeb6053f3e94c9b9a09f33669435e7ef1beaed0000000000000000000000000000000000" +
            "000000000000000000000000bc4b20c001a09f59f2ff84da8ee24a823295de7c4ff86b553f0ee62129d29b87847eba1f" +
            "5b49a028736b0747934c21100caa5fa5c43e637842362a9746c399f216eca8fb4c990d";

    static final long GWEI = 1_000_000_000L;

    /** An unsigned type-2 TX with these fields, as hex. */
    static String unsigned(long chainId, long nonce, long prio, long max, long gas, byte[] to, BigInteger value,
                           byte[] data, List<Object> accessList) {
        List<Object> items = new ArrayList<>();
        items.add(n(BigInteger.valueOf(chainId)));
        items.add(n(BigInteger.valueOf(nonce)));
        items.add(n(BigInteger.valueOf(prio)));
        items.add(n(BigInteger.valueOf(max)));
        items.add(n(BigInteger.valueOf(gas)));
        items.add(to);
        items.add(n(value));
        items.add(data);
        items.add(accessList);
        byte[] rlp = Rlp.encode(items);
        return "02" + Hex.toHex(rlp);
    }

    static byte[] n(BigInteger v) {
        if (v.signum() == 0) return new byte[0];
        byte[] b = v.toByteArray();
        return b[0] == 0 ? Arrays.copyOfRange(b, 1, b.length) : b;
    }

    static String eth(long gas, BigInteger value, byte[] data, long max) {
        return unsigned(1, 7, GWEI * 3 / 2, max, gas, EthAddress.parse(TO), value, data, new ArrayList<>());
    }

    static byte[] transfer(String to, BigInteger amount) {
        byte[] d = new byte[68];
        System.arraycopy(EthTx.TRANSFER, 0, d, 0, 4);
        System.arraycopy(EthAddress.parse(to), 0, d, 16, 20);
        byte[] a = n(amount);
        System.arraycopy(a, 0, d, 68 - a.length, a.length);
        return d;
    }

    static String token(EthTx.Token t, long gas, BigInteger value, byte[] data) {
        return unsigned(1, 8, GWEI * 3 / 2, 40 * GWEI, gas, t.contract, value, data, new ArrayList<>());
    }

    @Test
    void addresses() {
        for (String a : new String[]{"0x5aAeb6053F3E94C9b9A09f33669435E7Ef1BeAed",
                "0xfB6916095ca1df60bB79Ce92cE3Ea74c37c5d359", "0xdbF03B407c01E7cD3CBea99509d93f8DDDC8C6FB",
                "0xD1220A0cf47c7B9Be7A2E6BA89F429762e7b9aDb"}) {
            assertEquals(a, EthAddress.checksum(EthAddress.parse(a.toLowerCase())));
            assertNotNull(EthAddress.parse(a));
        }
        assertNull(EthAddress.parse(TO.replace('a', 'A'))); // wrong checksum
        assertNull(EthAddress.parse("0x1234"));
        byte[] two = new byte[32]; // bitcoinj refuses private key 1; key 2's address is as well known
        two[31] = 2;
        assertEquals("0x2B5AD5c4795c026514f8317c7a215E218DcCD6cF",
                EthAddress.checksum(EthAddress.fromPubkey(ECKey.fromPrivate(two).getPubKey())));
        assertEquals(FROM, EthAddress.checksum(EthAddress.fromPubkey(ECKey.fromPrivate(PRIKEY).getPubKey())));
    }

    @Test
    void rlp() {
        assertEquals("80", Hex.toHex(Rlp.encode(new byte[0])));
        assertEquals("7f", Hex.toHex(Rlp.encode(new byte[]{0x7f})));
        assertEquals("8180", Hex.toHex(Rlp.encode(new byte[]{(byte) 0x80})));
        assertEquals("c0", Hex.toHex(Rlp.encode(new ArrayList<>())));
        assertEquals("83646f67", Hex.toHex(Rlp.encode("dog".getBytes())));
        byte[] long56 = new byte[56];
        assertEquals("b838", Hex.toHex(Rlp.encode(long56)).substring(0, 4));
        // Non-canonical encodings and junk are refused.
        assertThrows(IllegalArgumentException.class, () -> Rlp.decode(Hex.fromHex("817f")));
        assertThrows(IllegalArgumentException.class, () -> Rlp.decode(Hex.fromHex("b80141")));
        assertThrows(IllegalArgumentException.class, () -> Rlp.decode(Hex.fromHex("8001")));
        assertThrows(IllegalArgumentException.class, () -> Rlp.decode(Hex.fromHex("83646f")));
    }

    @Test
    void signsMyCoinsEthTransfer() {
        EthTx tx = EthTx.parseUnsigned(ETH_UNSIGNED);
        assertNull(tx.check());
        assertNull(tx.token());
        assertEquals(TO, EthAddress.checksum(tx.recipient()));
        assertEquals("0.0123 ETH", tx.amountText());
        assertEquals(BigInteger.valueOf(7), tx.nonce);
        assertEquals("0.00084", EthTx.ether(tx.maxFee())); // 21000 x 40 gwei
        String signed = tx.sign(PRIKEY);
        assertEquals(ETH_SIGNED, signed);
        assertEquals(ETH_HASH, EthTx.txHash(signed));
        assertEquals(ETH_UNSIGNED, EthTx.unsignedOf(signed));
        assertEquals(FROM, EthAddress.checksum(EthTx.signer(signed)));
    }

    @Test
    void signsMyCoinsUsdtTransfer() {
        EthTx tx = EthTx.parseUnsigned(USDT_UNSIGNED);
        assertNull(tx.check());
        assertEquals(EthTx.Token.USDT, tx.token());
        assertEquals(TO, EthAddress.checksum(tx.recipient()));
        assertEquals("12.34 USDT", tx.amountText());
        assertEquals("0.0026", EthTx.ether(tx.maxFee())); // 65000 x 40 gwei
        String signed = tx.sign(PRIKEY);
        assertEquals(USDT_SIGNED, signed); // yParity 1, where the ETH one is 0
        assertEquals(USDT_HASH, EthTx.txHash(signed));
        assertEquals(FROM, EthAddress.checksum(EthTx.signer(signed)));
    }

    /** The request JSON MyCoins' buildSafeEthRequest writes, as Safe's import reads it. */
    @Test
    void readsMyCoinsRequestJson() {
        String json = "{\"ver\":\"2\",\"chain\":\"ETH\",\"sender\":\"" + FROM + "\",\"unsignedTx\":\"" + USDT_UNSIGNED + "\"}";
        RawTxInfo r = RawTxInfo.fromJson(json, RawTxInfo.class);
        assertEquals(EthTx.CHAIN, r.getChain());
        assertEquals(FROM, r.getSender());
        EthTx tx = EthTx.parseUnsigned(r.getUnsignedTx());
        assertNull(tx.check());
        assertEquals(USDT_SIGNED, tx.sign(PRIKEY));
    }

    @Test
    void usdcTransfer() {
        EthTx tx = EthTx.parseUnsigned(token(EthTx.Token.USDC, 65000, BigInteger.ZERO, transfer(TO, BigInteger.valueOf(5_000_000))));
        assertNull(tx.check());
        assertEquals("5 USDC", tx.amountText());
        assertEquals(FROM, EthAddress.checksum(EthTx.signer(tx.sign(PRIKEY))));
    }

    @Test
    void refusesWhatIsNotAPlainTransfer() {
        BigInteger amount = new BigInteger("12300000000000000");
        byte[] none = new byte[0];
        assertEquals(EthTx.Problem.WRONG_CHAIN, EthTx.parseUnsigned(
                unsigned(5, 7, GWEI, 40 * GWEI, 21000, EthAddress.parse(TO), amount, none, new ArrayList<>())).check());
        List<Object> al = new ArrayList<>();
        al.add(new ArrayList<>());
        assertEquals(EthTx.Problem.ACCESS_LIST, EthTx.parseUnsigned(
                unsigned(1, 7, GWEI, 40 * GWEI, 21000, EthAddress.parse(TO), amount, none, al)).check());
        assertEquals(EthTx.Problem.NO_RECIPIENT, EthTx.parseUnsigned(
                unsigned(1, 7, GWEI, 40 * GWEI, 53000, new byte[0], amount, Hex.fromHex("6000"), new ArrayList<>())).check());
        assertEquals(EthTx.Problem.NO_RECIPIENT, EthTx.parseUnsigned(
                unsigned(1, 7, GWEI, 40 * GWEI, 21000, new byte[20], amount, none, new ArrayList<>())).check());
        assertEquals(EthTx.Problem.ZERO_AMOUNT, EthTx.parseUnsigned(eth(21000, BigInteger.ZERO, none, 40 * GWEI)).check());
        // Data to an address that isn't USDT or USDC: an unknown contract call.
        assertEquals(EthTx.Problem.UNKNOWN_CALL, EthTx.parseUnsigned(eth(65000, BigInteger.ZERO, transfer(TO, amount), 40 * GWEI)).check());
        // approve(address,uint256) on USDT.
        byte[] approve = transfer(TO, amount);
        System.arraycopy(Hex.fromHex("095ea7b3"), 0, approve, 0, 4);
        assertEquals(EthTx.Problem.UNKNOWN_CALL, EthTx.parseUnsigned(token(EthTx.Token.USDT, 65000, BigInteger.ZERO, approve)).check());
        // ETH value sent along with a token transfer.
        assertEquals(EthTx.Problem.UNKNOWN_CALL, EthTx.parseUnsigned(
                token(EthTx.Token.USDT, 65000, BigInteger.ONE, transfer(TO, amount))).check());
        // Extra calldata after the transfer.
        byte[] longer = Arrays.copyOf(transfer(TO, amount), 100);
        assertEquals(EthTx.Problem.UNKNOWN_CALL, EthTx.parseUnsigned(token(EthTx.Token.USDT, 65000, BigInteger.ZERO, longer)).check());
        // A token transfer of 0, or to the zero address.
        assertEquals(EthTx.Problem.ZERO_AMOUNT, EthTx.parseUnsigned(
                token(EthTx.Token.USDT, 65000, BigInteger.ZERO, transfer(TO, BigInteger.ZERO))).check());
        assertEquals(EthTx.Problem.NO_RECIPIENT, EthTx.parseUnsigned(
                token(EthTx.Token.USDT, 65000, BigInteger.ZERO, transfer("0x" + "00".repeat(20), amount))).check());
    }

    @Test
    void refusesBadGasAndFees() {
        BigInteger amount = new BigInteger("12300000000000000");
        byte[] none = new byte[0];
        assertEquals(EthTx.Problem.GAS_LIMIT, EthTx.parseUnsigned(eth(20999, amount, none, 40 * GWEI)).check());
        assertEquals(EthTx.Problem.GAS_LIMIT, EthTx.parseUnsigned(eth(100001, amount, none, 40 * GWEI)).check());
        assertEquals(EthTx.Problem.GAS_LIMIT, EthTx.parseUnsigned(
                token(EthTx.Token.USDT, 200001, BigInteger.ZERO, transfer(TO, amount))).check());
        // Priority fee above the max fee.
        assertEquals(EthTx.Problem.BAD_FEE, EthTx.parseUnsigned(eth(21000, amount, none, GWEI)).check());
        // 21000 x 3000 gwei = 0.063 ETH, above the 0.05 ETH cap.
        assertEquals(EthTx.Problem.FEE_TOO_HIGH, EthTx.parseUnsigned(eth(21000, amount, none, 3000 * GWEI)).check());
        assertNull(EthTx.parseUnsigned(eth(21000, amount, none, 2000 * GWEI)).check()); // 0.042 ETH
    }

    @Test
    void parserRejectsJunk() {
        assertThrows(IllegalArgumentException.class, () -> EthTx.parseUnsigned(ETH_UNSIGNED.substring(2))); // no type byte
        assertThrows(IllegalArgumentException.class, () -> EthTx.parseUnsigned(ETH_UNSIGNED + "00"));
        assertThrows(IllegalArgumentException.class, () -> EthTx.parseUnsigned(ETH_SIGNED)); // 12 fields
        assertThrows(IllegalArgumentException.class, () -> EthTx.parseUnsigned("01" + ETH_UNSIGNED.substring(2)));
        assertThrows(IllegalArgumentException.class, () -> EthTx.parseUnsigned("zz"));
        // A leading zero in an integer field (nonce 0x0007 instead of 0x07).
        String padded = unsigned(1, 7, GWEI, 40 * GWEI, 21000, EthAddress.parse(TO), BigInteger.ONE, new byte[0], new ArrayList<>());
        String bad = padded.replaceFirst("0107", "01820007");
        assertThrows(IllegalArgumentException.class, () -> EthTx.parseUnsigned(bad));
    }
}
