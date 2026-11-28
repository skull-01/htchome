package com.htchome.photos;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

/**
 * Photos: a pile of prints that changes on a timer.
 * Tap right half = next photo, left half = previous; the lower corners open the photo in the gallery.
 */
public class FrameWidget extends AppWidgetProvider {
    static final String ACTION_NEXT = "com.htchome.photos.action.NEXT";

    static final String ACTION_PREV = "com.htchome.photos.action.PREV";
    static final String ACTION_OPEN = "com.htchome.photos.action.OPEN";

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (ACTION_NEXT.equals(action) || ACTION_PREV.equals(action) || ACTION_OPEN.equals(action)) {
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            if (ACTION_OPEN.equals(action)) {
                Widgets.openCurrent(c, id);       // corner: open the full photo
            } else if (ACTION_PREV.equals(action)) {
                Widgets.showPrevious(c, m, id);   // left half: back
            } else {
                Widgets.showNext(c, m, id);       // right half: forward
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
