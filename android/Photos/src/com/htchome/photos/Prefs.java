package com.htchome.photos;

import android.content.Context;
import android.content.SharedPreferences;

/** Per-widget settings and slideshow state. */
final class Prefs {
    static final int[] INTERVALS = {5, 10, 30, 60};

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("widgets", Context.MODE_PRIVATE);
    }

    /** Album (MediaStore bucket id) to show; empty = all photos. */
    static String bucket(Context c, int id) { return sp(c).getString("bucket_" + id, ""); }
    static String bucketName(Context c, int id) { return sp(c).getString("bucketName_" + id, ""); }
    static int interval(Context c, int id) { return sp(c).getInt("interval_" + id, 10); }
    static boolean shuffle(Context c, int id) { return sp(c).getBoolean("shuffle_" + id, false); }
    static int version(Context c, int id) { return sp(c).getInt("version_" + id, 0); }
    /** How the Photos widget's pile moves (a key from {@link Styles#KEYS}). */
    static String style(Context c, int id) { return sp(c).getString("style_" + id, Styles.KEYS[Styles.DEFAULT]); }

    static void saveStyle(Context c, int id, String style) {
        sp(c).edit().putString("style_" + id, style).commit();
    }

    static void save(Context c, int id, String bucket, String bucketName, int interval, boolean shuffle) {
        sp(c).edit()
                .putString("bucket_" + id, bucket)
                .putString("bucketName_" + id, bucketName)
                .putInt("interval_" + id, interval)
                .putBoolean("shuffle_" + id, shuffle)
                .putInt("version_" + id, version(c, id) + 1)
                .apply();
    }

    /** MediaStore ids of the photos, in the order the Photos widget shows them (shuffle included). */
    static long[] order(Context c, int id) {
        String s = sp(c).getString("order_" + id, "");
        if (s.length() == 0) return new long[0];
        String[] parts = s.split(",");
        long[] out = new long[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = Long.parseLong(parts[i]);
        return out;
    }

    static void saveOrder(Context c, int id, long[] ids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(ids[i]);
        }
        sp(c).edit().putString("order_" + id, sb.toString()).apply();
    }

    /** Which photo (index into order) is showing, and which of the two cards (0 = A, 1 = B) holds it. */
    static int index(Context c, int id) { return sp(c).getInt("index_" + id, 0); }
    static int slot(Context c, int id) { return sp(c).getInt("slot_" + id, 0); }

    static void saveShown(Context c, int id, int index, int slot) {
        sp(c).edit().putInt("index_" + id, index).putInt("slot_" + id, slot).commit();
    }

    static void delete(Context c, int id) {
        sp(c).edit()
                .remove("bucket_" + id).remove("bucketName_" + id).remove("interval_" + id)
                .remove("shuffle_" + id).remove("version_" + id).remove("order_" + id)
                .remove("index_" + id).remove("slot_" + id).remove("style_" + id)
                // keys from older versions
                .remove("count_" + id).remove("pos_" + id).remove("posTime_" + id)
                .apply();
    }
}
