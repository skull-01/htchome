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
     * Shows the photo at {@code index} (wrapping around), with the normal change animation.
     * The tapped card tells us its own index, so this is exact even if the slideshow was paused.
     * (One UI re-applies the merged views, so a relative showNext() would only work once.)
     */
    static void showIndex(Context c, AppWidgetManager m, int id, int index) {
        int count = Prefs.count(c, id);
        if (count < 2) return;
        int pos = ((index % count) + count) % count;
        RemoteViews rv = new RemoteViews(c.getPackageName(), frameLayout(Prefs.interval(c, id)));
        rv.setDisplayedChild(R.id.flipper, pos);
        m.partiallyUpdateAppWidget(id, rv);
    }

    /** Opens a photo in the default gallery app. */
    static void openPhoto(Context c, long photoId) {
        Uri uri = ContentUris.withAppendedId(Photos.IMAGES, photoId);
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
        // +5%: One UI reports a slightly smaller size than it draws (373 dp vs ~382 dp wide at 4
        // columns), and a photo that's a touch bigger than its view is scaled down, never up.
        int w = Math.round((wdp - 2 * (10 + 16)) * d * 1.05f);
        int h = Math.round((hdp - 2 * (12 + 16)) * d * 1.05f);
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

        PendingIntent tpl;
        if (stack) {
            // Photo stack: tapping a photo opens it in the gallery; the item fills in the photo URI.
            tpl = PendingIntent.getActivity(c, id, new Intent(Intent.ACTION_VIEW),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        } else {
            // Photos: each card's tap areas fill in what to do (back / next / open) and which
            // photo they're on; FrameWidget handles the broadcast.
            Intent tap = new Intent(c, FrameWidget.class)
                    .setAction(FrameWidget.ACTION_TAP)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            tpl = PendingIntent.getBroadcast(c, id, tap,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
        }
        rv.setPendingIntentTemplate(list, tpl);

        // Tapping the empty frame opens the settings.
        Intent cfg = new Intent(c, ConfigActivity.class)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .setData(Uri.parse("photowidget://config/" + id));
        rv.setOnClickPendingIntent(R.id.empty, PendingIntent.getActivity(c, 100000 + id, cfg,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        m.updateAppWidget(id, rv);
        m.notifyAppWidgetViewDataChanged(id, list);
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (Class<?> k : new Class<?>[]{FrameWidget.class, StackWidget.class}) {
            for (int id : m.getAppWidgetIds(new ComponentName(c, k))) update(c, m, id);
        }
    }
}
