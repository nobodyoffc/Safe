package com.fc.safe.myKeys;

import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.fc.fc_ajdk.core.crypto.KeyTools;
import com.fc.fc_ajdk.data.fcData.KeyInfo;
import com.fc.fc_ajdk.utils.Hex;
import com.fc.fc_ajdk.utils.TimberLogger;
import com.fc.safe.R;
import com.fc.safe.db.KeyInfoManager;
import com.fc.safe.home.BaseCryptoActivity;
import com.fc.safe.initiate.ConfigureManager;
import com.fc.safe.utils.TextIconsUtils;
import com.fc.safe.utils.ToastUtils;
import com.fc.safe.utils.WaitingTask;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Ports private keys from a BIP39 mnemonic made by another wallet. The user picks the
 * wallet's derivation path, pages through the derived addresses shown as FID, BTC,
 * ETH, DOGE, LTC or TRX address (whichever their old wallet showed them), ticks the ones they want, and
 * each is saved as a key. Only the ticked private keys are saved, never the phrase:
 * Safe reads a phrase once to port keys in and never makes or keeps one.
 *
 * <p>The same screen as Freer's ImportMnemonicActivity.
 */
public class ImportMnemonicActivity extends BaseCryptoActivity {
    private static final String TAG = "ImportMnemonic";
    private static final int QR_SCAN_PHRASE_REQUEST_CODE = 1001;
    private static final int QR_SCAN_LABEL_REQUEST_CODE = 1002;
    private static final int PAGE_SIZE = 10;
    private static final int MAX_START = Integer.MAX_VALUE - PAGE_SIZE;
    private static final long DEBOUNCE_MS = 400;

    private enum AddressType { FID, BTC, ETH, DOGE, LTC, TRX }

    /** Path templates of common wallets; the "i" level is the address index. Null is Custom. */
    private static final String[] PRESET_PATHS = {
            "m/44'/0'/0'/0/i",
            "m/49'/0'/0'/0/i",
            "m/84'/0'/0'/0/i",
            "m/44'/145'/0'/0/i",
            "m/44'/60'/0'/0/i",
            "m/44'/3'/0'/0/i",
            "m/44'/2'/0'/0/i",
            "m/44'/195'/0'/0/i",
            null
    };
    private static final int[] PRESET_NAMES = {
            R.string.mnemonic_preset_btc44,
            R.string.mnemonic_preset_btc49,
            R.string.mnemonic_preset_btc84,
            R.string.mnemonic_preset_bch,
            R.string.mnemonic_preset_eth,
            R.string.mnemonic_preset_doge,
            R.string.mnemonic_preset_ltc,
            R.string.mnemonic_preset_trx,
            R.string.mnemonic_preset_custom
    };

    private TextInputEditText phraseInput;
    private TextInputEditText passphraseInput;
    private TextInputEditText customPathInput;
    private TextInputEditText labelInput;
    private TextInputLayout customPathLayout;
    private TextView phraseStatus;
    private Spinner pathSpinner;
    private LinearLayout addressList;
    private View pager;
    private TextView pageLabel;
    private Button prevPageButton;
    private Button nextPageButton;
    private TextView selectedCount;
    private Button clearAllButton;
    private Button saveButton;

    private int startIndex = 0;
    private AddressType addressType = AddressType.FID;
    /** Ticked addresses by full path. They outlive a page or path change, not a phrase change. */
    private final Set<String> selectedPaths = new LinkedHashSet<>();
    /** Drops a page that arrives after the inputs changed again. UI thread only. */
    private int generation;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRunnable = this::refresh;
    /** The last seed and what it came from, so paging skips PBKDF2. Executor thread only. */
    private byte[] cachedSeed;
    private String cachedSeedPhrase;
    private String cachedSeedPassphrase;

    private record Row(String path, String address) {}

    @Override
    protected int getLayoutId() {
        return R.layout.activity_import_mnemonic;
    }

    @Override
    protected String getActivityTitle() {
        return getString(R.string.import_mnemonic);
    }

    @Override
    protected void initializeViews() {
        // The phrase is every key of the wallet: keep it out of screenshots and recents.
        // (SafeApplication already does this for every screen; kept here so it holds
        // on its own.)
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        phraseInput = findViewById(R.id.phraseView).findViewById(R.id.textInput);
        phraseInput.setHint(R.string.mnemonic_hint);
        phraseInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        phraseInput.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        phraseInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);

