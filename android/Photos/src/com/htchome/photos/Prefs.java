package com.htchome.photos;

import android.content.Context;
import android.content.SharedPreferences;

/** Per-widget settings. */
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
    static boolean configured(Context c, int id) { return sp(c).contains("interval_" + id); }

    static void save(Context c, int id, String bucket, String bucketName, int interval, boolean shuffle) {
        sp(c).edit()
                .putString("bucket_" + id, bucket)
                .putString("bucketName_" + id, bucketName)
                .putInt("interval_" + id, interval)
                .putBoolean("shuffle_" + id, shuffle)
                .putInt("version_" + id, version(c, id) + 1)
                .apply();
    }

    /** Which photo the Photos widget was last told to show, and when. */
    static int position(Context c, int id) { return sp(c).getInt("pos_" + id, 0); }
    static long positionTime(Context c, int id) { return sp(c).getLong("posTime_" + id, System.currentTimeMillis()); }

    static void savePosition(Context c, int id, int pos, long time) {
        sp(c).edit().putInt("pos_" + id, pos).putLong("posTime_" + id, time).apply();
    }

    /** MediaStore ids of the photos in the order the widget is showing them (shuffle included). */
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

    static void delete(Context c, int id) {
        sp(c).edit()
                .remove("bucket_" + id).remove("bucketName_" + id).remove("interval_" + id)
                .remove("shuffle_" + id).remove("version_" + id)
                .remove("pos_" + id).remove("posTime_" + id).remove("order_" + id)
                .apply();
    }
}
