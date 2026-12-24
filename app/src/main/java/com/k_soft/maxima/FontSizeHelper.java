/*
    Copyright (C) 2026 Karen Kharatian (https://github.com/karen-kharatian)

    This file is part of MaximaOnAndroid.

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

/**
 * Pure-Java sizing and clamping helpers for input and formula font preferences.
 *
 * <p>The default/min/max constants below are used by both the settings
 * dialog (FontSizePreference) and the code that reads the stored preferences.
 * The step is always 1, so progress is simply (size - min).
 */
final class FontSizeHelper {
    static final String KEY_INPUT_FONT_SIZE = "fontSize1";
    static final String KEY_OUTPUT_FONT_SIZE = "fontSize2";

    // NOTE: The default/min/max values below are the single source of
    // truth. FontSizePreference (the settings dialog) uses them too, so
    // changing them here is enough; preference.xml no longer declares them.

    static final int DEFAULT_INPUT_SIZE = 20;
    static final int MIN_INPUT_SIZE = 12;
    static final int MAX_INPUT_SIZE = 36;

    static final int DEFAULT_OUTPUT_SIZE = 30;
    static final int MIN_OUTPUT_SIZE = 16;
    static final int MAX_OUTPUT_SIZE = 48;

    private FontSizeHelper() {
    }

    static int getInputSizeSp(String raw) {
        return parseAndClamp(raw, DEFAULT_INPUT_SIZE, MIN_INPUT_SIZE, MAX_INPUT_SIZE);
    }

    static int getOutputSizePx(String raw) {
        return parseAndClamp(raw, DEFAULT_OUTPUT_SIZE, MIN_OUTPUT_SIZE, MAX_OUTPUT_SIZE);
    }

    static int parseAndClamp(String raw, int defaultValue, int min, int max) {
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

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    static int maxProgress(int min, int max) {
        return Math.max(1, max - min);
    }

    static int sizeToProgress(int size, int min, int max) {
        return clamp(size, min, max) - min;
    }

    static int progressToSize(int progress, int min, int max) {
        int clampedProgress = Math.max(0, Math.min(maxProgress(min, max), progress));
        return clamp(min + clampedProgress, min, max);
    }
}