        passphraseInput = findViewById(R.id.passphraseInput);
        passphraseInput.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);

        labelInput = findViewById(R.id.labelView).findViewById(R.id.textInput);
        labelInput.setHint(R.string.input_the_label);

        customPathLayout = findViewById(R.id.customPathLayout);
        customPathInput = findViewById(R.id.customPathInput);
        phraseStatus = findViewById(R.id.phraseStatus);
        pathSpinner = findViewById(R.id.pathSpinner);
        addressList = findViewById(R.id.addressList);
        pager = findViewById(R.id.pager);
        pageLabel = findViewById(R.id.pageLabel);
        prevPageButton = findViewById(R.id.prevPageButton);
        nextPageButton = findViewById(R.id.nextPageButton);
        selectedCount = findViewById(R.id.selectedCount);
        clearAllButton = findViewById(R.id.clearButton);
        saveButton = findViewById(R.id.saveButton);

        List<String> names = new ArrayList<>();
        for (int i = 0; i < PRESET_NAMES.length; i++) {
            String name = getString(PRESET_NAMES[i]);
            names.add(PRESET_PATHS[i] == null ? name : name + "  " + PRESET_PATHS[i]);
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        pathSpinner.setAdapter(adapter);
    }

    @Override
    protected void setupButtons() {
        TextIconsUtils.setupTextIcons(this, R.id.phraseView, R.id.scanIcon, QR_SCAN_PHRASE_REQUEST_CODE);
        TextIconsUtils.setupTextIcons(this, R.id.labelView, R.id.scanIcon, QR_SCAN_LABEL_REQUEST_CODE);

        // Another phrase or passphrase makes every path a different key: start over.
        TextWatcher keyChanged = afterChange(() -> {
            selectedPaths.clear();
            startIndex = 0;
            updateSelectedCount();
            scheduleRefresh();
        });
        phraseInput.addTextChangedListener(keyChanged);
        passphraseInput.addTextChangedListener(keyChanged);
        customPathInput.addTextChangedListener(afterChange(this::scheduleRefresh));

        pathSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                boolean custom = PRESET_PATHS[position] == null;
                customPathLayout.setVisibility(custom ? View.VISIBLE : View.GONE);
                if (custom && textOf(customPathInput).trim().isEmpty()) {
                    customPathInput.setText(PRESET_PATHS[0]);
                }
                startIndex = 0;
                refresh();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        RadioGroup typeGroup = findViewById(R.id.addressTypeGroup);
        typeGroup.setOnCheckedChangeListener((group, checkedId) -> {
            if (checkedId == R.id.showBtc) addressType = AddressType.BTC;
            else if (checkedId == R.id.showEth) addressType = AddressType.ETH;
            else if (checkedId == R.id.showDoge) addressType = AddressType.DOGE;
            else if (checkedId == R.id.showLtc) addressType = AddressType.LTC;
            else if (checkedId == R.id.showTrx) addressType = AddressType.TRX;
            else addressType = AddressType.FID;
            refresh();
        });

        prevPageButton.setOnClickListener(v -> goToStart(Math.max(0, startIndex - PAGE_SIZE)));
        nextPageButton.setOnClickListener(v -> goToStart(Math.min(MAX_START, startIndex + PAGE_SIZE)));
        pageLabel.setOnClickListener(v -> askStartIndex());

        clearAllButton.setOnClickListener(v -> clearInputs());
        saveButton.setOnClickListener(v -> save());
    }

    @Override
    protected void handleQrScanResult(int requestCode, String qrContent) {
        if (requestCode == QR_SCAN_PHRASE_REQUEST_CODE) {
            phraseInput.setText(qrContent);
        } else if (requestCode == QR_SCAN_LABEL_REQUEST_CODE) {
            labelInput.setText(qrContent);
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacks(refreshRunnable);
        executor.execute(this::wipeCachedSeed);
        executor.shutdown();
        super.onDestroy();
    }

    // ---- Deriving a page ----

    private void scheduleRefresh() {
        mainHandler.removeCallbacks(refreshRunnable);
        mainHandler.postDelayed(refreshRunnable, DEBOUNCE_MS);
    }

    private void refresh() {
        mainHandler.removeCallbacks(refreshRunnable);
        int gen = ++generation;
        customPathLayout.setError(null);

        String phrase = KeyTools.normalizeMnemonic(textOf(phraseInput));
        if (!showPhraseStatus(phrase)) {
            showRows(null);
            return;
        }

        String template = currentTemplate();
        List<int[]> paths = new ArrayList<>();
        try {
            for (int i = 0; i < PAGE_SIZE; i++) paths.add(pathFor(template, startIndex + i));
        } catch (IllegalArgumentException e) {
            customPathLayout.setError(getString(R.string.mnemonic_bad_path, e.getMessage()));
            showRows(null);
            return;
        }

        // Passphrase spaces count in BIP39, so it is not trimmed.
        String passphrase = textOf(passphraseInput);
        AddressType type = addressType;
        executor.execute(() -> {
            List<Row> rows = new ArrayList<>();
            String error = null;
            try {
                byte[] seed = seedFor(phrase, passphrase);
                for (int[] path : paths) {
                    byte[] prikey = KeyTools.bip32PrikeyFromSeed(seed, path);
                    byte[] pubkey = KeyTools.prikeyToPubkey(prikey);
                    Arrays.fill(prikey, (byte) 0);
                    rows.add(new Row(KeyTools.formatBip32Path(path), addressOf(pubkey, path, type)));
                }
            } catch (Exception e) {
                TimberLogger.e(TAG, "Derivation failed: %s", e.getMessage());
                error = e.getMessage();
            }
            List<Row> result = error == null ? rows : null;
            String finalError = error;
            mainHandler.post(() -> {
                if (gen != generation || isFinishing() || isDestroyed()) return;
                if (finalError != null) {
                    ToastUtils.showError(this, getString(R.string.operation_failed_with_message, finalError));
                }
                showRows(result);
            });
        });
    }

    /** Shows what is wrong with the phrase, or that it is valid. True when valid. */
    private boolean showPhraseStatus(String phrase) {
        if (phrase.isEmpty()) {
            phraseStatus.setVisibility(View.GONE);
            return false;
        }
        String[] words = phrase.split(" ");
        String error = null;
        try {
            Set<String> wordList = new HashSet<>(KeyTools.bip39WordList());
            for (String word : words) {
                if (!wordList.contains(word)) {
                    error = getString(R.string.mnemonic_status_unknown_word, word);
                    break;
                }
            }
            if (error == null && (words.length < 12 || words.length > 24 || words.length % 3 != 0)) {
                error = getString(R.string.mnemonic_status_count, words.length);
            }
            if (error == null) KeyTools.mnemonicToBytes(phrase);
        } catch (IllegalArgumentException e) {
            error = getString(R.string.mnemonic_status_bad_checksum);
        } catch (Exception e) {
            error = getString(R.string.operation_failed_with_message, e.getMessage());
        }
        phraseStatus.setVisibility(View.VISIBLE);
        phraseStatus.setText(error != null ? error : getString(R.string.mnemonic_status_valid, words.length));
        phraseStatus.setTextColor(getColor(error != null ? R.color.error : R.color.colorPrimary));
        return error == null;
    }

    private byte[] seedFor(String phrase, String passphrase) throws Exception {
        if (cachedSeed != null && phrase.equals(cachedSeedPhrase) && passphrase.equals(cachedSeedPassphrase)) {
            return cachedSeed;
        }
        wipeCachedSeed();
        cachedSeed = KeyTools.mnemonicToSeed(phrase, passphrase);
        cachedSeedPhrase = phrase;
        cachedSeedPassphrase = passphrase;
        return cachedSeed;
    }

    private void wipeCachedSeed() {
        if (cachedSeed != null) Arrays.fill(cachedSeed, (byte) 0);
        cachedSeed = null;
        cachedSeedPhrase = null;
        cachedSeedPassphrase = null;
    }

    private String currentTemplate() {
        int position = pathSpinner.getSelectedItemPosition();
        String preset = position >= 0 && position < PRESET_PATHS.length ? PRESET_PATHS[position] : PRESET_PATHS[0];
        return preset != null ? preset : textOf(customPathInput);
    }

    /**
     * The path for an address index: the template's "i" level becomes the index, so
     * "m/44'/60'/i'/0/0" (Ledger Live) works too. A template without one gets the index
     * appended.
     */
    static int[] pathFor(String template, int index) {
        String text = template == null ? "" : template.replaceAll("\\s", "");
        String[] levels = text.split("/", -1);
        boolean found = false;
        for (int i = 1; i < levels.length; i++) {
            String level = levels[i];
            if (level.equals("i") || level.equals("i'") || level.equalsIgnoreCase("ih")) {
                if (found) throw new IllegalArgumentException("only one i level");
                levels[i] = index + level.substring(1);
                found = true;
            }
        }
        String path = found ? String.join("/", levels) : text + "/" + index;
        return KeyTools.parseBip32Path(path);
    }

    /** The address the wallet that uses this path would have shown. */
    private static String addressOf(byte[] pubkey, int[] path, AddressType type) {
        switch (type) {
            case BTC: {
                int purpose = path.length > 0 ? path[0] : 0;
                if (purpose == (0x80000000 | 84)) return KeyTools.pubkeyToBtcP2wpkhAddr(pubkey);
                if (purpose == (0x80000000 | 49)) return KeyTools.pubkeyToBtcP2shP2wpkhAddr(pubkey);
                return KeyTools.pubkeyToBtcAddr(pubkey);
            }
            case ETH:
                return KeyTools.toEip55Address(KeyTools.pubkeyToEthAddr(pubkey));
            case DOGE:
                return KeyTools.pubkeyToDogeAddr(pubkey);
            case LTC:
                return KeyTools.pubkeyToLtcAddr(pubkey);
            case TRX:
                return KeyTools.pubkeyToTrxAddr(Hex.toHex(pubkey));
            default:
                return KeyTools.pubkeyToFchAddr(pubkey);
        }
    }

    private void showRows(List<Row> rows) {
        addressList.removeAllViews();
        if (rows == null || rows.isEmpty()) {
            pager.setVisibility(View.GONE);
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(this);
        for (Row row : rows) {
            View item = inflater.inflate(R.layout.item_derived_address, addressList, false);
            CheckBox check = item.findViewById(R.id.check);
            ((TextView) item.findViewById(R.id.address)).setText(row.address());
            ((TextView) item.findViewById(R.id.path)).setText(row.path());
            check.setChecked(selectedPaths.contains(row.path()));
            item.setOnClickListener(v -> {
                if (!selectedPaths.remove(row.path())) selectedPaths.add(row.path());
                check.setChecked(selectedPaths.contains(row.path()));
                updateSelectedCount();
            });
            item.setOnLongClickListener(v -> {
                copyToClipboard(row.address(), "address");
                return true;
            });
            addressList.addView(item);
        }
        pager.setVisibility(View.VISIBLE);
        pageLabel.setText(getString(R.string.mnemonic_page, startIndex, startIndex + PAGE_SIZE - 1));
        prevPageButton.setEnabled(startIndex > 0);
        prevPageButton.setAlpha(startIndex > 0 ? 1f : 0.3f);
        nextPageButton.setEnabled(startIndex < MAX_START);
    }

    private void goToStart(int start) {
        if (start == startIndex) return;
        startIndex = start;
        refresh();
    }

    private void askStartIndex() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(startIndex));
        input.setSelectAllOnFocus(true);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle(R.string.mnemonic_go_to_index)
                .setView(box)
                .setPositiveButton(R.string.ok, (d, w) -> {
                    try {
                        long value = Long.parseLong(input.getText().toString().trim());
                        goToStart((int) Math.max(0, Math.min(MAX_START, value)));
                    } catch (NumberFormatException ignore) {
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void updateSelectedCount() {
        selectedCount.setText(selectedPaths.isEmpty() ? "" : getString(R.string.mnemonic_selected, selectedPaths.size()));
    }

    private void clearInputs() {
        phraseInput.setText("");
        passphraseInput.setText("");
        labelInput.setText("");
        selectedPaths.clear();
        startIndex = 0;
        updateSelectedCount();
        executor.execute(this::wipeCachedSeed);
        refresh();
    }

    // ---- Saving ----

    private void save() {
        hideKeyboard();
        String phrase = KeyTools.normalizeMnemonic(textOf(phraseInput));
        if (!showPhraseStatus(phrase)) {
            ToastUtils.showWarning(this, getString(R.string.mnemonic_hint));
            return;
        }
        if (selectedPaths.isEmpty()) {
            ToastUtils.showWarning(this, getString(R.string.mnemonic_select_one));
            return;
        }
        String passphrase = textOf(passphraseInput);
        String baseLabel = textOf(labelInput).trim();
        List<String> paths = new ArrayList<>(selectedPaths);
        byte[] symkey = ConfigureManager.getInstance().getSymkey();

        WaitingTask.run(this, getString(R.string.mnemonic_deriving), () -> {
            byte[] seed = KeyTools.mnemonicToSeed(phrase, passphrase);
            try {
                List<KeyInfo> keys = new ArrayList<>();
                for (String path : paths) {
                    byte[] prikey = KeyTools.bip32PrikeyFromSeed(seed, KeyTools.parseBip32Path(path));
                    // KeyInfo keeps the key bytes, so they are not wiped here.
                    keys.add(new KeyInfo(labelFor(baseLabel, path, paths.size()), prikey, symkey));
                }
                return keys;
            } finally {
                Arrays.fill(seed, (byte) 0);
            }
        }, this::onKeysDerived);
    }

    private static String labelFor(String baseLabel, String path, int count) {
        if (baseLabel.isEmpty()) return path;
        return count == 1 ? baseLabel : baseLabel + " " + path;
    }

    private void onKeysDerived(List<KeyInfo> keys) {
        if (keys == null || keys.isEmpty()) {
            ToastUtils.showError(this, getString(R.string.operation_failed_with_message, ""));
            return;
        }
        // Asks before replacing a key that is already here, then finishes.
        KeyInfoManager.saveAndFinish(this, keys);
    }

    // ---- Helpers ----

    private static String textOf(EditText input) {
        return input.getText() == null ? "" : input.getText().toString();
    }

    private static TextWatcher afterChange(Runnable action) {
        return new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                action.run();
            }
        };
    }
}
