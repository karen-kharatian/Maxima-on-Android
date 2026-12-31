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

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Manages saved Maxima sessions stored inside the app's private files directory.
 * Each session has a unique directory containing its saved Lisp state, a
 * console transcript snapshot, and an optional copy of maxout.html. Display
 * order is persisted in sessions.json.
 */
final class SessionStore {
    private static final String TAG = "MoA";
    private static final String SESSIONS_DIR_NAME = "sessions";
    private static final String INDEX_FILE_NAME = "sessions.json";
    private static final String STATE_FILE_NAME = "state.lisp";
    private static final String CONSOLE_FILE_NAME = "console.json";
    private static final String GRAPH_FILE_NAME = "graph.html";

    private final File sessionsDir;
    private final File indexFile;

    static final class SessionEntry {
        final String id;
        String name;
        final long createdAt;
        final boolean hasGraph;

        SessionEntry(String id, String name, long createdAt, boolean hasGraph) {
            this.id = id;
            this.name = (name != null) ? name : "";
            this.createdAt = createdAt;
            this.hasGraph = hasGraph;
        }
    }

    static final class ConsoleEvent {
        final String type;
        final String value;

        ConsoleEvent(String type, String value) {
            this.type = type;
            this.value = value;
        }
    }

    SessionStore(File filesDir) {
        this.sessionsDir = new File(filesDir, SESSIONS_DIR_NAME);
        this.indexFile = new File(sessionsDir, INDEX_FILE_NAME);
    }

