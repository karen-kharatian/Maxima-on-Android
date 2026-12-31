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

import android.content.Context;
import android.content.res.Configuration;
import android.preference.PreferenceManager;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * Maps the theme preference ("system", "light", "dark") to AppCompat night mode
 * and reports whether the UI should currently render in dark mode.
 */
final class ThemeHelper {
    static final String PREF_KEY = "themeMode";
    private static final String MODE_SYSTEM = "system";
    private static final String MODE_LIGHT = "light";
    private static final String MODE_DARK = "dark";

    private ThemeHelper() {
    }

    static void apply(Context context) {
        String mode = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(PREF_KEY, MODE_SYSTEM);
        int nightMode;
        if (MODE_DARK.equals(mode)) {
            nightMode = AppCompatDelegate.MODE_NIGHT_YES;
        } else if (MODE_LIGHT.equals(mode)) {
            nightMode = AppCompatDelegate.MODE_NIGHT_NO;
        } else {
            nightMode = AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM;
        }
        AppCompatDelegate.setDefaultNightMode(nightMode);
    }

    static boolean isDarkMode(Context context) {
        String mode = PreferenceManager.getDefaultSharedPreferences(context)
                .getString(PREF_KEY, MODE_SYSTEM);
        if (MODE_DARK.equals(mode)) {
            return true;
        }
        if (MODE_LIGHT.equals(mode)) {
            return false;
        }
        int nightMask = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return nightMask == Configuration.UI_MODE_NIGHT_YES;
    }
}
