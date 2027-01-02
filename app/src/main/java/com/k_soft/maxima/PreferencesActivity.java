/*
    Copyright (C) 2012-2019 Yasuaki Honda (yasuaki.honda@gmail.com)
	Copyright (C) 2026-2027 Karen Kharatian (https://github.com/karen-kharatian)

    This file is part of Maxima on Android.
    Originally developed by Yasuaki Honda.
    This fork is developed and maintained by Karen Kharatian.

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

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;
import android.view.Menu;
import android.view.MenuItem;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

public final class PreferencesActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Use AppCompatActivity so the preferences screen shares the same ActionBar and Up navigation.
        SystemBars.setUp(this);
        if (savedInstanceState == null) {
            getFragmentManager()
                    .beginTransaction()
                    .replace(android.R.id.content, new PreferencesFragment())
                    .commit();
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_preferences, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_reset_settings) {
            confirmResetSettings();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void confirmResetSettings() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.reset_settings_title)
                .setMessage(R.string.reset_settings_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.reset_settings_confirm, (dialog, which) -> resetSettings())
                .show();
    }

    /**
     * Restores all settings, including the saved zoom levels, to their defaults. Saved sessions
     * are files and the installed data version is kept in another preference file, so neither
     * is affected.
     */
    private void resetSettings() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        SharedPreferences.Editor editor = prefs.edit();
        // Remove keys one by one: clear() would not report the changed keys to MainActivity.
        for (String key : prefs.getAll().keySet()) {
            editor.remove(key);
        }
        editor.apply();
        PreferenceManager.setDefaultValues(this, R.xml.preferences, true);
        // Rebuild the screen so that every item shows its default value.
        getFragmentManager()
                .beginTransaction()
                .replace(android.R.id.content, new PreferencesFragment())
                .commit();
        ThemeHelper.apply(this);
    }

    /**
     * Hosts the framework preference hierarchy inside AppCompatActivity so the
     * existing ListView-based preference layout and dialogs remain unchanged.
     */
    public static class PreferencesFragment extends PreferenceFragment implements OnSharedPreferenceChangeListener {
        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            addPreferencesFromResource(R.xml.preferences);
            refreshAllSummaries();
        }

        @Override
        public void onResume() {
            super.onResume();
            refreshAllSummaries();
            Activity activity = getActivity();
            if (activity != null) {
                PreferenceManager.getDefaultSharedPreferences(activity)
                        .registerOnSharedPreferenceChangeListener(this);
            }
        }

        private void refreshAllSummaries() {
            for (int i = 0; i < getPreferenceScreen().getPreferenceCount(); i++) {
                Preference pref = getPreferenceScreen().getPreference(i);
                if (pref != null && pref.getKey() != null) {
                    updatePreferenceSummary(pref.getKey());
                }
            }
        }

        @Override
        public void onPause() {
            super.onPause();
            Activity activity = getActivity();
            if (activity != null) {
                PreferenceManager.getDefaultSharedPreferences(activity)
                        .unregisterOnSharedPreferenceChangeListener(this);
            }
        }

        @Override
        public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
            updatePreferenceSummary(key);
            if (ThemeHelper.PREF_KEY.equals(key)) {
                Activity activity = getActivity();
                if (activity != null) {
                    // Apply the newly selected night mode immediately.
                    ThemeHelper.apply(activity);
                }
            }
        }

        private void updatePreferenceSummary(String key) {
            Preference pref = findPreference(key);
            if (pref == null) {
                return;
            }

            if (pref instanceof CheckBoxPreference) {
                CheckBoxPreference checkboxPreference = (CheckBoxPreference) pref;
                checkboxPreference.setSummary(checkboxPreference.isChecked() ? "Yes" : "No");
            } else if (pref instanceof ListPreference) {
                ListPreference listPreference = (ListPreference) pref;
                listPreference.setSummary(listPreference.getEntry());
            } else if (pref instanceof FontSizePreference) {
                ((FontSizePreference) pref).refreshSummary();
            }
        }
    }
}
