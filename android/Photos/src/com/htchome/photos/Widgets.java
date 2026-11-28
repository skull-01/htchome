package com.htchome.photos;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.widget.RemoteViews;

import java.util.List;

/** Builds and pushes the widget views. */
final class Widgets {
    private Widgets() {}

    static boolean isStack(AppWidgetManager m, int id) {
        AppWidgetProviderInfo info = m.getAppWidgetInfo(id);
        return info != null && info.provider != null
                && info.provider.getClassName().endsWith(".StackWidget");
    }

    /**
     * Index of the photo the flipper is showing. The flipper keeps its own timer
     * (setDisplayedChild doesn't reset it), so it is at taps + time since drawn / interval.
     */
    private static int currentIndex(Context c, int id, int count) {
        long start = Prefs.positionTime(c, id);
        long timerFlips = Math.max(0, (System.currentTimeMillis() - start) / (Prefs.interval(c, id) * 1000L));
        return (int) ((Prefs.position(c, id) + timerFlips) % count);
    }

    /** Shows the next photo in a Photos widget, with its normal change animation. */
    static void showNext(Context c, AppWidgetManager m, int id) {
        step(c, m, id, 1);
    }

    /** Goes back to the previous photo. */
    static void showPrevious(Context c, AppWidgetManager m, int id) {
        step(c, m, id, -1);
    }

    private static void step(Context c, AppWidgetManager m, int id, int by) {
        // One UI's widget host re-applies the merged views, so a relative showNext() only works once.
        // Instead jump to an absolute position: the current photo plus or minus one.
        int count = Prefs.order(c, id).length;
        if (count < 2) return;
        int taps = ((Prefs.position(c, id) + by) % count + count) % count;
        Prefs.savePosition(c, id, taps, Prefs.positionTime(c, id));
        int pos = currentIndex(c, id, count);

        RemoteViews rv = new RemoteViews(c.getPackageName(), frameLayout(Prefs.interval(c, id)));
        rv.setDisplayedChild(R.id.flipper, pos);
        m.partiallyUpdateAppWidget(id, rv);
    }

    /** Opens the photo the Photos widget is showing in the default gallery app. */
    static void openCurrent(Context c, int id) {
        long[] order = Prefs.order(c, id);
        if (order.length == 0) return;
        Uri uri = ContentUris.withAppendedId(Photos.IMAGES, order[currentIndex(c, id, order.length)]);
        Intent view = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "image/*")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            c.startActivity(view);
        } catch (RuntimeException ignored) {
            // no gallery app, or the launch was blocked
        }
    }

    /**
     * Size in pixels of the photo area inside the card at this widget's current size
     * (widget minus the 10/12 dp outer padding and the 16 dp card border on each side),
     * so photos can be decoded to exactly fill it.
     */
    static int[] photoBox(Context c, int id) {
        Bundle o = AppWidgetManager.getInstance(c).getAppWidgetOptions(id);
        int wdp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0);
        int hdp = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0);
        if (wdp <= 0 || hdp <= 0) { wdp = 360; hdp = 600; }
        float d = c.getResources().getDisplayMetrics().density;
        int w = Math.round((wdp - 2 * (10 + 16)) * d);
        int h = Math.round((hdp - 2 * (12 + 16)) * d);
        // Keep each photo under ~8 MB (2 MP at 32-bit colour) for the transfer to the launcher.
        float cap = (float) Math.sqrt(2_000_000f / Math.max(1, (long) w * h));
        if (cap < 1f) { w = Math.round(w * cap); h = Math.round(h * cap); }
        return new int[]{Math.max(200, w), Math.max(200, h)};
    }

    private static int frameLayout(int seconds) {
        switch (seconds) {
            case 5: return R.layout.widget_frame_5;
            case 30: return R.layout.widget_frame_30;
            case 60: return R.layout.widget_frame_60;
            default: return R.layout.widget_frame_10;
        }
    }

    static void update(Context c, AppWidgetManager m, int id) {
        boolean stack = isStack(m, id);
        int layout = stack ? R.layout.widget_stack : frameLayout(Prefs.interval(c, id));
        int list = stack ? R.id.stack : R.id.flipper;

        RemoteViews rv = new RemoteViews(c.getPackageName(), layout);

        Intent svc = new Intent(c, PhotoService.class);
        svc.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        // A distinct data URI per widget + settings version, so each gets its own factory.
        svc.setData(Uri.parse("photowidget://widget/" + id + "/" + Prefs.version(c, id)));
        rv.setRemoteAdapter(list, svc);
        rv.setEmptyView(list, R.id.empty);

        if (!stack) {
            // Two random photos for the tilted cards behind the current one (HTC Home 3.x look).
            List<Photos.Item> backs = Photos.load(c, Prefs.bucket(c, id), true, 2);
            int[] views = {R.id.back1, R.id.back2};
            for (int i = 0; i < views.length && i < backs.size(); i++) {
                Bitmap b = Photos.thumb(c, backs.get(i).uri, 480);
                if (b != null) rv.setImageViewBitmap(views[i], b);
            }
        }

        if (stack) {
            // Photo stack: tapping a photo opens it in the gallery; the item fills in the photo URI.
            PendingIntent tpl = PendingIntent.getActivity(c, id, new Intent(Intent.ACTION_VIEW),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            rv.setPendingIntentTemplate(list, tpl);
        } else {
            // Photos: a tap anywhere moves on to the next photo, like HTC Home.
            Intent next = new Intent(c, FrameWidget.class)
                    .setAction(FrameWidget.ACTION_NEXT)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            rv.setOnClickPendingIntent(R.id.tap_area, PendingIntent.getBroadcast(c, id, next,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            // Left half goes back.
            Intent prev = new Intent(c, FrameWidget.class)
                    .setAction(FrameWidget.ACTION_PREV)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            rv.setOnClickPendingIntent(R.id.tap_left, PendingIntent.getBroadcast(c, 300000 + id, prev,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            // Corner button opens the photo being shown in the gallery.
            Intent open = new Intent(c, FrameWidget.class)
                    .setAction(FrameWidget.ACTION_OPEN)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            PendingIntent openPi = PendingIntent.getBroadcast(c, 200000 + id, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            rv.setOnClickPendingIntent(R.id.open_photo, openPi);
            rv.setOnClickPendingIntent(R.id.open_photo_left, openPi);   // invisible lower-left spot
        }

        // Tapping the empty frame opens the settings.
        Intent cfg = new Intent(c, ConfigActivity.class)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .setData(Uri.parse("photowidget://config/" + id));
        rv.setOnClickPendingIntent(R.id.empty, PendingIntent.getActivity(c, 100000 + id, cfg,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        m.updateAppWidget(id, rv);
        m.notifyAppWidgetViewDataChanged(id, list);
        Prefs.savePosition(c, id, 0, System.currentTimeMillis());
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (Class<?> k : new Class<?>[]{FrameWidget.class, StackWidget.class}) {
            for (int id : m.getAppWidgetIds(new ComponentName(c, k))) update(c, m, id);
        }
    }
}
