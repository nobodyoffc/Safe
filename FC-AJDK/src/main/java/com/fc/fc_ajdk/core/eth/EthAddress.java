package com.fc.fc_ajdk.core.eth;

import com.fc.fc_ajdk.core.crypto.Hash;
import com.fc.fc_ajdk.utils.Hex;

import org.bitcoinj.core.ECKey;

import java.util.Arrays;
import java.util.Locale;

/** Ethereum addresses: the last 20 bytes of keccak256 of the public key, written with EIP-55. */
public final class EthAddress {

    private EthAddress() {}

    /** The address of a public key, compressed (33 bytes) or not (65). */
    public static byte[] fromPubkey(byte[] pubkey) {
        byte[] full = ECKey.fromPublicOnly(pubkey).decompress().getPubKey(); // 0x04 || X || Y
        byte[] hash = Hash.sha3(Arrays.copyOfRange(full, 1, 65));
        return Arrays.copyOfRange(hash, 12, 32);
    }

    /** "0x" + 40 hex digits, upper case where EIP-55 says. */
    public static String checksum(byte[] address) {
        if (address == null || address.length != 20) throw new IllegalArgumentException("An address is 20 bytes");
        String hex = Hex.toHex(address).toLowerCase(Locale.ROOT);
        byte[] hash = Hash.sha3(hex.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        StringBuilder sb = new StringBuilder("0x");
        for (int i = 0; i < 40; i++) {
            char c = hex.charAt(i);
            int nibble = (hash[i / 2] >> (i % 2 == 0 ? 4 : 0)) & 0xf;
            sb.append(Character.isLetter(c) && nibble >= 8 ? Character.toUpperCase(c) : c);
        }
        return sb.toString();
    }

    /**
     * The 20 bytes of "0x…" (or without 0x): all lower case, all upper case, or with a correct
     * EIP-55 checksum. Null for anything else, including a mixed case with a wrong checksum.
     */
    public static byte[] parse(String address) {
        if (address == null) return null;
        String a = address.trim();
        if (a.startsWith("0x") || a.startsWith("0X")) a = a.substring(2);
        if (!a.matches("[0-9a-fA-F]{40}")) return null;
        byte[] bytes = Hex.fromHex(a.toLowerCase(Locale.ROOT));
        boolean lower = a.equals(a.toLowerCase(Locale.ROOT));
        boolean upper = a.equals(a.toUpperCase(Locale.ROOT));
        if (!lower && !upper && !checksum(bytes).substring(2).equals(a)) return null;
        return bytes;
    }
}
