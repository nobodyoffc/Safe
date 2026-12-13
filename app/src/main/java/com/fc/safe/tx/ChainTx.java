package com.fc.safe.tx;

import android.content.Context;

import com.fc.fc_ajdk.core.crypto.KeyTools;
import com.fc.fc_ajdk.core.eth.EthAddress;
import com.fc.fc_ajdk.core.eth.EthTx;
import com.fc.fc_ajdk.utils.Hex;
import com.fc.fc_ajdk.core.fch.RawTxInfo;
import com.fc.fc_ajdk.core.fch.TxChain;
import com.fc.fc_ajdk.core.fch.TxHandler;
import com.fc.fc_ajdk.data.fcData.KeyInfo;
import com.fc.fc_ajdk.data.fchData.Cash;
import com.fc.safe.R;
import com.fc.safe.db.KeyInfoManager;

import java.math.BigDecimal;
import java.util.Arrays;

/**
 * Requests for chains other than FCH (see {@link TxChain}): they skip the FCH editor and go
 * straight to {@link SignTxActivity}, signed by the Safe key whose public key hash the sender
 * address carries. The same key is the FID on FCH and the sender on every other chain.
 */
public final class ChainTx {

    private ChainTx() {}

    /** True for a request Safe signs on a chain other than FCH. */
    public static boolean isOtherChain(RawTxInfo rawTxInfo) {
        return rawTxInfo != null && TxChain.of(rawTxInfo.getChain()) != TxChain.FCH;
    }

    /** True for an Ethereum request: ETH, USDT or USDC, all ETH TXs. */
    public static boolean isEth(RawTxInfo rawTxInfo) {
        return rawTxInfo != null && EthTx.CHAIN.equalsIgnoreCase(rawTxInfo.getChain());
    }

