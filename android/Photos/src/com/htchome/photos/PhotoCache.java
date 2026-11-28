package com.htchome.photos;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.LruCache;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Decoded photos kept in memory, plus background preloading of the photos next to the one
 * being shown, so tapping back/next (or the timer) usually finds the photo ready.
 */
final class PhotoCache {
    /** Whole-app budget; a 4x5 Photos widget photo is about 5-6 MB. */
    private static final int MAX_BYTES = 32 * 1024 * 1024;

    private static final Lru CACHE = new Lru(MAX_BYTES);
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor();

    private PhotoCache() {}

    private static final class Lru extends LruCache<String, Bitmap> {
        Lru(int maxBytes) { super(maxBytes); }

        @Override
        protected int sizeOf(String key, Bitmap b) { return b.getAllocationByteCount(); }
    }

    private static String key(Uri uri, int w, int h) { return uri + "@" + w + "x" + h; }

    /** The photo at this size: from memory if preloaded, otherwise decoded now. */
    static Bitmap get(Context c, Uri uri, int w, int h) {
        String k = key(uri, w, h);
        Bitmap b = CACHE.get(k);
        if (b != null && !b.isRecycled()) return b;
        b = Photos.cover(c, uri, w, h);
        if (b != null) CACHE.put(k, b);
        return b;
    }

    /** Decodes a photo in the background if it isn't in memory yet. */
    static void preload(Context c, Uri uri, int w, int h) {
        if (CACHE.get(key(uri, w, h)) != null) return;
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
