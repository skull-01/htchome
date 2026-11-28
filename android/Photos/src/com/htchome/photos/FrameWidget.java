package com.htchome.photos;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

/**
 * Photos: a pile of prints that changes on a timer.
 * Tap = next photo; double-tap = open the photo being shown in the gallery.
 */
public class FrameWidget extends AppWidgetProvider {
    static final String ACTION_NEXT = "com.htchome.photos.action.NEXT";

    /** A second tap within this time of the first makes a double-tap. */
    private static final long DOUBLE_TAP_MS = 400;
    private static int lastTapId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private static long lastTapAt;

    @Override
    public void onReceive(Context c, Intent intent) {
        if (ACTION_NEXT.equals(intent.getAction())) {
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            long now = SystemClock.uptimeMillis();
            if (lastTapId == id && now - lastTapAt < DOUBLE_TAP_MS) {
                // Double-tap: the first tap already moved on, so step back to the photo that
                // was tapped and open it in the gallery (which covers the widget anyway).
                lastTapId = AppWidgetManager.INVALID_APPWIDGET_ID;
                Widgets.showPrevious(c, m, id);
                Widgets.openCurrent(c, id);
            } else {
                // Single tap: change the photo right away, no waiting.
                lastTapId = id;
                lastTapAt = now;
                Widgets.showNext(c, m, id);
            }
            return;
        }
        super.onReceive(c, intent);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) Widgets.update(c, m, id);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, android.os.Bundle options) {
        // Resized: reload photos at the new size.
        Widgets.update(c, m, id);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        for (int id : ids) Prefs.delete(c, id);
    }
}
