package com.htchome.photos;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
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
            int max = shuffle ? 2000 : limit;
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
            // Decode generously (fits inside the request box), then scale down to cover exactly.
            int req = Math.min(2 * Math.max(boxW, boxH), 2800);
            Bitmap b = c.getContentResolver().loadThumbnail(uri, new Size(req, req), null);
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
            // Photos have no transparency: RGB_565 halves the memory sent to the launcher.
            if (b.getConfig() != Bitmap.Config.RGB_565) {
                Bitmap small = b.copy(Bitmap.Config.RGB_565, false);
                if (small != null) {
                    b.recycle();
                    b = small;
                }
            }
            return b;
        } catch (Exception e) {
            return null;
        }
    }
}
