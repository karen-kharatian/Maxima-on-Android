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
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.webkit.WebView;

/**
 * WebView that reports the scroll range of its real content instead of the (larger)
 * wide layout viewport, so the scroll bars do not suggest empty scrollable space.
 */
public class ClampedWebView extends WebView {
    private float contentCssWidth = 0f;
    private float contentCssHeight = 0f;
    /* Scroll bars are not shown until the first touch, so they do not flash while the page starts up. */
    private boolean startupQuiet = true;

    public ClampedWebView(Context context) {
        super(context);
        init();
    }

    public ClampedWebView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public ClampedWebView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        // Hide only the horizontal scrollbar indicator so it does not overlap calcProgressBar;
        // horizontal scrolling itself remains enabled.
        setHorizontalScrollBarEnabled(false);
    }

    /** Sets the measured content size in CSS px; 0 or less means unknown (default behaviour). */
    public void setContentCssSize(float width, float height) {
        contentCssWidth = width;
        contentCssHeight = height;
    }

    @SuppressWarnings("deprecation")
    @Override
    protected int computeHorizontalScrollRange() {
        if (contentCssWidth <= 0f) {
            return super.computeHorizontalScrollRange();
        }
        return Math.max(computeHorizontalScrollExtent(), Math.round(contentCssWidth * getScale()));
    }

    @SuppressWarnings("deprecation")
    @Override
    protected int computeVerticalScrollRange() {
        if (contentCssHeight <= 0f) {
            return super.computeVerticalScrollRange();
        }
        return Math.max(computeVerticalScrollExtent(), Math.round(contentCssHeight * getScale()));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            startupQuiet = false;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected boolean awakenScrollBars() {
        return !startupQuiet && super.awakenScrollBars();
    }

    @Override
    protected boolean awakenScrollBars(int startDelay) {
        return !startupQuiet && super.awakenScrollBars(startDelay);
    }

    @Override
    protected boolean awakenScrollBars(int startDelay, boolean invalidate) {
        return !startupQuiet && super.awakenScrollBars(startDelay, invalidate);
    }
}