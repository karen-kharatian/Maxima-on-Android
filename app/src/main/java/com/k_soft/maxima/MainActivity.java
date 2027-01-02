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

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.preference.PreferenceManager;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.ContextThemeWrapper;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.View.OnTouchListener;
import android.view.ViewTreeObserver;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.ValueCallback;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.ImageButton;
import android.widget.MultiAutoCompleteTextView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.view.menu.MenuBuilder;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuItemCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.core.content.pm.PackageInfoCompat;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends AppCompatActivity implements
		TextView.OnEditorActionListener, OnTouchListener {
	static final String PREF_MAIN_SCALE = "maxima main scale";
	static final float DEFAULT_MAIN_SCALE = 1.75f;
	boolean inited=false; /* True once the formula font size has been applied to the WebView. */
	String[] mcmdArray = null; /* Commands of the current example, entered one at a time. */
	int mcmdArrayIndex = 0;
	String maximaURL = null;
	String manen = "file:///android_asset/maxima-doc/en/index.html";
	String manURL;
	boolean manLangChanged = true;
	Semaphore sem = new Semaphore(1);
	MultiAutoCompleteTextView editText;
	private ArrayAdapter<String> completionAdapter;
	ImageButton enterB;
	ProgressBar calcProgressBar;
	WebView webview;
	volatile InteractiveProcess maximaProcess;
	private final ExecutorService maximaExecutor = Executors.newSingleThreadExecutor();
	private static final int SIGINT = 2;
	// Active instance reference so SessionsActivity can save directly from the running Maxima process.
	private static WeakReference<MainActivity> activeInstanceRef = new WeakReference<MainActivity>(null);
	// Incremented on every full session restart so stale worker callbacks are ignored.
	private final AtomicInteger sessionGeneration = new AtomicInteger(0);
	private volatile boolean isComputing = false;
	private volatile boolean isRestarting = false;
	private volatile boolean isExiting = false;
	private volatile boolean isMaximaReady = false;
	private volatile boolean isInterruptRequested = false;
	private volatile InteractiveProcess activeQepcadProcess = null;
	// JS-escaped copy of the latest Maxima input prompt (e.g. "(%i1) ").
	private volatile String lastPrompt = "(%i1) ";
	private static final String CONSOLE_INPUT = "input";
	private static final String CONSOLE_TEXT = "text";
	private static final String CONSOLE_MATH = "math";
	// Ordered transcript of WebView console events so saved sessions preserve print() and side-effect output.
	private final Object transcriptLock = new Object();
	private final List<SessionStore.ConsoleEvent> consoleTranscript = new ArrayList<SessionStore.ConsoleEvent>();
	File internalDir;
	MaximaVersion mvers = new MaximaVersion(5, 50, 0);
	private static final int READ_REQUEST_CODE = 42;
	private static final long SCRIPT_FILE_MAX_SIZE = 10000000L;
	private static final String PREF_DISPLAY_OVERFLOW = "displayOverflow";
	private static final String DISPLAY_OVERFLOW_LINEBREAK = "linebreak";
	private static final String DISPLAY_OVERFLOW_SCROLL = "scroll";
	private Boolean appliedDarkMode = null;
	/* Pending command text to select once the user taps editText and opens the keyboard. */
	private String pendingSelectAllText = null;
	private boolean awaitingImeAfterInputTap = false;
	private boolean wasKeyboardVisible = false;
	private final ViewTreeObserver.OnGlobalLayoutListener keyboardLayoutListener =
			new ViewTreeObserver.OnGlobalLayoutListener() {
				@Override
				public void onGlobalLayout() {
					boolean keyboardVisible = isKeyboardVisible();
					boolean opened = !wasKeyboardVisible && keyboardVisible;
					wasKeyboardVisible = keyboardVisible;
					if (opened && awaitingImeAfterInputTap && pendingSelectAllText != null) {
						final String expectedText = pendingSelectAllText;
						clearPendingSelectAll();
						editText.post(new Runnable() {
							@Override
							public void run() {
								if (editText != null && isKeyboardVisible()
										&& editText.getText().toString().equals(expectedText)) {
									editText.selectAll();
								}
							}
						});
					}
				}
			};
	/* Settings changed in PreferencesActivity; applied in onResume(). */
	private final Set<String> changedSettings = new HashSet<String>();
	private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener =
			new SharedPreferences.OnSharedPreferenceChangeListener() {
				@Override
				public void onSharedPreferenceChanged(SharedPreferences prefs, String key) {
					changedSettings.add(key);
				}
			};

	@SuppressLint("SetJavaScriptEnabled")
	@Override
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		SystemBars.updateBarsAppearance(this, ThemeHelper.isDarkMode(this));
		// Back does not leave the console (Maxima would be stopped); quit is in the menu.
		getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
			@Override
			public void handleOnBackPressed() {
				// Intentionally ignore Back on the main screen.
			}
		});
		maximaURL = "file:///android_asset/maxima_svg.html";
		PreferenceManager.setDefaultValues(this, R.xml.preferences, false);
		SharedPreferences settings = PreferenceManager
				.getDefaultSharedPreferences(this);
		manURL = migrateManualURL(settings);
		settings.registerOnSharedPreferenceChangeListener(settingsListener);
		deleteTemporaryScripts();

		setContentView(R.layout.activity_main);
		SystemBars.setUpWithColoredStatusBar(
				this,
				findViewById(R.id.toolbarContainer),
				findViewById(R.id.mainContent));
		Toolbar toolbar = findViewById(R.id.toolbar);
		setSupportActionBar(toolbar);
		appliedDarkMode = ThemeHelper.isDarkMode(this);
		internalDir = this.getFilesDir();
		removeTmpFiles();
		activeInstanceRef = new WeakReference<MainActivity>(this);

		webview = findViewById(R.id.webView1);
		webview.getSettings().setJavaScriptEnabled(true);
		if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
			WebView.setWebContentsDebuggingEnabled(true);
		}
		webview.setWebViewClient(new WebViewClient() {
			@Override
			public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
				// Open external links in the default browser instead of replacing the console page.
				return LocalPageActivity.openIfExternal(view.getContext(), request.getUrl());
			}

			@Override
			public void onScaleChanged(WebView view, float oldScale, float newScale) {
				super.onScaleChanged(view, oldScale, newScale);
				long now = SystemClock.uptimeMillis();
				if (pendingScaleRestore && now <= scaleRestoreDeadline) {
					if (Math.abs(newScale - oldScale) > SCALE_EPSILON) {
						sawScaleChangeForResize = true;
					}
					if (Math.abs(newScale - desiredScale) <= SCALE_EPSILON) {
						if (sawScaleChangeForResize) {
							finishScaleRestore(view);
						}
					} else if (now >= nextZoomRetryAt) {
						view.removeCallbacks(relayoutAfterZoom);
						view.removeCallbacks(restoreScaleRunnable);
						view.post(restoreScaleRunnable);
					} else {
						view.removeCallbacks(relayoutAfterZoom);
					}
					return;
				}
				pendingScaleRestore = false;
				if (!userTouchedSinceResize) {
					// The user has not touched the page since the resize, so this is a late
					// rescale by WebView itself. Undo it instead of adopting the new scale.
					if (Math.abs(newScale - desiredScale) > SCALE_EPSILON) {
						beginScaleRestore(view);
					}
					return;
				}
				desiredScale = newScale;
				// Re-wrap text and formulas once zooming has settled.
				view.removeCallbacks(relayoutAfterZoom);
				view.postDelayed(relayoutAfterZoom, 400);
			}

			public void onPageFinished(WebView view, String url) {
				SharedPreferences settings = PreferenceManager
						.getDefaultSharedPreferences(MainActivity.this);
				float sc = settings.getFloat(PREF_MAIN_SCALE, DEFAULT_MAIN_SCALE);
				desiredScale = sc;
				pendingScaleRestore = false;
				view.setInitialScale((int) (100 * sc));
				// With wide viewport enabled (see onCreate) the layout width no longer follows the
				// initial scale, so set the body width explicitly to the visible width in CSS px
				// (view width / scale) minus the default 8px body margins. Text and formulas then wrap
				// at the screen edge. window.innerWidth is not used because with a
				// wide viewport it does not reliably report the visible width.
				applyLayoutWidth(sc, false);
				refreshContentSize(null);
				int outputSize = FontSizePreference.getOutputSizePx(
						settings.getString(FontSizePreference.KEY_OUTPUT_FONT_SIZE, null));
				view.evaluateJavascript(
						"if (window.ChangeExpSize) window.ChangeExpSize(" + outputSize + ");",
						null);
				applyWebViewTheme();
				applyDisplayOverflow(false);
			}
		});
		float sc = settings.getFloat(PREF_MAIN_SCALE, DEFAULT_MAIN_SCALE);
		desiredScale = sc;
		lastOrientation = getResources().getConfiguration().orientation;
		appliedViewportWidth = computeViewportWidthCss(0);
		webview.setInitialScale((int) (100 * sc));
		webview.getSettings().setBuiltInZoomControls(true);
		webview.getSettings().setDisplayZoomControls(false);
		// Same viewport mode as the manual: the minimum zoom is then not pinned to the saved scale.
		webview.getSettings().setUseWideViewPort(true);
		webview.getSettings().setLoadWithOverviewMode(true);
		// The wide layout viewport is larger than the visible area, which would let the user scroll
		// through an empty page area. Keep scrolling within the real content instead.
		webview.setOnScrollChangeListener(new View.OnScrollChangeListener() {
			@Override
			public void onScrollChange(View v, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
				clampWebViewScroll();
				long now = SystemClock.uptimeMillis();
				if (now - lastWebViewResize > 500) {
					// Remember where the user left the page; ignore scroll changes caused by a resize.
					lastStableScrollY = webview.getScrollY();
				}
				if (now - lastContentMeasure > 300) {
					lastContentMeasure = now;
					refreshContentSize(null);
				}
			}
		});
		// When the keyboard (or another window change) resizes the WebView, the scroll offset is
		// clamped to the new, smaller range and is not brought back when the original size returns
		// (e.g. after switching to another activity and back). Restore the last stable offset.
		webview.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
			@Override
			public void onLayoutChange(View v, int left, int top, int right, int bottom,
									   int oldLeft, int oldTop, int oldRight, int oldBottom) {
				int newWidth = right - left;
				int oldWidth = oldRight - oldLeft;
				boolean widthChanged = oldWidth > 0 && newWidth > 0 && newWidth != oldWidth;
				boolean heightChanged = (bottom - top) != (oldBottom - oldTop);
				if (!widthChanged && !heightChanged) {
					return;
				}
				lastWebViewResize = SystemClock.uptimeMillis();
				if (widthChanged) {
					ensureScaleRestoreForResize(v);
				}
				if (!heightChanged) {
					return;
				}
				v.postDelayed(new Runnable() {
					@Override
					public void run() {
						int maxY = maxWebViewScrollY();
						int target = Math.min(lastStableScrollY, maxY);
						if (maxY != Integer.MAX_VALUE && webview.getScrollY() < target) {
							webview.scrollTo(webview.getScrollX(), target);
						}
					}
				}, 100);
			}
		});

		webview.setWebChromeClient(new WebChromeClient() {
			public boolean onConsoleMessage(ConsoleMessage cm) {
				return true;
			}
		});
		webview.addJavascriptInterface(this, "MOA");

		editText = (MultiAutoCompleteTextView) findViewById(R.id.editText1);
		editText.setTextSize((float) FontSizePreference.getInputSizeSp(settings.getString(FontSizePreference.KEY_INPUT_FONT_SIZE, null)));
		Boolean bflag=settings.getBoolean("autocompletion_check_box_pref", true);
		if (bflag) {
			editText.setThreshold(2);
		} else {
			editText.setThreshold(100);
		}

		editText.setOnEditorActionListener(this);
		editText.setOnClickListener(new View.OnClickListener() {
			@Override
			public void onClick(View v) {
				if (pendingSelectAllText != null && !isKeyboardVisible()) {
					awaitingImeAfterInputTap = true;
				}
			}
		});
		findViewById(R.id.mainRoot).getViewTreeObserver()
				.addOnGlobalLayoutListener(keyboardLayoutListener);
		completionAdapter =
				new ArrayAdapter<String>(this,
						R.layout.item_completion, getResources().getStringArray(R.array.maxima_completions)) {
					@Override
					public View getView(int position, View convertView, ViewGroup parent) {
						View view = super.getView(position, convertView, parent);
						if (view instanceof TextView) {
							// Apply theme colors explicitly because this Activity opts out of uiMode recreation.
							int colorRes = ThemeHelper.isDarkMode(MainActivity.this)
									? R.color.moa_popup_text_dark
									: R.color.moa_popup_text_light;
							ColorStateList colors = ContextCompat.getColorStateList(
									MainActivity.this, colorRes);
							if (colors != null) {
								((TextView) view).setTextColor(colors);
							}
						}
						return view;
					}
				};
		editText.setTokenizer(new MaximaCompletionTokenizer());
		editText.setAdapter(completionAdapter);
		webview.setOnTouchListener(this);

		enterB = findViewById(R.id.enterButton);
		calcProgressBar = findViewById(R.id.calcProgressBar);
		applyThemeToViews();

		enterB.setOnClickListener(new View.OnClickListener() {
			public void onClick(View v) {
				if (isComputing || isRestarting) {
					return;
				}
				editText.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,
						KeyEvent.KEYCODE_ENTER));
				editText.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,
						KeyEvent.KEYCODE_ENTER));
			}
		});

		MaximaVersion prevVers = new MaximaVersion();
		prevVers.loadVersFromSharedPrefs(this);
		long verNo = prevVers.versionInteger();
		long thisVerNo = mvers.versionInteger();

		if ((thisVerNo > verNo)
				|| installedAppVersionCode() != appVersionCode()
				|| !maximaBinaryExists()
				|| !((new File(internalDir + "/additions")).exists())
				|| !((new File(internalDir + "/init.lisp")).exists())
				|| !(new File(internalDir + "/maxima-" + mvers.versionString()))
				.exists()) {
			Intent intent = new Intent(this, DataInstallerActivity.class);
			intent.setAction(Intent.ACTION_VIEW);
			intent.putExtra("version", mvers.versionString());
			this.startActivityForResult(intent, 0);
		} else {
			final int gen = sessionGeneration.get();
			new Thread(new Runnable() {
				@Override
				public void run() {
					startMaxima(gen, true, true);
				}
			}).start();
		}
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, Intent data) {
		super.onActivityResult(requestCode, resultCode, data);
		String sender = (data != null) ? data.getStringExtra("sender") : null;
		if (requestCode == READ_REQUEST_CODE) {
			// The user has selected a script file to load.
			if (resultCode == RESULT_OK && data != null && data.getData() != null) {
				copyScriptFileToInputArea(data.getData());
			}
		} else if (ManualActivity.SENDER.equals(sender) || LocalPageActivity.SENDER.equals(sender)) {
			if (resultCode == RESULT_OK) {
				String mcmd = data.getStringExtra("maxima command");
				if (mcmd != null) {
					copyExample(mcmd);
				}
			}
		} else if (CommandInputActivity.SENDER.equals(sender)) {
			if (resultCode == RESULT_OK) {
				String commandText = data.getStringExtra(CommandInputActivity.EXTRA_COMMAND_TEXT);
				boolean submit = data.getBooleanExtra(CommandInputActivity.EXTRA_SUBMIT, false);
				if (commandText != null) {
					clearPendingSelectAll();
					editText.setText(commandText);
					editText.setSelection(commandText.length());
				}
				if (submit && commandText != null && !commandText.isEmpty()) {
					submitCommand(commandText, true);
				}
			}
		} else if (SessionsActivity.SENDER.equals(sender)) {
			if (resultCode == RESULT_OK) {
				String sessionId = data.getStringExtra(SessionsActivity.EXTRA_SESSION_ID);
				if (sessionId != null) {
					loadSavedSession(sessionId);
				}
			}
		} else if (DataInstallerActivity.SENDER.equals(sender)) {
			if (resultCode == RESULT_OK) {
				/* Everything has been installed successfully. */
				mvers.saveVersToSharedPrefs(this);
				saveInstalledAppVersionCode();
				final int gen = sessionGeneration.get();
				new Thread(new Runnable() {
					@Override
					public void run() {
						startMaxima(gen, true, true);
					}
				}).start();
			} else {
				new AlertDialog.Builder(this)
						.setTitle(R.string.installer_title)
						.setMessage(R.string.install_failure)
						.setPositiveButton(R.string.OK,
								new DialogInterface.OnClickListener() {
									@Override
									public void onClick(DialogInterface dialog,
														int which) {
										finish();
									}
								}).show();
			}
		}
	}

	@Override
	protected void onResume() {
		super.onResume();
		SharedPreferences sharedPrefs=PreferenceManager.getDefaultSharedPreferences(this);
		if (changedSettings.contains("autocompletion_check_box_pref")) {
			editText.setThreshold(sharedPrefs.getBoolean("autocompletion_check_box_pref", true) ? 2 : 100);
		}
		if (changedSettings.contains("manURL")) {
			manLangChanged=true;
			manURL=migrateManualURL(sharedPrefs);
		} else {
			manLangChanged=false;
		}
		if (changedSettings.contains(FontSizePreference.KEY_INPUT_FONT_SIZE)) {
			editText.setTextSize((float) FontSizePreference.getInputSizeSp(
					sharedPrefs.getString(FontSizePreference.KEY_INPUT_FONT_SIZE, null)));
		}
		if (changedSettings.contains(FontSizePreference.KEY_OUTPUT_FONT_SIZE)) {
			int outputSize = FontSizePreference.getOutputSizePx(
					sharedPrefs.getString(FontSizePreference.KEY_OUTPUT_FONT_SIZE, null));
			webview.evaluateJavascript(
					"if (window.ChangeExpSize) window.ChangeExpSize(" + outputSize + ");",
					null);
		}
		if (changedSettings.contains(PREF_DISPLAY_OVERFLOW)) {
			applyDisplayOverflow(true);
		}
		if (changedSettings.contains(ThemeHelper.PREF_KEY)) {
			applyThemeToViews();
		}
		// The key also changes on every saved zoom; only its removal means "reset to default".
		if (changedSettings.contains(PREF_MAIN_SCALE) && !sharedPrefs.contains(PREF_MAIN_SCALE)) {
			desiredScale = DEFAULT_MAIN_SCALE;
			beginScaleRestore(webview);
		}
		changedSettings.clear();
	}

	@JavascriptInterface
	public boolean isDarkMode() {
		return ThemeHelper.isDarkMode(this);
	}

	/** Exposes a layout viewport width wide enough to keep desiredScale valid in both orientations. */
	@JavascriptInterface
	public int getViewportWidth() {
		appliedViewportWidth = computeViewportWidthCss(0);
		return appliedViewportWidth;
	}

	/** Exposes the displayOverflow preference ("linebreak" or "scroll") to maxima_svg.html. */
	@JavascriptInterface
	public String getDisplayOverflow() {
		SharedPreferences settings = PreferenceManager.getDefaultSharedPreferences(this);
		return DISPLAY_OVERFLOW_SCROLL.equals(
				settings.getString(PREF_DISPLAY_OVERFLOW, DISPLAY_OVERFLOW_LINEBREAK))
				? DISPLAY_OVERFLOW_SCROLL
				: DISPLAY_OVERFLOW_LINEBREAK;
	}

	@Override
	public void onConfigurationChanged(Configuration newConfig) {
		super.onConfigurationChanged(newConfig);
		if (newConfig.orientation != lastOrientation) {
			lastOrientation = newConfig.orientation;
			if (webview != null && webview.getWidth() > 0) {
				// Arm before WebView.onSizeChanged fires so onScaleChanged cannot overwrite desiredScale.
				beginScaleRestore(webview);
			}
		}
		// MainActivity opts out of uiMode recreation to keep Maxima running, so update colors in place.
		applyThemeToViews();
	}

	@Override
	protected void onNightModeChanged(int mode) {
		super.onNightModeChanged(mode);
		applyThemeToViews();
	}

	private void applyThemeToViews() {
		boolean dark = ThemeHelper.isDarkMode(this);
		SystemBars.updateBarsAppearance(this, dark);

		int actionBarColor = dark ? Color.BLACK : 0xFF2979FF;
		int bgColor = dark ? 0xFF1E1E1E : 0xFFFAFAFA;
		int webBgColor = dark ? 0xFF1E1E1E : Color.WHITE;
		int textColor = dark ? 0xFFE6E6E6 : 0xFF212121;
		int hintColor = dark ? 0xFF9E9E9E : 0xFF757575;

		ViewGroup root = findViewById(R.id.mainRoot);
		ViewGroup toolbarContainer = findViewById(R.id.toolbarContainer);
		if (appliedDarkMode != null && appliedDarkMode != dark && toolbarContainer != null) {
			// Recreate the Toolbar with a fresh themed context so its overflow popup menu updates immediately.
			getTheme().applyStyle(R.style.MOATheme_NoActionBar, true);
			toolbarContainer.removeAllViews();
			Context themedContext = new ContextThemeWrapper(
					this, dark ? R.style.MOAToolbarContextDark : R.style.MOAToolbarContextLight);
			Toolbar newToolbar = (Toolbar) LayoutInflater.from(themedContext)
					.inflate(R.layout.toolbar_main, toolbarContainer, false);
			toolbarContainer.addView(newToolbar);
			setSupportActionBar(newToolbar);
			invalidateOptionsMenu();
		}
		appliedDarkMode = dark;

		if (toolbarContainer != null) {
			toolbarContainer.setBackgroundColor(actionBarColor);
		}
		ActionBar actionBar = getSupportActionBar();
		if (actionBar != null) {
			actionBar.setBackgroundDrawable(new ColorDrawable(actionBarColor));
		}
		getWindow().setBackgroundDrawable(new ColorDrawable(bgColor));
		if (root != null) {
			root.setBackgroundColor(bgColor);
		}
		if (editText != null) {
			editText.setTextColor(textColor);
			ColorStateList tint = new ColorStateList(
					new int[][] { new int[] { android.R.attr.state_focused }, new int[] {} },
					new int[] { 0xFF4EBFFA, hintColor }
			);
			ViewCompat.setBackgroundTintList(editText, tint);
			editText.setDropDownBackgroundResource(
					dark ? R.drawable.moa_popup_bg_dark : R.drawable.moa_popup_bg_light);
			if (completionAdapter != null) {
				completionAdapter.notifyDataSetChanged();
			}
		}
		if (enterB != null) {
			ColorStateList bgTint = new ColorStateList(
					new int[][] { new int[] { android.R.attr.state_enabled }, new int[] {} },
					new int[] { 0xFF2979FF, dark ? 0xFF3A3A3A : 0xFFBDBDBD }
			);
			ViewCompat.setBackgroundTintList(enterB, bgTint);
			ColorStateList iconTint = new ColorStateList(
					new int[][] { new int[] { android.R.attr.state_enabled }, new int[] {} },
					new int[] { Color.WHITE, dark ? 0xFF757575 : 0xFFEEEEEE }
			);
			ImageViewCompat.setImageTintList(enterB, iconTint);
		}
		if (calcProgressBar != null) {
			int progressColor = dark ? 0xFF4EBFFA : 0xFF2979FF;
			calcProgressBar.setIndeterminateTintList(ColorStateList.valueOf(progressColor));
		}
		if (webview != null) {
			webview.setBackgroundColor(webBgColor);
			applyWebViewTheme();
		}
	}

	private boolean isSessionActive(int gen) {
		return !isExiting && gen == sessionGeneration.get();
	}

	/** Updates UI state while a Maxima computation or session restart is running. */
	private void setComputing(boolean computing) {
		isComputing = computing;
		if (!computing) {
			isInterruptRequested = false;
		}
		updateInputEnabledState();
		if (calcProgressBar != null) {
			calcProgressBar.setVisibility(computing ? View.VISIBLE : View.GONE);
		}
		invalidateOptionsMenu();
	}

	private void updateInputEnabledState() {
		if (enterB != null) {
			enterB.setEnabled(!isComputing && !isRestarting);
		}
		CommandInputActivity inputActivity = CommandInputActivity.getActiveInstance();
		if (inputActivity != null) {
			inputActivity.onMainInputStateChanged();
		}
	}

	private void applyWebViewTheme() {
		if (webview != null) {
			webview.evaluateJavascript(
					"if (window.SetDarkMode) window.SetDarkMode(" + ThemeHelper.isDarkMode(this) + ");",
					null);
		}
	}

	private void applyDisplayOverflow(boolean rerender) {
		if (webview != null) {
			String mode = getDisplayOverflow();
			webview.evaluateJavascript(
					"if (window.SetDisplayOverflow) window.SetDisplayOverflow('" + mode + "');",
					null);
			if (rerender) {
				// Re-measure content size after MathJax re-renders existing formulas.
				final Runnable remeasure = new Runnable() {
					@Override
					public void run() {
						refreshContentSize(new Runnable() {
							@Override
							public void run() {
								clampWebViewScroll();
							}
						});
					}
				};
				webview.postDelayed(remeasure, 150);
				webview.postDelayed(remeasure, 600);
				webview.postDelayed(remeasure, 2000);
			}
		}
	}

	@Override
	protected void onDestroy() {
		isExiting = true;
		CommandInputActivity inputActivity = CommandInputActivity.getActiveInstance();
		if (inputActivity != null) {
			inputActivity.onMainInputStateChanged();
		}
		View root = findViewById(R.id.mainRoot);
		if (root != null && root.getViewTreeObserver().isAlive()) {
			root.getViewTreeObserver().removeOnGlobalLayoutListener(keyboardLayoutListener);
		}
		PreferenceManager.getDefaultSharedPreferences(this)
				.unregisterOnSharedPreferenceChangeListener(settingsListener);
		InteractiveProcess qepcad = activeQepcadProcess;
		if (qepcad != null) {
			qepcad.destroyForcibly();
		}
		// A new activity starts its own Maxima; do not leave this one running.
		InteractiveProcess proc = maximaProcess;
		if (proc != null) {
			proc.destroyForcibly();
		}
		if (activeInstanceRef.get() == this) {
			activeInstanceRef.clear();
		}
		removeTmpFiles();
		deleteTemporaryScripts();
		maximaExecutor.shutdownNow();
		super.onDestroy();
	}

	private void startMaxima(final int gen, final boolean clearArtifacts, final boolean reloadPage) {
		try {
			sem.acquire();
		} catch (InterruptedException e1) {
			Thread.currentThread().interrupt();
			return;
		}
		try {
			if (!isSessionActive(gen)) {
				return;
			}
			if (clearArtifacts) {
				removeTmpFiles();
				deleteTemporaryScripts();
			}
			if (reloadPage) {
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (isSessionActive(gen)) {
							webview.loadUrl(maximaURL);
						}
					}
				});
			}
			if (!(new File(internalDir + "/maxima-" + mvers.versionString()))
					.exists()) {
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (isSessionActive(gen)) {
							finish();
						}
					}
				});
				return;
			}
			List<String> list = new ArrayList<String>();
			list.add(NativeBinaries.path(this, NativeBinaries.MAXIMA));
			list.add("--init-lisp=" + internalDir + "/init.lisp");
			// Maxima creates its user directory before reading init.lisp, and the
			// app process has no HOME. init.lisp points gnuplot_command at MOA_GNUPLOT.
			Map<String, String> env = new HashMap<String, String>();
			env.put("HOME", internalDir.getAbsolutePath());
			env.put("MAXIMA_USERDIR", internalDir + "/maxima-userdir");
			env.put("MOA_GNUPLOT", NativeBinaries.path(this, NativeBinaries.GNUPLOT));
			env.put("GNUPLOT_JS_DIR", internalDir + "/additions/gnuplot/js");
			// Remove any stale PID file from a previous session before launching Maxima.
			new File(internalDir, "maxima.pid").delete();
			if (!isSessionActive(gen)) {
				return;
			}
			final InteractiveProcess proc = new InteractiveProcess();
			maximaProcess = proc;
			try {
				proc.execCommand(list, env, internalDir);
				if (!isSessionActive(gen)) {
					proc.destroyForcibly();
					return;
				}
				if (proc.isEof()) {
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							if (isSessionActive(gen)) {
								exitMOA();
							}
						}
					});
					return;
				}
				String startupPrompt = MaximaText.extractTrailingPrompt(proc.getProcessResult());
				if (startupPrompt != null) {
					lastPrompt = startupPrompt.replace("\\", "\\\\").replace("'", "\\'");
				}
				seedConsoleTranscriptIfEmpty(gen, lastPrompt);
				isMaximaReady = true;
				isRestarting = false;
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (isSessionActive(gen)) {
							updateInputEnabledState();
							invalidateOptionsMenu();
						}
					}
				});
			} catch (Exception e) {
				if (isSessionActive(gen)) {
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							if (isSessionActive(gen)) {
								exitMOA();
							}
						}
					});
				}
			} finally {
				proc.clearStringBuilder();
				if (isSessionActive(gen) && isRestarting) {
					isRestarting = false;
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							if (isSessionActive(gen)) {
								updateInputEnabledState();
								invalidateOptionsMenu();
							}
						}
					});
				}
			}
		} finally {
			sem.release();
		}
	}

	/**
	 * Forcibly terminates the current Maxima (and QEPCAD) process, resets the UI
	 * to its initial state, removes temporary plot/session files, and boots a
	 * brand-new Maxima process. Works both when idle and during active computation.
	 */
	private void restartSession() {
		if (isRestarting || isExiting || (!isMaximaReady && !isComputing)) {
			return;
		}
		final int newGen = sessionGeneration.incrementAndGet();
		final InteractiveProcess oldMaxima = maximaProcess;
		final InteractiveProcess oldQepcad = activeQepcadProcess;
		maximaProcess = null;
		activeQepcadProcess = null;

		isRestarting = true;
		isMaximaReady = false;
		isInterruptRequested = false;
		inited = false;
		mcmdArray = null;
		mcmdArrayIndex = 0;
		lastPrompt = "(%i1) ";
		clearConsoleTranscript();
		appliedCssWidth = -1;
		contentCssWidth = 0f;
		contentCssHeight = 0f;
		lastStableScrollY = 0;
		setComputing(false);

		if (editText != null) {
			clearPendingSelectAll();
			editText.dismissDropDown();
			editText.setText("");
		}
		if (webview != null) {
			webview.removeCallbacks(relayoutAfterZoom);
			webview.removeCallbacks(scrollToEndRunnable);
			webview.stopLoading();
			webview.scrollTo(0, 0);
			webview.loadUrl(maximaURL);
		}

		new Thread(new Runnable() {
			@Override
			public void run() {
				if (oldQepcad != null) {
					oldQepcad.destroyForcibly();
				}
				if (oldMaxima != null) {
					oldMaxima.destroyForcibly();
				}
				startMaxima(newGen, true, false);
			}
		}).start();
	}

	private void copyExample(String mcmd) {
		mcmdArray = MaximaText.exampleCommands(mcmd);
		mcmdArrayIndex = 0;
		copyExampleInputToInputArea();
	}

	void queueExampleCommands(String[] commands, int nextIndex) {
		if (commands != null && nextIndex < commands.length) {
			mcmdArray = commands;
			mcmdArrayIndex = nextIndex;
		} else {
			mcmdArray = null;
			mcmdArrayIndex = 0;
		}
		invalidateOptionsMenu();
	}

	private boolean hasNextExample() {
		return mcmdArray != null && mcmdArrayIndex < mcmdArray.length;
	}

	private void copyExampleInputToInputArea() {
		if (!hasNextExample()) {
			mcmdArray = null;
			mcmdArrayIndex = 0;
			invalidateOptionsMenu();
			return;
		}
		clearPendingSelectAll();
		editText.setText(mcmdArray[mcmdArrayIndex]);
		editText.setSelection(mcmdArray[mcmdArrayIndex].length());
		editText.requestFocus();
		mcmdArrayIndex++;
		if (!hasNextExample()) {
			mcmdArray = null;
			mcmdArrayIndex = 0;
		}
		invalidateOptionsMenu();
	}

	@JavascriptInterface
	public void reuseByTouch(String maximacmd) {
		class rbttask implements Runnable {
			String text = "";

			@Override
			public void run() {
				clearPendingSelectAll();
				editText.setText(text);
				// Return focus from WebView to editText so the IME keeps editText's inputType (including the number row).
				editText.requestFocus();
				editText.setSelection(editText.getText().length());
			}

			public void settext(String tt) {
				text = tt;
			}
		}
		rbttask viewtask = new rbttask();
		viewtask.settext(MaximaText.substitute(maximacmd, "<br>", ""));
		editText.post(viewtask);
	}

	/** Reverses the backslash and single-quote escaping added by InteractiveProcess.maximaCmd(). */
	private static String unescapeMaximaProcessOutput(String value) {
		StringBuilder sb = new StringBuilder(value.length());
		for (int i = 0; i < value.length(); i++) {
			char ch = value.charAt(i);
			if (ch == '\\' && i + 1 < value.length()) {
				char next = value.charAt(i + 1);
				if (next == '\\' || next == '\'') {
					sb.append(next);
					i++;
					continue;
				}
			}
			sb.append(ch);
		}
		return sb.toString();
	}

	@JavascriptInterface
	public void reuseOutput(String oNumStr) {
		if (oNumStr.equals("nolabel") || isComputing || isRestarting || isExiting) {
			return;
		}
		// Avoid interleaving commands on Maxima stdin/stdout while another operation holds the lock.
		if (!sem.tryAcquire()) {
			return;
		}
		final int gen = sessionGeneration.get();
		final InteractiveProcess proc = maximaProcess;
		String resString;
		try {
			if (!isSessionActive(gen) || isRestarting || proc == null) {
				return;
			}
			String olabel="$%"+oNumStr;
			// Emit strings with surrounding quotes and escaped backslashes/quotes, and print
			// non-string values with mstring ($stringdisp t, $display2d nil) via (format t ...)
			// so ECL does not wrap the output in outer Lisp string delimiters.
			String cmdstr = ":lisp (progn (setq *need-prompt* t) "
					+ "(format t \"$$$$$$ R0 ~a $$$$$$\" "
					+ "(if (boundp '" + olabel + ") "
					+ "(let ((moa-val (symbol-value '" + olabel + "))) "
					+ "(if (stringp moa-val) "
					+ "(concatenate 'string \"\\\"\" "
					+ "(with-output-to-string (out) "
					+ "(loop for ch across moa-val do "
					+ "(case ch "
					+ "(#\\\\ (write-string \"\\\\\\\\\" out)) "
					+ "(#\\\" (write-string \"\\\\\\\"\" out)) "
					+ "(otherwise (write-char ch out))))) "
					+ "\"\\\"\") "
					+ "(let (($stringdisp t) ($display2d nil)) "
					+ "(coerce (mstring moa-val) 'string)))) "
					+ "\"\")) "
					+ "(force-output) (values))";
			proc.maximaCmd(cmdstr + "\n");
			if (exitIfMaximaExited(proc, gen)) {
				return;
			}
			resString = proc.getProcessResult();
			proc.clearStringBuilder();
		} catch (IOException e) {
			if (isSessionActive(gen)) {
				runOnUiThread(new Runnable() {@Override public void run() {
					if (isSessionActive(gen)) {
						exitMOA();
					}
				}});
			}
			return;
		} catch (Exception e) {
			if (isSessionActive(gen)) {
				runOnUiThread(new Runnable() {@Override public void run() {
					if (isSessionActive(gen)) {
						exitMOA();
					}
				}});
			}
			return;
		} finally {
			sem.release();
		}
		Pattern pa = Pattern.compile(".*\\$\\$\\$\\$\\$\\$ R0 (.+) \\$\\$\\$\\$\\$\\$.*", Pattern.DOTALL);
		Matcher ma = pa.matcher(resString);
		if (ma.find()) {
			final String oText = unescapeMaximaProcessOutput(ma.group(1));
			runOnUiThread(new Runnable() {
				@Override
				public void run() {
					if (isRestarting || !isSessionActive(gen)) {
						return;
					}
					clearPendingSelectAll();
					editText.setText(oText);
					// Return focus from WebView to editText so the IME keeps editText's inputType (including the number row).
					editText.requestFocus();
					editText.setSelection(editText.getText().length());
				}
			});
		}
	}

	/* Size of the rendered content in CSS px, measured by JavaScript; 0 means unknown. */
	private volatile float contentCssWidth = 0f;
	private volatile float contentCssHeight = 0f;
	private long lastContentMeasure = 0;
	/* Last scroll offset set by the user or by auto-scroll, not by a WebView resize; and when the last resize happened. */
	private int lastStableScrollY = 0;
	private long lastWebViewResize = 0;

	/* Layout width (CSS px) last applied to the page body; used to skip no-op relayouts. */
	private int appliedCssWidth = -1;

	/* User-chosen visual scale (physical px / CSS px) preserved across width changes such as rotation. */
	private volatile float desiredScale = DEFAULT_MAIN_SCALE;
	private volatile int appliedViewportWidth = 980;
	private int lastOrientation = Configuration.ORIENTATION_UNDEFINED;
	private boolean pendingScaleRestore = false;
	private boolean sawScaleChangeForResize = false;
	/* False from a width change until the next touch: scale changes in between are not user zoom. */
	private boolean userTouchedSinceResize = true;
	private long scaleRestoreGraceEnd = 0L;
	private long scaleRestoreDeadline = 0L;
	private long nextZoomRetryAt = 0L;
	private int scaleRestoreAttempts = 0;
	private static final float SCALE_EPSILON = 0.005f;
	private static final long SCALE_RESTORE_GRACE_MS = 350L;
	private static final long SCALE_RESTORE_RETRY_INTERVAL_MS = 260L;
	private static final long SCALE_RESTORE_WINDOW_MS = 2000L;
	private static final int MAX_SCALE_RESTORE_ATTEMPTS = 4;

	/** Computes a layout viewport width in CSS px so landscape does not clamp minScale above desiredScale. */
	private int computeViewportWidthCss(int viewWidthPx) {
		DisplayMetrics dm = getResources().getDisplayMetrics();
		int maxSidePx = Math.max(Math.max(dm.widthPixels, dm.heightPixels), viewWidthPx);
		float minAllowedScale = Math.max(0.25f, Math.min(desiredScale * 0.5f, 0.75f));
		int widthCss = (int) Math.ceil(maxSidePx / minAllowedScale);
		return Math.max(980, Math.min(widthCss, 8192));
	}

	private void updateViewportWidthIfNeeded(int viewWidthPx) {
		int requiredViewportWidth = computeViewportWidthCss(viewWidthPx);
		if (requiredViewportWidth > appliedViewportWidth) {
			appliedViewportWidth = requiredViewportWidth;
			webview.evaluateJavascript(
					"if (window.SetViewportWidth) window.SetViewportWidth(" + requiredViewportWidth + ");",
					null);
		}
	}

	private void beginScaleRestore(View v) {
		long now = SystemClock.uptimeMillis();
		pendingScaleRestore = true;
		userTouchedSinceResize = false;
		sawScaleChangeForResize = false;
		scaleRestoreAttempts = 0;
		nextZoomRetryAt = 0L;
		scaleRestoreGraceEnd = now + SCALE_RESTORE_GRACE_MS;
		scaleRestoreDeadline = now + SCALE_RESTORE_WINDOW_MS;
		updateViewportWidthIfNeeded(v.getWidth());
		v.removeCallbacks(relayoutAfterZoom);
		v.removeCallbacks(restoreScaleRunnable);
		v.postDelayed(restoreScaleRunnable, 50);
	}

	private void ensureScaleRestoreForResize(View v) {
		if (!pendingScaleRestore) {
			beginScaleRestore(v);
			return;
		}
		long now = SystemClock.uptimeMillis();
		// A continuous resize (e.g. dragging the split-screen divider) gets a fresh set of attempts.
		userTouchedSinceResize = false;
		scaleRestoreAttempts = 0;
		scaleRestoreGraceEnd = Math.max(scaleRestoreGraceEnd, now + SCALE_RESTORE_GRACE_MS);
		scaleRestoreDeadline = Math.max(scaleRestoreDeadline, now + SCALE_RESTORE_WINDOW_MS);
		updateViewportWidthIfNeeded(v.getWidth());
		if (now >= nextZoomRetryAt) {
			v.removeCallbacks(restoreScaleRunnable);
			v.postDelayed(restoreScaleRunnable, 50);
		}
	}

	private final Runnable restoreScaleRunnable = new Runnable() {
		@SuppressWarnings("deprecation")
		@Override
		public void run() {
			if (!pendingScaleRestore || webview == null || webview.getWidth() <= 0) {
				return;
			}
			long now = SystemClock.uptimeMillis();
			float currentScale = webview.getScale();
			if (currentScale <= 0f || desiredScale <= 0f) {
				finishScaleRestore(webview);
				return;
			}
			if (Math.abs(currentScale - desiredScale) <= SCALE_EPSILON) {
				if (sawScaleChangeForResize || now >= scaleRestoreGraceEnd) {
					finishScaleRestore(webview);
				} else {
					// Wait briefly in case WebView applies its rotation rescale after onLayoutChange.
					webview.removeCallbacks(this);
					webview.postDelayed(this, 80);
				}
				return;
			}
			if (now < nextZoomRetryAt && now <= scaleRestoreDeadline) {
				// Let the in-flight zoomBy transition settle instead of stacking calls mid-animation.
				webview.removeCallbacks(this);
				webview.postDelayed(this, Math.max(16L, nextZoomRetryAt - now));
				return;
			}
			if (scaleRestoreAttempts >= MAX_SCALE_RESTORE_ATTEMPTS || now > scaleRestoreDeadline) {
				// Give up for now, but keep desiredScale so the next resize tries again.
				finishScaleRestore(webview);
				return;
			}
			scaleRestoreAttempts++;
			sawScaleChangeForResize = true;
			nextZoomRetryAt = now + SCALE_RESTORE_RETRY_INTERVAL_MS;
			float factor = Math.max(0.01f, Math.min(100.0f, desiredScale / currentScale));
			webview.zoomBy(factor);
			webview.removeCallbacks(this);
			webview.postDelayed(this, SCALE_RESTORE_RETRY_INTERVAL_MS);
		}
	};

	/** Ends the restore and re-wraps the page for the actual scale; desiredScale is not changed. */
	private void finishScaleRestore(WebView view) {
		pendingScaleRestore = false;
		sawScaleChangeForResize = false;
		scaleRestoreAttempts = 0;
		nextZoomRetryAt = 0L;
		view.removeCallbacks(restoreScaleRunnable);
		view.removeCallbacks(relayoutAfterZoom);
		applyLayoutWidth(webview.getScale(), true);
	}

	/** Re-wraps the page for the current zoom level after a pinch gesture has settled. */
	private final Runnable relayoutAfterZoom = new Runnable() {
		@SuppressWarnings("deprecation")
		@Override
		public void run() {
			applyLayoutWidth(webview.getScale(), true);
		}
	};

	/**
	 * Sets the body width to the visible width in CSS px (view width / scale) minus the default 8px
	 * body margins, so text wraps at the screen edge for the given scale. If {@code rerenderMath}
	 * is true and the width actually changed, MathJax typesets the formulas again so that their
	 * automatic line breaks match the new width.
	 */
	private void applyLayoutWidth(float scale, boolean rerenderMath) {
		if (webview.getWidth() <= 0 || scale <= 0f) {
			return;
		}
		int cssWidth = Math.round(webview.getWidth() / scale) - 16;
		if (appliedCssWidth >= 0 && Math.abs(cssWidth - appliedCssWidth) <= 2) {
			return;
		}
		appliedCssWidth = cssWidth;
		String js = "(function(){if(document.body){document.body.style.width='" + cssWidth + "px';}"
				+ (rerenderMath ? "if(window.RerenderMath){window.RerenderMath();}" : "")
				+ "})();";
		webview.evaluateJavascript(js, null);
		if (rerenderMath) {
			// The content size changes with re-wrapping: re-measure it and pull the scroll offset back
			// into range (the pinch leaves a horizontal offset that no longer exists after re-wrapping).
			final Runnable remeasure = new Runnable() {
				@Override
				public void run() {
					refreshContentSize(new Runnable() {
						@Override
						public void run() {
							clampWebViewScroll();
						}
					});
				}
			};
			webview.postDelayed(remeasure, 150);
			webview.postDelayed(remeasure, 600);
			webview.postDelayed(remeasure, 2000);
		}
	}

	/** Measures the rendered content size asynchronously, then runs {@code after} (may be null) on the UI thread. */
	private void refreshContentSize(final Runnable after) {
		webview.evaluateJavascript(
				"(function(){var b=document.body;if(!b)return '';"
						+ "return (Math.max(b.scrollWidth,b.offsetWidth)+16)+','+(b.offsetHeight+16);})();",
				new ValueCallback<String>() {
					@Override
					public void onReceiveValue(String value) {
						try {
							String t = value == null ? "" : value.replace("\"", "");
							int i = t.indexOf(',');
							if (i > 0) {
								contentCssWidth = Float.parseFloat(t.substring(0, i));
								contentCssHeight = Float.parseFloat(t.substring(i + 1));
								if (webview instanceof ClampedWebView) {
									// Make the scroll bars match the real content size.
									((ClampedWebView) webview).setContentCssSize(contentCssWidth, contentCssHeight);
								}
							}
						} catch (RuntimeException e) {
						}
						if (after != null) {
							after.run();
						}
					}
				});
	}

	/** Largest horizontal scroll offset (view px) that still shows content; unlimited while unknown. */
	@SuppressWarnings("deprecation")
	private int maxWebViewScrollX() {
		if (contentCssWidth <= 0f) {
			return Integer.MAX_VALUE;
		}
		int max = Math.round(contentCssWidth * webview.getScale()) - webview.getWidth();
		// Ignore rounding noise: content that fits the view must not scroll horizontally at all.
		return max <= 3 ? 0 : max;
	}

	/** Largest vertical scroll offset (view px) that still shows content; unlimited while unknown. */
	@SuppressWarnings("deprecation")
	private int maxWebViewScrollY() {
		if (contentCssHeight <= 0f) {
			return Integer.MAX_VALUE;
		}
		return Math.max(0, Math.round(contentCssHeight * webview.getScale()) - webview.getHeight());
	}

	private void clampWebViewScroll() {
		int x = webview.getScrollX();
		int y = webview.getScrollY();
		int cx = Math.min(x, maxWebViewScrollX());
		int cy = Math.min(y, maxWebViewScrollY());
		if (cx != x || cy != y) {
			webview.scrollTo(cx, cy);
		}
	}

	private final Runnable scrollToEndRunnable = new Runnable() {
		@Override
		public void run() {
			// Scroll to the bottom of the rendered content (not of the larger empty layout viewport).
			refreshContentSize(new Runnable() {
				@Override
				public void run() {
					int maxY = maxWebViewScrollY();
					if (maxY == Integer.MAX_VALUE) {
						webview.pageDown(true);
					} else {
						webview.scrollTo(Math.min(webview.getScrollX(), maxWebViewScrollX()), maxY);
					}
				}
			});
		}
	};

	@JavascriptInterface
	public void scrollToEnd() {
		// Called from JavaScript (off the UI thread); coalesce repeated requests onto one UI pass.
		webview.removeCallbacks(scrollToEndRunnable);
		webview.post(scrollToEndRunnable);
	}

	public boolean onEditorAction(TextView textView, int id, KeyEvent keyEvent) {
		if (isComputing || isRestarting || isExiting) {
			// Ignore keyboard Enter/Send while a calculation or restart is running.
			return true;
		}
		if (keyEvent != null && keyEvent.getAction() != KeyEvent.ACTION_UP) {
			return true;
		}
		final String rawInput = editText.getText().toString();
		if (rawInput.equals("")) {
			return true;
		}

		submitCommand(rawInput, true);
		return true;
	}

	private boolean isKeyboardVisible() {
		if (editText == null) {
			return false;
		}
		WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(editText);
		return insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
	}

	private void clearPendingSelectAll() {
		pendingSelectAllText = null;
		awaitingImeAfterInputTap = false;
	}

	/**
	 * Selects the submitted command immediately when the keyboard is open; otherwise defers
	 * selection until the user taps the input field and the keyboard opens.
	 */
	private void selectAllOrDefer(String rawInput) {
		if (rawInput == null || editText == null
				|| !editText.getText().toString().equals(rawInput)) {
			return;
		}
		if (isKeyboardVisible()) {
			clearPendingSelectAll();
			editText.selectAll();
		} else {
			pendingSelectAllText = rawInput;
			awaitingImeAfterInputTap = false;
		}
	}

	/**
	 * Sends a command to Maxima and echoes it as %iN in the console.
	 * When {@code fromInputField} is false, the input field is left untouched.
	 */
	private void submitCommand(final String rawInput, final boolean fromInputField) {
		if (isComputing || isRestarting || isExiting || (!fromInputField && !isMaximaReady)) {
			return;
		}
		if (!inited) {
			SharedPreferences settings = PreferenceManager
					.getDefaultSharedPreferences(MainActivity.this);
			int newsize = FontSizePreference.getOutputSizePx(
					settings.getString(FontSizePreference.KEY_OUTPUT_FONT_SIZE, null));
			webview.evaluateJavascript(
					"if (window.ChangeExpSize) window.ChangeExpSize(" + newsize + ");",
					null);
			inited = true;
		}

		final String unclosedError = MaximaText.findUnclosedInputError(rawInput);
		if (unclosedError != null) {
			final String displayInput = MaximaText.trimTrailingWhitespace(rawInput);
			final String escapedInput = MaximaText.escapeForJsInput(displayInput) + "<br>";
			final String errorText = unclosedError + "<br><br>" + lastPrompt;
			final int currentGen = sessionGeneration.get();
			recordConsoleEvent(currentGen, CONSOLE_INPUT, escapedInput);
			recordConsoleEvent(currentGen, CONSOLE_TEXT, errorText);
			webview.loadUrl("javascript:window.UpdateInput('" + escapedInput + "')");
			// Echo the current prompt directly so the next command starts on a fresh %iN line
			// without triggering Maxima-only side effects in displayMaximaCmdResults.
			webview.loadUrl("javascript:window.UpdateText('" + errorText + "')");
			if (fromInputField) {
				selectAllOrDefer(rawInput);
			}
			return;
		}
		final List<String> commands = MaximaText.splitCommands(rawInput);
		if (commands.isEmpty()) {
			return;
		}
		final int gen = sessionGeneration.get();
		isInterruptRequested = false;
		setComputing(true);
		final String firstEchoed = MaximaText.escapeForJsInput(commands.get(0)) + "<br>";
		recordConsoleEvent(gen, CONSOLE_INPUT, firstEchoed);
		webview.loadUrl("javascript:window.UpdateInput('" + firstEchoed + "')");

		maximaExecutor.execute(new Runnable() {
			@Override
			public void run() {
				executeMaximaCommands(commands, fromInputField ? rawInput : null, gen);
			}
		});
	}

	/** Reads the PID written by init.lisp; returns -1 if unavailable. */
	private int readMaximaPid() {
		File pidFile = new File(internalDir, "maxima.pid");
		try (BufferedReader reader = new BufferedReader(new FileReader(pidFile))) {
			String line = reader.readLine();
			if (line != null) {
				return Integer.parseInt(line.trim());
			}
		} catch (IOException | NumberFormatException e) {
			Log.w("MoA", "Could not read Maxima PID from " + pidFile, e);
		}
		return -1;
	}

	/** Softly interrupts the running Maxima computation (or aborts QEPCAD). */
	private void interruptComputation() {
		if (!isComputing || isRestarting || isExiting || isInterruptRequested) {
			return;
		}
		InteractiveProcess qepcad = activeQepcadProcess;
		if (qepcad != null) {
			isInterruptRequested = true;
			invalidateOptionsMenu();
			qepcad.destroyForcibly();
			return;
		}
		int pid = readMaximaPid();
		if (pid <= 0) {
			Log.w("MoA", "Cannot send SIGINT: Maxima PID unavailable");
			return;
		}
		isInterruptRequested = true;
		invalidateOptionsMenu();
		android.os.Process.sendSignal(pid, SIGINT);
	}

	/**
	 * Runs one or more top-level Maxima commands sequentially off the UI thread,
	 * waiting for each command's 0x04 prompt marker before sending the next so
	 * Maxima's responses cannot shift behind subsequent inputs.
	 */
	private void executeMaximaCommands(final List<String> commands, final String rawInput, final int gen) {
		boolean acquired = false;
		try {
			sem.acquire();
			acquired = true;
			final InteractiveProcess proc = maximaProcess;
			if (!isSessionActive(gen) || proc == null) {
				return;
			}
			final File graph = graphFile();
			final boolean hadGraphBefore = graph.isFile() && graph.length() > 0;
			final long prevGraphModified = hadGraphBefore ? graph.lastModified() : -1L;
			final long prevGraphLength = hadGraphBefore ? graph.length() : -1L;
			removeTmpFiles(false);
			for (int idx = 0; idx < commands.size(); idx++) {
				if (!isSessionActive(gen) || isInterruptRequested) {
					break;
				}
				final String cmdstr = commands.get(idx);
				if (idx > 0) {
					final String echoed = MaximaText.escapeForJsInput(cmdstr);
					recordConsoleEvent(gen, CONSOLE_INPUT, echoed + "<br>");
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							if (isSessionActive(gen) && webview != null) {
								webview.loadUrl("javascript:window.UpdateInput('" + echoed + "<br>')");
							}
						}
					});
				}
				proc.maximaCmd(cmdstr + "\n");
				if (exitIfMaximaExited(proc, gen)) {
					return;
				}
				String resString = proc.getProcessResult();
				proc.clearStringBuilder();

				while (!proc.isEof() && isStartQepcadString(resString, gen)) {
					if (!isSessionActive(gen)) {
						return;
					}
					if (isInterruptRequested) {
						try {
							proc.maximaCmd("qepcad aborted\n");
						} catch (Exception e) {
						}
						resString = proc.getProcessResult();
						proc.clearStringBuilder();
						break;
					}
					List<String> list = new ArrayList<String>();
					// qepcad reads its help file from $qe/bin and talks to maxima via files.
					list.add("/system/bin/sh");
					list.add("-c");
					list.add("qe=\"$3\"; export qe; exec \"$0\" < \"$1\" > \"$2\"");
					list.add(NativeBinaries.path(this, NativeBinaries.QEPCAD));
					list.add(internalDir + "/qepcad_input.txt");
					list.add(internalDir + "/qepcad_output.txt");
					list.add(internalDir + "/additions/qepcad");
					InteractiveProcess qepcadcom = new InteractiveProcess();
					activeQepcadProcess = qepcadcom;
					if (!isSessionActive(gen)) {
						if (activeQepcadProcess == qepcadcom) {
							activeQepcadProcess = null;
						}
						qepcadcom.destroyForcibly();
						return;
					}
					if (isInterruptRequested) {
						if (activeQepcadProcess == qepcadcom) {
							activeQepcadProcess = null;
						}
						try {
							proc.maximaCmd("qepcad aborted\n");
						} catch (Exception e) {
						}
						resString = proc.getProcessResult();
						proc.clearStringBuilder();
						break;
					}
					try {
						qepcadcom.execCommand(list);
					} catch (Exception e) {
					} finally {
						if (activeQepcadProcess == qepcadcom) {
							activeQepcadProcess = null;
						}
					}
					if (!isSessionActive(gen)) {
						return;
					}
					boolean aborted = isInterruptRequested;
					try {
						proc.maximaCmd(aborted ? "qepcad aborted\n" : "qepcad finished\n");
					} catch (Exception e) {
					}
					resString = proc.getProcessResult();
					proc.clearStringBuilder();
					if (aborted) {
						break;
					}
				}
				if (exitIfMaximaExited(proc, gen)) {
					return;
				}
				String trailingPrompt = displayMaximaCmdResults(resString, gen);
				// Stop on interactive prompts (e.g. asksign/read) or interrupts instead
				// of feeding the next queued command as the answer.
				if (idx < commands.size() - 1 && (isInterruptRequested || trailingPrompt == null)) {
					break;
				}
			}
			if (!isSessionActive(gen)) {
				return;
			}
			// Keep any previous graph after non-plotting commands, and auto-open Graph only when maxout.html changed.
			boolean graphUpdated = hasGraph() && (
					!hadGraphBefore
					|| graph.lastModified() != prevGraphModified
					|| graph.length() != prevGraphLength);
			if (!isInterruptRequested && graphUpdated) {
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (isSessionActive(gen) && !isFinishing() && !isDestroyed()) {
							showGraph();
						}
					}
				});
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (IOException e) {
			if (isSessionActive(gen)) {
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (isSessionActive(gen)) {
							exitMOA();
						}
					}
				});
			}
		} catch (Exception e) {
			if (isSessionActive(gen)) {
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (isSessionActive(gen)) {
							exitMOA();
						}
					}
				});
			}
		} finally {
			if (acquired) {
				sem.release();
			}
			runOnUiThread(new Runnable() {
				@Override
				public void run() {
					if (isSessionActive(gen)) {
						setComputing(false);
						// Select all only for commands typed in the input field that have not been edited since.
						selectAllOrDefer(rawInput);
					}
				}
			});
		}
	}

	private boolean isStartQepcadString(String res, int gen) {
		int i = res.indexOf("start qepcad");
		if (i < 0) {
			return false;
		} else if (i == 0) {
			return true;
		} else {
			// i>0
			displayMaximaCmdResults(res.substring(0, i), gen);
			return true;
		}
	}

	/**
	 * Renders Maxima output into the WebView and returns the trailing top-level
	 * input prompt (e.g. "(%i2) "), or null if Maxima stopped at an interactive
	 * prompt or EOF.
	 */
	private String displayMaximaCmdResults(String resString, final int gen) {
		if (!isSessionActive(gen)) {
			return null;
		}
		String trailingPrompt = null;
		String[] resArray = resString.split("\\$\\$\\$\\$\\$\\$");
		if (resArray.length > 0 && (resArray.length - 1) % 2 == 0) {
			String prompt = MaximaText.extractTrailingPrompt(resArray[resArray.length - 1]);
			if (prompt != null) {
				trailingPrompt = prompt;
				lastPrompt = prompt;
			}
		}
		for (int i = 0; i < resArray.length; i++) {
			if (i % 2 == 0) {
				/* normal text, as we are outside of $$$$$$...$$$$$$ */
				if (resArray[i].isEmpty())
					continue;
				final String htmlStr = MaximaText.substitute(resArray[i], "\n", "<br>");
				recordConsoleEvent(gen, CONSOLE_TEXT, htmlStr);
				runOnUiThread(new Runnable() {@Override public void run() {
					if (isSessionActive(gen) && webview != null) {
						webview.loadUrl("javascript:window.UpdateText('" + htmlStr + "')");
					}
				}});
			} else {
				/* tex commands, as we are inside of $$$$$$...$$$$$$ */
				String texStr = MaximaText.splitMboxLines(resArray[i]);
				texStr = MaximaText.substitute(texStr, "\n", " \\\\\\\\ ");
				texStr = MaximaText.mergeVerbChars(texStr);
				recordConsoleEvent(gen, CONSOLE_MATH, texStr);
				final String urlstr = "javascript:window.UpdateMath('" + texStr + "')";
				runOnUiThread(new Runnable() {@Override public void run() {
					if (isSessionActive(gen) && webview != null) {
						webview.loadUrl(urlstr);
					}
				}});
			}
		}
		return trailingPrompt;
	}

	private void showHTML(String url, int titleResId) {
		Intent intent = new Intent(this, LocalPageActivity.class);
		intent.setAction(Intent.ACTION_VIEW);
		intent.putExtra("url", url);
		intent.putExtra("title", getString(titleResId));
		this.startActivityForResult(intent, 0);
	}

	private void showPreference() {
		Intent intent = new Intent(this, PreferencesActivity.class);
		intent.setAction(Intent.ACTION_VIEW);
		this.startActivity(intent);
	}

	Intent createManualIntent() {
		Intent intent = new Intent(this, ManualActivity.class);
		intent.setAction(Intent.ACTION_VIEW);
		intent.putExtra("url", manURL);
		intent.putExtra("manLangChanged", manLangChanged);
		manLangChanged = false;
		return intent;
	}

	private void showManual() {
		this.startActivityForResult(createManualIntent(), 0);
	}

	private File graphFile() {
		return new File(internalDir, "maxout.html");
	}

	private boolean hasGraph() {
		if (internalDir == null) {
			return false;
		}
		File graph = graphFile();
		return graph.isFile() && graph.length() > 0;
	}

	private void showGraph() {
		if (hasGraph()) {
			showHTML("file://" + graphFile().getAbsolutePath(), R.string.menu_graph);
		}
	}

	private void removeTmpFiles() {
		removeTmpFiles(true);
	}

	private void removeTmpFiles(boolean clearGraph) {
		if (internalDir == null) {
			return;
		}
		// gnuplot scripts and data written by plot2d/plot3d/draw
		File[] scripts = internalDir.listFiles();
		if (scripts != null) {
			for (File f : scripts) {
				if (f.isFile() && f.getName().endsWith(".gnuplot")) {
					f.delete();
				}
			}
		}
		if (clearGraph) {
			File a = new File(internalDir, "maxout.html");
			if (a.exists()) {
				a.delete();
			}
		}
		File a = new File(internalDir, "qepcad_input.txt");
		if (a.exists()) {
			a.delete();
		}
		a = new File(internalDir, "qepcad_output.txt");
		if (a.exists()) {
			a.delete();
		}
	}

	/** Closes the app if the active Maxima session has exited (EOF on stdout); returns true when handled. */
	private boolean exitIfMaximaExited(InteractiveProcess proc, final int gen) {
		if (!isSessionActive(gen)) {
			return true;
		}
		if (proc != null && proc.isEof()) {
			runOnUiThread(new Runnable() {
				@Override
				public void run() {
					if (isSessionActive(gen)) {
						exitMOA();
					}
				}
			});
			return true;
		}
		return false;
	}

	private void exitMOA() {
		if (isExiting) {
			finishAndRemoveTask();
			return;
		}
		isExiting = true;
		InteractiveProcess qepcad = activeQepcadProcess;
		if (qepcad != null) {
			qepcad.destroyForcibly();
		}
		final InteractiveProcess proc = maximaProcess;
		if (proc != null) {
			if (!isComputing && !isRestarting && !proc.isEof() && sem.tryAcquire()) {
				// Maxima is idle: ask it to quit cleanly off the UI thread, then destroy as a fallback.
				new Thread(new Runnable() {
					@Override
					public void run() {
						try {
							proc.maximaCmd("quit();\n");
						} catch (Exception ignored) {
						} finally {
							proc.destroyForcibly();
							sem.release();
						}
					}
				}).start();
			} else {
				// Kill an active or starting Maxima process immediately so Quit never blocks the UI.
				proc.destroyForcibly();
			}
		}
		removeTmpFiles();
		deleteTemporaryScripts();
		maximaExecutor.shutdownNow();
		finishAndRemoveTask();
	}

	/*
	 * The manual moved from maxima-doc/[en/]<lang>/maxima.html (Maxima 5.41) to
	 * maxima-doc/<lang>/index.html; map a stored choice to the new layout.
	 */
	private String migrateManualURL(SharedPreferences settings) {
		String url = settings.getString("manURL", manen);
		String migrated = MaximaText.migratedManualUrl(url);
		if (migrated != null) {
			url = migrated;
			settings.edit().putString("manURL", url).apply();
		}
		return url;
	}

	private boolean maximaBinaryExists() {
		return NativeBinaries.get(this, NativeBinaries.MAXIMA).exists();
	}

	/* An app update may change the bundled additions, so reinstall them. */
	private long appVersionCode() {
		try {
			return PackageInfoCompat.getLongVersionCode(
					getPackageManager().getPackageInfo(getPackageName(), 0));
		} catch (PackageManager.NameNotFoundException e) {
			return -1;
		}
	}

	private long installedAppVersionCode() {
		return getSharedPreferences("maxima", MODE_PRIVATE)
				.getLong("appVersionCode", -1);
	}

	private void saveInstalledAppVersionCode() {
		getSharedPreferences("maxima", MODE_PRIVATE).edit()
				.putLong("appVersionCode", appVersionCode()).apply();
	}

	@Override
	public boolean onTouch(View arg0, MotionEvent arg1) {
		if (arg0 == webview) {
			int action = arg1.getActionMasked();
			if (action == MotionEvent.ACTION_DOWN) {
				awaitingImeAfterInputTap = false;
				userTouchedSinceResize = true;
			} else if (action == MotionEvent.ACTION_POINTER_DOWN && pendingScaleRestore) {
				// Cancel automatic scale restore immediately when the user starts a pinch gesture.
				pendingScaleRestore = false;
				sawScaleChangeForResize = false;
				nextZoomRetryAt = 0L;
				webview.removeCallbacks(restoreScaleRunnable);
				// Re-wrap even if this gesture ends up not changing the scale.
				webview.removeCallbacks(relayoutAfterZoom);
				webview.postDelayed(relayoutAfterZoom, 400);
			} else if (action == MotionEvent.ACTION_UP) {
				// Save the user's chosen scale, which may differ from a failed restore.
				float sc = desiredScale;
				SharedPreferences settings = PreferenceManager
						.getDefaultSharedPreferences(this);
				Editor editor = settings.edit();
				editor.putFloat(PREF_MAIN_SCALE, sc);
				editor.apply();
			}
		}
		return false;
	}

	private static final int[] OVERFLOW_MENU_IDS = {
		R.id.man,
		R.id.graph,
		R.id.sessions,
		R.id.nextexample,
		R.id.loadscript,
		R.id.preference,
		R.id.about,
		R.id.quit,
	};

	@SuppressLint("RestrictedApi")
	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		super.onCreateOptionsMenu(menu);
		getMenuInflater().inflate(R.menu.menu, menu);
		// Show icons inside the AppCompat overflow popup menu.
		if (menu instanceof MenuBuilder) {
			((MenuBuilder) menu).setOptionalIconsVisible(true);
		}
		return true;
	}

	@Override
	public boolean onPrepareOptionsMenu(Menu menu) {
		// Disable Sessions while Maxima is starting, computing, restarting, or exiting.
		MenuItem sessionsItem = menu.findItem(R.id.sessions);
		if (sessionsItem != null) {
			sessionsItem.setEnabled(canManageSessions());
		}
		MenuItem graphItem = menu.findItem(R.id.graph);
		if (graphItem != null) {
			graphItem.setEnabled(!isRestarting && !isExiting && hasGraph());
		}
		MenuItem nextExampleItem = menu.findItem(R.id.nextexample);
		if (nextExampleItem != null) {
			nextExampleItem.setEnabled(hasNextExample());
		}
		MenuItem newSessionItem = menu.findItem(R.id.action_new_session);
		if (newSessionItem != null) {
			newSessionItem.setEnabled((isMaximaReady || isComputing) && !isRestarting && !isExiting);
		}
		MenuItem actionItem = menu.findItem(R.id.action_reset_or_stop);
		if (actionItem != null) {
			if (isComputing) {
				actionItem.setIcon(R.drawable.ic_interrupt);
				actionItem.setTitle(R.string.menu_interrupt);
				actionItem.setEnabled(!isInterruptRequested);
			} else {
				actionItem.setIcon(R.drawable.ic_reset);
				actionItem.setTitle(R.string.menu_reset_session);
				actionItem.setEnabled(isMaximaReady && !isRestarting && !isExiting);
			}
		}
		// Match overflow menu icon tint to moa_popup_text_light / moa_popup_text_dark colors.
		boolean dark = ThemeHelper.isDarkMode(this);
		int enabledIconColor = dark ? 0xFFE6E6E6 : 0xFF212121;
		int disabledIconColor = dark ? 0xFF6E6E6E : 0xFF9E9E9E;
		for (int id : OVERFLOW_MENU_IDS) {
			MenuItem overflowItem = menu.findItem(id);
			if (overflowItem != null) {
				int iconColor = overflowItem.isEnabled() ? enabledIconColor : disabledIconColor;
				MenuItemCompat.setIconTintList(overflowItem, ColorStateList.valueOf(iconColor));
			}
		}
		return super.onPrepareOptionsMenu(menu);
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		int itemId = item.getItemId();
		if (itemId == R.id.action_new_session) {
			restartSession();
			return true;
		} else if (itemId == R.id.action_reset_or_stop) {
			if (isComputing) {
				interruptComputation();
			} else {
				submitCommand("kill(all);", false);
			}
			return true;
		} else if (itemId == R.id.action_command_input) {
			openCommandInput();
			return true;
		} else if (itemId == R.id.about) {
			showHTML("file:///android_asset/about.html", R.string.menu_about);
			return true;
		} else if (itemId == R.id.preference) {
			showPreference();
			return true;
		} else if (itemId == R.id.graph) {
			showGraph();
			return true;
		} else if (itemId == R.id.quit) {
			exitMOA();
			return true;
		} else if (itemId == R.id.nextexample) {
			copyExampleInputToInputArea();
			return false;
		} else if (itemId == R.id.man) {
			showManual();
			return true;
		} else if (itemId == R.id.sessions) {
			openSessions();
			return true;
		} else if (itemId == R.id.loadscript) {
			selectScriptFile();
			return false;
		}
		return super.onOptionsItemSelected(item);
	}

	interface SaveSessionCallback {
		void onComplete(boolean success, boolean hasGraph);
	}

	static MainActivity getActiveInstance() {
		return activeInstanceRef.get();
	}

	boolean canSubmitInput() {
		return !isComputing && !isRestarting && !isExiting;
	}

	private void openCommandInput() {
		Intent intent = new Intent(this, CommandInputActivity.class);
		if (editText != null) {
			intent.putExtra(CommandInputActivity.EXTRA_COMMAND_TEXT,
					editText.getText().toString());
		}
		this.startActivityForResult(intent, 0);
	}

	boolean canManageSessions() {
		return isMaximaReady && !isComputing && !isRestarting && !isExiting && maximaProcess != null;
	}

	private void openSessions() {
		if (!canManageSessions()) {
			return;
		}
		Intent intent = new Intent(this, SessionsActivity.class);
		this.startActivityForResult(intent, 0);
	}

	private void clearConsoleTranscript() {
		synchronized (transcriptLock) {
			consoleTranscript.clear();
		}
	}

	private void seedConsoleTranscriptIfEmpty(int gen, String prompt) {
		synchronized (transcriptLock) {
			if (isSessionActive(gen) && consoleTranscript.isEmpty() && prompt != null && !prompt.isEmpty()) {
				consoleTranscript.add(new SessionStore.ConsoleEvent(CONSOLE_TEXT, prompt));
			}
		}
	}

	private void recordConsoleEvent(int gen, String type, String value) {
		if (value == null || value.isEmpty()) {
			return;
		}
		synchronized (transcriptLock) {
			if (isSessionActive(gen)) {
				consoleTranscript.add(new SessionStore.ConsoleEvent(type, value));
			}
		}
	}

	private void replaceConsoleTranscript(int gen, List<SessionStore.ConsoleEvent> events) {
		synchronized (transcriptLock) {
			if (isSessionActive(gen)) {
				consoleTranscript.clear();
				consoleTranscript.addAll(events);
			}
		}
	}

	private List<SessionStore.ConsoleEvent> snapshotConsoleTranscript() {
		synchronized (transcriptLock) {
			return new ArrayList<SessionStore.ConsoleEvent>(consoleTranscript);
		}
	}

	private void replayConsoleEvents(List<SessionStore.ConsoleEvent> events) {
		if (webview == null) {
			return;
		}
		for (SessionStore.ConsoleEvent event : events) {
			if (CONSOLE_INPUT.equals(event.type)) {
				webview.evaluateJavascript(
						"if (window.UpdateInput) window.UpdateInput('" + event.value + "');",
						null);
			} else if (CONSOLE_TEXT.equals(event.type)) {
				webview.evaluateJavascript(
						"if (window.UpdateText) window.UpdateText('" + event.value + "');",
						null);
			} else if (CONSOLE_MATH.equals(event.type)) {
				webview.evaluateJavascript(
						"if (window.UpdateMath) window.UpdateMath('" + event.value + "');",
						null);
			}
		}
	}

	private static String escapeLispString(String value) {
		return value.replace("\\", "\\\\").replace("\"", "\\\"");
	}

	/**
	 * Saves the current Maxima state (all labels, definitions, and linenum),
	 * the console transcript snapshot, and the latest Graph output (maxout.html)
	 * without modifying the console or input field.
	 */
	void saveCurrentSession(final File stateFile, final File consoleFile,
			final File savedGraphFile, final SaveSessionCallback callback) {
		if (!canManageSessions()) {
			callback.onComplete(false, false);
			return;
		}
		final int gen = sessionGeneration.get();
		setComputing(true);
		maximaExecutor.execute(new Runnable() {
			@Override
			public void run() {
				boolean acquired = false;
				boolean success = false;
				boolean copiedGraph = false;
				try {
					sem.acquire();
					acquired = true;
					final InteractiveProcess proc = maximaProcess;
					if (!isSessionActive(gen) || proc == null) {
						return;
					}
					String escapedPath = escapeLispString(stateFile.getAbsolutePath());
					// Use :lisp (not :lisp-quiet) because :lisp-quiet clears *mread-prompt*
					// and suppresses the 0x04 prompt marker that maximaCmd() waits for.
					// Returning (values) avoids printing an extra Lisp result.
					// Save $% separately with $packagefile bound to t because $all does not
					// include $%, and $packagefile prevents $save from adding $% to $values.
					String saveCmd = ":lisp (progn (setq *need-prompt* t) "
							+ "(let ((moa-ok nil)) "
							+ "(catch 'macsyma-quit "
							+ "(handler-case "
							+ "(progn "
							+ "(meval '(($save) \"" + escapedPath + "\" $all ((mequal) $linenum $linenum))) "
							+ "(when (boundp '$%) "
							+ "(let (($file_output_append t) ($packagefile t)) "
							+ "(meval '(($save) \"" + escapedPath + "\" ((mequal) $% $%))))) "
							+ "(setq moa-ok t)) "
							+ "(error (e) (format t \"MOA_SAVE_ERR ~A~%\" e)))) "
							+ "(format t \"~A~%\" (if moa-ok \"MOA_SAVE_OK\" \"MOA_SAVE_ERR\")) "
							+ "(force-output)) (values))\n";
					proc.maximaCmd(saveCmd);
					if (exitIfMaximaExited(proc, gen)) {
						return;
					}
					String resString = proc.getProcessResult();
					proc.clearStringBuilder();
					if (resString.contains("MOA_SAVE_OK")
							&& stateFile.isFile() && stateFile.length() > 0) {
						List<SessionStore.ConsoleEvent> transcriptSnapshot = snapshotConsoleTranscript();
						if (SessionStore.writeConsoleEvents(consoleFile, transcriptSnapshot)) {
							success = true;
						} else {
							Log.e("MoA", "Failed to save console transcript for session");
						}
					}
					if (success) {
						if (hasGraph()) {
							try {
								SessionStore.copyFile(graphFile(), savedGraphFile);
								copiedGraph = savedGraphFile.isFile() && savedGraphFile.length() > 0;
							} catch (IOException e) {
								Log.w("MoA", "Could not copy graph file for session", e);
								savedGraphFile.delete();
							}
						}
					}
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} catch (Exception e) {
					Log.e("MoA", "Failed to save session", e);
				} finally {
					if (acquired) {
						sem.release();
					}
					final boolean finalSuccess = success;
					final boolean finalGraph = copiedGraph;
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							if (isSessionActive(gen)) {
								setComputing(false);
							}
							callback.onComplete(finalSuccess, finalGraph);
						}
					});
				}
			}
		});
	}

	/**
	 * Replaces the active Maxima state, graph output, and console display with
	 * the selected saved session while leaving the input field untouched.
	 */
	private void loadSavedSession(final String sessionId) {
		if (!canManageSessions()) {
			Toast.makeText(this, R.string.sessions_load_failed, Toast.LENGTH_SHORT).show();
			return;
		}
		final SessionStore store = new SessionStore(internalDir);
		final SessionStore.SessionEntry entry = store.findById(sessionId);
		if (entry == null) {
			Toast.makeText(this, R.string.sessions_load_failed, Toast.LENGTH_SHORT).show();
			return;
		}
		final File stateFile = store.getStateFile(entry.id);
		final File consoleFile = store.getConsoleFile(entry.id);
		if (!stateFile.isFile() || stateFile.length() == 0
				|| !consoleFile.isFile() || consoleFile.length() == 0) {
			Toast.makeText(this, R.string.sessions_load_failed, Toast.LENGTH_SHORT).show();
			return;
		}
		// Validate console transcript before wiping the active Maxima session.
		final List<SessionStore.ConsoleEvent> restoredEvents =
				SessionStore.readConsoleEvents(consoleFile);
		if (restoredEvents == null) {
			Toast.makeText(this, R.string.sessions_load_failed, Toast.LENGTH_SHORT).show();
			return;
		}
		final int gen = sessionGeneration.get();
		isInterruptRequested = false;
		setComputing(true);
		maximaExecutor.execute(new Runnable() {
			@Override
			public void run() {
				boolean acquired = false;
				boolean failed = false;
				try {
					sem.acquire();
					acquired = true;
					final InteractiveProcess proc = maximaProcess;
					if (!isSessionActive(gen) || proc == null) {
						return;
					}
					String escapedPath = escapeLispString(stateFile.getAbsolutePath());
					// Preserve app-specific Maxima globals so a saved session cannot clobber runtime paths.
					// Throw 'macsyma-quit on success so continue() recomputes c-tag and prompt from the
					// restored $linenum and emits the 0x04 prompt marker.
					String loadCmd = ":lisp (progn (setq *need-prompt* t) (let ("
							+ "(moa-loaded nil) "
							+ "(moa-display2d (and (boundp '$display2d) $display2d)) "
							+ "(moa-in-netmath (and (boundp '$in_netmath) $in_netmath)) "
							+ "(moa-gnuplot-cmd (and (boundp '$gnuplot_command) $gnuplot_command)) "
							+ "(moa-plot-options (and (boundp '$plot_options) (copy-tree $plot_options))) "
							+ "(moa-draw-term (and (boundp '$draw_graph_terminal) $draw_graph_terminal)) "
							+ "(moa-fsl (and (boundp '$file_search_lisp) (copy-tree $file_search_lisp))) "
							+ "(moa-fsm (and (boundp '$file_search_maxima) (copy-tree $file_search_maxima))) "
							+ "(moa-qep-dir (and (boundp '$qepcad_installed_dir) $qepcad_installed_dir)) "
							+ "(moa-qep-in (and (boundp '$qepcad_input_file) $qepcad_input_file)) "
							+ "(moa-qep-out (and (boundp '$qepcad_output_file) $qepcad_output_file)) "
							+ "(moa-qep-pat (and (boundp '$qepcad_file_pattern) $qepcad_file_pattern)) "
							+ "(moa-qep-opt (and (boundp '$qepcad_option) $qepcad_option))) "
							+ "(catch 'macsyma-quit (handler-case (progn "
							+ "(meval '(($kill) $all)) "
							+ "(setq $% '$%) "
							+ "(load \"" + escapedPath + "\" :verbose nil :print nil) "
							+ "(setq moa-loaded t)) "
							+ "(error (e) (format t \"MOA_LOAD_ERR ~A~%\" e)))) "
							+ "(when moa-display2d (setq $display2d moa-display2d)) "
							+ "(setq $in_netmath moa-in-netmath) "
							+ "(when moa-gnuplot-cmd (setq $gnuplot_command moa-gnuplot-cmd)) "
							+ "(when moa-draw-term (setq $draw_graph_terminal moa-draw-term)) "
							+ "(when moa-fsl (setq $file_search_lisp moa-fsl)) "
							+ "(when moa-fsm (setq $file_search_maxima moa-fsm)) "
							+ "(dolist (pair (list (cons '$qepcad_installed_dir moa-qep-dir) "
							+ "(cons '$qepcad_input_file moa-qep-in) "
							+ "(cons '$qepcad_output_file moa-qep-out) "
							+ "(cons '$qepcad_file_pattern moa-qep-pat) "
							+ "(cons '$qepcad_option moa-qep-opt))) "
							+ "(when (cdr pair) (set (car pair) (cdr pair)) (add2lnc (car pair) $values))) "
							+ "(when moa-plot-options (setq $plot_options moa-plot-options)) "
							+ "(when (fboundp '$set_draw_defaults) ($set_draw_defaults)) "
							+ "(format t \"~A~%\" (if moa-loaded \"MOA_LOAD_OK\" \"MOA_LOAD_ERR\")) "
							+ "(force-output) "
							+ "(if moa-loaded (throw 'macsyma-quit t) (values))))\n";
					proc.maximaCmd(loadCmd);
					if (exitIfMaximaExited(proc, gen)) {
						return;
					}
					String loadRes = proc.getProcessResult();
					proc.clearStringBuilder();
					if (!loadRes.contains("MOA_LOAD_OK")) {
						failed = true;
						return;
					}
					final String restoredPrompt = MaximaText.extractTrailingPrompt(loadRes);
					removeTmpFiles();
					if (entry.hasGraph) {
						File savedGraph = store.getGraphFile(entry.id);
						if (savedGraph.isFile() && savedGraph.length() > 0) {
							try {
								SessionStore.copyFile(savedGraph, graphFile());
							} catch (IOException e) {
								Log.w("MoA", "Could not restore graph file for session", e);
							}
						}
					}
					if (!isSessionActive(gen)) {
						return;
					}
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							if (!isSessionActive(gen) || webview == null) {
								return;
							}
							if (!inited) {
								SharedPreferences settings = PreferenceManager
										.getDefaultSharedPreferences(MainActivity.this);
								int newsize = FontSizePreference.getOutputSizePx(
										settings.getString(FontSizePreference.KEY_OUTPUT_FONT_SIZE, null));
								webview.evaluateJavascript(
										"if (window.ChangeExpSize) window.ChangeExpSize(" + newsize + ");",
										null);
								inited = true;
							}
							webview.removeCallbacks(relayoutAfterZoom);
							webview.removeCallbacks(scrollToEndRunnable);
							lastStableScrollY = 0;
							contentCssWidth = 0f;
							contentCssHeight = 0f;
							if (restoredPrompt != null) {
								lastPrompt = restoredPrompt.replace("\\", "\\\\").replace("'", "\\'");
							}
							webview.evaluateJavascript("if (window.ClearConsole) window.ClearConsole();", null);
							replaceConsoleTranscript(gen, restoredEvents);
							replayConsoleEvents(restoredEvents);
						}
					});
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} catch (Exception e) {
					Log.e("MoA", "Failed to load session", e);
					failed = true;
				} finally {
					if (acquired) {
						sem.release();
					}
					final boolean showError = failed;
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							if (isSessionActive(gen)) {
								setComputing(false);
								if (showError) {
									Toast.makeText(MainActivity.this,
											R.string.sessions_load_failed,
											Toast.LENGTH_SHORT).show();
								}
							}
						}
					});
				}
			}
		});
	}

	private void selectScriptFile() {
		Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
		intent.addCategory(Intent.CATEGORY_OPENABLE);
		intent.setType("*/*");
		startActivityForResult(intent, READ_REQUEST_CODE);
	}

	/*
	 * Copies the selected script into the cache directory (the content URI is
	 * not a file Maxima can open) and puts a batch() command for it into the
	 * input field.
	 */
	private void copyScriptFileToInputArea(Uri fileUri) {
		deleteTemporaryScripts();
		File script = null;
		boolean tooLarge = false;
		try (InputStream in = getContentResolver().openInputStream(fileUri)) {
			if (in == null) {
				throw new IOException("Cannot open " + fileUri);
			}
			script = File.createTempFile("userscript", ".mac", getCacheDir());
			try (OutputStream out = new FileOutputStream(script)) {
				byte[] buffer = new byte[64 * 1024];
				long total = 0;
				int n;
				while ((n = in.read(buffer)) != -1) {
					total += n;
					if (total > SCRIPT_FILE_MAX_SIZE) {
						tooLarge = true;
						break;
					}
					out.write(buffer, 0, n);
				}
			}
		} catch (IOException | SecurityException e) {
			Log.e("MoA", "Cannot load script " + fileUri, e);
			if (script != null) {
				script.delete();
			}
			Toast.makeText(this, R.string.error_loading_script_file, Toast.LENGTH_LONG).show();
			return;
		}
		if (tooLarge) {
			script.delete();
			Toast.makeText(this, R.string.script_file_too_large, Toast.LENGTH_LONG).show();
			return;
		}
		clearPendingSelectAll();
		editText.setText("batch(\"" + script.getAbsolutePath() + "\");");
	}

	/* Copies made by copyScriptFileToInputArea() for earlier scripts. */
	private void deleteTemporaryScripts() {
		File[] files = getCacheDir().listFiles();
		if (files == null) {
			return;
		}
		for (File f : files) {
			if (f.getName().startsWith("userscript") && f.getName().endsWith(".mac")) {
				f.delete();
			}
		}
	}
}