# Multi-chain offline signing: Safe + MyCoins

Status: **plan, not started**. Created 2026-12-11.

## Goal

Safe stays the offline signer. MyCoins (Android) becomes the online side for
watch-only keys: it fetches coins / nonce / gas, builds the unsigned request,
shows it as QR, then scans Safe's signed TX back and broadcasts it.

Chains in scope:

| Chain | Address (same key as the FID) | Signing in Safe |
|---|---|---|
| FCH | `F…` | unchanged (forkid digest, BCH Schnorr) |
| BCH | CashAddr `bitcoincash:q…` | same as FCH: forkid digest, Schnorr |
| BTC | legacy P2PKH `1…` (what MyCoins uses today) | legacy digest, ECDSA, low-S |
| DOGE | `D…` | legacy digest, ECDSA, low-S |
| ETH | `0x…` (EIP-55) | EIP-1559 RLP, keccak256, ECDSA + yParity |
| USDT | ERC-20 on Ethereum mainnet, contract `0xdAC17F958D2ee523a2206206994597C13D831ec7` | an ETH TX; Safe decodes `transfer(to, amount)` |

Out of scope (decided): Taproot, HD keys/xpub, Tron, MetaMask QR (possible later
as a second online side; Safe's ETH decoding and signing would be reused),
other EVM chains, USDT on other chains, BTC SegWit (possible later).

Decisions: same key and address on every chain; `RawTxInfo` stays the request
format; MyCoins Android first, iOS and macOS ported later; BCH un-hidden in MyCoins.

## Flow

```
MyCoins (online, watch-only key)                 Safe (offline, private key)
 1. Send: fetch UTXOs or nonce/gas
 2. build unsigned request  ──── QR ────►  3. parse, verify, show confirmation
                                           4. sign
 6. scan, broadcast        ◄──── QR ────   5. show signed TX hex
```

## Security rules

1. **What is shown is what is signed.** Safe builds its confirmation screen
   (chain, recipients, amounts, fee, change, ETH token transfer) from the data
   it hashes, never from unverified side fields.
2. **Amounts are proven where the digest doesn't commit to them.** BTC and DOGE
   legacy digests don't cover input amounts, so every input carries `prevTx`
   (the full previous TX hex). Safe checks `dSHA256(prevTx) == birthTxId` and
   reads value and lockScript from output `birthIndex`. If any input is missing
   or doesn't match, Safe refuses to sign. FCH and BCH commit to amounts, so no `prevTx` is needed.
3. **Chain is explicit.** Show the chain name prominently; show addresses in
   that chain's format; parse addresses with that chain's version byte or
   prefix, and reject an address from another chain.
4. **Fee sanity.** Warn on a high fee (absolute and as a % of the amount); hard
   limits per chain. For ETH, the max fee is `gasLimit × maxFeePerGas`.
5. **ERC-20.** `transfer` is decoded and shown as USDT with 6 decimals. Any other
   calldata (e.g. `approve`, `transferFrom`, unknown selectors) is refused in v1.
6. **Old Safe versions.** Today's Safe ignores unknown fields and would treat a
   BCH/BTC/DOGE request as FCH. New requests use `ver: "2"`. MyCoins tells users
   to update Safe. A Safe build that knows `ver 2` refuses a request whose
   `chain` it doesn't support.

## Request format

### UTXO chains (FCH, BCH, BTC, DOGE): `RawTxInfo` with additions

Fee and change keep today's meaning: `outputs` lists recipients only; Safe
computes the fee from `feeRate` (coin per KB) and adds change to `changeTo`.

```json
{
  "ver": "2",
  "chain": "DOGE",
  "sender": "D…",
  "inputs": [
    {
      "birthTxId": "…",
      "birthIndex": 1,
      "value": 250000000,
      "owner": "D…",
      "lockScript": "76a914…88ac",
      "prevTx": "0100000001…"
    }
  ],
  "outputs": [{"owner": "D…", "value": 100000000}],
  "changeTo": "D…",
  "feeRate": 0.01,
  "opReturn": null
}
```

- `chain`: `FCH` (default when absent), `BCH`, `BTC`, `DOGE`.
- `prevTx`: required for BTC and DOGE; ignored for FCH and BCH.
- Addresses use each chain's own format; BCH uses CashAddr (legacy `1…`
  BCH addresses are rejected to avoid confusion with BTC).
- `opReturn`: allowed for FCH and BCH only in v1.

### ETH and USDT: `EthTxInfo` (new, small)

```json
{
  "ver": "2",
  "chain": "ETH",
  "sender": "0x…",
  "unsignedTx": "02f8…"
}
```

- `unsignedTx`: the EIP-1559 (type 2) unsigned payload, `0x02 || rlp([chainId,
  nonce, maxPriorityFeePerGas, maxFeePerGas, gasLimit, to, value, data, []])`.
