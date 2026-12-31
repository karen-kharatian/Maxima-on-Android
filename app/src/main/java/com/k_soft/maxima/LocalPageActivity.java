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
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.util.Base64;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.res.ResourcesCompat;

import org.json.JSONException;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Shows a local page: a graph (maxout.html) or the About page. */
public class LocalPageActivity extends AppCompatActivity {
	static final String SENDER = "LocalPageActivity";
	private static final String PNG_DATA_URL_PREFIX = "data:image/png;base64,";
	// Copy the gnuplot canvas onto a white offscreen canvas so the exported PNG always has a white background.
	private static final String CAPTURE_GRAPH_JS =
			"(function(){"
			+ "var c=document.getElementById('gnuplot_canvas')||document.querySelector('canvas');"
			+ "if(!c||!c.width||!c.height){return '';}"
			+ "var out=document.createElement('canvas');"
			+ "out.width=c.width;"
			+ "out.height=c.height;"
			+ "var ctx=out.getContext('2d');"
			+ "if(!ctx){return '';}"
			+ "ctx.fillStyle='#ffffff';"
			+ "ctx.fillRect(0,0,out.width,out.height);"
			+ "ctx.drawImage(c,0,0);"
			+ "try{return out.toDataURL('image/png');}catch(e){return '';}"
			+ "})();";

	WebView webview = null;
	private static final long GRAPH_REVEAL_FALLBACK_MS = 1000L;
	private boolean isGraph = false;
	private boolean isGraphLoaded = false;
	private boolean isGraphRevealed = false;
	private boolean isSavingGraph = false;
	private final Runnable revealGraphRunnable = new Runnable() {
		@Override
		public void run() {
			revealGraph();
		}
	};
	private byte[] pendingPngBytes = null;
	private final ExecutorService saveExecutor = Executors.newSingleThreadExecutor();
	// Uses Android's Storage Access Framework so no storage permissions are needed in AndroidManifest.xml.
	private final ActivityResultLauncher<String> saveGraphLauncher = registerForActivityResult(
			new ActivityResultContracts.CreateDocument("image/png"),
			new ActivityResultCallback<Uri>() {
				@Override
				public void onActivityResult(Uri uri) {
					onGraphSaveUriSelected(uri);
				}
			});
	/* Back goes back in the page history first; enabled only while there is one. */
	private final OnBackPressedCallback backInPage = new OnBackPressedCallback(false) {
		@Override
		public void handleOnBackPressed() {
			webview.goBack();
		}
	};

