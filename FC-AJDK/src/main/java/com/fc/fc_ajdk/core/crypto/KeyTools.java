package com.fc.fc_ajdk.core.crypto;

import com.fc.fc_ajdk.constants.Constants;


import org.bitcoinj.core.*;
import org.bitcoinj.core.Base58;
import com.fc.fc_ajdk.utils.BytesUtils;
import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.params.MainNetParams;
import org.bouncycastle.asn1.x9.X9ECParameters;
import org.bouncycastle.crypto.params.ECDomainParameters;
import org.bouncycastle.crypto.params.ECPrivateKeyParameters;
import org.bouncycastle.crypto.params.ECPublicKeyParameters;
import org.bouncycastle.math.ec.ECCurve;
import org.bouncycastle.math.ec.ECPoint;
import org.jetbrains.annotations.NotNull;

import java.io.BufferedReader;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public class KeyTools {

    public static ECKey secretWordsToPrikey(String secretWords){
        byte[] secretBytes = secretWords.getBytes();
        byte[] hash = Hash.sha256(secretBytes);
        return ECKey.fromPrivate(hash);
    }

    public static String scriptToMultiAddr(String script) {
        byte[] scriptBytes = Hex.fromHex(script);
        byte[] b = Hash.sha256(scriptBytes);
        byte[] h = Hash.Ripemd160(b);
        return hash160ToMultiAddr(h);
    }

    public static byte[] prikeyToPubkey(byte[] prikey32Bytes) {
        ECKey eckey = ECKey.fromPrivate(prikey32Bytes);
        return eckey.getPubKey();
    }


    public static String prikeyToPubkey(String prikey) {
        //私钥如果长度为38字节，则为压缩格式。构成为：前缀80+32位私钥+压缩标志01+4位校验位。
        byte[] prikey32Bytes;
        byte[] prikeyBytes;
        byte[] suffix;
        byte[] prikeyForHash;
        byte[] hash;
        byte[] hash4;

        int len = prikey.length();

        switch (len) {
            case 64 -> prikey32Bytes = Hex.fromHex(prikey);
            case 52 -> {
                if (!(prikey.charAt(0) == 'L' || prikey.charAt(0) == 'K')) {
                    return null;
                }
                prikeyBytes = Base58.decode(prikey);
                suffix = new byte[4];
                prikeyForHash = new byte[34];
                System.arraycopy(prikeyBytes, 0, prikeyForHash, 0, 34);
                System.arraycopy(prikeyBytes, 34, suffix, 0, 4);
                hash = Hash.sha256x2(prikeyForHash);
                hash4 = new byte[4];
                System.arraycopy(hash, 0, hash4, 0, 4);
                if (!Arrays.equals(suffix, hash4)) {
                    return null;
                }
                if (prikeyForHash[0] != (byte) 0x80) {
                    return null;
                }
                prikey32Bytes = new byte[32];
                System.arraycopy(prikeyForHash, 1, prikey32Bytes, 0, 32);
            }
            case 51 -> {
                if (prikey.charAt(0) != '5') {
                    return null;
                }
                prikeyBytes = Base58.decode(prikey);
                suffix = new byte[4];
                prikeyForHash = new byte[33];
                System.arraycopy(prikeyBytes, 0, prikeyForHash, 0, 33);
                System.arraycopy(prikeyBytes, 33, suffix, 0, 4);
                hash = Hash.sha256x2(prikeyForHash);
                hash4 = new byte[4];
                System.arraycopy(hash, 0, hash4, 0, 4);
                if (!Arrays.equals(suffix, hash4)) {
                    return null;
                }
                if (prikeyForHash[0] != (byte) 0x80) {
                    return null;
                }
                prikey32Bytes = new byte[32];
                System.arraycopy(prikeyForHash, 1, prikey32Bytes, 0, 32);
            }
            default -> {
                return null;
            }
        }

        ECKey eckey = ECKey.fromPrivate(prikey32Bytes);

        String pubkey = Hex.toHex(eckey.getPubKey());

        return pubkey;
    }

    public static String prikeyToFid(byte[] prikey) {
        byte[] prikey32 = getPrikey32(prikey);
        byte[] pubkey = prikeyToPubkey(prikey32);
        return pubkeyToFchAddr(pubkey);
    }


    public static boolean isGoodFid(String addr) {
        try {
            byte[] addrBytes = Base58.decode(addr);

            byte[] suffix = new byte[4];
            byte[] addrNaked = new byte[21];

            System.arraycopy(addrBytes, 0, addrNaked, 0, 21);
            System.arraycopy(addrBytes, 21, suffix, 0, 4);

            byte[] hash = Hash.sha256x2(addrNaked);

            byte[] hash4 = new byte[4];
            System.arraycopy(hash, 0, hash4, 0, 4);

            return (addrNaked[0] == (byte) 0x23 || addrNaked[0] == (byte) 0x05) && Arrays.equals(suffix, hash4);
        } catch (Exception ignore) {
            return false;
        }
    }
    public static String getPubkeyHexUncompressed(String pubkey33) {
        String pubkey65 = KeyTools.recoverPK33ToPK65(pubkey33);
        if(pubkey65==null)return null;
        byte[] pubkeyBytes = Hex.fromHex(pubkey65);
        return Hex.toHex(pubkeyBytes);
    }
    public static String getPubkeyWifUncompressed(String pubkey33) {
        String pubkey65 = KeyTools.recoverPK33ToPK65(pubkey33);
        byte[] pubkeyBytes = Hex.fromHex(pubkey65);
        return Base58.encodeChecked(0, pubkeyBytes);
    }

    public static String getPubkeyWifCompressedWithVer0(String pubkey33) {
        byte[] pubkeyBytes = Hex.fromHex(pubkey33);
        return Base58.encodeChecked(0, pubkeyBytes);
    }

    public static String getPubkeyWifCompressedWithoutVer(String pubkey33) {
        byte[] pubkeyBytes = Hex.fromHex(pubkey33);
        return com.fc.fc_ajdk.core.crypto.Base58.encodeChecked(pubkeyBytes);
    }

    public static Map<String, String> pubkeyToAddresses(String pubkey) {

        String pubkey33;

        if (pubkey.length() == 130) {
            try {
                pubkey33 = compressPk65To33(pubkey);
            } catch (Exception e) {
                return null;
            }
        } else {
            pubkey33 = pubkey;
        }

        String fchAddr = pubkeyToFchAddr(pubkey33);
        String btcAddr = pubkeyToBtcAddr(pubkey33);
        String ethAddr = pubkeyToEthAddr(pubkey);
        String ltcAddr = pubkeyToLtcAddr(pubkey33);
        String dogeAddr = pubkeyToDogeAddr(pubkey33);
        String trxAddr = pubkeyToTrxAddr(pubkey33);
        String bchAddr = pubkeyToBchBesh32Addr(pubkey33);

        Map<String, String> map = new HashMap<>();
        map.put(Constants.FCH_ADDR, fchAddr);
        map.put(Constants.BTC_ADDR, btcAddr);
        map.put(Constants.ETH_ADDR, ethAddr);
        map.put(Constants.BCH_ADDR, bchAddr);
        map.put(Constants.LTC_ADDR, ltcAddr);
        map.put(Constants.DOGE_ADDR, dogeAddr);
        map.put(Constants.TRX_ADDR, trxAddr);

        return map;
    }

//   public static String pubkeyToBtcBech32Addr(String pubkeyHex) {
//       byte[] hash160 = pubkeyToHash160(pubkeyHex);
//       return BtcAddrConverter.hash160ToBech32(hash160);
//   }

    public static String pubkeyToBchBesh32Addr(String pubkey33) {
        byte[] pubkeyBytes = Hex.fromHex(pubkey33);
        return BchCashAddr.createCashAddr(pubkeyBytes);
    }


    public static Map<String, String> hash160ToAddresses(byte[] hash160) {
        String fchAddr = hash160ToFchAddr(hash160);
        String btcAddr = hash160ToBtcBech32Addr(hash160);
        String bchAddr = hash160ToBchBech32Addr(hash160);
        String ltcAddr = hash160ToLtcAddr(hash160);
        String dogeAddr = hash160ToDogeAddr(hash160);

        Map<String, String> map = new HashMap<>();
        map.put(Constants.FCH_ADDR, fchAddr);
        map.put(Constants.BTC_ADDR, btcAddr);
        map.put(Constants.BCH_ADDR, bchAddr);
        map.put(Constants.LTC_ADDR, ltcAddr);
        map.put(Constants.ETH_ADDR, null);
        map.put(Constants.TRX_ADDR, null);
        map.put(Constants.DOGE_ADDR, dogeAddr);

        return map;
    }

    public static Map<String, String> pubkeyToAddresses(byte[] pubkey) {
        String pubkeyStr = Hex.toHex(pubkey);
        return pubkeyToAddresses(pubkeyStr);
    }

    public static String parsePkFromUnlockScript(String hexScript) {
        byte[] bScript = Hex.fromHex(hexScript);//Hex.fromHex(hexScript);
        int sigLen = Byte.toUnsignedInt(bScript[0]);//Length of signature;
        //Skip signature/跳过签名。
        //Read pubkey./读公钥
        byte pubkeyLenB = bScript[sigLen + 1]; //公钥长度
        int pubkeyLen = Byte.toUnsignedInt(pubkeyLenB);
        byte[] pubkeyBytes = new byte[pubkeyLen];
        System.arraycopy(bScript, sigLen + 2, pubkeyBytes, 0, pubkeyLen);
        return Hex.toHex(pubkeyBytes);//Hex.toHex(pubkeyBytes);
    }

    public static String recoverPK33ToPK65(String PK33) {
        BigInteger p = new BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEFFFFFC2F", 16);
        BigInteger e = new BigInteger("3", 16);
        BigInteger one = new BigInteger("1", 16);
        BigInteger two = new BigInteger("2", 16);
        BigInteger four = new BigInteger("4", 16);
        BigInteger seven = new BigInteger("7", 16);
        String prefix = PK33.substring(0, 2);

        if (prefix.equals("02") || prefix.equals("03")) {
            BigInteger x = new BigInteger(PK33.substring(2), 16);
            BigInteger ySq = (x.modPow(e, p).add(seven)).mod(p);
            BigInteger y = ySq.modPow(p.add(one).divide(four), p);

            if (!(y.mod(two).equals(new BigInteger(prefix, 16).mod(two)))) {
                y = p.subtract(y);
            }

            byte[] yByteArray = y.toByteArray();

            // Ensuring y is always exactly 32 bytes
            byte[] yBytes = new byte[32];
            if (yByteArray.length == 33) {
                System.arraycopy(yByteArray, 1, yBytes, 0, 32);
            } else {
                System.arraycopy(yByteArray, 0, yBytes, 32 - yByteArray.length, yByteArray.length);
            }

            return "04" + PK33.substring(2) + Hex.toHex(yBytes);
        } else {
            return null;
        }
    }

    public static byte[] recoverPK33ToPK65(byte[] PK33) {
        String str = Hex.toHex(PK33);
        String pubkey65 = recoverPK33ToPK65(str);
        if (pubkey65 != null)
            return Hex.fromHex(pubkey65);
        else return null;
    }

    public static String compressPk65To33(String pk64_65) {
        String publicKey;
        if (pk64_65.length() == 130 && pk64_65.startsWith("04")) {
            publicKey = pk64_65.substring(2);
        } else if (pk64_65.length() == 128) {
            publicKey = pk64_65;
        } else {
            return null;
        }
        String keyX = publicKey.substring(0, publicKey.length() / 2);
        String keyY = publicKey.substring(publicKey.length() / 2);
        String y_d = keyY.substring(keyY.length() - 1);
        String header;
        if ((Integer.parseInt(y_d, 16) & 1) == 0) {
            header = "02";
        } else {
            header = "03";
        }
        return header + keyX;
    }

    public static String compressPK65ToPK33(byte[] bytesPK65) {
        byte[] pk33 = new byte[33];
        byte[] y = new byte[32];
        System.arraycopy(bytesPK65, 1, pk33, 1, 32);
        System.arraycopy(bytesPK65, 33, y, 0, 32);
        BigInteger Y = new BigInteger(y);
        BigInteger TWO = new BigInteger("2");
        BigInteger ZERO = new BigInteger("0");
        if (Y.mod(TWO).equals(ZERO)) {
            pk33[0] = 0x02;
        } else {
            pk33[0] = 0x03;
        }
        return BytesUtils.bytesToHexStringLE(BytesUtils.invertArray(pk33));
    }

    public static String hash160ToFchAddr(String hash160Hex) {

        byte[] b = Hex.fromHex(hash160Hex);

        byte[] d = {0x23};
        byte[] e = new byte[21];
        System.arraycopy(d, 0, e, 0, 1);
        System.arraycopy(b, 0, e, 1, 20);

        byte[] c = Hash.sha256x2(e);
        byte[] f = new byte[4];
        System.arraycopy(c, 0, f, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(e, f);

        return Base58.encode(addrRaw);
    }

    public static String hash160ToFchAddr(byte[] hash160Bytes) {

        byte[] prefixForFch = {0x23};
        byte[] hash160WithPrefix = new byte[21];
        System.arraycopy(prefixForFch, 0, hash160WithPrefix, 0, 1);
        System.arraycopy(hash160Bytes, 0, hash160WithPrefix, 1, 20);


        byte[] hashWithPrefix = Hash.sha256x2(hash160WithPrefix);
        byte[] checkHash = new byte[4];
        System.arraycopy(hashWithPrefix, 0, checkHash, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(hash160WithPrefix, checkHash);

        return Base58.encode(addrRaw);
    }

    public static byte[] addrToHash160(String addr) {

        byte[] addrBytes = Base58.decode(addr);
        byte[] hash160Bytes = new byte[20];
        System.arraycopy(addrBytes, 1, hash160Bytes, 0, 20);
        return hash160Bytes;
    }

    public static String hash160ToBtcBech32Addr(String hash160Hex) {
        return BtcAddrConverter.hash160ToBech32(Hex.fromHex(hash160Hex));
    }

   public static String hash160ToBtcBech32Addr(byte[] hash160Bytes) {
       return BtcAddrConverter.hash160ToBech32(hash160Bytes);
   }

    public static String hash160ToBchBech32Addr(String hash160Hex) {
        byte[] b = Hex.fromHex(hash160Hex);
        byte[] d = {0x00};
        byte[] addrRaw = hash160ToAddrBytes(b,d);
        return Bech32Address.encode("bitcoincash", addrRaw);
    }

    public static String hash160ToBchBech32Addr(byte[] hash160Bytes) {
        return BchCashAddr.hash160ToCashAddr(hash160Bytes);
    }

    private static byte[] hash160ToAddrBytes(byte[] hash160Bytes, byte[] prefix) {
        byte[] e = new byte[21];
        System.arraycopy(prefix, 0, e, 0, 1);
        System.arraycopy(hash160Bytes, 0, e, 1, 20);

        byte[] c = Hash.sha256x2(e);
        byte[] f = new byte[4];
        System.arraycopy(c, 0, f, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(e, f);
        return addrRaw;
    }

    public static String hash160ToDogeAddr(String hash160Hex) {

        byte[] b = Hex.fromHex(hash160Hex);

        byte[] d = {0x1e};
        byte[] e = new byte[21];
        System.arraycopy(d, 0, e, 0, 1);
        System.arraycopy(b, 0, e, 1, 20);

        byte[] c = Hash.sha256x2(e);
        byte[] f = new byte[4];
        System.arraycopy(c, 0, f, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(e, f);

        return Base58.encode(addrRaw);
    }

    public static String hash160ToDogeAddr(byte[] hash160Bytes) {
        byte[] d = {0x1e};
        byte[] e = new byte[21];
        System.arraycopy(d, 0, e, 0, 1);
        System.arraycopy(hash160Bytes, 0, e, 1, 20);

        byte[] c = Hash.sha256x2(e);
        byte[] f = new byte[4];
        System.arraycopy(c, 0, f, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(e, f);

        return Base58.encode(addrRaw);
    }

    public static String hash160ToLtcAddr(String hash160Hex) {

        byte[] b = Hex.fromHex(hash160Hex);

        byte[] d = {0x30};
        byte[] e = new byte[21];
        System.arraycopy(d, 0, e, 0, 1);
        System.arraycopy(b, 0, e, 1, 20);

        byte[] c = Hash.sha256x2(e);
        byte[] f = new byte[4];
        System.arraycopy(c, 0, f, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(e, f);

        return Base58.encode(addrRaw);
    }

    public static String hash160ToLtcAddr(byte[] hash160Bytes) {

        byte[] d = {0x30};
        byte[] e = new byte[21];
        System.arraycopy(d, 0, e, 0, 1);
        System.arraycopy(hash160Bytes, 0, e, 1, 20);

        byte[] c = Hash.sha256x2(e);
        byte[] f = new byte[4];
        System.arraycopy(c, 0, f, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(e, f);

        return Base58.encode(addrRaw);
    }

    public static String hash160ToMultiAddr(byte[] hash160Bytes) {
        byte[] d = {0x05};
        byte[] e = new byte[21];
        System.arraycopy(d, 0, e, 0, 1);
        System.arraycopy(hash160Bytes, 0, e, 1, 20);

        byte[] c = Hash.sha256x2(e);
        byte[] f = new byte[4];
        System.arraycopy(c, 0, f, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(e, f);

        return Base58.encode(addrRaw);
    }

    public static String hash160ToBtcAddr(String hash160Hex) {

        byte[] b = Hex.fromHex(hash160Hex);
        byte[] d = {0x00};

        byte[] addrRaw = hash160ToAddrBytes(b,d);

        return Base58.encode(addrRaw);
    }

    public static String hash160ToBtcAddr(byte[] hash160Bytes) {
        byte[] d = {0x00};
        byte[] addrRaw = hash160ToAddrBytes(hash160Bytes,d);

        return Base58.encode(addrRaw);
    }

    public static String pubkeyToFchAddr(String a) {
        byte[] h = pubkeyToHash160(Hex.fromHex(a));
        return hash160ToFchAddr(h);
    }
    
    private static byte[] pubkeyToHash160(String a) {
        return pubkeyToHash160(Hex.fromHex(a));
    }

    private static byte[] pubkeyToHash160(byte[] pubkeyBytes) {
        byte[] b = Hash.sha256(pubkeyBytes);
        byte[] h = Hash.Ripemd160(b);
        return h;
    }

    public static String pubkeyToFchAddr(byte[] a) {
        byte[] b = Hash.sha256(a);
        byte[] h = Hash.Ripemd160(b);
        return hash160ToFchAddr(h);
    }

    public static String pubkeyToMultiSigAddr(String a) {
        byte[] h = pubkeyToHash160(a);
        return hash160ToMultiAddr(h);
    }

    public static String pubkeyToMultiSigAddr(byte[] a) {
        byte[] b = Hash.sha256(a);
        byte[] h = Hash.Ripemd160(b);
        return hash160ToMultiAddr(h);
    }

    public static String pubkeyToBtcAddr(String a) {
        byte[] h = pubkeyToHash160(a);
        return hash160ToBtcAddr(h);
    }

    public static byte[] bech32BtcToHash160(String bech32Address) {
        return BtcAddrConverter.bech32ToHash160(bech32Address);
    }

    public static byte[] bech32BchToHash160(String bech32Address) {
        if(bech32Address.lastIndexOf(":")<1) {
            bech32Address = "bitcoincash:"+bech32Address;
        }
        Bech32Address bech32AddressData = Bech32Address.decode(bech32Address);
        if (bech32AddressData == null) {
            throw new IllegalArgumentException("Invalid Bech32 Bitcoin address");
        }
        
        byte[] data = bech32AddressData.words;
        if (data.length < 2 || data[0] != 0x00) {
            throw new IllegalArgumentException("Invalid witness version or program length");
        }
        
        byte[] hash160 = new byte[20];
        System.arraycopy(data, 1, hash160, 0, 20);
        return hash160;
    }

    public static String pubkeyToBtcAddr(byte[] a) {
        byte[] b = Hash.sha256(a);
        byte[] h = Hash.Ripemd160(b);
        return hash160ToBtcAddr(h);
    }

    public static String pubkeyToTrxAddr(String a) {
        if (a == null) return null;
        String pubkey65;
        if (a.length() == 130) {
            pubkey65 = a;
        } else {
            pubkey65 = recoverPK33ToPK65(a);
        }
        if (pubkey65 == null) return null;
        String pubkey64 = pubkey65.substring(2);

        byte[] pubkey64Bytes = Hex.fromHex(pubkey64);
        byte[] pukHash64Hash = Hash.sha3(pubkey64Bytes);

        byte[] pukHashWithPrefix = new byte[21];
        pukHashWithPrefix[0] = 0x41;
        System.arraycopy(pukHash64Hash, 12, pukHashWithPrefix, 1, 20);

        byte[] c = Hash.sha256x2(pukHashWithPrefix);
        byte[] f = new byte[4];
        System.arraycopy(c, 0, f, 0, 4);
        byte[] addrRaw = BytesUtils.bytesMerger(pukHashWithPrefix, f);

        return Base58.encode(addrRaw);
    }

    public static String pubkeyToDogeAddr(String a) {
        byte[] h = pubkeyToHash160(a);
        return hash160ToDogeAddr(h);
    }

    public static String pubkeyToDogeAddr(byte[] a) {
        byte[] b = Hash.sha256(a);
        byte[] h = Hash.Ripemd160(b);
        return hash160ToDogeAddr(h);
    }

    public static String pubkeyToLtcAddr(String a) {
        byte[] h = pubkeyToHash160(a);
        return hash160ToLtcAddr(h);
    }

    public static String pubkeyToLtcAddr(byte[] a) {
        byte[] b = Hash.sha256(a);
        byte[] h = Hash.Ripemd160(b);
        String address = hash160ToLtcAddr(h);
        return address;
    }

    public static String pubkeyToEthAddr(String a) {

        String pubkey65;
        if (a.length() == 130) {
            pubkey65 = a;
        } else {
            pubkey65 = recoverPK33ToPK65(a);
        }

        String pubkey64 = pubkey65.substring(2);

        byte[] pubkey64Bytes = Hex.fromHex(pubkey64);
        byte[] pukHash64Hash = Hash.sha3(pubkey64Bytes);
        String fullHash = Hex.toHex(pukHash64Hash);

        return "0x" + fullHash.substring(24);
    }

    public static String pubkeyToEthAddr(byte[] b) {
        String a = Hex.toHex(b);

        String pubkey65 = recoverPK33ToPK65(a);

        String pubkey64 = pubkey65.substring(2);

        byte[] pubkey64Bytes = Hex.fromHex(pubkey64);
        byte[] pukHash64Hash = Hash.sha3(pubkey64Bytes);
        String fullHash = Hex.toHex(pukHash64Hash);

        return "0x" + fullHash.substring(24);
    }

    public static byte[] getPrikey32(byte[] prikey) {
        byte[] prikey32Bytes;
        byte[] prikeyBytes;
        byte[] suffix;
        byte[] prikeyForHash;
        byte[] hash;
        byte[] hash4;
        int len = prikey.length;

        if (len == 52) {
            char[] prikeyUtf8Chars = BytesUtils.byteArrayToUtf8CharArray(prikey);
            BytesUtils.clearByteArray(prikey);
            prikey = com.fc.fc_ajdk.core.crypto.Base58.base58CharArrayToByteArray(prikeyUtf8Chars);
            len = prikey.length;
        }

        switch (len) {
            case 32 -> prikey32Bytes = prikey;
            case 38 -> {
                prikeyBytes = prikey;
                suffix = new byte[4];
                prikeyForHash = new byte[34];
                System.arraycopy(prikeyBytes, 0, prikeyForHash, 0, 34);
                System.arraycopy(prikeyBytes, 34, suffix, 0, 4);
                hash = Hash.sha256x2(prikeyForHash);
                hash4 = new byte[4];
                System.arraycopy(hash, 0, hash4, 0, 4);
                if (!Arrays.equals(suffix, hash4)) {
                    return null;
                }
                if (prikeyForHash[0] != (byte) 0x80) {
                    return null;
                }
                prikey32Bytes = new byte[32];
                System.arraycopy(prikeyForHash, 1, prikey32Bytes, 0, 32);
            }
            case 37 -> {
                prikeyBytes = prikey;
                suffix = new byte[4];
                prikeyForHash = new byte[33];
                System.arraycopy(prikeyBytes, 0, prikeyForHash, 0, 33);
                System.arraycopy(prikeyBytes, 33, suffix, 0, 4);
                hash = Hash.sha256x2(prikeyForHash);
                hash4 = new byte[4];
                System.arraycopy(hash, 0, hash4, 0, 4);
                if (!Arrays.equals(suffix, hash4)) {
                    return null;
                }
                if (prikeyForHash[0] != (byte) 0x80) {
                    return null;
                }
                prikey32Bytes = new byte[32];
                System.arraycopy(prikeyForHash, 1, prikey32Bytes, 0, 32);
            }
            default -> {
                return null;
            }
        }

        return prikey32Bytes;
    }

    public static boolean checkSum(String str) {
        byte[] strBytes;
        byte[] suffix;
        byte[] hash;
        byte[] hash4 = new byte[4];

        strBytes = Hex.fromHex(str);
        int len = str.length();

        suffix = new byte[4];
        byte[] strNaked = new byte[len - 4];

        System.arraycopy(strBytes, 0, strNaked, 0, len - 4);
        System.arraycopy(strBytes, len - 4, suffix, 0, 4);

        hash = Hash.sha256x2(strNaked);
        System.arraycopy(hash, 0, hash4, 0, 4);

        return Arrays.equals(suffix, hash4);
    }

    public static boolean isValidPubkey(String puk) {
        String prefix = "";
        if (puk.length() > 2) prefix = puk.substring(0, 2);
        if (puk.length() == 66) {
            return prefix.equals("02") || prefix.equals("03");
        } else if (puk.length() == 130) {
            return prefix.equals("04");
        }
        return false;
    }

    public static String prikey32To38WifCompressed(String prikey32) {
        /*
        26字节长度为WIF compressed私钥格式。过程：
        在32位私钥加入版本号前缀0x80
        再加入压缩标志后缀0x01
        sha256x2(80+prikey32+01)取前4字节checksum
        对80+prikey32+01+checksum取base58编码
         */
        if(prikey32.startsWith("0x")||prikey32.startsWith("0X"))prikey32 = prikey32.substring(2);
        String prikey26;
        if (prikey32.length() != 64) {
            return null;
        }
        // Keys that have compressed public components have an extra 1 byte on the end in dumped form.
        byte[] bytes32 = BytesUtils.hexToByteArray(prikey32);
        byte[] bytes38 = prikey32To38Compressed(bytes32);

        prikey26 = Base58.encode(bytes38);
        return prikey26;
    }

    

    public static byte[] prikey32To38Compressed(byte[] bytes32) {
        byte[] bytes34 = new byte[34];
        bytes34[0] = (byte) 0x80;
        System.arraycopy(bytes32, 0, bytes34, 1, 32);
        bytes34[33] = 1;

        byte[] hash = Hash.sha256x2(bytes34);
        byte[] hash4 = new byte[4];
        System.arraycopy(hash, 0, hash4, 0, 4);

        byte[] bytes38 = new byte[38];

        System.arraycopy(bytes34, 0, bytes38, 0, 34);
        System.arraycopy(hash4, 0, bytes38, 34, 4);
        return bytes38;
    }

    public static String prikey32To37(String prikey32) {
        /*
        26字节长度为WIF compressed私钥格式。过程：
        在32位私钥加入版本号前缀0x80
        sha256x2(80+prikey32+01)取前4字节checksum
        对80+prikey32+01+checksum取base58编码
         */

        String prikey37;
        if (prikey32.length() != 64) {
            return null;
        }
        // Keys that have compressed public components have an extra 1 byte on the end in dumped form.
        byte[] bytes33 = new byte[33];
        byte[] bytes32 = BytesUtils.hexToByteArray(prikey32);
        bytes33[0] = (byte) 0x80;
        System.arraycopy(bytes32, 0, bytes33, 1, 32);

        byte[] hash = Hash.sha256x2(bytes33);
        byte[] hash4 = new byte[4];
        System.arraycopy(hash, 0, hash4, 0, 4);

        byte[] bytes37 = new byte[37];

        System.arraycopy(bytes33, 0, bytes37, 0, 33);
        System.arraycopy(hash4, 0, bytes37, 33, 4);

        prikey37 = Base58.encode(bytes37);
        return prikey37;
    }

    @NotNull
    public static String getPubkey33(String pubkey) {
        switch (pubkey.length()) {
            case 66 -> {
                if (pubkey.startsWith("02") || pubkey.startsWith("03")) return pubkey;
            }
            case 130 -> {
                if (pubkey.startsWith("04")) return compressPk65To33(pubkey);
            }
            case 50 -> {
                return Hex.toHex(Base58.decodeChecked(pubkey));
            }
            case 51 -> {
                return Hex.toHex(Base58.decodeChecked(pubkey)).substring(2);
            }
        }
        return null;
    }

    public static byte[] getPrikey32(String prikey) {
        byte[] prikey32Bytes;
        byte[] prikeyBytes;
        byte[] suffix;
        byte[] prikeyForHash;
        byte[] hash;
        byte[] hash4;
        int len = prikey.length();

        if(prikey.startsWith("0x")||prikey.startsWith("0X")){
            prikey = prikey.substring(2);
            prikey32Bytes = Hex.fromHex(prikey);
            if(prikey32Bytes!=null && prikey32Bytes.length==32)return prikey32Bytes;
        }

        switch (len) {
            case 64:
                prikey32Bytes = Hex.fromHex(prikey);
                break;
            case 52:
                if (!(prikey.substring(0, 1).equals("L") || prikey.substring(0, 1).equals("K"))) {
                    return null;
                }
                prikeyBytes = Base58.decode(prikey);

                suffix = new byte[4];
                prikeyForHash = new byte[34];

                System.arraycopy(prikeyBytes, 0, prikeyForHash, 0, 34);
                System.arraycopy(prikeyBytes, 34, suffix, 0, 4);

                hash = Sha256Hash.hashTwice(prikeyForHash);

                hash4 = new byte[4];
                System.arraycopy(hash, 0, hash4, 0, 4);

                if (!Arrays.equals(suffix, hash4)) {
                    return null;
                }
                if (prikeyForHash[0] != (byte) 0x80) {
                    return null;
                }
                prikey32Bytes = new byte[32];
                System.arraycopy(prikeyForHash, 1, prikey32Bytes, 0, 32);
                break;
            case 51:
                if (!prikey.substring(0, 1).equals("5")) {
                    return null;
                }

                prikeyBytes = Base58.decode(prikey);

                suffix = new byte[4];
                prikeyForHash = new byte[33];

                System.arraycopy(prikeyBytes, 0, prikeyForHash, 0, 33);
                System.arraycopy(prikeyBytes, 33, suffix, 0, 4);

                hash = Sha256Hash.hashTwice(prikeyForHash);

                hash4 = new byte[4];
                System.arraycopy(hash, 0, hash4, 0, 4);

                if (!Arrays.equals(suffix, hash4)) {
                    return null;
                }
                if (prikeyForHash[0] != (byte) 0x80) {
                    return null;
                }
                prikey32Bytes = new byte[32];
                System.arraycopy(prikeyForHash, 1, prikey32Bytes, 0, 32);
                break;
            default:
                return null;
        }

        return prikey32Bytes;
    }

    public static ECPublicKeyParameters pubkeyFromBytes(byte[] publicKeyBytes) {

        X9ECParameters ecParameters = org.bouncycastle.asn1.sec.SECNamedCurves.getByName("secp256k1");
        ECDomainParameters domainParameters = new ECDomainParameters(ecParameters.getCurve(), ecParameters.getG(), ecParameters.getN(), ecParameters.getH());

        ECCurve curve = domainParameters.getCurve();

        ECPoint point = curve.decodePoint(publicKeyBytes);

        return new ECPublicKeyParameters(point, domainParameters);
    }

    public static ECPublicKeyParameters pubkeyFromHex(String publicKeyHex) {
        return pubkeyFromBytes(Hex.fromHex(publicKeyHex));
    }

    public static String pubkeyToHex(ECPublicKeyParameters publicKey) {
        return Hex.toHex(pubkeyToBytes(publicKey));
    }

    public static String prikeyToHex(ECPrivateKeyParameters privateKey) {
        BigInteger privateKeyValue = privateKey.getD();
        String hex = privateKeyValue.toString(16);
        while (hex.length() < 64) {  // 64 is for 256-bit key
            hex = "0" + hex;
        }
        return hex;
    }

    public static byte[] prikeyToBytes(ECPrivateKeyParameters privateKey) {
        return Hex.fromHex(prikeyToHex(privateKey));//Hex.decode(prikeyToHex(privateKey));
    }

    public static byte[] pubkeyToBytes(ECPublicKeyParameters publicKey) {
        return publicKey.getQ().getEncoded(true);
    }

    public static ECPrivateKeyParameters prikeyFromBytes(byte[] privateKey) {
        return prikeyFromHex(Hex.toHex(privateKey));
    }

    public static ECPrivateKeyParameters prikeyFromHex(String privateKeyHex) {
        BigInteger privateKeyValue = new BigInteger(privateKeyHex, 16); // Convert hex to BigInteger
        X9ECParameters ecParameters = org.bouncycastle.asn1.sec.SECNamedCurves.getByName("secp256k1"); // Use the same curve name as in key pair generation
        ECDomainParameters domainParameters = new ECDomainParameters(ecParameters.getCurve(), ecParameters.getG(), ecParameters.getN(), ecParameters.getH());
        return new ECPrivateKeyParameters(privateKeyValue, domainParameters);
    }

    public static ECPublicKeyParameters pubkeyFromPrikey(ECPrivateKeyParameters privateKey) {
        X9ECParameters ecParameters = org.bouncycastle.asn1.sec.SECNamedCurves.getByName("secp256k1");
        ECDomainParameters domainParameters = new ECDomainParameters(ecParameters.getCurve(), ecParameters.getG(), ecParameters.getN(), ecParameters.getH());

        ECPoint Q = domainParameters.getG().multiply(privateKey.getD()); // Scalar multiplication of base point (G) and private key

        return new ECPublicKeyParameters(Q, domainParameters);
    }
//    public static Object getSessionKeyOrPubkey(String fid, SessionHandler sessionHandler, TalkIdHandler talkIdHandler, ContactHandler contactHandler, ApipClient apipClient) {
//        FcSession session = sessionHandler.getSessionById(fid);
//        if (session != null && session.getKeyBytes() != null) {
//            return session.getKeyBytes();
//        } else {
//            return getPubkey(fid, sessionHandler, talkIdHandler,contactHandler, apipClient);
//        }
//    }
    public static boolean isPubkey(String owner) {
        return Hex.isHexString(owner)
        && (
            (owner.length() == 66 && (owner.startsWith("02") || owner.startsWith("03")))
            || (owner.length() == 130 && owner.startsWith("04"))
        ) ;
    }

//    public static String pubkeyToBchAddr(String a) {
//        byte[] pubkey = Hex.decode(a);
//        return CashAddress.createCashAddr(pubkey);
//    }

    // BIP39 Mnemonic support
    private static List<String> bip39WordList = null;

    /**
     * Load BIP39 English wordlist from resources
     */
    private static List<String> loadBip39WordList() throws Exception {
        if (bip39WordList != null) {
            return bip39WordList;
        }

        bip39WordList = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new java.io.InputStreamReader(
                    KeyTools.class.getResourceAsStream("/bip39-english.txt"),
                    java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                bip39WordList.add(line.trim());
            }
        }

        if (bip39WordList.size() != 2048) {
            throw new IllegalStateException("BIP39 wordlist must contain exactly 2048 words, found: " + bip39WordList.size());
        }

        return bip39WordList;
    }

    /**
     * Convert entropy bytes to BIP39 mnemonic phrase
     * @param entropy 16 bytes (128 bits) for 12 words, or 32 bytes (256 bits) for 24 words
     * @return BIP39 mnemonic phrase (space-separated words)
     * @throws IllegalArgumentException if entropy is not 16 or 32 bytes
     */
    public static String bytesToMnemonic(byte[] entropy) throws Exception {
        if (entropy == null) {
            throw new IllegalArgumentException("Entropy cannot be null");
        }
        if (entropy.length < 16 || entropy.length > 32 || entropy.length % 4 != 0) {
            throw new IllegalArgumentException("Entropy must be 16, 20, 24, 28 or 32 bytes, got: " + entropy.length + " bytes");
        }

        List<String> wordList = loadBip39WordList();

        // Calculate checksum
        byte[] hash = Hash.sha256(entropy);
        int checksumLengthBits = entropy.length / 4; // 4 bits for 16 bytes, 8 bits for 32 bytes

        // Convert entropy + checksum to binary string
        StringBuilder bits = new StringBuilder();

        // Add entropy bits
        for (byte b : entropy) {
            bits.append(String.format("%8s", Integer.toBinaryString(b & 0xFF)).replace(' ', '0'));
        }

        // Add checksum bits
        String checksumBits = String.format("%8s", Integer.toBinaryString(hash[0] & 0xFF)).replace(' ', '0');
        bits.append(checksumBits.substring(0, checksumLengthBits));

        // Split into 11-bit groups and convert to words
        int numberOfWords = (entropy.length * 8 + checksumLengthBits) / 11;
        String[] words = new String[numberOfWords];

        for (int i = 0; i < numberOfWords; i++) {
            int startIndex = i * 11;
            String wordBits = bits.substring(startIndex, startIndex + 11);
            int wordIndex = Integer.parseInt(wordBits, 2);
            words[i] = wordList.get(wordIndex);
        }

        return String.join(" ", words);
    }

    /**
     * Convert BIP39 mnemonic phrase to entropy bytes
     * @param mnemonic BIP39 mnemonic phrase (space-separated words)
     * @return entropy bytes (16 or 32 bytes)
     * @throws IllegalArgumentException if mnemonic is invalid
     */
    public static byte[] mnemonicToBytes(String mnemonic) throws Exception {
        if (mnemonic == null || mnemonic.trim().isEmpty()) {
            throw new IllegalArgumentException("Mnemonic cannot be null or empty");
        }

        List<String> wordList = loadBip39WordList();
        String[] words = normalizeMnemonic(mnemonic).split(" ");

        if (words.length < 12 || words.length > 24 || words.length % 3 != 0) {
            throw new IllegalArgumentException("Mnemonic must be 12, 15, 18, 21 or 24 words, got: " + words.length + " words");
        }

        // Convert words to indices
        int[] indices = new int[words.length];
        for (int i = 0; i < words.length; i++) {
            int index = wordList.indexOf(words[i]);
            if (index == -1) {
                throw new IllegalArgumentException("Invalid word in mnemonic: " + words[i]);
            }
            indices[i] = index;
        }

        // Convert indices to binary string
        StringBuilder bits = new StringBuilder();
        for (int index : indices) {
            bits.append(String.format("%11s", Integer.toBinaryString(index)).replace(' ', '0'));
        }

        // Calculate expected entropy and checksum lengths
        // Every 3 words carry 32 bits of entropy and 1 bit of checksum
        int entropyLengthBits = words.length / 3 * 32;
        int checksumLengthBits = entropyLengthBits / 32;

        // Extract entropy bits
        String entropyBits = bits.substring(0, entropyLengthBits);
        String checksumBits = bits.substring(entropyLengthBits, entropyLengthBits + checksumLengthBits);

        // Convert entropy bits to bytes
        byte[] entropy = new byte[entropyLengthBits / 8];
        for (int i = 0; i < entropy.length; i++) {
            String byteBits = entropyBits.substring(i * 8, (i + 1) * 8);
            entropy[i] = (byte) Integer.parseInt(byteBits, 2);
        }

        // Verify checksum
        byte[] hash = Hash.sha256(entropy);
        String expectedChecksumBits = String.format("%8s", Integer.toBinaryString(hash[0] & 0xFF)).replace(' ', '0')
                .substring(0, checksumLengthBits);

        if (!checksumBits.equals(expectedChecksumBits)) {
            throw new IllegalArgumentException("Invalid mnemonic checksum");
        }

        return entropy;
    }


    /**
     * The phrase as BIP39 hashes it: NFKD, lower case, words joined by single spaces.
     */
    public static String normalizeMnemonic(String mnemonic) {
        if (mnemonic == null) return "";
        String text = Normalizer.normalize(mnemonic, Normalizer.Form.NFKD).trim().toLowerCase(Locale.ROOT);
        return text.isEmpty() ? "" : String.join(" ", text.split("\\s+"));
    }

    /**
     * The BIP39 English word list, read once. Callers must not change it.
     */
    public static List<String> bip39WordList() throws Exception {
        return loadBip39WordList();
    }

    /**
     * Convert BIP39 mnemonic to seed using PBKDF2-HMAC-SHA512
     * @param mnemonic BIP39 mnemonic phrase (space-separated words)
     * @param passphrase Optional passphrase (can be empty string "")
     * @return 64-byte seed
     */
    public static byte[] mnemonicToSeed(String mnemonic, String passphrase) throws Exception {
        if (mnemonic == null || mnemonic.trim().isEmpty()) {
            throw new IllegalArgumentException("Mnemonic cannot be null or empty");
        }

        // BIP39 hashes the NFKD form with single spaces: a pasted phrase with a line
        // break or double space must still give the wallet's seed.
        String normalizedMnemonic = normalizeMnemonic(mnemonic);
        String salt = Normalizer.normalize("mnemonic" + (passphrase == null ? "" : passphrase),
                Normalizer.Form.NFKD);

        return pbkdf2HmacSha512(normalizedMnemonic.getBytes(StandardCharsets.UTF_8),
                salt.getBytes(StandardCharsets.UTF_8),
                2048,
                64);
    }

    /**
     * Convert BIP39 mnemonic array to seed using PBKDF2-HMAC-SHA512
     * @param mnemonic Array of BIP39 mnemonic words
     * @param passphrase Optional passphrase (can be empty string "")
     * @return 64-byte seed
     */
    public static byte[] mnemonicToSeed(String[] mnemonic, String passphrase) throws Exception {
        if (mnemonic == null || mnemonic.length == 0) {
            throw new IllegalArgumentException("Mnemonic cannot be null or empty");
        }
        return mnemonicToSeed(String.join(" ", mnemonic), passphrase);
    }

    /**
     * PBKDF2-HMAC-SHA512 key derivation function
     */
    private static byte[] pbkdf2HmacSha512(byte[] password, byte[] salt, int iterations, int dkLen) throws Exception {
        Mac hmac = Mac.getInstance("HmacSHA512");
        hmac.init(new SecretKeySpec(password, "HmacSHA512"));

        byte[] dk = new byte[dkLen];
        int hLen = hmac.getMacLength();
        int l = (int) Math.ceil((double) dkLen / hLen);

        for (int i = 1; i <= l; i++) {
            byte[] u = new byte[salt.length + 4];
            System.arraycopy(salt, 0, u, 0, salt.length);
            u[salt.length] = (byte) (i >>> 24);
            u[salt.length + 1] = (byte) (i >>> 16);
            u[salt.length + 2] = (byte) (i >>> 8);
            u[salt.length + 3] = (byte) i;

            u = hmac.doFinal(u);
            byte[] t = u.clone();

            for (int j = 1; j < iterations; j++) {
                u = hmac.doFinal(u);
                for (int k = 0; k < hLen; k++) {
                    t[k] ^= u[k];
                }
            }

            int destPos = (i - 1) * hLen;
            int len = Math.min(hLen, dkLen - destPos);
            System.arraycopy(t, 0, dk, destPos, len);
            Arrays.fill(u, (byte) 0);
            Arrays.fill(t, (byte) 0);
        }

        return dk;
    }

    /**
     * Derive private keys from BIP39 mnemonic using BIP44 path: m/44'/0'/0'/0/i
     * This uses the standard Bitcoin derivation path
     *
     * @param mnemonic Array of BIP39 mnemonic words (12 or 24 words)
     * @param count Number of private keys to generate (generates keys from index 0 to count-1)
     * @return Array of private key byte arrays (32 bytes each)
     * @throws Exception if mnemonic is invalid or derivation fails
     */
    public static byte[][] priKeysFromMnemonic(String[] mnemonic, int count) throws Exception {
        return priKeysFromMnemonic(mnemonic, "", count);
    }

    /**
     * Derive private keys from BIP39 mnemonic using BIP44 path: m/44'/0'/0'/0/i
     * This uses the standard Bitcoin derivation path
     *
     * @param mnemonic Array of BIP39 mnemonic words (12 or 24 words)
     * @param passphrase BIP39 passphrase (can be empty string "")
     * @param count Number of private keys to generate (generates keys from index 0 to count-1)
     * @return Array of private key byte arrays (32 bytes each)
     * @throws Exception if mnemonic is invalid or derivation fails
     */
    public static byte[][] priKeysFromMnemonic(String[] mnemonic, String passphrase, int count) throws Exception {
        if (count <= 0) {
            throw new IllegalArgumentException("Count must be positive");
        }

        // Convert mnemonic to seed
        byte[] seed = mnemonicToSeed(mnemonic, passphrase);
        byte[] masterKey = null;

        try {
            // Derive master key from seed
            masterKey = deriveMasterKey(seed);

            // Derive keys using BIP44 path: m/44'/0'/0'/0/i
            byte[][] privateKeys = new byte[count][];

            for (int i = 0; i < count; i++) {
                privateKeys[i] = deriveChildKey(masterKey, new int[]{
                        0x8000002C, // 44' (hardened)
                        0x80000000, // 0' (hardened) - Bitcoin coin type
                        0x80000000, // 0' (hardened) - account
                        0,          // 0 - external chain
                        i           // i - address index
                });
            }

            return privateKeys;
        } finally {
            if (seed != null) Arrays.fill(seed, (byte) 0);
            if (masterKey != null) Arrays.fill(masterKey, (byte) 0);
        }
    }

    /**
     * Derive private keys from BIP39 mnemonic using parameterized BIP44 path: m/44'/coinType'/account'/0/i
     *
     * @param mnemonic Array of BIP39 mnemonic words (12 or 24 words)
     * @param passphrase BIP39 passphrase (can be empty string "")
     * @param count Number of private keys to generate (generates keys from index 0 to count-1)
     * @param coinType BIP44 coin type (e.g., 0 for Bitcoin, 145 for BCH) -- will be hardened automatically
     * @param account BIP44 account index -- will be hardened automatically
     * @return Array of private key byte arrays (32 bytes each)
     * @throws Exception if mnemonic is invalid or derivation fails
     */
    public static byte[][] priKeysFromMnemonic(String[] mnemonic, String passphrase, int count, int coinType, int account) throws Exception {
        if (count <= 0) {
            throw new IllegalArgumentException("Count must be positive");
        }

        byte[] seed = mnemonicToSeed(mnemonic, passphrase);
        byte[] masterKey = null;

        try {
            masterKey = deriveMasterKey(seed);

            byte[][] privateKeys = new byte[count][];

            for (int i = 0; i < count; i++) {
                privateKeys[i] = deriveChildKey(masterKey, new int[]{
                        0x8000002C,             // 44' (hardened)
                        0x80000000 | coinType,  // coinType' (hardened)
                        0x80000000 | account,   // account' (hardened)
                        0,                      // 0 - external chain
                        i                       // i - address index
                });
            }

            return privateKeys;
        } finally {
            if (seed != null) Arrays.fill(seed, (byte) 0);
            if (masterKey != null) Arrays.fill(masterKey, (byte) 0);
        }
    }

    /**
     * The private key at a BIP32 path, e.g. from {@link #parseBip32Path}, under a
     * BIP39 seed. The caller wipes the seed and the returned key.
     */
    public static byte[] bip32PrikeyFromSeed(byte[] seed, int[] path) throws Exception {
        byte[] masterKey = deriveMasterKey(seed);
        try {
            return deriveChildKey(masterKey, path);
        } finally {
            Arrays.fill(masterKey, (byte) 0);
        }
    }

    /**
     * Parses "m/44'/0'/0'/0/5" (h or H also mark a hardened level) into BIP32 indices.
     * A bare "m" is the master key.
     * @throws IllegalArgumentException when the path is malformed
     */
    public static int[] parseBip32Path(String path) {
        if (path == null) throw new IllegalArgumentException("Path is empty");
        String text = path.replaceAll("\\s", "");
        if (text.equals("m") || text.equals("M")) return new int[0];
        if (!text.startsWith("m/") && !text.startsWith("M/")) {
            throw new IllegalArgumentException("Path must start with m/");
        }
        String[] parts = text.substring(2).split("/", -1);
        int[] indices = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            boolean hardened = part.endsWith("'") || part.endsWith("h") || part.endsWith("H");
            if (hardened) part = part.substring(0, part.length() - 1);
            if (part.isEmpty() || !part.chars().allMatch(Character::isDigit) || part.length() > 10) {
                throw new IllegalArgumentException("Bad path level: " + parts[i]);
            }
            long index = Long.parseLong(part);
            if (index > 0x7FFFFFFFL) throw new IllegalArgumentException("Path index too large: " + parts[i]);
            indices[i] = hardened ? (int) (index | 0x80000000L) : (int) index;
        }
        return indices;
    }

    /** The text form of BIP32 indices, hardened levels marked with an apostrophe. */
    public static String formatBip32Path(int[] path) {
        StringBuilder sb = new StringBuilder("m");
        for (int index : path) {
            sb.append('/').append(index & 0x7FFFFFFF);
            if ((index & 0x80000000) != 0) sb.append('\'');
        }
        return sb.toString();
    }

    /** An Ethereum address in EIP-55 mixed-case checksum form, as wallets show it. */
    public static String toEip55Address(String address) {
        String hex = address.startsWith("0x") || address.startsWith("0X") ? address.substring(2) : address;
        hex = hex.toLowerCase(Locale.ROOT);
        byte[] hash = Hash.sha3(hex.getBytes(StandardCharsets.US_ASCII));
        StringBuilder sb = new StringBuilder("0x");
        for (int i = 0; i < hex.length(); i++) {
            char c = hex.charAt(i);
            int nibble = (hash[i / 2] >> (i % 2 == 0 ? 4 : 0)) & 0x0f;
            sb.append(nibble >= 8 ? Character.toUpperCase(c) : c);
        }
        return sb.toString();
    }

    /** BIP84 native SegWit (P2WPKH) Bitcoin address, bc1q..., of a compressed pubkey. */
    public static String pubkeyToBtcP2wpkhAddr(byte[] pubkey33) {
        return BtcAddrConverter.hash160ToBech32(pubkeyToHash160(pubkey33));
    }

    /** BIP49 nested SegWit (P2SH-P2WPKH) Bitcoin address, 3..., of a compressed pubkey. */
    public static String pubkeyToBtcP2shP2wpkhAddr(byte[] pubkey33) {
        byte[] redeemScript = new byte[22];
        redeemScript[0] = 0x00; // OP_0
        redeemScript[1] = 0x14; // push 20 bytes
        System.arraycopy(pubkeyToHash160(pubkey33), 0, redeemScript, 2, 20);
        return Base58.encode(hash160ToAddrBytes(pubkeyToHash160(redeemScript), new byte[]{0x05}));
    }

    /**
     * Derive master key from seed using HMAC-SHA512
     */
    private static byte[] deriveMasterKey(byte[] seed) throws Exception {
        Mac hmac = Mac.getInstance("HmacSHA512");
        hmac.init(new SecretKeySpec("Bitcoin seed".getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        byte[] i = hmac.doFinal(seed);

        // Left 32 bytes is the master private key, right 32 bytes is the chain code
        // We'll return both as a 64-byte array
        return i;
    }

    /**
     * Derive child key using BIP32 hierarchical deterministic derivation
     * @param extendedKey 64-byte extended key (32 bytes private key + 32 bytes chain code)
     * @param path Derivation path indices (use 0x80000000 + index for hardened derivation)
     * @return 32-byte derived private key
     */
    private static byte[] deriveChildKey(byte[] extendedKey, int[] path) throws Exception {
        byte[] key = new byte[32];
        byte[] chainCode = new byte[32];
        System.arraycopy(extendedKey, 0, key, 0, 32);
        System.arraycopy(extendedKey, 32, chainCode, 0, 32);

        for (int index : path) {
            byte[] data;

            if ((index & 0x80000000) != 0) {
                // Hardened derivation
                data = new byte[37];
                data[0] = 0;
                System.arraycopy(key, 0, data, 1, 32);
            } else {
                // Normal derivation - need public key
                ECKey ecKey = ECKey.fromPrivate(key);
                byte[] pubKey = ecKey.getPubKey();
                data = new byte[33 + 4];
                System.arraycopy(pubKey, 0, data, 0, 33);
            }

            // Add index to data
            int dataLen = data.length;
            data[dataLen - 4] = (byte) (index >>> 24);
            data[dataLen - 3] = (byte) (index >>> 16);
            data[dataLen - 2] = (byte) (index >>> 8);
            data[dataLen - 1] = (byte) index;

            // Calculate I = HMAC-SHA512(chainCode, data)
            Mac hmac = Mac.getInstance("HmacSHA512");
            hmac.init(new SecretKeySpec(chainCode, "HmacSHA512"));
            byte[] i = hmac.doFinal(data);

            // Left 32 bytes is the tweak to add to parent key
            byte[] iL = new byte[32];
            System.arraycopy(i, 0, iL, 0, 32);

            // Right 32 bytes is the new chain code
            System.arraycopy(i, 32, chainCode, 0, 32);

            // Parse iL as 256 bit number and add to parent key modulo curve order
            BigInteger keyInt = new BigInteger(1, key);
            BigInteger iLInt = new BigInteger(1, iL);
            BigInteger n = new BigInteger("FFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141", 16);

            // BIP32: a tweak at or above n, or a zero child, makes this index invalid
            if (iLInt.compareTo(n) >= 0) throw new IllegalStateException("Invalid BIP32 child key; use the next index");
            BigInteger childKeyInt = iLInt.add(keyInt).mod(n);
            Arrays.fill(iL, (byte) 0);
            if (childKeyInt.signum() == 0) throw new IllegalStateException("Invalid BIP32 child key; use the next index");

            // Convert back to bytes
            byte[] childKeyBytes = childKeyInt.toByteArray();

            // Ensure it's exactly 32 bytes (pad with zeros if needed, remove sign byte if present)
            key = new byte[32];
            if (childKeyBytes.length == 33 && childKeyBytes[0] == 0) {
                System.arraycopy(childKeyBytes, 1, key, 0, 32);
            } else if (childKeyBytes.length <= 32) {
                System.arraycopy(childKeyBytes, 0, key, 32 - childKeyBytes.length, childKeyBytes.length);
            } else {
                System.arraycopy(childKeyBytes, childKeyBytes.length - 32, key, 0, 32);
            }

            // Zero intermediate key material
            Arrays.fill(i, (byte) 0);
            Arrays.fill(iL, (byte) 0);
            Arrays.fill(childKeyBytes, (byte) 0);
        }

        return key;
    }
}
