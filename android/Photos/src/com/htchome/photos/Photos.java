package com.htchome.photos;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.Size;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** MediaStore access: photos, albums and thumbnails. */
final class Photos {
    static final Uri IMAGES = MediaStore.Images.Media.EXTERNAL_CONTENT_URI;

    static final class Item {
        final Uri uri;
        final long taken;
        final String album;

        Item(Uri uri, long taken, String album) {
            this.uri = uri;
            this.taken = taken;
            this.album = album;
        }
    }

    static final class Album {
        final String id;
        final String name;
        int count;

        Album(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private Photos() {}

    static boolean canRead(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Newest photos first (or shuffled), optionally limited to one album. */
    static List<Item> load(Context c, String bucket, boolean shuffle, int limit) {
        List<Item> out = new ArrayList<>();
        if (!canRead(c)) return out;
        String[] proj = {
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        };
        String sel = null;
        String[] args = null;
        if (bucket != null && bucket.length() > 0) {
            sel = MediaStore.Images.Media.BUCKET_ID + "=?";
            args = new String[]{bucket};
        }
        String order = MediaStore.Images.Media.DATE_ADDED + " DESC";
        try (Cursor cur = c.getContentResolver().query(IMAGES, proj, sel, args, order)) {
            if (cur == null) return out;
            int max = shuffle ? Integer.MAX_VALUE : limit;
            while (cur.moveToNext() && out.size() < max) {
                long id = cur.getLong(0);
                long taken = cur.isNull(1) ? 0 : cur.getLong(1);
                if (taken == 0) taken = cur.getLong(2) * 1000L;
                String album = cur.isNull(3) ? "" : cur.getString(3);
                out.add(new Item(ContentUris.withAppendedId(IMAGES, id), taken, album));
            }
        } catch (RuntimeException e) {
            return out;
        }
        if (shuffle) {
            Collections.shuffle(out);
            if (out.size() > limit) out = new ArrayList<>(out.subList(0, limit));
        }
        return out;
    }

    /** All albums with photo counts, ordered by most recent photo. */
    static List<Album> albums(Context c) {
        Map<String, Album> map = new LinkedHashMap<>();
        if (!canRead(c)) return new ArrayList<>();
        String[] proj = {MediaStore.Images.Media.BUCKET_ID, MediaStore.Images.Media.BUCKET_DISPLAY_NAME};
        try (Cursor cur = c.getContentResolver().query(IMAGES, proj, null, null,
                MediaStore.Images.Media.DATE_ADDED + " DESC")) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    String id = cur.getString(0);
                    if (id == null) continue;
                    Album a = map.get(id);
                    if (a == null) {
                        String name = cur.isNull(1) ? "(no name)" : cur.getString(1);
                        a = new Album(id, name);
                        map.put(id, a);
                    }
                    a.count++;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return new ArrayList<>(map.values());
    }

    static int total(Context c) {
        if (!canRead(c)) return 0;
        try (Cursor cur = c.getContentResolver().query(IMAGES, new String[]{MediaStore.Images.Media._ID},
                null, null, null)) {
            return cur == null ? 0 : cur.getCount();
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** Small, orientation-corrected bitmap that is safe to send through RemoteViews. */
    static Bitmap thumb(Context c, Uri uri, int maxPx) {
        return cover(c, uri, maxPx, maxPx);
    }

    /**
     * Orientation-corrected bitmap that exactly covers a boxW x boxH area (scaled like
     * centerCrop, then cropped), so the photo is sharp at the widget's real size.
     */
    static Bitmap cover(Context c, Uri uri, int boxW, int boxH) {
        try {
            // Decode from the original file (not MediaStore's small cached thumbnail, which got
            // enlarged and looked soft), already scaled down close to the size we need.
            ImageDecoder.Source src = ImageDecoder.createSource(c.getContentResolver(), uri);
            Bitmap b = ImageDecoder.decodeBitmap(src, new CoverSizer(boxW, boxH));
            int w = b.getWidth(), h = b.getHeight();
            float s = Math.max(boxW / (float) w, boxH / (float) h);
            if (s < 1f) {
                Bitmap scaled = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(w * s)),
                        Math.max(1, Math.round(h * s)), true);
                if (scaled != b) b.recycle();
                b = scaled;
                w = b.getWidth();
                h = b.getHeight();
            }
            int cw = Math.min(w, boxW), ch = Math.min(h, boxH);
            if (cw < w || ch < h) {
                Bitmap cropped = Bitmap.createBitmap(b, (w - cw) / 2, (h - ch) / 2, cw, ch);
                if (cropped != b) b.recycle();
                b = cropped;
            }
            // Kept in full 32-bit colour (ARGB_8888): RGB_565 would halve the memory but
            // shows banding in smooth gradients like skies.
            return b;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Tells ImageDecoder to decode at a size that still covers the box in either orientation
     * (EXIF rotation is applied by the decoder), in software memory so it can be sent to the
     * launcher. The exact cover scale and crop happen afterwards with filtering.
     */
    private static final class CoverSizer implements ImageDecoder.OnHeaderDecodedListener {
        private final int boxW, boxH;

        CoverSizer(int boxW, int boxH) {
            this.boxW = boxW;
            this.boxH = boxH;
        }

        @Override
        public void onHeaderDecoded(ImageDecoder decoder, ImageDecoder.ImageInfo info, ImageDecoder.Source source) {
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            if (w <= 0 || h <= 0) return;
            float s = Math.max(Math.max(boxW / (float) w, boxH / (float) h),
                    Math.max(boxW / (float) h, boxH / (float) w));
            if (s < 1f) decoder.setTargetSize(Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)));
        }
    }
}
