package com.htchome.photos;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

/**
 * Photos: a pile of prints that changes on a timer.
 * Tap = next photo; the corner button opens the photo being shown in the gallery.
 */
public class FrameWidget extends AppWidgetProvider {
    static final String ACTION_NEXT = "com.htchome.photos.action.NEXT";

    static final String ACTION_OPEN = "com.htchome.photos.action.OPEN";

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (ACTION_NEXT.equals(action) || ACTION_OPEN.equals(action)) {
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
            if (ACTION_OPEN.equals(action)) {
                Widgets.openCurrent(c, id);   // corner button: open the full photo
            } else {
                Widgets.showNext(c, AppWidgetManager.getInstance(c), id);   // tap: next photo, instantly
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
