package com.htchome.photos;

import android.app.AlarmManager;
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

    // ---------------------------------------------------------------- Photos widget

    private static Uri photoUri(long photoId) {
        return ContentUris.withAppendedId(Photos.IMAGES, photoId);
    }

    /**
     * Shows photo {@code index} (wrapping around). The photo is decoded first, while the current
     * one stays on screen, then put into the hidden card and flipped to with the HTC Home
     * animation, so there is never a loading screen. Also restarts the timer.
     */
    static void show(Context c, AppWidgetManager m, int id, int index) {
        long[] order = Prefs.order(c, id);
        if (order.length == 0) return;
        int pos = ((index % order.length) + order.length) % order.length;
        int[] box = photoBox(c, id);
        Bitmap next = PhotoCache.get(c, photoUri(order[pos]), box[0], box[1]);
        if (next == null) return;

        int curPos = Math.min(Prefs.index(c, id), order.length - 1);
        int curSlot = Prefs.slot(c, id);
        Bitmap cur = PhotoCache.get(c, photoUri(order[curPos]), box[0], box[1]);
        int slot = 1 - curSlot;

        // A complete update each time (not a partial one): One UI keeps merging partial updates,
        // so the bitmaps piled up until the update was refused for exceeding the widget bitmap
        // limit. Card A/B: the photo on screen stays where it is, the new one goes into the other
        // card, and switching the displayed card plays the HTC Home animation.
        RemoteViews rv = frame(c, id, order, pos);
        if (cur != null) rv.setImageViewBitmap(curSlot == 0 ? R.id.photo_a : R.id.photo_b, cur);
        rv.setImageViewBitmap(slot == 0 ? R.id.photo_a : R.id.photo_b, next);
        rv.setDisplayedChild(R.id.flipper, slot);
        try {
            m.updateAppWidget(id, rv);
        } catch (IllegalArgumentException tooBig) {
            // Over the widget bitmap limit after all: send just the new photo (no animation)
            // rather than crashing, which would leave the widget unresponsive.
            RemoteViews small = frame(c, id, order, pos);
            small.setImageViewBitmap(slot == 0 ? R.id.photo_a : R.id.photo_b, next);
            small.setDisplayedChild(R.id.flipper, slot);
            m.updateAppWidget(id, small);
        }
        Prefs.saveShown(c, id, pos, slot);

        preloadAround(c, id, order, pos, box);
        Timer.schedule(c, id);
    }

    /** The parts of a Photos widget update that don't change between photos. */
    private static RemoteViews frame(Context c, int id, long[] order, int pos) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_frame);
        rv.setOnClickPendingIntent(R.id.tap_prev, tap(c, id, FrameWidget.ACTION_PREV, 300000));
        rv.setOnClickPendingIntent(R.id.tap_next, tap(c, id, FrameWidget.ACTION_NEXT, 0));
        PendingIntent open = tap(c, id, FrameWidget.ACTION_OPEN, 200000);
        rv.setOnClickPendingIntent(R.id.open_left, open);
        rv.setOnClickPendingIntent(R.id.open_right, open);
        rv.setOnClickPendingIntent(R.id.empty, configIntent(c, id));
        rv.setViewVisibility(R.id.empty, order.length == 0 ? android.view.View.VISIBLE : android.view.View.GONE);
        if (order.length > 1) {
            // The tilted prints behind show the next two photos; they're mostly hidden, so small.
            int[] views = {R.id.back1, R.id.back2};
            for (int i = 0; i < views.length; i++) {
                Bitmap b = PhotoCache.get(c, photoUri(order[(pos + 1 + i) % order.length]), BACK_PX, BACK_PX);
                if (b != null) rv.setImageViewBitmap(views[i], b);
            }
        }
        return rv;
    }

    /** Size of the small photos on the tilted prints behind. */
    private static final int BACK_PX = 320;

    static void step(Context c, int id, int by) {
        show(c, AppWidgetManager.getInstance(c), id, Prefs.index(c, id) + by);
    }

    private static void preloadAround(Context c, int id, long[] order, int pos, int[] box) {
        if (order.length < 2) return;
        PhotoCache.preload(c, photoUri(order[(pos + 1) % order.length]), box[0], box[1]);
        PhotoCache.preload(c, photoUri(order[(pos - 1 + order.length) % order.length]), box[0], box[1]);
    }

    /** Opens the photo the Photos widget is showing in the default gallery app. */
    static void openCurrent(Context c, int id) {
        long[] order = Prefs.order(c, id);
        if (order.length == 0) return;
        int pos = Math.min(Prefs.index(c, id), order.length - 1);
        Intent view = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(photoUri(order[pos]), "image/*")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            c.startActivity(view);
        } catch (RuntimeException ignored) {
            // no gallery app, or the launch was blocked
        }
    }

    private static PendingIntent tap(Context c, int id, String action, int requestBase) {
        Intent i = new Intent(c, FrameWidget.class).setAction(action)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        return PendingIntent.getBroadcast(c, requestBase + id, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Full redraw of a Photos widget: reloads the photo list and shows the current photo. */
    private static void updateFrame(Context c, AppWidgetManager m, int id) {
        List<Photos.Item> items = Photos.load(c, Prefs.bucket(c, id), Prefs.shuffle(c, id), 10000);
        long[] ids = new long[items.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = ContentUris.parseId(items.get(i).uri);
        // Keep showing the same photo across a reload if it's still in the list.
        long[] old = Prefs.order(c, id);
        int oldIndex = Prefs.index(c, id);
        int index = 0;
        if (oldIndex < old.length) {
            for (int i = 0; i < ids.length; i++) if (ids[i] == old[oldIndex]) { index = i; break; }
        }
        Prefs.saveOrder(c, id, ids);

        RemoteViews rv = frame(c, id, ids, index);
        if (ids.length == 0) {
            m.updateAppWidget(id, rv);
            Timer.cancel(c, id);
            return;
        }

        int[] box = photoBox(c, id);
        Bitmap b = PhotoCache.get(c, photoUri(ids[index]), box[0], box[1]);
        if (b != null) rv.setImageViewBitmap(R.id.photo_a, b);
        rv.setDisplayedChild(R.id.flipper, 0);
        m.updateAppWidget(id, rv);
        Prefs.saveShown(c, id, index, 0);

        preloadAround(c, id, ids, index, box);
        Timer.schedule(c, id);
    }

    // ---------------------------------------------------------------- Photo stack widget

    private static void updateStack(Context c, AppWidgetManager m, int id) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_stack);
        Intent svc = new Intent(c, PhotoService.class);
        svc.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        // A distinct data URI per widget + settings version, so each gets its own factory.
        svc.setData(Uri.parse("photowidget://widget/" + id + "/" + Prefs.version(c, id)));
        rv.setRemoteAdapter(R.id.stack, svc);
        rv.setEmptyView(R.id.stack, R.id.empty);
        // Tapping a photo opens it in the gallery; the item fills in the photo URI.
        rv.setPendingIntentTemplate(R.id.stack, PendingIntent.getActivity(c, id, new Intent(Intent.ACTION_VIEW),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));
        rv.setOnClickPendingIntent(R.id.empty, configIntent(c, id));
        m.updateAppWidget(id, rv);
        m.notifyAppWidgetViewDataChanged(id, R.id.stack);
    }

    // ---------------------------------------------------------------- shared

    private static PendingIntent configIntent(Context c, int id) {
        Intent cfg = new Intent(c, ConfigActivity.class)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .setData(Uri.parse("photowidget://config/" + id));
        return PendingIntent.getActivity(c, 100000 + id, cfg,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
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
        // +5%: One UI reports a slightly smaller size than it draws (373 dp vs ~382 dp wide at 4
        // columns), and a photo that's a touch bigger than its view is scaled down, never up.
        int w = Math.round((wdp - 2 * (10 + 16)) * d * 1.05f);
        int h = Math.round((hdp - 2 * (12 + 16)) * d * 1.05f);
        // Two full photos (cards A and B) plus the two small back prints must fit the widget
        // bitmap limit (1.5 x screen = 14.7 MB here), so keep each photo under ~1.45 MP (5.8 MB).
        float cap = (float) Math.sqrt(1_450_000f / Math.max(1, (long) w * h));
        if (cap < 1f) { w = Math.round(w * cap); h = Math.round(h * cap); }
        return new int[]{Math.max(200, w), Math.max(200, h)};
    }

    static void update(Context c, AppWidgetManager m, int id) {
        if (isStack(m, id)) updateStack(c, m, id);
        else updateFrame(c, m, id);
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (Class<?> k : new Class<?>[]{FrameWidget.class, StackWidget.class}) {
            for (int id : m.getAppWidgetIds(new ComponentName(c, k))) update(c, m, id);
        }
    }

    // ---------------------------------------------------------------- timer

    /** The Photos widget's slideshow timer: a non-waking exact alarm per widget. */
    static final class Timer {
        private Timer() {}

        private static PendingIntent intent(Context c, int id) {
            Intent i = new Intent(c, FrameWidget.class).setAction(FrameWidget.ACTION_TICK)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            return PendingIntent.getBroadcast(c, 400000 + id, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }

        static void schedule(Context c, int id) {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            long at = System.currentTimeMillis() + Prefs.interval(c, id) * 1000L;
            // RTC (not RTC_WAKEUP): never wakes the phone; while it sleeps the photo just waits.
            if (am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, at, intent(c, id));
            else am.set(AlarmManager.RTC, at, intent(c, id));
        }

        static void cancel(Context c, int id) {
            c.getSystemService(AlarmManager.class).cancel(intent(c, id));
        }
    }
}