- Safe decodes everything from `unsignedTx`. v1 only accepts `chainId == 1`, an
  empty access list, and either `data == ""` (ETH transfer) or `to == USDT` with
  `value == 0` and `data == transfer(address,uint256)`.

### Response (all chains)

The signed raw TX hex, as today. For ETH: `0x02 || rlp([..., yParity, r, s])`.
MyCoins checks that the result spends the request it sent before broadcasting.

### QR transport

Both directions use Safe's existing `QrPages` (raw text split over codes,
EASY/STANDARD/DENSE). BTC/DOGE requests with `prevTx` can need many codes, so
MyCoins needs a multi-code reader and display compatible with `QrPages`.
Confirm the exact joining rule in phase 0.

## Work items

### Phase 0: preconditions (user)

- [ ] Test MyCoins' API-token feature: ETH and USDT TX records can be fetched.
- [ ] Confirm `QrPages` multi-code joining rule and how Safe's scanner
      reassembles a multi-code `RawTxInfo` today.

### Phase 1: Safe, BCH (smallest step, reuses FCH signing)

- [ ] `RawTxInfo`: add `chain`; add `prevTx` to `Cash` (input only, not stored).
- [ ] Chain params: address codec (CashAddr), dust limit, fee rate floor and limits.
- [ ] `TxHandler`: parse output/change addresses per chain instead of
      `Address.fromBase58(FchMainNetwork, …)`; sign BCH via the existing forkid
      + Schnorr path.
- [ ] `SignTxActivity`: chain banner; amounts in BCH; refuse unknown chain under `ver 2`.
- [ ] Don't write BCH spends into Safe's FCH cash DB (`updateCashDB`).
- [ ] Unit tests: a BCH TX signed by Safe is checked against a known-good signer
      (MyCoins' `signBchTransaction`, or BCHN `testmempoolaccept` on regtest).

### Phase 2: Safe, BTC and DOGE (legacy)

- [ ] `prevTx` verification (rule 2), with tests for a wrong txid, wrong index,
      or a value that doesn't match.
- [ ] Legacy digest + ECDSA (low-S, DER, `SIGHASH_ALL = 0x01`), via freecashj
      `hashForSignature(..., useForkId=false)`.
- [ ] Size estimate for ECDSA signatures (~72 B DER + 1 hashtype, ~148 B/input),
      not the Schnorr 64 B used for FCH.
- [ ] Chain params: BTC (`0x00`, dust 546 sat), DOGE (`0x1e`, min fee
      0.01 DOGE/KB, dust 0.01 DOGE). Recheck current DOGE relay policy.
- [ ] Test vectors: BTC and DOGE TXs verified against Bitcoin Core / Dogecoin
      Core `testmempoolaccept` (regtest) or known mainnet TXs.

### Phase 3: Safe, ETH and USDT

- [ ] RLP decode/encode, keccak256 (Bouncy Castle `KeccakDigest`), EIP-55.
- [ ] ECDSA with recovery id, low-S normalisation.
- [ ] Decoder + confirmation screen: to, ETH value, or USDT recipient and amount;
      nonce; max fee in ETH.
- [ ] Refuse anything outside the v1 whitelist (rule 5).
- [ ] Tests: EIP-1559 vectors (e.g. from ethereum/tests or ethers.js), plus a USDT
      transfer round-trip with MyCoins' `rlp.ts`.

### Phase 4: MyCoins Android, online side

- [ ] Un-hide BCH (`HIDDEN_COINS` in `src/coins/registry.ts`).
- [ ] Split each `build*Transaction` into "build unsigned request" and "sign",
      keeping the hot-wallet path working.
- [ ] Watch-only Send (`SendScreen.tsx`): build `RawTxInfo`/`EthTxInfo` and show
      it as multi-code QR instead of signing.
- [ ] Providers: fetch raw prev TX hex for BTC/DOGE (BlockCypher
      `/txs/{id}?includeHex=true`, Blockbook `/api/v2/tx/{id}` → `hex`).
- [ ] Scan Safe's signed TX (multi-code), check it matches the request
      (same inputs; for ETH same nonce/to/value/data), broadcast, show txid.
- [ ] Use the same coin selection; send Safe `feeRate` in coin/KB.

### Phase 5: end-to-end tests

- [ ] Small mainnet sends, one per chain: FCH (regression), BCH, BTC, DOGE, ETH, USDT.
- [ ] Negative tests: tampered `prevTx`, wrong chain, foreign address format,
      `approve` calldata, chainId ≠ 1, fee above the limit.

### Later

iOS / macOS MyCoins ports; Safe for Mac/iOS; BTC SegWit; MetaMask QR.

## Open points

- Exact fee limits per chain (absolute cap and % warning).
- Whether Safe should also keep a per-chain local record of signed TXs (today
  only FCH cash DB is updated).
