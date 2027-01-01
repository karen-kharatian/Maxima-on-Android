/*
    Copyright (C) 2026-2027 Karen Kharatian (https://github.com/karen-kharatian)

    This file is part of Maxima on Android.

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program. If not, see https://www.gnu.org/licenses/.
*/

package com.k_soft.maxima;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.Editable;
import android.text.Layout;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.MultiAutoCompleteTextView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import java.lang.ref.WeakReference;

/**
 * Full-screen, vertically scrollable command editor with line wrapping and
 * Maxima autocompletion, synchronized with MainActivity's single-line input.
 */
public final class CommandInputActivity extends AppCompatActivity {
    static final String SENDER = "CommandInputActivity";
    static final String EXTRA_COMMAND_TEXT = "command_text";
    static final String EXTRA_SUBMIT = "submit";
    private static final int REQUEST_MANUAL = 100;

    // Active instance reference so MainActivity can update the toolbar Send state in real time.
    private static WeakReference<CommandInputActivity> activeInstanceRef =
            new WeakReference<CommandInputActivity>(null);

    private View inputContainer;
    private MultiAutoCompleteTextView inputEditText;
    private View completionAnchor;
    private ArrayAdapter<String> completionAdapter;
    private boolean hasFinished = false;
    private boolean lastInputEmpty = true;

    private final Runnable updateAnchorRunnable = new Runnable() {
        @Override
        public void run() {
            updateCompletionAnchor();
        }
    };

