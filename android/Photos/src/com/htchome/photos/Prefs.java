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

    /** How many photos the widget's list currently holds (for wrapping back/next). */
    static int count(Context c, int id) { return sp(c).getInt("count_" + id, 0); }

    static void saveCount(Context c, int id, int count) {
        sp(c).edit().putInt("count_" + id, count).apply();
    }

    static void delete(Context c, int id) {
        sp(c).edit()
                .remove("bucket_" + id).remove("bucketName_" + id).remove("interval_" + id)
                .remove("shuffle_" + id).remove("version_" + id).remove("count_" + id)
                // keys from older versions
                .remove("pos_" + id).remove("posTime_" + id).remove("order_" + id)
                .apply();
    }
}
