package com.htchome.photos;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

/**
 * Photos: a pile of prints that changes on a timer.
 * Tap = next photo; double-tap = open the photo being shown in the gallery.
 */
public class FrameWidget extends AppWidgetProvider {
    static final String ACTION_NEXT = "com.htchome.photos.action.NEXT";

    /** How long a first tap waits for a second one before it counts as a single tap. */
    private static final long DOUBLE_TAP_MS = 400;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static NextPhoto pending;

    /** Runs when no second tap came in time: show the next photo. */
    private static final class NextPhoto implements Runnable {
        final Context app;
        final int id;

        NextPhoto(Context app, int id) {
            this.app = app;
            this.id = id;
        }

        @Override
        public void run() {
            if (pending == this) pending = null;
            Widgets.showNext(app, AppWidgetManager.getInstance(app), id);
        }
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (ACTION_NEXT.equals(intent.getAction())) {
            int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (id == AppWidgetManager.INVALID_APPWIDGET_ID) return;
            if (pending != null && pending.id == id) {
                // Second tap in time: cancel the "next photo" and open this one instead.
                MAIN.removeCallbacks(pending);
                pending = null;
                Widgets.openCurrent(c, id);
            } else {
                // Don't hold the broadcast (goAsync) while waiting: manifest receivers get
                // broadcasts one at a time, so the second tap would be queued behind the first.
                pending = new NextPhoto(c.getApplicationContext(), id);
                MAIN.postDelayed(pending, DOUBLE_TAP_MS);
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
