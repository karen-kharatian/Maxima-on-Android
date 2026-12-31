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

import android.animation.ValueAnimator;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Displays saved Maxima sessions and lets the user save the current session,
 * load a saved one back into MainActivity, rename, reorder, or delete entries.
 */
public final class SessionsActivity extends AppCompatActivity {
    static final String SENDER = "SessionsActivity";
    static final String EXTRA_SESSION_ID = "session_id";
    private static final long REORDER_ANIM_DURATION_MS = 260L;
    private static final Interpolator REORDER_INTERPOLATOR = new PathInterpolator(0.2f, 0f, 0f, 1f);

    private SessionStore sessionStore;
    private final List<SessionStore.SessionEntry> items = new ArrayList<SessionStore.SessionEntry>();
    private ListView listView;
    private SessionsAdapter adapter;
    private TextView emptyView;
    private ProgressBar progressBar;
    private DateFormat dateFormat;
    private boolean isSaving = false;
    private ViewTreeObserver.OnPreDrawListener pendingReorderListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sessions);
        SystemBars.setUp(this);

        ActionBar actionBar = getSupportActionBar();
        if (actionBar != null) {
            actionBar.setDisplayHomeAsUpEnabled(true);
        }

        sessionStore = new SessionStore(getFilesDir());
        dateFormat = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);

        listView = findViewById(R.id.sessionsList);
        emptyView = findViewById(R.id.sessionsEmpty);
        progressBar = findViewById(R.id.sessionsProgressBar);

        adapter = new SessionsAdapter();
        listView.setAdapter(adapter);
        refreshList();
    }

    @Override
    protected void onPause() {
        clearPendingReorderAnimation();
        super.onPause();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_sessions, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem addItem = menu.findItem(R.id.action_add_session);
        if (addItem != null) {
            addItem.setEnabled(!isSaving);
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            finish();
            return true;
        } else if (id == R.id.action_add_session) {
            showAddDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void setSaving(boolean saving) {
        isSaving = saving;
        if (progressBar != null) {
            progressBar.setVisibility(saving ? View.VISIBLE : View.GONE);
        }
        invalidateOptionsMenu();
        adapter.notifyDataSetChanged();
    }

    private void refreshList() {
        clearPendingReorderAnimation();
        items.clear();
        items.addAll(sessionStore.loadAll());
        adapter.notifyDataSetChanged();
        if (emptyView != null) {
            emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private int indexOfEntry(String id) {
        if (id == null) {
            return -1;
        }
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id.equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private float dpToPx(float dp) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, getResources().getDisplayMetrics());
    }

    private void clearPendingReorderListener() {
        if (pendingReorderListener != null && listView != null) {
            ViewTreeObserver observer = listView.getViewTreeObserver();
            if (observer.isAlive()) {
                observer.removeOnPreDrawListener(pendingReorderListener);
            }
        }
        pendingReorderListener = null;
    }

    private void clearPendingReorderAnimation() {
        clearPendingReorderListener();
        if (listView == null) {
            return;
        }
        int count = listView.getChildCount();
        for (int i = 0; i < count; i++) {
            resetRowVisualState(listView.getChildAt(i));
        }
    }

    private static void resetRowVisualState(View row) {
        row.animate().cancel();
        row.animate().setListener(null);
        row.setTranslationY(0f);
        row.setTranslationZ(0f);
        row.setScaleX(1f);
        row.setScaleY(1f);
        Object tag = row.getTag();
        if (tag instanceof ViewHolder) {
            ViewHolder holder = (ViewHolder) tag;
            if (holder.elevationAnimator != null) {
                holder.elevationAnimator.removeAllUpdateListeners();
                holder.elevationAnimator.cancel();
                holder.elevationAnimator = null;
            }
            if (holder.cardView != null) {
                holder.cardView.setElevation(0f);
            }
        }
    }

    /**
     * Persists a one-slot reorder and animates visible rows from their current
     * visual Y coordinates (including mid-flight positions) to their new layout slots.
     */
    private void moveSession(final String id, final int delta) {
        if (isSaving || listView == null) {
            return;
        }
        int idx = indexOfEntry(id);
        int targetIdx = idx + delta;
        if (idx < 0 || targetIdx < 0 || targetIdx >= items.size()) {
            return;
        }
        boolean saved = (delta < 0) ? sessionStore.moveUp(id) : sessionStore.moveDown(id);
        if (!saved) {
            return;
        }

        clearPendingReorderListener();

        final int firstBefore = listView.getFirstVisiblePosition();
        final Map<Long, Float> startYs = new HashMap<Long, Float>();
        int childCountBefore = listView.getChildCount();
        for (int i = 0; i < childCountBefore; i++) {
            int pos = firstBefore + i;
            if (pos >= 0 && pos < items.size()) {
                View child = listView.getChildAt(i);
                long stableId = adapter.stableIdFor(items.get(pos).id);
                startYs.put(stableId, child.getY());
            }
        }

        Collections.swap(items, idx, targetIdx);
        final long movedStableId = adapter.stableIdFor(items.get(targetIdx).id);
        final long displacedStableId = adapter.stableIdFor(items.get(idx).id);

        adapter.notifyDataSetChanged();

        final ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                ViewTreeObserver currentObserver = listView.getViewTreeObserver();
                if (currentObserver.isAlive()) {
                    currentObserver.removeOnPreDrawListener(this);
                }
                if (pendingReorderListener == this) {
                    pendingReorderListener = null;
                }

                int firstVisible = listView.getFirstVisiblePosition();
                int count = listView.getChildCount();
                float liftPx = dpToPx(6f);

                for (int i = 0; i < count; i++) {
                    int pos = firstVisible + i;
                    if (pos < 0 || pos >= items.size()) {
                        continue;
                    }
                    View child = listView.getChildAt(i);
                    long childStableId = adapter.stableIdFor(items.get(pos).id);
                    resetRowVisualState(child);

                    Float savedStartY = startYs.get(childStableId);
                    float startY;
                    if (savedStartY != null) {
                        startY = savedStartY;
                    } else if (childStableId == displacedStableId) {
                        startY = child.getTop()
                                + ((delta < 0) ? -child.getHeight() : child.getHeight());
                    } else if (childStableId == movedStableId) {
                        startY = child.getTop()
                                + ((delta < 0) ? child.getHeight() : -child.getHeight());
                    } else {
                        continue;
                    }

                    float deltaY = startY - child.getTop();
                    if (Math.abs(deltaY) < 0.5f) {
                        continue;
                    }

                    boolean isMoved = (childStableId == movedStableId);
                    child.setTranslationY(deltaY);
                    if (isMoved) {
                        child.setTranslationZ(liftPx);
                        child.setScaleX(1.02f);
                        child.setScaleY(1.02f);
                        Object tag = child.getTag();
                        if (tag instanceof ViewHolder) {
                            final ViewHolder holder = (ViewHolder) tag;
                            if (holder.cardView != null) {
                                holder.cardView.setElevation(liftPx);
                                ValueAnimator elevAnim = ValueAnimator.ofFloat(liftPx, 0f);
                                elevAnim.setDuration(REORDER_ANIM_DURATION_MS);
                                elevAnim.setInterpolator(REORDER_INTERPOLATOR);
                                elevAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                                    @Override
                                    public void onAnimationUpdate(ValueAnimator animation) {
                                        holder.cardView.setElevation((Float) animation.getAnimatedValue());
                                    }
                                });
                                holder.elevationAnimator = elevAnim;
                                elevAnim.start();
                            }
                        }
                    }

                    child.animate()
                            .translationY(0f)
                            .translationZ(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(REORDER_ANIM_DURATION_MS)
                            .setInterpolator(REORDER_INTERPOLATOR)
                            .start();
                }
                return true;
            }
        };
        pendingReorderListener = listener;
        listView.getViewTreeObserver().addOnPreDrawListener(listener);
    }

    private void showAddDialog() {
        if (isSaving) {
            return;
        }
        showNameDialog(R.string.sessions_add_title, R.string.sessions_add, "", new NameCallback() {
            @Override
            public void onSubmit(String name) {
                saveCurrentSession(name);
            }
        });
    }

    private void showRenameDialog(final SessionStore.SessionEntry entry) {
        if (isSaving) {
            return;
        }
        showNameDialog(R.string.sessions_rename_title, R.string.sessions_rename, entry.name, new NameCallback() {
            @Override
            public void onSubmit(String newName) {
                if (sessionStore.renameEntry(entry.id, newName)) {
                    refreshList();
                }
            }
        });
    }

    private void showDeleteDialog(final SessionStore.SessionEntry entry) {
        if (isSaving) {
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.sessions_delete_title)
                .setMessage(R.string.sessions_delete_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.sessions_delete, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        sessionStore.deleteEntry(entry.id);
                        refreshList();
                    }
                })
                .show();
    }

    private interface NameCallback {
        void onSubmit(String name);
    }

    private void showNameDialog(int titleRes, int positiveRes, String initialValue, final NameCallback callback) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_session_name, null);
        final EditText input = view.findViewById(R.id.sessionNameInput);
        String text = (initialValue != null) ? initialValue : "";
        input.setText(text);
        input.setSelection(text.length());

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setView(view)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(positiveRes, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialogInterface, int which) {
                        callback.onSubmit(input.getText().toString().trim());
                    }
                })
                .create();

        Window window = dialog.getWindow();
        if (window != null) {
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
    }

    private void saveCurrentSession(final String name) {
        final MainActivity main = MainActivity.getActiveInstance();
        if (main == null || !main.canManageSessions()) {
            Toast.makeText(this, R.string.sessions_unavailable, Toast.LENGTH_SHORT).show();
            return;
        }

        final String id = UUID.randomUUID().toString();
        final File sessionDir = sessionStore.getSessionDir(id);
        final File stateFile = sessionStore.getStateFile(id);
        final File consoleFile = sessionStore.getConsoleFile(id);
        final File graphFile = sessionStore.getGraphFile(id);

        if (!sessionDir.exists() && !sessionDir.mkdirs()) {
            Toast.makeText(this, R.string.sessions_save_failed, Toast.LENGTH_SHORT).show();
            return;
        }

        setSaving(true);
        main.saveCurrentSession(stateFile, consoleFile, graphFile, new MainActivity.SaveSessionCallback() {
            @Override
            public void onComplete(boolean success, boolean hasGraph) {
                if (isFinishing() || isDestroyed()) {
                    if (success) {
                        sessionStore.prependEntry(new SessionStore.SessionEntry(
                                id, name, System.currentTimeMillis(), hasGraph));
                    } else {
                        ZipExtractor.deleteRecursively(sessionDir);
                    }
                    return;
                }
                setSaving(false);
                if (!success) {
                    ZipExtractor.deleteRecursively(sessionDir);
                    Toast.makeText(SessionsActivity.this, R.string.sessions_save_failed, Toast.LENGTH_SHORT).show();
                    return;
                }
                sessionStore.prependEntry(new SessionStore.SessionEntry(
                        id, name, System.currentTimeMillis(), hasGraph));
                refreshList();
            }
        });
    }

    private void loadSession(SessionStore.SessionEntry entry) {
        if (isSaving) {
            return;
        }
        Intent intent = new Intent();
        intent.putExtra("sender", SENDER);
        intent.putExtra(EXTRA_SESSION_ID, entry.id);
        setResult(RESULT_OK, intent);
        finish();
    }

    /**
     * Resolves a theme color attribute as a ColorStateList so XML color-state-list
     * references such as android:textColorPrimary do not collapse to transparent (0).
     */
    private ColorStateList resolveThemeColorStateList(int attr) {
        TypedArray ta = obtainStyledAttributes(new int[] { attr });
        try {
            return ta.getColorStateList(0);
        } finally {
            ta.recycle();
        }
    }

    private final class SessionsAdapter extends BaseAdapter {
        private final ColorStateList primaryTextColors =
                resolveThemeColorStateList(android.R.attr.textColorPrimary);
        private final ColorStateList secondaryTextColors =
                resolveThemeColorStateList(android.R.attr.textColorSecondary);
        private final Map<String, Long> stableIds = new HashMap<String, Long>();
        private long nextStableId = 1L;

        long stableIdFor(String id) {
            Long existing = stableIds.get(id);
            if (existing != null) {
                return existing.longValue();
            }
            long assigned = nextStableId++;
            stableIds.put(id, assigned);
            return assigned;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public SessionStore.SessionEntry getItem(int position) {
            return items.get(position);
        }

        @Override
        public long getItemId(int position) {
            if (position < 0 || position >= items.size()) {
                return ListView.INVALID_ROW_ID;
            }
            return stableIdFor(items.get(position).id);
        }

        @Override
        public View getView(final int position, View convertView, ViewGroup parent) {
            ViewHolder holder;
            if (convertView == null) {
                convertView = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_session, parent, false);
                holder = new ViewHolder(convertView);
                convertView.setTag(holder);
            } else {
                holder = (ViewHolder) convertView.getTag();
            }
            resetRowVisualState(convertView);

            final SessionStore.SessionEntry entry = getItem(position);
            if (entry.name.isEmpty()) {
                holder.nameView.setText(R.string.sessions_untitled);
                holder.nameView.setTypeface(null, Typeface.ITALIC);
                if (secondaryTextColors != null) {
                    holder.nameView.setTextColor(secondaryTextColors);
                }
            } else {
                holder.nameView.setText(entry.name);
                holder.nameView.setTypeface(null, Typeface.BOLD);
                if (primaryTextColors != null) {
                    holder.nameView.setTextColor(primaryTextColors);
                }
            }

            String dateText = (entry.createdAt > 0L)
                    ? dateFormat.format(new Date(entry.createdAt))
                    : "";
            if (entry.hasGraph && !dateText.isEmpty()) {
                holder.dateView.setText(getString(R.string.sessions_with_graph, dateText));
            } else {
                holder.dateView.setText(dateText);
            }

            boolean canMoveUp = !isSaving && position > 0;
            boolean canMoveDown = !isSaving && position < items.size() - 1;
            boolean canAct = !isSaving;

            setButtonEnabled(holder.moveUpBtn, canMoveUp);
            setButtonEnabled(holder.moveDownBtn, canMoveDown);
            setButtonEnabled(holder.loadBtn, canAct);
            setButtonEnabled(holder.renameBtn, canAct);
            setButtonEnabled(holder.deleteBtn, canAct);

            holder.moveUpBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    moveSession(entry.id, -1);
                }
            });
            holder.moveDownBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    moveSession(entry.id, 1);
                }
            });
            holder.loadBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    loadSession(entry);
                }
            });
            holder.renameBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showRenameDialog(entry);
                }
            });
            holder.deleteBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showDeleteDialog(entry);
                }
            });

            return convertView;
        }

        private void setButtonEnabled(ImageButton button, boolean enabled) {
            button.setEnabled(enabled);
            button.setAlpha(enabled ? 1.0f : 0.3f);
        }
    }

    private static final class ViewHolder {
        final View cardView;
        final TextView nameView;
        final TextView dateView;
        final ImageButton moveUpBtn;
        final ImageButton moveDownBtn;
        final ImageButton deleteBtn;
        final ImageButton renameBtn;
        final ImageButton loadBtn;
        ValueAnimator elevationAnimator;

        ViewHolder(View root) {
            cardView = root.findViewById(R.id.sessionCard);
            nameView = root.findViewById(R.id.sessionName);
            dateView = root.findViewById(R.id.sessionDate);
            moveUpBtn = root.findViewById(R.id.btnMoveUp);
            moveDownBtn = root.findViewById(R.id.btnMoveDown);
            deleteBtn = root.findViewById(R.id.btnDelete);
            renameBtn = root.findViewById(R.id.btnRename);
            loadBtn = root.findViewById(R.id.btnLoad);
        }
    }
}
