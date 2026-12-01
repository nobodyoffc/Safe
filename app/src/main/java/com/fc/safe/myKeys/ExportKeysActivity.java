package com.fc.safe.myKeys;

import com.fc.safe.utils.WaitingTask;
import static com.fc.safe.myKeys.BackupKeysActivity.addKeyInfoJson;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.RadioButton;
import android.widget.RadioGroup;

import com.fc.fc_ajdk.config.Configure;
import com.fc.fc_ajdk.data.fcData.AlgorithmId;
import com.fc.fc_ajdk.data.fcData.KeyInfo;
import com.fc.fc_ajdk.utils.JsonUtils;
import com.fc.safe.R;
import com.fc.safe.home.BaseCryptoActivity;
import com.fc.safe.initiate.ConfigureManager;
import com.fc.safe.models.BackupHeader;
import com.fc.safe.models.BackupKey;
import com.fc.safe.ui.RandomPasswordDialog;
import com.fc.safe.ui.SingleInputActivity;
import com.fc.safe.utils.BackupQrDialog;
import com.fc.safe.utils.QRCodeGenerator;
import com.fc.safe.utils.ToastUtils;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;

public class ExportKeysActivity extends BaseCryptoActivity {
    private static final String TAG = "ExportKeys";
    public static final String CURRENT_PASSWORD = "Current Password";
    public static final String RANDOM_PASSWORD = "Random Password";
    public static final String DON_T_ENCRYPT = "Don't encrypt";

    private List<KeyInfo> keyInfoList;
    private RadioGroup encryptByGroup;
    private Button exportButton;
    private Button makeQrButton;
    private Button copyButton;
    private View resultView;
    private TextInputEditText resultTextBox;
    private final List<String> jsonList = new ArrayList<>();
    private final BackupQrDialog.Items qrItems = new BackupQrDialog.Items();
    /** The last export had no password: the QR dialog warns when an item spans codes. */
    private boolean exportedUnencrypted;