    File getSessionDir(String id) {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("Invalid session id");
        }
        return new File(sessionsDir, id);
    }

    File getStateFile(String id) {
        return new File(getSessionDir(id), STATE_FILE_NAME);
    }

    File getConsoleFile(String id) {
        return new File(getSessionDir(id), CONSOLE_FILE_NAME);
    }

    File getGraphFile(String id) {
        return new File(getSessionDir(id), GRAPH_FILE_NAME);
    }

    private static boolean isSafeId(String id) {
        return id != null && !id.isEmpty()
                && id.indexOf('/') < 0
                && id.indexOf('\\') < 0
                && !id.contains("..");
    }

    synchronized List<SessionEntry> loadAll() {
        List<SessionEntry> entries = new ArrayList<SessionEntry>();
        if (!indexFile.isFile()) {
            return entries;
        }
        try {
            String raw = readUtf8File(indexFile);
            JSONArray array = new JSONArray(raw);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String id = obj.optString("id", "");
                if (!isSafeId(id)) {
                    continue;
                }
                String name = obj.optString("name", "");
                long createdAt = obj.optLong("createdAt", 0L);
                boolean hasGraph = obj.optBoolean("hasGraph", false);
                entries.add(new SessionEntry(id, name, createdAt, hasGraph));
            }
        } catch (IOException | JSONException e) {
            Log.e(TAG, "Failed to read sessions index", e);
        }
        return entries;
    }

    synchronized SessionEntry findById(String id) {
        if (!isSafeId(id)) {
            return null;
        }
        for (SessionEntry entry : loadAll()) {
            if (entry.id.equals(id)) {
                return entry;
            }
        }
        return null;
    }

    /** Inserts a new session at the top of the list and persists the index. */
    synchronized boolean prependEntry(SessionEntry entry) {
        List<SessionEntry> entries = loadAll();
        entries.add(0, entry);
        return saveAll(entries);
    }

    synchronized boolean renameEntry(String id, String newName) {
        List<SessionEntry> entries = loadAll();
        for (SessionEntry entry : entries) {
            if (entry.id.equals(id)) {
                entry.name = (newName != null) ? newName : "";
                return saveAll(entries);
            }
        }
        return false;
    }

    synchronized boolean moveUp(String id) {
        List<SessionEntry> entries = loadAll();
        int idx = indexOf(entries, id);
        if (idx <= 0) {
            return false;
        }
        Collections.swap(entries, idx, idx - 1);
        return saveAll(entries);
    }

    synchronized boolean moveDown(String id) {
        List<SessionEntry> entries = loadAll();
        int idx = indexOf(entries, id);
        if (idx < 0 || idx >= entries.size() - 1) {
            return false;
        }
        Collections.swap(entries, idx, idx + 1);
        return saveAll(entries);
    }

    synchronized boolean deleteEntry(String id) {
        List<SessionEntry> entries = loadAll();
        int idx = indexOf(entries, id);
        if (idx < 0) {
            return false;
        }
        entries.remove(idx);
        boolean saved = saveAll(entries);
        if (isSafeId(id)) {
            ZipExtractor.deleteRecursively(new File(sessionsDir, id));
        }
        return saved;
    }

    private static int indexOf(List<SessionEntry> entries, String id) {
        if (id == null) {
            return -1;
        }
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id.equals(id)) {
                return i;
            }
        }
        return -1;
    }

    private boolean saveAll(List<SessionEntry> entries) {
        if (!sessionsDir.exists() && !sessionsDir.mkdirs()) {
            Log.e(TAG, "Cannot create sessions directory: " + sessionsDir);
            return false;
        }
        JSONArray array = new JSONArray();
        try {
            for (SessionEntry entry : entries) {
                JSONObject obj = new JSONObject();
                obj.put("id", entry.id);
                obj.put("name", entry.name);
                obj.put("createdAt", entry.createdAt);
                obj.put("hasGraph", entry.hasGraph);
                array.put(obj);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Failed to serialize sessions index", e);
            return false;
        }

        File tmpFile = new File(sessionsDir, INDEX_FILE_NAME + ".tmp");
        try (OutputStream out = new FileOutputStream(tmpFile)) {
            out.write(array.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            Log.e(TAG, "Failed to write temporary sessions index", e);
            tmpFile.delete();
            return false;
        }
        if (tmpFile.renameTo(indexFile)) {
            return true;
        }
        if (indexFile.exists() && !indexFile.delete()) {
            Log.e(TAG, "Failed to replace sessions index");
            tmpFile.delete();
            return false;
        }
        if (!tmpFile.renameTo(indexFile)) {
            Log.e(TAG, "Failed to move temporary sessions index into place");
            tmpFile.delete();
            return false;
        }
        return true;
    }

    /** Atomically writes the console transcript events to a JSON file. */
    static boolean writeConsoleEvents(File file, List<ConsoleEvent> events) {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            Log.e(TAG, "Cannot create session directory: " + parent);
            return false;
        }
        JSONArray array = new JSONArray();
        try {
            for (ConsoleEvent event : events) {
                if (event == null || event.type == null || event.value == null) {
                    continue;
                }
                JSONObject obj = new JSONObject();
                obj.put("t", event.type);
                obj.put("v", event.value);
                array.put(obj);
            }
        } catch (JSONException e) {
            Log.e(TAG, "Failed to serialize console transcript", e);
            return false;
        }
        File tmpFile = new File(parent, file.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmpFile)) {
            out.write(array.toString().getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException e) {
            Log.e(TAG, "Failed to write temporary console transcript", e);
            tmpFile.delete();
            return false;
        }
        if (tmpFile.renameTo(file)) {
            return true;
        }
        if (file.exists() && !file.delete()) {
            Log.e(TAG, "Failed to replace console transcript");
            tmpFile.delete();
            return false;
        }
        if (!tmpFile.renameTo(file)) {
            Log.e(TAG, "Failed to move temporary console transcript into place");
            tmpFile.delete();
            return false;
        }
        return true;
    }

    /** Reads a saved console transcript, or returns null if absent or invalid. */
    static List<ConsoleEvent> readConsoleEvents(File file) {
        if (file == null || !file.isFile() || file.length() == 0) {
            return null;
        }
        try {
            String raw = readUtf8File(file);
            JSONArray array = new JSONArray(raw);
            List<ConsoleEvent> events = new ArrayList<ConsoleEvent>(array.length());
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String type = obj.optString("t", "");
                String value = obj.optString("v", "");
                if (!value.isEmpty() && ("input".equals(type) || "text".equals(type) || "math".equals(type))) {
                    events.add(new ConsoleEvent(type, value));
                }
            }
            return events.isEmpty() ? null : events;
        } catch (IOException | JSONException e) {
            Log.w(TAG, "Failed to read console transcript", e);
            return null;
        }
    }

    private static String readUtf8File(File file) throws IOException {
        try (InputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }
            return out.toString("UTF-8");
        }
    }

    static void copyFile(File src, File dst) throws IOException {
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Cannot create directory " + parent);
        }
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dst)) {
            byte[] buffer = new byte[64 * 1024];
            int n;
            while ((n = in.read(buffer)) != -1) {
                out.write(buffer, 0, n);
            }
            out.flush();
        }
    }
}
