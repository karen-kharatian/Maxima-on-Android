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

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.preference.DialogPreference;
import android.preference.PreferenceManager;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Slider-based preference for command input and formula output font sizes,
 * displaying explicit units (sp/px) and a live preview inside the dialog.
 *
 * <p>The default/min/max constants below are the single source of truth used
 * by both the settings dialog and the code that reads the stored preferences.
 * The slider step is always 1, so progress is simply {@code size - min}.
 * From the preference XML only {@code app:previewMode} ("input" or "formula")
 * and {@code app:sizeUnit} are used.
 */
public final class FontSizePreference extends DialogPreference {
    static final String KEY_INPUT_FONT_SIZE = "fontSize1";
    static final String KEY_OUTPUT_FONT_SIZE = "fontSize2";

    // Changing these constants is enough; preferences.xml does not declare them.
    private static final int DEFAULT_INPUT_SIZE = 20;
    private static final int MIN_INPUT_SIZE = 12;
    private static final int MAX_INPUT_SIZE = 36;

    private static final int DEFAULT_OUTPUT_SIZE = 30;
    private static final int MIN_OUTPUT_SIZE = 16;
    private static final int MAX_OUTPUT_SIZE = 48;

    private static final String PREVIEW_MODE_FORMULA = "formula";
    private static final String PREVIEW_MODE_INPUT = "input";
    private static final String FORMULA_PREVIEW_ASSET = "file:///android_asset/font_preview.html";

    private int minSize = MIN_INPUT_SIZE;
    private int maxSize = MAX_INPUT_SIZE;
    private int defaultSize = DEFAULT_INPUT_SIZE;
    private String sizeUnit = "sp";
    private String previewMode = PREVIEW_MODE_INPUT;

    private int currentSize = DEFAULT_INPUT_SIZE;
    private int pendingSize = DEFAULT_INPUT_SIZE;

    private TextView valueLabel;
    private TextView previewText;
    private WebView previewWebView;
    private float previewWebScale = 1.5f;

    public FontSizePreference(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        init(context, attrs);
    }

    public FontSizePreference(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }

    public FontSizePreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }

    static int getInputSizeSp(String raw) {
        return parseAndClamp(raw, DEFAULT_INPUT_SIZE, MIN_INPUT_SIZE, MAX_INPUT_SIZE);
    }

    static int getOutputSizePx(String raw) {
        return parseAndClamp(raw, DEFAULT_OUTPUT_SIZE, MIN_OUTPUT_SIZE, MAX_OUTPUT_SIZE);
    }

    private static int parseAndClamp(String raw, int defaultValue, int min, int max) {
        if (raw == null) {
            return clamp(defaultValue, min, max);
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return clamp(defaultValue, min, max);
        }
        try {
            return clamp(Integer.parseInt(trimmed), min, max);
        } catch (NumberFormatException e) {
            return clamp(defaultValue, min, max);
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int maxProgress(int min, int max) {
        return Math.max(1, max - min);
    }

    private static int sizeToProgress(int size, int min, int max) {
        return clamp(size, min, max) - min;
    }

    private static int progressToSize(int progress, int min, int max) {
        int clampedProgress = Math.max(0, Math.min(maxProgress(min, max), progress));
        return clamp(min + clampedProgress, min, max);
    }

    private void init(Context context, AttributeSet attrs) {
        setDialogLayoutResource(R.layout.pref_font_size_dialog);
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.FontSizePreference);
            try {
                String unitAttr = a.getString(R.styleable.FontSizePreference_sizeUnit);
                if (unitAttr != null && !unitAttr.isEmpty()) {
                    sizeUnit = unitAttr;
                }
                String modeAttr = a.getString(R.styleable.FontSizePreference_previewMode);
                if (modeAttr != null && !modeAttr.isEmpty()) {
                    previewMode = modeAttr;
                }
            } finally {
                a.recycle();
            }
        }
        // Range and default are chosen by the preview mode declared in preferences.xml.
        int rawDefault;
        if (PREVIEW_MODE_FORMULA.equals(previewMode)) {
            minSize = MIN_OUTPUT_SIZE;
            maxSize = MAX_OUTPUT_SIZE;
            rawDefault = DEFAULT_OUTPUT_SIZE;
        } else {
            minSize = MIN_INPUT_SIZE;
            maxSize = MAX_INPUT_SIZE;
            rawDefault = DEFAULT_INPUT_SIZE;
        }
        defaultSize = clamp(rawDefault, minSize, maxSize);
        currentSize = defaultSize;
        pendingSize = defaultSize;
    }

    @Override
    protected Object onGetDefaultValue(TypedArray a, int index) {
        return a.getString(index);
    }

    @Override
    protected void onSetInitialValue(boolean restorePersistedValue, Object defaultValue) {
        String fallback = defaultValue instanceof String
                ? (String) defaultValue
                : String.valueOf(defaultSize);
        String raw = fallback;
        if (restorePersistedValue) {
            try {
                raw = getPersistedString(fallback);
            } catch (ClassCastException e) {
                raw = fallback;
            }
        }
        currentSize = parseAndClamp(raw, defaultSize, minSize, maxSize);
        if (!restorePersistedValue) {
            persistString(String.valueOf(currentSize));
        }
        refreshSummary();
    }

    void refreshSummary() {
        setSummary(formatSizeLabel(currentSize));
    }

    @Override
    protected void onBindDialogView(View view) {
        super.onBindDialogView(view);
        Context context = getContext();
        boolean isDark = ThemeHelper.isDarkMode(context);

        pendingSize = clamp(currentSize, minSize, maxSize);

        valueLabel = view.findViewById(R.id.fontSizeValueLabel);
        SeekBar seekBar = view.findViewById(R.id.fontSizeSeekBar);
        TextView minLabel = view.findViewById(R.id.fontSizeMinLabel);
        TextView defaultLabel = view.findViewById(R.id.fontSizeDefaultLabel);
        TextView maxLabel = view.findViewById(R.id.fontSizeMaxLabel);
        View previewContainer = view.findViewById(R.id.fontSizePreviewContainer);
        previewText = view.findViewById(R.id.fontSizePreviewText);
        previewWebView = view.findViewById(R.id.fontSizePreviewWebView);

        minLabel.setText(context.getString(R.string.pref_font_size_bound_format, minSize, sizeUnit));
        defaultLabel.setText(context.getString(R.string.pref_font_size_default_format, defaultSize, sizeUnit));
        maxLabel.setText(context.getString(R.string.pref_font_size_bound_format, maxSize, sizeUnit));

        applyPreviewBoxStyle(previewContainer, context, isDark);

        if (PREVIEW_MODE_FORMULA.equals(previewMode)) {
            setupFormulaPreview(context, isDark);
        } else {
            setupInputPreview(isDark);
        }

        seekBar.setMax(maxProgress(minSize, maxSize));
        seekBar.setProgress(sizeToProgress(pendingSize, minSize, maxSize));
        updatePreviewAndLabel();

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                pendingSize = progressToSize(progress, minSize, maxSize);
                updatePreviewAndLabel();
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });

        defaultLabel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                seekBar.setProgress(sizeToProgress(defaultSize, minSize, maxSize));
            }
        });
    }

    private void applyPreviewBoxStyle(View container, Context context, boolean isDark) {
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(isDark ? 0xFF1E1E1E : Color.WHITE);
        bg.setCornerRadius(8.0f * density);
        bg.setStroke(Math.max(1, Math.round(density)), isDark ? 0xFF363636 : 0xFFE2E6ED);
        container.setBackground(bg);
    }

    private void setupInputPreview(boolean isDark) {
        previewText.setVisibility(View.VISIBLE);
        previewWebView.setVisibility(View.GONE);
        previewText.setTextColor(isDark ? 0xFFE6E6E6 : 0xFF212121);
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupFormulaPreview(Context context, boolean isDark) {
        previewText.setVisibility(View.GONE);

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        previewWebScale = prefs.getFloat(MainActivity.PREF_MAIN_SCALE, MainActivity.DEFAULT_MAIN_SCALE);

        // The WebView background matches the theme, so until MathJax has
        // typeset the formula (the formula element is hidden in the page)
        // the preview area is simply empty.
        previewWebView.setVisibility(View.VISIBLE);
        previewWebView.setBackgroundColor(isDark ? 0xFF1E1E1E : Color.WHITE);
        previewWebView.getSettings().setJavaScriptEnabled(true);
        // The page lives in the app's assets and needs to read the bundled MathJax files.
        previewWebView.getSettings().setAllowFileAccess(true);
        previewWebView.setVerticalScrollBarEnabled(false);
        previewWebView.setHorizontalScrollBarEnabled(true);
        previewWebView.setInitialScale((int) (100 * previewWebScale));
        previewWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                // Apply the latest slider value in case it changed while the page was loading.
                view.evaluateJavascript(
                        "if (window.setPreviewSize) window.setPreviewSize(" + pendingSize + ");",
                        null);
            }
        });
        // Theme and initial size are passed to the page as query parameters.
        previewWebView.loadUrl(FORMULA_PREVIEW_ASSET
                + "?dark=" + (isDark ? "1" : "0")
                + "&size=" + pendingSize);
    }

    private void updatePreviewAndLabel() {
        if (valueLabel != null) {
            valueLabel.setText(formatSizeLabel(pendingSize));
        }
        if (PREVIEW_MODE_FORMULA.equals(previewMode)) {
            if (previewWebView != null) {
                previewWebView.evaluateJavascript(
                        "if (window.setPreviewSize) window.setPreviewSize(" + pendingSize + ");",
                        null);
            }
        } else if (previewText != null) {
            previewText.setTextSize(TypedValue.COMPLEX_UNIT_SP, pendingSize);
        }
    }

    private String formatSizeLabel(int size) {
        return getContext().getString(R.string.pref_font_size_bound_format, size, sizeUnit);
    }

    @Override
    protected void onDialogClosed(boolean positiveResult) {
        if (previewWebView != null) {
            previewWebView.stopLoading();
            if (previewWebView.getParent() instanceof ViewGroup) {
                ((ViewGroup) previewWebView.getParent()).removeView(previewWebView);
            }
            previewWebView.destroy();
            previewWebView = null;
        }
        valueLabel = null;
        previewText = null;

        if (positiveResult) {
            currentSize = pendingSize;
            String value = String.valueOf(currentSize);
            if (callChangeListener(value)) {
                persistString(value);
                // setSummary() already notifies the preference list of the change.
                refreshSummary();
            }
        }
    }
}
