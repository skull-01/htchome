package com.htchome.photos;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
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

    /** Shows the next photo in a Photos widget, with its normal change animation. */
    static void showNext(Context c, AppWidgetManager m, int id) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), frameLayout(Prefs.interval(c, id)));
        rv.showNext(R.id.flipper);
        m.partiallyUpdateAppWidget(id, rv);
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
                Bitmap b = Photos.thumb(c, backs.get(i).uri, 320);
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
        }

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
