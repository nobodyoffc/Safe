# Multi-chain offline signing: Safe + MyCoins

Status: **phase 1 (BCH) in progress**. Created 2026-12-11. Phase 0 done 2026-12-13
(MyCoins APIs for BTC, BCH, ETH, DOGE, USDT, USDC tested by the user).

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
| USDC | ERC-20 on Ethereum mainnet, contract `0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48` | same as USDT |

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
5. **ERC-20.** `transfer` is decoded and shown as USDT or USDC (both 6 decimals). Any other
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
  empty access list, and either `data == ""` (ETH transfer) or `to` ∈ {USDT, USDC} with
  `value == 0` and `data == transfer(address,uint256)`.

### Response (all chains)

The signed raw TX hex, as today. For ETH: `0x02 || rlp([..., yParity, r, s])`.
MyCoins checks that the result spends the request it sent before broadcasting.

### QR transport

Both directions use Safe's existing `QrPages` format (phase 0 finding): each code
holds a plain UTF-8 text chunk (EASY 200 / STANDARD 400 / DENSE 800 bytes, cut only
between code points), with **no part header**. The reader joins the chunks in order.
Part numbers are only printed under the codes.

Safe's "Import TX" scan reads **one** code and replaces the field, so today a
request must fit in one code. BCH requests do. BTC/DOGE requests with `prevTx`
won't, so phase 2 adds multi-code import to Safe (append each scan until the JSON
parses), and MyCoins shows and reads chunks in the same format.

## Work items

### Phase 0: preconditions (user)

- [x] Test MyCoins' APIs: BTC, BCH, ETH, DOGE, USDT, USDC all pass (2026-12-13).
- [x] Confirm `QrPages` joining rule (see "QR transport").

### Phase 1: Safe, BCH (smallest step, reuses FCH signing) — done 2026-12-13, awaiting a real send

- [x] `RawTxInfo.chain`; `TxChain` (FCH, BCH): address codec, dust 546, fee floor
      1 sat/B and cap 50 sat/B, script ↔ address. (`prevTx` on inputs moves to phase 2.)
- [x] New `CashAddr` codec that checks the checksum on decode (spec vectors in `CashAddrTest`).
- [x] `TxHandler.checkChainRequest`: non-FCH requests are plain P2PKH spends (no multisig,
      CLTV or script inputs; outputs P2PKH/P2SH in CashAddr; change P2PKH; no dust).
      `createTx` uses chain scripts, dust and output sizes; FCH paths unchanged.
- [x] Import → BCH request skips the FCH editor: `ChainTx.prepare` finds the Safe key from the
      sender's hash160, requires every input to belong to it, opens `SignTxActivity`.
      Multisig import refuses non-FCH requests.
- [x] `SignTxActivity` for BCH: chain banner, sender CashAddr, outputs and OP_RETURN decoded
      from the unsigned TX bytes (`ChainTxDecoder`), change marked, inputs, sum, fee
      (sat and sat/B). After signing, the signed TX minus signatures must equal the TX shown.
- [x] BCH spends are not written to Safe's FCH cash DB.
- [x] Tests: `BchTxTest` (refusals, signature verifies against the forkid digest, decoder) and
      a fixed vector **byte-identical to MyCoins' `signBchTransaction`**;
      `FchTxRegressionTest` pins FCH signing to the bytes of the code before this change.
- [x] Emulator smoke test: import a BCH request, review screen, sign.
- [ ] User: small real BCH send (MyCoins builds the request by hand or via phase 4).

### Phase 2: Safe, BTC (native SegWit) and DOGE (legacy)

Decided 2026-12-13:
- A key's BTC address is native SegWit **bc1q… (P2WPKH)**, the default for receiving
  and change; its classic **1…** address (same hash160) is watched too and counted in
  one BTC total. MyCoins already does this for its own keys (BIP143/BIP144 signer,
  checked against the BIP143 example).
- Safe signs watch-only BTC from **bc1q…** first: BIP143 commits to each input's
  amount, so no `prevTx` is needed. Classic 1… inputs (which need `prevTx`) can follow.
- BTC destinations: 1…, 3…, bc1q… (P2WPKH and P2WSH). **Taproot (bc1p…) is refused.**
- Swaps ask which BTC address to use, classic 1… by default, and pay only from it.

- [x] Multi-code "Import TX" scan (append chunks until the JSON parses).
- [x] BTC P2WPKH in Safe (built 2026-12-13, tested on device with a real send): `SegwitTx`
      (BIP144 codec, BIP143 digest, RFC 6979 low-S DER + `SIGHASH_ALL`), `BtcAddress`
      (1…, 3…, bc1q… v0; bc1p… and testnet refused), `TxChain.BTC` (68 vB per input,
      11 vB base, fee cap 200 sat/vB, inputs and change must be the sender's bc1q…,
      no OP_RETURN), witness-aware review decoder that also checks every input is
      signed. Safe's signed TX is byte-identical to MyCoins' signer (`BtcTxTest`).
      MyCoins: BTC in `SAFE_SIGNABLE`, requests from bc1q… coins only, `parseTx` and
      `checkSignedTx` read SegWit (txid without witnesses).
      Also fixed: other-chain fee rates were truncated (7 sat/byte became 6).
