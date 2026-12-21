/*
    Copyright (C) 2012-2019 Yasuaki Honda (yasuaki.honda@gmail.com)
	Copyright (C) 2026 Karen Kharatian (https://github.com/karen-kharatian)

    This file is part of MaximaOnAndroid.
    Originally developed by Yasuaki Honda.
	This fork is maintained and further developed by Karen Kharatian.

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

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Parcel;
import android.preference.PreferenceManager;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import android.util.Base64;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnTouchListener;
import android.webkit.ConsoleMessage;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

public class ManualActivity extends AppCompatActivity implements OnTouchListener {
	WebView webview = null;
	String curURL = "";
	Activity thisActivity;

	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		SystemBars.setUp(this);
		// Back goes back in the manual's history first, then returns to Maxima.
		getOnBackPressedDispatcher().addCallback(this, backInPage);
		Intent backToMaxima = new Intent(this, MaximaOnAndroidActivity.class);
		backToMaxima.putExtra("sender", "manualActivity");
		setResult(RESULT_OK, backToMaxima);
		thisActivity = this;
		setContentView(R.layout.htmlactivity);
		webview = (WebView) findViewById(R.id.webViewInHTMLActivity);
		webview.getSettings().setJavaScriptEnabled(true);
		webview.getSettings().setBuiltInZoomControls(true);
		webview.getSettings().setDisplayZoomControls(false);
		webview.getSettings().setUseWideViewPort(true);
		webview.getSettings().setLoadWithOverviewMode(true);

		webview.setWebViewClient(new WebViewClient() {
			@Override
			public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
				// Open external links in the default browser instead of inside the manual WebView.
				return HTMLActivity.openIfExternal(view.getContext(), request.getUrl());
			}

			@SuppressWarnings("deprecation")
			@Override
			public boolean shouldOverrideUrlLoading(WebView view, String url) {
				// Fallback for API 23 where the WebResourceRequest overload is not called.
				return HTMLActivity.openIfExternal(view.getContext(), url != null ? Uri.parse(url) : null);
			}

			@Override
			public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
				backInPage.setEnabled(view.canGoBack());
			}

			public void onPageFinished(WebView view, String url) {
				SharedPreferences settings = PreferenceManager
						.getDefaultSharedPreferences(thisActivity);
				float sc = settings.getFloat("man scale", 1.0f);
				view.setInitialScale((int) (100 * sc));
				webview.postDelayed(new Runnable() {
					@Override
					public void run() {
						// Use evaluateJavascript so the assignment result never replaces the WebView document.
						webview.evaluateJavascript(
								"(function(){var bd=document.getElementsByTagName('body')[0];"
										+ "if(bd){bd.style.marginLeft='5px';bd.style.width=(window.innerWidth*0.92)+'px';}})();",
								null);
					}
				}, 100);

				addJSforCopyExample();
				fixManualMathJax();
			}

			@Override
			public void onScaleChanged(final WebView webView, float oldScale,
									   float newScale) {
				webview.postDelayed(new Runnable() {
					@Override
					public void run() {
						webView.evaluateJavascript(
								"(function(){var bd=document.getElementsByTagName('body')[0];"
										+ "if(bd){bd.style.width=(window.innerWidth*0.95)+'px';}})();",
								null);
					}
				}, 100);
			}
		});
		SharedPreferences settings = PreferenceManager
				.getDefaultSharedPreferences(this);
		float sc = settings.getFloat("man scale", 1.0f);
		webview.setInitialScale((int) (100 * sc));

		webview.setOnTouchListener(this);

		webview.setWebChromeClient(new WebChromeClient() {
			public boolean onConsoleMessage(ConsoleMessage cm) {
				/*
				 * Messages starting with "CECB:" carry manual example commands
				 * from copyExample.js to copyExampleCallback().
				 */
				String msg = cm.message();
				if (msg.startsWith("CECB:")) {
					copyExampleCallback(msg.substring("CECB:".length()));
				}
				return true;
			}
		});

		Intent origIntent = this.getIntent();
		String urlinIntent = origIntent.getStringExtra("url");
		boolean manLangChanged = origIntent.getBooleanExtra("manLangChanged",
				true);

		webview.setContentDescription(urlinIntent);

		Bundle bundle = null;
		String serialized = settings.getString("parcel", null);

		if ((!manLangChanged) && (serialized != null)) {
			Parcel parcel = Parcel.obtain();
			try {
				byte[] data = Base64.decode(serialized, 0);
				parcel.unmarshall(data, 0, data.length);
				parcel.setDataPosition(0);
				bundle = parcel.readBundle(getClass().getClassLoader());
			} finally {
				parcel.recycle();
			}
			webview.restoreState(bundle);
			backInPage.setEnabled(webview.canGoBack());
		} else {
			webview.loadUrl(urlinIntent);
		}

		Editor edit = settings.edit();
		edit.remove("parcel");
		edit.apply();
	}

	/* Enabled only while the manual has a page history to go back to. */
	private final OnBackPressedCallback backInPage = new OnBackPressedCallback(false) {
		@Override
		public void handleOnBackPressed() {
			webview.goBack();
		}
	};

	@Override
	public boolean onSupportNavigateUp() {
		// Return directly to Maxima via the ActionBar Up button without an overflow menu.
		finish();
		return true;
	}

	private void addJSforCopyExample() {
		String mcmd = "(function(){var scm=document.createElement('script');"
				+ "scm.type='text/javascript';"
				+ "scm.src='file:///android_asset/copyExample.js';"
				+ "var head=document.getElementsByTagName('head')[0];"
				+ "if(head){head.appendChild(scm);}})();";
		webview.evaluateJavascript(mcmd, null);
	}

	/*
	 * Texinfo 7.1 marks <body> as tex2jax_ignore, which hides bare $$...$$ and
	 * \(...\) formulas emitted by Maxima's doc macros without tex2jax_process.
	 * Remove the class and queue a typeset pass; MathJax 2 still skips <pre>
	 * and <code> by default, so code examples stay literal.
	 */
	private void fixManualMathJax() {
		String js = "(function(){"
				+ "if(!document.body||!document.body.classList.contains('tex2jax_ignore'))return;"
				+ "document.body.classList.remove('tex2jax_ignore');"
				+ "if(window.MathJax&&MathJax.Hub){MathJax.Hub.Queue(['Typeset',MathJax.Hub]);}"
				+ "})();";
		webview.evaluateJavascript(js, null);
	}

	@Override
	protected void onPause() {
		Bundle outState = new Bundle();
		webview.saveState(outState);
		Parcel parcel = Parcel.obtain();
		String serialized = null;
		try {
			outState.writeToParcel(parcel, 0);

			ByteArrayOutputStream bos = new ByteArrayOutputStream();
			bos.write(parcel.marshall());

			serialized = Base64.encodeToString(bos.toByteArray(), 0);
		} catch (IOException e) {
			Log.e(getClass().getSimpleName(), e.toString(), e);
		} finally {
			parcel.recycle();
		}
		if (serialized != null) {
			SharedPreferences settings = PreferenceManager
					.getDefaultSharedPreferences(this);
			Editor editor = settings.edit();
			editor.putString("parcel", serialized);
			editor.apply();
		}
		super.onPause();
	}

	public void copyExampleCallback(String maximacmd) {
		if (!maximacmd.startsWith("(%i")) {
			String msg = "This is not an execution script example.";
			Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
			return;
		}
		final Intent intent = new Intent(this, MaximaOnAndroidActivity.class);
		setResult(RESULT_OK, intent);
		intent.putExtra("maxima command", maximacmd);
		intent.putExtra("sender", "manualActivity");

		/*
		 * 0.5 second after this method call is returned, the Manual activity
		 * will receive the finish() method, which will send the intent and
		 * terminate the manual activity.
		 */
		class ActivityFinisher implements Runnable {
			@Override
			public void run() {
				thisActivity.finish();
			}
		}
		Handler handle = new Handler();
		ActivityFinisher af = new ActivityFinisher();
		handle.postDelayed(af, 500);

	}

	@Override
	public boolean onTouch(View arg0, MotionEvent arg1) {
		if ((arg0 == webview) && (arg1.getAction() == MotionEvent.ACTION_UP)) {
			@SuppressWarnings("deprecation")
			float sc = webview.getScale();
			SharedPreferences settings = PreferenceManager
					.getDefaultSharedPreferences(this);
			Editor editor = settings.edit();
			editor.putFloat("man scale", sc);
			editor.apply();
		}
		return false;
	}
}