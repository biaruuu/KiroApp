package com.biaruuu.kiro.data;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;

import org.json.JSONObject;

/**
 * Keeps raw API answers on disk so the app opens instantly, scrolls without waiting and still
 * shows what it last knew when the network drops. A fresh copy (within its TTL) is used without
 * any request; an older one is only a fallback when the network fails.
 */
public final class ApiDiskCache {

    private static final long MAX_BYTES = 24L * 1024 * 1024;
    private static volatile File dir;

    private ApiDiskCache() {
    }

    public static void init(@NonNull Context context) {
        File d = new File(context.getCacheDir(), "api");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        dir = d;
        new Thread(() -> trim(d), "kiro-cache-trim").start();
    }

    @NonNull
    public static String key(@NonNull String payload) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(payload.getBytes(StandardCharsets.UTF_8));
            final String hex = "0123456789abcdef";
            StringBuilder sb = new StringBuilder(h.length * 2);
            for (byte b : h) {
                sb.append(hex.charAt((b & 255) >>> 4)).append(hex.charAt(b & 15));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(payload.hashCode());
        }
    }

    private static final ConcurrentHashMap<String, FutureTask<JSONObject>> pending = new ConcurrentHashMap<>();

    /** Worker threads only. Share identical public metadata requests across posters, trailers
     * and episodes. Callers treat the result as read-only. The key excludes credentials. */
    static JSONObject metadata(String identity, long ttl, Callable<JSONObject> fetch) throws Exception {
        String id = key("metadata:" + identity);
        FutureTask<JSONObject> task = new FutureTask<>(() -> {
            String cached = get(id, ttl);
            if (cached != null) {
                try { return new JSONObject(cached); }
                catch (org.json.JSONException ignored) { /* fetch a fresh copy */ }
            }
            JSONObject result = fetch.call();
            org.json.JSONArray found = result.optJSONArray("results");
            boolean emptySearch = found != null && found.length() == 0;
            if (result.length() > 0 && !emptySearch && !result.has("errors") && !result.has("error")) {
                put(id, result.toString());
            }
            return result;
        });
        FutureTask<JSONObject> existing = pending.putIfAbsent(id, task);
        if (existing != null) return existing.get();
        try {
            task.run();
            return task.get();
        } finally {
            pending.remove(id, task);
        }
    }

    /** The cached answer if it is younger than [maxAgeMs], else null. */
    @Nullable
    public static String get(@NonNull String key, long maxAgeMs) {
        File d = dir;
        if (d == null) {
            return null;
        }
        File f = new File(d, key);
        if (!f.isFile() || System.currentTimeMillis() - f.lastModified() > maxAgeMs) {
            return null;
        }
        try {
            return new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null;
        }
    }

    public static void put(@NonNull String key, @NonNull String text) {
        File d = dir;
        if (d == null) {
            return;
        }
        try (FileOutputStream out = new FileOutputStream(new File(d, key))) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {
            // Best effort.
        }
    }

    /** Deletes the oldest files once the folder grows past the limit. */
    private static void trim(File d) {
        File[] files = d.listFiles();
        if (files == null) {
            return;
        }
        long total = 0;
        for (File f : files) {
            total += f.length();
        }
        if (total <= MAX_BYTES) {
            return;
        }
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : files) {
            if (total <= MAX_BYTES * 3 / 4) {
                break;
            }
            total -= f.length();
            //noinspection ResultOfMethodCallIgnored
            f.delete();
        }
    }
}