    /** The request's unsigned EIP-1559 TX, or null if it hasn't one Safe can read. */
    public static EthTx ethTx(RawTxInfo rawTxInfo) {
        try {
            return EthTx.parseUnsigned(rawTxInfo.getUnsignedTx());
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * ETH: checks the unsigned TX and finds the Safe key whose ETH address is the sender (an
     * ETH address is a hash of the public key, so each key's address is worked out and compared).
     */
    private static String prepareEth(Context context, RawTxInfo rawTxInfo) {
        EthTx tx = ethTx(rawTxInfo);
        if (tx == null) return context.getString(R.string.cannot_sign_reason, context.getString(R.string.eth_bad_tx));
        EthTx.Problem problem = tx.check();
        if (problem != null) return context.getString(R.string.cannot_sign_reason, ethProblemText(context, problem));
        byte[] sender = EthAddress.parse(rawTxInfo.getSender());
        if (sender == null) {
            return context.getString(R.string.cannot_sign_reason, context.getString(R.string.chain_bad_sender, EthTx.CHAIN));
        }
        for (KeyInfo k : KeyInfoManager.getInstance(context).getAllKeyInfoList()) {
            if (k.getPrikeyCipher() == null || k.getPrikeyCipher().isEmpty() || k.getPubkey() == null) continue;
            try {
                if (Arrays.equals(sender, EthAddress.fromPubkey(Hex.fromHex(k.getPubkey())))) {
                    rawTxInfo.setSender(EthAddress.checksum(sender));
                    rawTxInfo.setSenderInfo(k);
                    return null;
                }
            } catch (Exception ignored) {
                // a key whose public key doesn't parse is not this sender
            }
        }
        return context.getString(R.string.cannot_sign_reason,
                context.getString(R.string.chain_no_key, EthAddress.checksum(sender)));
    }

    public static String ethProblemText(Context context, EthTx.Problem problem) {
        switch (problem) {
            case WRONG_CHAIN: return context.getString(R.string.eth_wrong_chain);
            case ACCESS_LIST: return context.getString(R.string.eth_access_list);
            case NO_RECIPIENT: return context.getString(R.string.eth_no_recipient);
            case ZERO_AMOUNT: return context.getString(R.string.eth_zero_amount);
            case UNKNOWN_CALL: return context.getString(R.string.eth_unknown_call);
            case GAS_LIMIT: return context.getString(R.string.eth_gas_limit_bad);
            case BAD_FEE: return context.getString(R.string.eth_bad_fee);
            case FEE_TOO_HIGH: return context.getString(R.string.eth_fee_too_high);
            default: return context.getString(R.string.eth_bad_tx);
        }
    }

    /** The sender address: {@code sender}, else the first input's owner. */
    public static String senderAddress(RawTxInfo rawTxInfo) {
        if (rawTxInfo.getSender() != null && !rawTxInfo.getSender().isEmpty()) return rawTxInfo.getSender();
        if (rawTxInfo.getInputs() != null && !rawTxInfo.getInputs().isEmpty()) return rawTxInfo.getInputs().get(0).getOwner();
        return null;
    }

    /**
     * Checks the request and finds its key, which it sets as the sender info. Null when it can be
     * signed, else the message to show.
     */
    public static String prepare(Context context, RawTxInfo rawTxInfo) {
        if (isEth(rawTxInfo)) return prepareEth(context, rawTxInfo);
        TxChain chain = TxChain.of(rawTxInfo.getChain());
        if (chain == null) return context.getString(R.string.chain_unknown, rawTxInfo.getChain());

        TxHandler.ChainProblem problem = TxHandler.checkChainRequest(rawTxInfo);
        if (problem != null) return context.getString(R.string.cannot_sign_reason, problemText(context, problem, chain));

        String sender = senderAddress(rawTxInfo);
        byte[] hash160 = chain.keyHash160(sender);
        if (hash160 == null) {
            return context.getString(R.string.cannot_sign_reason, context.getString(R.string.chain_bad_sender, chain.name));
        }
        for (Cash in : rawTxInfo.getInputs()) {
            if (in.getOwner() != null && !Arrays.equals(hash160, chain.anyKeyHash160(in.getOwner()))) {
                return context.getString(R.string.cannot_sign_reason, context.getString(R.string.chain_mixed_senders));
            }
        }

        String fid = KeyTools.hash160ToFchAddr(hash160);
        KeyInfo keyInfo = KeyInfoManager.getInstance(context).getKeyInfoById(fid);
        if (keyInfo == null || keyInfo.getPrikeyCipher() == null || keyInfo.getPrikeyCipher().isEmpty()) {
            return context.getString(R.string.cannot_sign_reason, context.getString(R.string.chain_no_key, sender));
        }
        rawTxInfo.setSender(chain.hash160ToAddress(hash160)); // canonical form, as outputs are shown
        rawTxInfo.setSenderInfo(keyInfo);
        return null;
    }

    public static String problemText(Context context, TxHandler.ChainProblem problem, TxChain chain) {
        String name = chain != null ? chain.name : "";
        switch (problem) {
            case UNKNOWN_CHAIN: return context.getString(R.string.chain_unknown, name);
            case NO_INPUT: return context.getString(R.string.chain_no_input);
            case MULTISIG: return context.getString(R.string.chain_multisig);
            case SCRIPT_INPUT: return context.getString(R.string.chain_script_input);
            case SCRIPT_OUTPUT: return context.getString(R.string.chain_script_output);
            case BAD_INPUT: return context.getString(R.string.chain_bad_input, name);
            case BAD_OUTPUT_ADDRESS: return context.getString(R.string.chain_bad_output_address, name);
            case DUST_OUTPUT: return context.getString(R.string.chain_dust_output);
            case BAD_CHANGE_ADDRESS: return context.getString(R.string.chain_bad_change_address, name);
            case FEE_TOO_LOW: return context.getString(R.string.chain_fee_too_low);
            case FEE_TOO_HIGH: return context.getString(R.string.chain_fee_too_high, name);
            case NOT_ENOUGH: return context.getString(R.string.chain_not_enough);
            case PREV_TX_MISSING: return context.getString(R.string.chain_prev_tx_missing);
            case PREV_TX_MISMATCH: return context.getString(R.string.chain_prev_tx_mismatch);
            default: return problem.name();
        }
    }

    /** Satoshi as coins, without trailing zeros: 120000 → "0.0012". */
    public static String coins(long satoshi) {
        return BigDecimal.valueOf(satoshi).movePointLeft(8).stripTrailingZeros().toPlainString();
    }
}
