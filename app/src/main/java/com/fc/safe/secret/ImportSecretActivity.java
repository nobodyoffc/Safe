package com.fc.safe.secret;

import com.fc.safe.utils.WaitingTask;
import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.widget.TextView;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.fc.fc_ajdk.data.feipData.Secret;
import com.fc.safe.R;
import com.fc.safe.home.BaseCryptoActivity;
import com.fc.safe.db.SecretManager;
import com.fc.safe.utils.FileUtils;
import com.fc.safe.utils.ToastUtils;
import com.fc.safe.utils.BackupJson;
import com.fc.safe.utils.BackupImportNotes;
import com.google.android.material.textfield.TextInputEditText;

import java.io.File;
import java.io.FileInputStream;
import java.util.List;

public class ImportSecretActivity extends BaseCryptoActivity {
    private static final String TAG = "ImportSecretActivity";
    private static final int QR_SCAN_JSON_REQUEST_CODE = 1001;
    private static final int PERMISSION_REQUEST_STORAGE = 1001;

    private LinearLayout secretJsonInputContainer;
    private LinearLayout secretButtonContainer;
    private TextInputEditText secretJsonInput;
    private TextView scanProgress;
    /** The typed or scanned text of the import under way, for the shortfall check; null for a file. */
    private String importedText;
    private Button secretClearButton;
    private Button secretImportButton;
    private String type;
    private FcEntityImporter<Secret> fcEntityImporter;
    private ActivityResultLauncher<Intent> filePickerLauncher;
    private ActivityResultLauncher<Intent> inputLauncher;
    private List<Secret> importedSecretList;
    private String currentFilePath;
    private boolean isFileMode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        type = getIntent().getStringExtra("type");
        initSecretImporter();
        checkStoragePermission();
    }

    private void checkStoragePermission() {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                        new String[]{Manifest.permission.READ_EXTERNAL_STORAGE},
                        PERMISSION_REQUEST_STORAGE);
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_STORAGE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                // Permission granted
            } else {
                ToastUtils.showWarning(this, getString(R.string.storage_permission_is_required_to_read_backup_files));
            }
        }
    }

    private void initSecretImporter() {
        fcEntityImporter = new FcEntityImporter<>(this, Secret.class, new FcEntityImporter.OnImportListener<Secret>() {
            @Override
            public void onImportSuccess(List<Secret> result) {
                BackupImportNotes.warnShortfall(ImportSecretActivity.this, importedText, result == null ? 0 : result.size());
                SecretManager.saveAndFinish(ImportSecretActivity.this, result);
            }

            @Override
            public void onImportError(String error) {
                showToast(getString(R.string.operation_failed_with_message, error));
            }

            @Override
            public void onPasswordRequired(Intent intent) {
                inputLauncher.launch(intent);
            }
        });
        fcEntityImporter.setType(type);
    }

    private void initViews() {
        secretJsonInputContainer = findViewById(R.id.secretJsonInputContainer);
        secretButtonContainer = findViewById(R.id.secretButtonContainer);

        secretJsonInput = secretJsonInputContainer.findViewById(R.id.secretJsonInput).findViewById(R.id.textInput);
        secretJsonInput.setHint(R.string.input_the_secret_json);
        scanProgress = findViewById(R.id.secretScanProgress);
        secretJsonInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) {
                String line = isFileMode ? null : BackupImportNotes.progressLine(ImportSecretActivity.this, s.toString());
                scanProgress.setText(line);
                scanProgress.setVisibility(line == null ? View.GONE : View.VISIBLE);
            }
        });

        secretClearButton = findViewById(R.id.secretClearButton);
        secretImportButton = findViewById(R.id.secretImportButton);

        // Initialize launchers
        inputLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        fcEntityImporter.handleInputResult(result.getData());
                    }
                });

        filePickerLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                        Uri uri = result.getData().getData();
                        if (uri != null) {
                            handleFileSelection(uri);
                        }
                    }
                });

        setupIoIconsView(R.id.secretJsonInput, R.id.scanIcon, false, false, true, true,
                null, null, () -> startQrScan(QR_SCAN_JSON_REQUEST_CODE), this::openFilePicker);
    }

    private void handleFileSelection(Uri uri) {
        String filePath = FileUtils.getPathFromUri(this, uri);
        String fileName = FileUtils.getFileNameFromUri(this, uri);

        if (filePath == null || fileName == null) {
            showToast(getString(R.string.failed_to_load_file));
            return;
        }

        currentFilePath = filePath;
        isFileMode = true;
        secretJsonInput.setText(R.string.file_loaded_import_it);
        secretJsonInput.setEnabled(false);
        secretJsonInput.setTextColor(Color.GRAY);
    }

    private void openFilePicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        // Set initial directory to Downloads
        intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, 
            DocumentsContract.buildRootUri("com.android.providers.downloads.documents", "downloads"));
        filePickerLauncher.launch(intent);
    }

    private void setupListeners() {
        secretClearButton.setOnClickListener(v -> {
            FcEntityImporter.hideKeyboard(getCurrentFocus());
            secretJsonInput.setText("");
            secretJsonInput.setEnabled(true);
            isFileMode = false;
        });

        secretImportButton.setOnClickListener(v -> {
            File file = isFileMode && currentFilePath != null ? new File(currentFilePath) : null;
            if (file != null && !file.exists()) {
                showToast(getString(R.string.file_not_found));
                return;
            }
            String jsonText = secretJsonInput.getText() != null ? secretJsonInput.getText().toString() : "";
            importedText = file != null ? null : jsonText;
            // Every password cipher in a backup costs one Argon2id run, so import off the UI thread.
            WaitingTask.run(this, getString(R.string.please_wait), () -> {
                if (file != null) {
                    try (FileInputStream fis = new FileInputStream(file)) {
                        fcEntityImporter.importEntity(fis);
                    }
                } else {
                    fcEntityImporter.importEntity(jsonText);
                }
                return true;
            }, done -> {
                if (done == null) showToast(getString(R.string.no_secret_found));
            });
        });
    }

    @Override
    protected int getLayoutId() {
        return R.layout.activity_import_secret;
    }

    @Override
    protected String getActivityTitle() {
        return getString(R.string.import_tx);
    }

    @Override
    protected void initializeViews() {
        initViews();
    }

    @Override
    protected void setupButtons() {
        setupListeners();
    }

    @Override
    protected void handleQrScanResult(int requestCode, String qrContent) {
        if (requestCode == QR_SCAN_JSON_REQUEST_CODE) {
            // A backup's codes may come in several goes: add to one already begun.
            String current = secretJsonInput.getText() == null || isFileMode ? "" : secretJsonInput.getText().toString();
            secretJsonInput.setText(BackupJson.appendScanned(current, qrContent));
            secretJsonInput.setEnabled(true);
            isFileMode=false;
        }
    }
} 