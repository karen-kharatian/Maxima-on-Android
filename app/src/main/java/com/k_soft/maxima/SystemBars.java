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

import android.graphics.Color;
import android.view.View;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Edge-to-edge support. Apps targeting Android 16 always draw behind the
 * system bars, so each screen keeps its content out of the status bar,
 * navigation bar, display cutout and on-screen keyboard itself.
 */
final class SystemBars {
    private SystemBars() {
    }

    /**
     * For AppCompat screens: draw edge-to-edge on every Android version (not
     * only where the system enforces it) and pad the content view. Call
     * before setContentView().
     */
    static void setUp(ComponentActivity activity) {
        updateBarsAppearance(activity, ThemeHelper.isDarkMode(activity));
        padForInsets(activity.findViewById(android.R.id.content));
    }

    /**
     * For screens with a custom Toolbar container that draws colorPrimary behind the status bar
     * (blue in light mode, black in dark mode) and pads the bottom content independently.
     */
    static void setUpWithColoredStatusBar(ComponentActivity activity, View toolbarContainer, View contentView) {
        updateBarsAppearance(activity, ThemeHelper.isDarkMode(activity));
        final int tLeft = toolbarContainer.getPaddingLeft();
        final int tTop = toolbarContainer.getPaddingTop();
        final int tRight = toolbarContainer.getPaddingRight();
        final int tBottom = toolbarContainer.getPaddingBottom();
        final int cLeft = contentView.getPaddingLeft();
        final int cTop = contentView.getPaddingTop();
        final int cRight = contentView.getPaddingRight();
        final int cBottom = contentView.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(toolbarContainer, (v, windowInsets) -> {
            Insets topInsets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(tLeft + topInsets.left, tTop + topInsets.top,
                    tRight + topInsets.right, tBottom);
            return windowInsets;
        });
        ViewCompat.setOnApplyWindowInsetsListener(contentView, (v, windowInsets) -> {
            Insets bottomInsets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout()
                    | WindowInsetsCompat.Type.ime());
            v.setPadding(cLeft + bottomInsets.left, cTop,
                    cRight + bottomInsets.right, cBottom + bottomInsets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    /**
     * Updates system bar icon contrast: white status bar icons over the blue/black
     * ActionBar, and dark/light navigation bar icons matching the active theme.
     */
    static void updateBarsAppearance(ComponentActivity activity, boolean isDark) {
        SystemBarStyle statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT);
        SystemBarStyle navBarStyle = isDark
                ? SystemBarStyle.dark(Color.TRANSPARENT)
                : SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT);
        EdgeToEdge.enable(activity, statusBarStyle, navBarStyle);
    }

    /**
     * Pads the view by the system bars, display cutout and keyboard. The
     * action bar of AppCompat screens already consumes the top inset.
     */
    static void padForInsets(View view) {
        final int left = view.getPaddingLeft();
        final int top = view.getPaddingTop();
        final int right = view.getPaddingRight();
        final int bottom = view.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout()
                    | WindowInsetsCompat.Type.ime());
            v.setPadding(left + insets.left, top + insets.top,
                    right + insets.right, bottom + insets.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