    private RadioButton currentPasswordButton;
    private RadioButton randomPasswordButton;
    private RadioButton noneButton;
    private static final int REQUEST_CODE_PASSWORD = 3001;
    private BackupHeader backupHeader = null;
    /** The random password of the last export, to show once it has finished. */
    private String pendingRandomPassword = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Get and parse the key info list from intent
        String keyInfoListJson = getIntent().getStringExtra("keyInfoList");
        if(keyInfoListJson == null){
            ToastUtils.showError(this, getString(R.string.keyinfo_list_is_null));
            finish();
            return;
        }
        keyInfoList = JsonUtils.listFromJson(keyInfoListJson, KeyInfo.class);
        if (keyInfoList == null || keyInfoList.isEmpty()) {
            ToastUtils.showError(this, getString(R.string.keyinfo_list_is_empty));
            finish();
            return;
        }
        // No decryption needed for KeyInfo like Secret
    }

    @Override
    protected int getLayoutId() {
        return R.layout.activity_export_secret;
    }

    @Override
    protected String getActivityTitle() {
        return getString(R.string.export_tx);
    }

    @Override
    protected void initializeViews() {
        encryptByGroup = findViewById(R.id.encrypt_by_group);
        exportButton = findViewById(R.id.export_button);
        makeQrButton = findViewById(R.id.make_qr_button);
        copyButton = findViewById(R.id.copy_button);
        resultView = findViewById(R.id.resultView);
        resultTextBox = resultView.findViewById(R.id.textBoxWithMakeQrLayout);

        currentPasswordButton = findViewById(R.id.encrypt_current_password);
        randomPasswordButton = findViewById(R.id.encrypt_random_password);
        noneButton = findViewById(R.id.encrypt_none);

        setupRadioButtonListeners();
        setupIoIconsView(R.id.resultView, R.id.makeQrIcon, true, false, false, false,
                this::makeQr, null, null, null);
        updateButtonStates();
    }

    private void updateButtonStates() {
        boolean enabled = jsonList != null && !jsonList.isEmpty();
        makeQrButton.setEnabled(enabled);
        makeQrButton.setAlpha(enabled ? 1f : 0.5f);
        copyButton.setEnabled(enabled);
        copyButton.setAlpha(enabled ? 1f : 0.5f);
    }

    private void makeQr() {
        // Item by item: a lost or misordered code costs only its own item.
        BackupQrDialog.show(this, qrItems, backupHeader, exportedUnencrypted, "keys");
    }

    private void setupRadioButtonListeners() {
        RadioButton[] allButtons = {currentPasswordButton, randomPasswordButton, noneButton};
        for (RadioButton button : allButtons) {
            button.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (isChecked) {
                    for (RadioButton otherButton : allButtons) {
                        if (otherButton != buttonView) {
                            otherButton.setChecked(false);
                        }
                    }
                }
            });
        }
    }

    @Override
    protected void setupButtons() {
        exportButton.setOnClickListener(v -> {
            jsonList.clear();
            qrItems.clear();
            if (currentPasswordButton.isChecked()) {
                getInputtedString("Input current password:");
                return;
            } else {
                doExport(null, null);
            }
        });

        makeQrButton.setOnClickListener(v -> makeQr());

        copyButton.setOnClickListener(v -> {
            String textToCopy = JsonUtils.makeJsonListString(jsonList);
            if (textToCopy != null && !textToCopy.isEmpty()) {
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                ClipData clip = ClipData.newPlainText("Exported Keys", textToCopy);
                clipboard.setPrimaryClip(clip);
                ToastUtils.makeText(this, getString(R.string.copied_to_clipboard));
            } else {
                ToastUtils.showWarning(this, getString(R.string.nothing_to_copy));
            }
        });
    }

    private void doExport(String password, String inputSymkeyStr) {
        String encryptMethod = selectedEncryptMethod();
        if (encryptMethod == null) return;
        // Every encrypted item costs one Argon2id run, so build the export off the UI thread.
        WaitingTask.run(this, getString(R.string.please_wait), () -> generateExportResult(password, encryptMethod), result -> {
            if (result != null && !result.isEmpty()) {
                displayResult(result);
                if (pendingRandomPassword != null) new RandomPasswordDialog(this, pendingRandomPassword).show();
            }
            updateButtonStates();
        });
    }

    /** @return the chosen encryption method, or null after asking the user to choose one. */
    private String selectedEncryptMethod() {
        if (currentPasswordButton != null && currentPasswordButton.isChecked()) {
            return CURRENT_PASSWORD;
        } else if (randomPasswordButton != null && randomPasswordButton.isChecked()) {
            return RANDOM_PASSWORD;
        } else if (noneButton != null && noneButton.isChecked()) {
            return DON_T_ENCRYPT;
        }
        ToastUtils.showWarning(this, getString(R.string.select_encryption_method));
        return null;
    }

    private String generateExportResult(String enteredPassword, String encryptMethod) {


        backupHeader = new BackupHeader();
        backupHeader.settClass(KeyInfo.class.getSimpleName());
        backupHeader.setTime(System.currentTimeMillis());
        backupHeader.setItems(keyInfoList.size());

        List<String> keyAndHeaderList = new ArrayList<>();
        exportedUnencrypted = DON_T_ENCRYPT.equals(encryptMethod);
        String randomPassword = null;
        pendingRandomPassword = null;
        switch (encryptMethod) {
            case CURRENT_PASSWORD -> {
                if (enteredPassword == null || enteredPassword.isEmpty()) {
                    ToastUtils.showWarning(this, getString(R.string.please_enter_password));
                    return null;
                }
                byte[] passwordBytes = enteredPassword.getBytes();
                if (!ConfigureManager.getInstance().verifyPassword(passwordBytes)) {
                    ToastUtils.showError(this, getString(R.string.incorrect_password));
                    return null;
                }
                backupHeader.setAlg(AlgorithmId.FC_AesGcm256_No1_NrC7.getDisplayName());
            }
            case RANDOM_PASSWORD -> {
                randomPassword = BackupKey.makeRandomPassword();
                pendingRandomPassword = randomPassword;
                backupHeader.setAlg(AlgorithmId.FC_AesGcm256_No1_NrC7.getDisplayName());
            }
            case DON_T_ENCRYPT -> {backupHeader=null;}
        }

        if (!encryptMethod.equals(DON_T_ENCRYPT)) {
            backupHeader.setAlg(AlgorithmId.FC_AesGcm256_No1_NrC7.getDisplayName());

            BackupKey backupKey = BackupKey.makeBackupKey(backupHeader, null, randomPassword,this);

            String backupKeyJson = JsonUtils.toNiceJson(backupKey);
            keyAndHeaderList.add(backupKeyJson);

            String headerNiceJson = backupHeader.toNiceJson();
            keyAndHeaderList.add(headerNiceJson);

            jsonList.addAll(keyAndHeaderList);
            qrItems.addHint(keyAndHeaderList.get(0), this);
            qrItems.addHeader(keyAndHeaderList.get(1), this);
        }

        byte[] dbSymkey = ConfigureManager.getInstance().getSymkey();

        for (int i = 0; i < keyInfoList.size(); i++) {
            KeyInfo keyInfo = keyInfoList.get(i);
            if (keyInfo == null) continue;
            String json = addKeyInfoJson(enteredPassword, encryptMethod, keyInfo, randomPassword, dbSymkey, this);
            if (json != null) qrItems.add(json, BackupQrDialog.fidLabel(keyInfo.getLabel(), keyInfo.getId()), keyInfo.getId());
            if(json!=null)jsonList.add(json);
        }

        return JsonUtils.makeJsonListString(jsonList);
    }
