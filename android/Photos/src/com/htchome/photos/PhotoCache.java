package com.htchome.photos;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Decoded photos kept in memory (least recently used dropped first), plus background
 * preloading of the photos next to the one being shown, so changing photo is quick.
 * (Written without subclassing LruCache/LinkedHashMap: d8 in build-tools 34 crashes on
 * generic subclasses compiled by JDK 21 javac.)
 */
final class PhotoCache {
    /** Whole-app budget; a 4x5 Photos widget photo is about 5-6 MB. */
    private static final long MAX_BYTES = 40L * 1024 * 1024;

    private static final Map<String, Bitmap> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static long bytes;
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor();

    private PhotoCache() {}

    private static String key(Uri uri, int w, int h) { return uri + "@" + w + "x" + h; }

    private static synchronized Bitmap lookup(String k) {
        Bitmap b = CACHE.get(k);
        return b != null && !b.isRecycled() ? b : null;
    }

    private static synchronized void store(String k, Bitmap b) {
        Bitmap old = CACHE.put(k, b);
        if (old != null) bytes -= old.getAllocationByteCount();
        bytes += b.getAllocationByteCount();
        Iterator<Map.Entry<String, Bitmap>> it = CACHE.entrySet().iterator();
        while (bytes > MAX_BYTES && it.hasNext()) {
            Map.Entry<String, Bitmap> e = it.next();
            if (e.getValue() == b) continue;      // never drop the one just added
            bytes -= e.getValue().getAllocationByteCount();
            it.remove();
        }
    }

    /** The photo at this size: from memory if preloaded, otherwise decoded now. */
    static Bitmap get(Context c, Uri uri, int w, int h) {
        String k = key(uri, w, h);
        Bitmap b = lookup(k);
        if (b != null) return b;
        b = Photos.cover(c, uri, w, h);
        if (b != null) store(k, b);
        return b;
    }

    /** Decodes a photo in the background if it isn't in memory yet. */
    static void preload(Context c, Uri uri, int w, int h) {
        if (lookup(key(uri, w, h)) != null) return;
        LOADER.execute(new Preload(c.getApplicationContext(), uri, w, h));
    }

    private static final class Preload implements Runnable {
        private final Context c;
        private final Uri uri;
        private final int w, h;

        Preload(Context c, Uri uri, int w, int h) {
            this.c = c;
            this.uri = uri;
            this.w = w;
            this.h = h;
        }

        @Override
        public void run() {
            get(c, uri, w, h);
        }
    }
}