- [x] BTC classic 1… inputs (built 2026-12-13, tested on device: a Max send of one 1… and
      three bc1q… coins, txid 9a695e49…7775): the request
      carries `prevTxs` {txid: hex}; Safe checks each previous TX hashes to the txid and
      its output pays the input's 1… address exactly its value (`PREV_TX_MISSING`,
      `PREV_TX_MISMATCH`), then signs with the legacy digest (148 vB per input). Mixed
      bc1q…/1… TXs are byte-identical to MyCoins' signer. MyCoins fetches raw TXs
      (BlockCypher, Blockbook, Blockchair) and checks them before sending.
- [x] Review screen (non-FCH chains): each payment on a highlighted card, amount large and
      the whole address; the request's outputs are payments even when they pay the sender,
      only the output after them going back to the sender is change. FCH keeps its cards.
- [x] DOGE (built 2026-12-13, tested on device with a real send): `TxChain.DOGE` (D… P2PKH key address,
      pays D… and P2SH; dust 0.01 DOGE; fee 0.01–0.1 DOGE/KB, i.e. 1000–10000 koinu/byte;
      148 B per input; no OP_RETURN), `DogeAddress` codec. Every input is legacy-signed, so
      every input needs its previous TX (`PREV_TX_MISSING` / `PREV_TX_MISMATCH`, same check
      as BTC classic inputs). Signing reuses the BTC ECDSA path (legacy digest, low-S DER,
      `SIGHASH_ALL`, TX version 2). `DogeTxTest`: Safe's signed TX is byte-identical to
      MyCoins' `buildDogeTransaction`, each signature verifies, plus refusals. MyCoins:
      DOGE in `SAFE_SIGNABLE`, prevTxs for every input (`needsPrevTx`), fee floor 1000.
      A BlockCypher raw DOGE TX hashes back to its txid (checked live, public block).

### Phase 3: Safe, ETH and USDT

- [x] ETH, USDT, USDC (tested on device 2026-12-13 with real ETH, USDC and USDT sends). Request
      `{"ver":"2","chain":"ETH","sender":"0x…","unsignedTx":"02…"}` (`RawTxInfo.unsignedTx`).
      Safe (`core/eth`): strict `Rlp`, `EthAddress` (EIP-55), `EthTx` reads every shown field
      from the unsigned bytes and signs keccak256 (RFC 6979, low-S, yParity by recovery).
      Accepted: chain ID 1, empty access list, either an ETH transfer (no data, value > 0,
      gas 21000–100000) or `transfer(address,uint256)` to USDT/USDC with value 0 (gas
      21000–200000); priority ≤ max fee; gasLimit × maxFeePerGas ≤ 0.05 ETH. Anything else
      (approve, other contracts, contract creation, zero amount or zero address) is refused.
      The key is found by comparing each Safe key's ETH address with the sender. Review
      screen highlights recipient and amount (the token transfer's, for USDT/USDC) and shows
      token contract, nonce, gas limit, fees and the max network fee. After signing, Safe
      checks the result is the shown TX and recovers to the sender. `EthTxTest`: Safe's
      signed ETH and USDT TXs are byte-identical to MyCoins' signer (yParity 0 and 1).
      MyCoins (`eth/offline-eth.ts`): builds the request with a fresh nonce ('pending') and
      gas, checks the balance covers amount and max gas, checks Safe's reply is the same TX
      signed by the sender, then broadcasts.

### Phase 4: MyCoins Android, online side — FCH and BCH built 2026-12-13, awaiting user test

Safe side:
- [x] Key detail → Pubkey row has a QR button: the bare hex public key, which MyCoins
      imports as a watch-only key (Add Key → pubkey). Not the key JSON (it holds the cipher).
- [x] Import TX appends each scan while the field holds an unfinished JSON, so a
      request split over several codes can be scanned code by code.

MyCoins side (branch `safe-offline-signing`):
- [x] Un-hide BCH (MyCoins `0239b2a`).
- [x] `src/coins/offline-sign.ts`: `buildSafeRequest` (RawTxInfo, coin selection, fee rate
      in coin/KB), `qrChunks` (one code up to 1800 chars, else 800-char codes),
      `joinSignedParts`, `parseTx`, `checkSignedTx` (same inputs in order and signed;
      requested outputs exact; at most one change to `changeTo`; fee ≤ estimate + dust).
- [x] Watch-only Send for FCH/BCH: "Sign with Safe" → request QR → scan Safe's signed TX
      codes → check → confirm → broadcast. Other coins say Safe can't sign them yet.
- [x] `decodeCashAddr` returns the type, so P2SH CashAddr gets a P2SH script.
- [x] Tests: request JSON pinned and signed by Safe's `BchTxTest.signsMyCoinsRequestJson`
      to the same bytes MyCoins then accepts; tampered TXs refused.
- [ ] BTC, DOGE (phase 2) and ETH/USDT/USDC (phase 3) once Safe signs them.
- [ ] User test on devices: FCH and BCH watch-only sends.

### Phase 5: end-to-end tests

- [ ] Small mainnet sends, one per chain: FCH (regression), BCH, BTC, DOGE, ETH, USDT, USDC.
- [ ] Negative tests: tampered `prevTx`, wrong chain, foreign address format,
      `approve` calldata, chainId ≠ 1, fee above the limit.

### Later

iOS / macOS MyCoins ports; Safe for Mac/iOS; BTC SegWit; MetaMask QR.

## Open points

- Exact fee limits per chain (absolute cap and % warning).
- Whether Safe should also keep a per-chain local record of signed TXs (today
  only FCH cash DB is updated).
