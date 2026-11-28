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

    /** A tap on a photo card; the card fills in the extras below. */
    static final String ACTION_TAP = "com.htchome.photos.action.TAP";
    static final String EXTRA_CMD = "cmd";
    static final String EXTRA_INDEX = "index";
    static final String EXTRA_PHOTO = "photo";
    static final String CMD_PREV = "prev";
    static final String CMD_NEXT = "next";
    static final String CMD_OPEN = "open";

    @Override
    public void onReceive(Context c, Intent intent) {
        if (ACTION_TAP.equals(intent.getAction())) {
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            String cmd = intent.getStringExtra(EXTRA_CMD);
            int index = intent.getIntExtra(EXTRA_INDEX, -1);
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID || cmd == null || index < 0) return;
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            if (CMD_OPEN.equals(cmd)) {
                Widgets.openPhoto(c, intent.getLongExtra(EXTRA_PHOTO, -1));   // corners: open it
            } else if (CMD_PREV.equals(cmd)) {
                Widgets.showIndex(c, m, id, index - 1);                       // left half: back
            } else {
                Widgets.showIndex(c, m, id, index + 1);                       // right half: next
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