	/**
	 * Opens external http/https URLs in the device's default browser.
	 * Returns true if handled externally, or false so local pages load in WebView.
	 */
	static boolean openIfExternal(Context context, Uri uri) {
		if (uri == null) {
			return false;
		}
		String scheme = uri.getScheme();
		if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
			return false;
		}
		Intent intent = new Intent(Intent.ACTION_VIEW, uri);
		if (!(context instanceof Activity)) {
			intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		}
		try {
			context.startActivity(intent);
		} catch (ActivityNotFoundException e) {
			Log.w("MoA", "No browser app found to open URL: " + uri, e);
		}
		return true;
	}

	/**
	 * Renders the app's launcher icon at a density-appropriate resolution into a PNG data URL
	 * so about.html displays crisp artwork on all screen densities and API levels.
	 */
	@SuppressLint("ThreadConstraint")
	private String buildAppIconDataUrl() {
		Drawable icon = ResourcesCompat.getDrawable(getResources(), R.mipmap.ic_launcher, getTheme());
		if (icon == null) {
			return "";
		}
		float density = getResources().getDisplayMetrics().density;
		int sizePx = Math.max(96, Math.min(256, Math.round(48.0f * Math.max(density, 2.0f))));
		Bitmap bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
		try {
			Canvas canvas = new Canvas(bitmap);
			canvas.drawColor(Color.WHITE);
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && icon instanceof AdaptiveIconDrawable) {
				Drawable foreground = ((AdaptiveIconDrawable) icon).getForeground();
				if (foreground != null) {
					// ic_launcher_foreground centers the 54dp logo in a 108dp canvas (25%..75%);
					// expanding bounds by 30% fills 80% of the badge cleanly without mask clipping.
					int inset = Math.round(sizePx * 0.30f);
					foreground.setBounds(-inset, -inset, sizePx + inset, sizePx + inset);
					foreground.draw(canvas);
				} else {
					icon.setBounds(0, 0, sizePx, sizePx);
					icon.draw(canvas);
				}
			} else {
				icon.setBounds(0, 0, sizePx, sizePx);
				icon.draw(canvas);
			}
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
			return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
		} finally {
			bitmap.recycle();
		}
	}

	@SuppressLint({"SetJavaScriptEnabled", "ThreadConstraint"})
	@Override
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		SystemBars.setUp(this);
		getOnBackPressedDispatcher().addCallback(this, backInPage);
		setContentView(R.layout.activity_local_page);
		final String url = getIntent().getStringExtra("url");
		final boolean isDark = ThemeHelper.isDarkMode(this);
		final boolean isAbout = url != null && url.endsWith("/about.html");
		isGraph = url != null && url.endsWith("/maxout.html");
		webview = (WebView) findViewById(R.id.pageWebView);
		if (isDark && (isAbout || isGraph)) {
			// Match the dark theme background before the page finishes loading to avoid a white flash.
			webview.setBackgroundColor(Color.parseColor("#1E1E1E"));
		} else if (isAbout) {
			webview.setBackgroundColor(Color.parseColor("#F6F7F9"));
		}
		if (isGraph) {
			// Keep the WebView hidden until CSS and fit-to-screen sizing are committed to avoid an unscaled flash.
			if (webview.getParent() instanceof android.view.View) {
				((android.view.View) webview.getParent()).setBackgroundColor(
						isDark ? Color.parseColor("#1E1E1E") : Color.WHITE);
			}
			webview.setVisibility(android.view.View.INVISIBLE);
			webview.postDelayed(revealGraphRunnable, GRAPH_REVEAL_FALLBACK_MS);
		}
		webview.getSettings().setJavaScriptEnabled(true);
		// Graphs are loaded from file:///data/... (maxout.html); file access is off by default since targetSdk 30.
		webview.getSettings().setAllowFileAccess(true);
		if (isAbout) {
			final String appIconDataUrl = buildAppIconDataUrl();
			// Expose theme state, launcher icon, and app version synchronously so about.html can apply them before first paint.
			webview.addJavascriptInterface(new Object() {
				@JavascriptInterface
				public boolean isDarkMode() {
					return isDark;
				}

				@JavascriptInterface
				public String getAppIconDataUrl() {
					return appIconDataUrl;
				}

				@JavascriptInterface
				public String getAppVersion() {
					return BuildConfig.VERSION_NAME;
				}

				@JavascriptInterface
				public void sendExample(final String command) {
					if (command == null || !command.startsWith("(%i")) {
						return;
					}
					// Forward the selected example to MainActivity so Next Example can step through it.
					runOnUiThread(new Runnable() {
						@Override
						public void run() {
							Intent intent = new Intent();
							intent.putExtra("sender", SENDER);
							intent.putExtra("maxima command", command);
							setResult(RESULT_OK, intent);
							finish();
						}
					});
				}
			}, "MOA");
		}
		webview.setWebViewClient(new WebViewClient() {
			@Override
			public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
				// Open external links in the default browser instead of inside WebView.
				return openIfExternal(view.getContext(), request.getUrl());
			}

			@Override
			public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
				backInPage.setEnabled(view.canGoBack());
			}

			@Override
			public void onPageFinished(WebView view, String loadedUrl) {
				if (isGraph) {
					isGraphLoaded = true;
					invalidateOptionsMenu();
					// Fit the gnuplot canvas to the limiting screen dimension (width in portrait, height in landscape)
					// while keeping its aspect ratio, and clear wrapper backgrounds/margins so no extra side bands appear.
					String css = "html,body{width:100% !important;height:100% !important;margin:0 !important;padding:0 !important;}"
							+ "canvas#gnuplot_canvas,canvas:not([hidden]){"
							+ "display:block !important;margin:0 auto !important;box-sizing:border-box !important;}";
					if (isDark) {
						// Keep the gnuplot canvas white so black axes/labels stay readable, and darken the surrounding background.
						css += "html,body{background-color:#1e1e1e !important;color:#e6e6e6 !important;}"
								+ "canvas#gnuplot_canvas,canvas:not([hidden]){background-color:#ffffff !important;}";
					}
					view.evaluateJavascript(
							"(function(){var id='moa-graph-style';"
							+ "var s=document.getElementById(id)||document.createElement('style');"
							+ "s.id=id;s.textContent='" + css + "';"
							+ "if(!s.parentNode){(document.head||document.documentElement).appendChild(s);}"
							+ "var c=document.getElementById('gnuplot_canvas')||document.querySelector('canvas:not([hidden])');"
							+ "if(!c){return;}"
							+ "for(var p=c.parentElement;p&&p!==document.body&&p!==document.documentElement;p=p.parentElement){"
							+ "p.style.setProperty('width','100%','important');"
							+ "p.style.setProperty('max-width','100%','important');"
							+ "p.style.setProperty('margin','0','important');"
							+ "p.style.setProperty('padding','0','important');"
							+ "p.style.setProperty('border','0','important');"
							+ "p.style.setProperty('background-color','transparent','important');"
							+ "if(p.tagName==='TABLE'){p.style.setProperty('border-collapse','collapse','important');"
							+ "p.style.setProperty('border-spacing','0','important');}}"
							+ "function fit(){"
							+ "var cw=c.width,ch=c.height;"
							+ "var vw=document.documentElement.clientWidth,vh=document.documentElement.clientHeight;"
							+ "if(!cw||!ch||!vw||!vh){return;}"
							+ "var scale=Math.min(vw/cw,vh/ch);"
							+ "c.style.setProperty('width',Math.floor(cw*scale)+'px','important');"
							+ "c.style.setProperty('height',Math.floor(ch*scale)+'px','important');}"
							+ "fit();"
							+ "if(!window.__moaFitBound){window.__moaFitBound=true;"
							+ "window.addEventListener('resize',fit);"
							+ "window.addEventListener('orientationchange',function(){setTimeout(fit,50);});}"
							+ "})();",
							new ValueCallback<String>() {
								@Override
								public void onReceiveValue(String value) {
									if (isDestroyed() || isFinishing() || isGraphRevealed) {
										return;
									}
									view.postVisualStateCallback(1L, new WebView.VisualStateCallback() {
										@Override
										public void onComplete(long requestId) {
											revealGraph();
										}
									});
								}
							});
					return;
				}
				if (!isDark) {
					return;
				}
				if (isAbout) {
					view.evaluateJavascript("document.body.classList.add('dark');", null);
				}
			}
		});
		webview.getSettings().setBuiltInZoomControls(true);
		// Allow pinch-to-zoom without showing the on-screen +/- zoom buttons.
		webview.getSettings().setDisplayZoomControls(false);
		// Disable the desktop wide viewport for graphs so clientWidth/clientHeight match the real screen size immediately.
		webview.getSettings().setUseWideViewPort(!isGraph);
		webview.getSettings().setLoadWithOverviewMode(!isGraph);
		webview.setWebChromeClient(new WebChromeClient() {
			public boolean onConsoleMessage(ConsoleMessage cm) {
				return true;
			}
		});

		String title = getIntent().getStringExtra("title");
		if (title != null && !title.isEmpty()) {
			setTitle(title);
		} else if (url != null) {
			// Fallback title when LocalPageActivity is launched without an explicit title extra.
			if (url.endsWith("/about.html")) {
				setTitle(R.string.menu_about);
			} else if (url.endsWith("/maxout.html")) {
				setTitle(R.string.menu_graph);
			}
		}
		webview.setContentDescription(url);
		assert url != null;
		webview.loadUrl(url);
	}

	@Override
	public boolean onSupportNavigateUp() {
		finish();
		return true;
	}

	private void revealGraph() {
		if (isGraphRevealed || webview == null) {
			return;
		}
		isGraphRevealed = true;
		webview.removeCallbacks(revealGraphRunnable);
		webview.setVisibility(android.view.View.VISIBLE);
	}

	@Override
	protected void onDestroy() {
		if (webview != null) {
			webview.removeCallbacks(revealGraphRunnable);
		}
		saveExecutor.shutdown();
		super.onDestroy();
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		if (isGraph) {
			getMenuInflater().inflate(R.menu.menu_graph, menu);
			return true;
		}
		return super.onCreateOptionsMenu(menu);
	}

	@Override
	public boolean onPrepareOptionsMenu(Menu menu) {
		if (isGraph) {
			MenuItem saveItem = menu.findItem(R.id.action_save_graph);
			if (saveItem != null) {
				boolean enabled = isGraphLoaded && !isSavingGraph;
				saveItem.setEnabled(enabled);
				Drawable icon = saveItem.getIcon();
				if (icon != null) {
					icon.mutate().setAlpha(enabled ? 255 : 130);
				}
			}
		}
		return super.onPrepareOptionsMenu(menu);
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (isGraph && item.getItemId() == R.id.action_save_graph) {
			startGraphSave();
			return true;
		}
		return super.onOptionsItemSelected(item);
	}

	private void setSavingGraph(boolean saving) {
		isSavingGraph = saving;
		invalidateOptionsMenu();
	}

	private static String buildGraphFilename() {
		String timestamp = new SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(new Date());
		return "maxima-graph-" + timestamp + ".png";
	}

	private void startGraphSave() {
		if (!isGraph || !isGraphLoaded || isSavingGraph || webview == null) {
			return;
		}
		setSavingGraph(true);
		final Context appContext = getApplicationContext();
		webview.evaluateJavascript(CAPTURE_GRAPH_JS, new ValueCallback<String>() {
			@Override
			public void onReceiveValue(final String jsResult) {
				if (isFinishing() || isDestroyed()) {
					return;
				}
				saveExecutor.execute(new Runnable() {
					@Override
					public void run() {
						final byte[] pngBytes = decodePngDataUrl(jsResult);
						runOnUiThread(new Runnable() {
							@Override
							public void run() {
								if (isFinishing() || isDestroyed()) {
									return;
								}
								if (pngBytes == null) {
									setSavingGraph(false);
									Toast.makeText(appContext, R.string.graph_save_failed,
											Toast.LENGTH_SHORT).show();
									return;
								}
								pendingPngBytes = pngBytes;
								try {
									saveGraphLauncher.launch(buildGraphFilename());
								} catch (ActivityNotFoundException e) {
									Log.w("MoA", "No document creator available to save graph", e);
									pendingPngBytes = null;
									setSavingGraph(false);
									Toast.makeText(appContext, R.string.graph_save_failed,
											Toast.LENGTH_SHORT).show();
								}
							}
						});
					}
				});
			}
		});
	}

	private void onGraphSaveUriSelected(final Uri uri) {
		final byte[] pngBytes = pendingPngBytes;
		pendingPngBytes = null;
		if (uri == null) {
			setSavingGraph(false);
			return;
		}
		if (pngBytes == null) {
			setSavingGraph(false);
			Toast.makeText(getApplicationContext(), R.string.graph_save_failed,
					Toast.LENGTH_SHORT).show();
			return;
		}
		final Context appContext = getApplicationContext();
		saveExecutor.execute(new Runnable() {
			@Override
			public void run() {
				boolean success = false;
				try (OutputStream out = appContext.getContentResolver().openOutputStream(uri)) {
					if (out != null) {
						out.write(pngBytes);
						out.flush();
						success = true;
					}
				} catch (IOException | SecurityException e) {
					Log.e("MoA", "Failed to save graph PNG", e);
				}
				if (!success) {
					deleteIncompleteDocument(appContext, uri);
				}
				final boolean saved = success;
				runOnUiThread(new Runnable() {
					@Override
					public void run() {
						if (!isFinishing() && !isDestroyed()) {
							setSavingGraph(false);
						}
						Toast.makeText(appContext,
								saved ? R.string.graph_saved : R.string.graph_save_failed,
								Toast.LENGTH_SHORT).show();
					}
				});
			}
		});
	}

	private static byte[] decodePngDataUrl(String jsResult) {
		if (jsResult == null || jsResult.isEmpty() || "null".equals(jsResult)) {
			return null;
		}
		Object parsed;
		try {
			parsed = new JSONTokener(jsResult).nextValue();
		} catch (JSONException e) {
			return null;
		}
		if (!(parsed instanceof String)) {
			return null;
		}
		String dataUrl = (String) parsed;
		if (!dataUrl.startsWith(PNG_DATA_URL_PREFIX)) {
			return null;
		}
		String base64 = dataUrl.substring(PNG_DATA_URL_PREFIX.length());
		if (base64.isEmpty()) {
			return null;
		}
		try {
			return Base64.decode(base64, Base64.DEFAULT);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static void deleteIncompleteDocument(Context context, Uri uri) {
		try {
			DocumentsContract.deleteDocument(context.getContentResolver(), uri);
		} catch (FileNotFoundException | SecurityException | IllegalArgumentException
				| UnsupportedOperationException e) {
			Log.w("MoA", "Could not remove incomplete graph file", e);
		}
	}
}