//
//    private void addItemJson(String enteredPassword, String encryptMethod, KeyInfo passedKeyInfo, String randomPassword, byte[] symKey, byte[] appSymkey) {
//        if(passedKeyInfo==null)return;
//        if(passedKeyInfo.getPriKey()==null && passedKeyInfo.getPriKeyCipher()==null)return;
//        if(passedKeyInfo.getPriKey()==null && passedKeyInfo.getPriKeyCipher()!=null){
//            byte[] priKeyBytes = Decryptor.decryptPriKey(passedKeyInfo.getPriKeyCipher(), appSymkey);
//            if(priKeyBytes==null)return;
//            passedKeyInfo.setPriKey(Hex.toHex(priKeyBytes));
//        }
//
//        KeyInfo keyInfo = new KeyInfo();
//        keyInfo.setPriKey(passedKeyInfo.getPriKey());
//        keyInfo.setLabel(passedKeyInfo.getLabel());
//        keyInfo.setSaveTime(passedKeyInfo.getSaveTime());
//        if(passedKeyInfo.getPriKey()==null){
//            keyInfo.setId(passedKeyInfo.getId());
//            keyInfo.setPubKey(passedKeyInfo.getPubKey());
//        }
//
//        String keyInfoJson;
//        try {
//             switch (encryptMethod) {
//                 case CURRENT_PASSWORD:
//                     keyInfoJson = new Encryptor().encryptByPassword(keyInfo.toBytes(), enteredPassword.toCharArray()).toNiceJson();
//                     break;
//                 case RANDOM_PASSWORD:
//                     keyInfoJson = new Encryptor().encryptByPassword(keyInfo.toBytes(), randomPassword.toCharArray()).toNiceJson();
//                     break;
//                 case SYM_KEY:
//                     keyInfoJson = new Encryptor().encryptBySymkey(keyInfo.toBytes(), symKey).toNiceJson();
//                     break;
//                 default:
//                     keyInfoJson = JsonUtils.toNiceJson(keyInfo);
//                     break;
//            }
//        } catch (Exception e) {
//            TimberLogger.e(TAG, "Error encrypting key: %s", keyInfo.getId());
//            ToastUtils.showError(this, "Error encrypting key: " + keyInfo.getId());
//            return;
//        }
//        jsonList.add(keyInfoJson);
//    }

    private void getInputtedString(String promote) {
        Intent intent = new Intent(this, SingleInputActivity.class);
        intent.putExtra(SingleInputActivity.EXTRA_PROMOTE, promote);
        intent.putExtra(SingleInputActivity.EXTRA_INPUT_TYPE, "password");
        startActivityForResult(intent, REQUEST_CODE_PASSWORD);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK && data != null) {
            if (requestCode == REQUEST_CODE_PASSWORD) {
                String password = data.getStringExtra(SingleInputActivity.EXTRA_RESULT);
                doExport(password, null);
            }
        }
    }

    private void displayResult(String result) {
        if (resultTextBox != null && resultView != null) {
            resultTextBox.setText(result);
            resultView.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void handleQrScanResult(int requestCode, String qrContent) {
        // Not used in this context
    }
} 