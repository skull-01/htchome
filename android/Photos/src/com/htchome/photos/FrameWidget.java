package com.htchome.photos;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * Photos: a pile of prints that changes on a timer. Right half = next photo (the top print is
 * slid aside), left half = previous (it slides back on top), lower corners = open the photo in
 * the gallery. The app runs the slideshow itself (Widgets.Timer), decoding each photo before
 * moving the pile, so it never shows a loading card.
 */
public class FrameWidget extends AppWidgetProvider {
    static final String ACTION_NEXT = "com.htchome.photos.action.NEXT";
    static final String ACTION_PREV = "com.htchome.photos.action.PREV";
    static final String ACTION_OPEN = "com.htchome.photos.action.OPEN";
    static final String ACTION_TICK = "com.htchome.photos.action.TICK";

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        if (ACTION_TICK.equals(action)) {
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
            // Timer: only change the photo when the home screen is in view (and its settings
            // screen isn't open); otherwise just check again next interval (no decoding,
            // nothing sent to the launcher).
            boolean showing = !ConfigActivity.isInFront() && HomeVisibility.homeShowing(c);
            android.util.Log.d("HTCHomePhotos", "timer: " + (showing ? "next photo" : "home not in view, waiting"));
            if (showing) Widgets.request(c, id, 1);
            else Widgets.Timer.schedule(c, id);
        } else if (ACTION_NEXT.equals(action)) {
            // A tap that arrives while the pile is still moving waits in the app for the motion
            // to end (Widgets.request).
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID) Widgets.request(c, id, 1);
        } else if (ACTION_PREV.equals(action)) {
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID) Widgets.request(c, id, -1);
        } else if (ACTION_OPEN.equals(action)) {
            if (id != AppWidgetManager.INVALID_APPWIDGET_ID) Widgets.openCurrent(c, id);
        } else {
            super.onReceive(c, intent);
        }
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) Widgets.update(c, m, id);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle options) {
        // Resized: redraw with photos decoded at the new size.
        Widgets.update(c, m, id);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        for (int id : ids) {
            Widgets.Timer.cancel(c, id);
            Prefs.delete(c, id);
        }
    }
}