    static CommandInputActivity getActiveInstance() {
        return activeInstanceRef.get();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_command_input);
        SystemBars.setUp(this);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finishWithResult(false);
            }
        });

        inputContainer = findViewById(R.id.commandInputContainer);
        inputEditText = findViewById(R.id.commandInputEditText);
        completionAnchor = findViewById(R.id.completionAnchor);

        applyInputPreferences();
        setupAutocompletion();

        if (savedInstanceState == null) {
            String initialText = getIntent().getStringExtra(EXTRA_COMMAND_TEXT);
            if (initialText != null) {
                inputEditText.setText(initialText);
            }
            inputEditText.setSelection(inputEditText.getText().length());
        }

        lastInputEmpty = inputEditText.getText().length() == 0;
        inputEditText.requestFocus();
        inputEditText.post(updateAnchorRunnable);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_MANUAL && resultCode == RESULT_OK && data != null) {
            String sender = data.getStringExtra("sender");
            if (ManualActivity.SENDER.equals(sender)) {
                String mcmd = data.getStringExtra("maxima command");
                if (mcmd != null) {
                    String[] commands = MaximaText.exampleCommands(mcmd);
                    if (commands.length > 0 && inputEditText != null) {
                        MainActivity main = MainActivity.getActiveInstance();
                        if (main != null) {
                            main.queueExampleCommands(commands, 1);
                        }
                        inputEditText.setText(commands[0]);
                        inputEditText.setSelection(commands[0].length());
                        inputEditText.requestFocus();
                        lastInputEmpty = inputEditText.getText().length() == 0;
                        invalidateOptionsMenu();
                    }
                }
            }
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        activeInstanceRef = new WeakReference<CommandInputActivity>(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyInputPreferences();
        if (completionAdapter != null) {
            completionAdapter.notifyDataSetChanged();
        }
        if (inputEditText != null) {
            lastInputEmpty = inputEditText.getText().length() == 0;
            inputEditText.post(updateAnchorRunnable);
        }
        invalidateOptionsMenu();
    }

    @Override
    protected void onDestroy() {
        if (inputEditText != null) {
            inputEditText.removeCallbacks(updateAnchorRunnable);
            inputEditText.dismissDropDown();
        }
        if (activeInstanceRef.get() == this) {
            activeInstanceRef.clear();
        }
        super.onDestroy();
    }

    void onMainInputStateChanged() {
        if (!isFinishing() && !isDestroyed()) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (!isFinishing() && !isDestroyed()) {
                        invalidateOptionsMenu();
                    }
                }
            });
        }
    }

    private boolean canSend() {
        MainActivity main = MainActivity.getActiveInstance();
        return main != null && main.canSubmitInput();
    }

    private void openManual() {
        if (inputEditText != null) {
            inputEditText.dismissDropDown();
        }
        MainActivity main = MainActivity.getActiveInstance();
        Intent intent;
        if (main != null) {
            intent = main.createManualIntent();
        } else {
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
            String fallbackUrl = "file:///android_asset/maxima-doc/en/index.html";
            String url = prefs.getString("manURL", fallbackUrl);
            String migrated = MaximaText.migratedManualUrl(url);
            if (migrated != null) {
                url = migrated;
                prefs.edit().putString("manURL", url).apply();
            }
            intent = new Intent(this, ManualActivity.class);
            intent.setAction(Intent.ACTION_VIEW);
            intent.putExtra("url", url);
            intent.putExtra("manLangChanged", true);
        }
        startActivityForResult(intent, REQUEST_MANUAL);
    }

    private void applyInputPreferences() {
        if (inputEditText == null) {
            return;
        }
        SharedPreferences sharedPrefs = PreferenceManager.getDefaultSharedPreferences(this);
        inputEditText.setTextSize((float) FontSizePreference.getInputSizeSp(
                sharedPrefs.getString(FontSizePreference.KEY_INPUT_FONT_SIZE, null)));
        inputEditText.setThreshold(
                sharedPrefs.getBoolean("autocompletion_check_box_pref", true) ? 2 : 100);
        boolean dark = ThemeHelper.isDarkMode(this);
        inputEditText.setDropDownBackgroundResource(
                dark ? R.drawable.moa_popup_bg_dark : R.drawable.moa_popup_bg_light);
    }

    private void setupAutocompletion() {
        completionAdapter = new ArrayAdapter<String>(
                this,
                R.layout.item_completion,
                getResources().getStringArray(R.array.maxima_completions)) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View view = super.getView(position, convertView, parent);
                if (view instanceof TextView) {
                    int colorRes = ThemeHelper.isDarkMode(CommandInputActivity.this)
                            ? R.color.moa_popup_text_dark
                            : R.color.moa_popup_text_light;
                    ColorStateList colors = ContextCompat.getColorStateList(
                            CommandInputActivity.this, colorRes);
                    if (colors != null) {
                        ((TextView) view).setTextColor(colors);
                    }
                }
                return view;
            }
        };
        inputEditText.setTokenizer(new MaximaCompletionTokenizer());
        inputEditText.setAdapter(completionAdapter);

        inputEditText.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                boolean isEmpty = s == null || s.length() == 0;
                if (isEmpty != lastInputEmpty) {
                    lastInputEmpty = isEmpty;
                    invalidateOptionsMenu();
                }
                updateCompletionAnchor();
                inputEditText.removeCallbacks(updateAnchorRunnable);
                inputEditText.post(updateAnchorRunnable);
            }
        });
        inputEditText.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                updateCompletionAnchor();
            }
        });
        inputEditText.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            @Override
            public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
                updateCompletionAnchor();
            }
        });
        inputEditText.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                inputEditText.removeCallbacks(updateAnchorRunnable);
                inputEditText.post(updateAnchorRunnable);
            }
        });
    }

    private void updateCompletionAnchor() {
        if (inputEditText == null || completionAnchor == null || inputContainer == null) {
            return;
        }
        Layout layout = inputEditText.getLayout();
        int containerHeight = inputContainer.getHeight();
        if (layout == null || containerHeight <= 0) {
            return;
        }
        int textLen = inputEditText.getText().length();
        int selection = inputEditText.getSelectionStart();
        if (selection < 0) {
            selection = textLen;
        } else if (selection > textLen) {
            selection = textLen;
        }
        int line = layout.getLineForOffset(selection);
        int lineBottom = inputEditText.getTotalPaddingTop()
                - inputEditText.getScrollY()
                + layout.getLineBottom(line);
        int desiredY = Math.max(0, Math.min(lineBottom, containerHeight - 1));
        completionAnchor.setTranslationY(desiredY);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_command_input, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem clearItem = menu.findItem(R.id.action_clear_command);
        if (clearItem != null) {
            boolean enabled = inputEditText != null && inputEditText.getText().length() > 0;
            clearItem.setEnabled(enabled);
            Drawable icon = clearItem.getIcon();
            if (icon != null) {
                icon.mutate().setAlpha(enabled ? 255 : 130);
            }
        }
        MenuItem sendItem = menu.findItem(R.id.action_send_command);
        if (sendItem != null) {
            boolean enabled = canSend();
            sendItem.setEnabled(enabled);
            Drawable icon = sendItem.getIcon();
            if (icon != null) {
                icon.mutate().setAlpha(enabled ? 255 : 130);
            }
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            finishWithResult(false);
            return true;
        } else if (id == R.id.action_clear_command) {
            if (inputEditText != null) {
                inputEditText.dismissDropDown();
                inputEditText.setText("");
            }
            return true;
        } else if (id == R.id.action_open_manual) {
            openManual();
            return true;
        } else if (id == R.id.action_send_command) {
            if (!canSend()) {
                return true;
            }
            String rawInput = inputEditText != null ? inputEditText.getText().toString() : "";
            if (rawInput.isEmpty()) {
                return true;
            }
            finishWithResult(true);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finishWithResult(false);
        return true;
    }

    private void finishWithResult(boolean submit) {
        if (hasFinished || isFinishing()) {
            return;
        }
        hasFinished = true;
        String text = "";
        if (inputEditText != null) {
            inputEditText.dismissDropDown();
            text = inputEditText.getText().toString();
        }
        Intent data = new Intent();
        data.putExtra("sender", SENDER);
        data.putExtra(EXTRA_COMMAND_TEXT, text);
        data.putExtra(EXTRA_SUBMIT, submit);
        setResult(RESULT_OK, data);
        finish();
    }
}
