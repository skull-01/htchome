package com.htchome.photos;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

/** Supplies the photos shown by the Photo stack widget. */
public class PhotoService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        int id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        return new Factory(getApplicationContext(), id);
    }

    static final class Factory implements RemoteViewsFactory {
        /** Upper bound only as a safety net; photos are loaded one at a time as they're shown. */
        static final int MAX_PHOTOS = 10000;

        private final Context c;
        private final int id;
        private List<Photos.Item> items = new ArrayList<>();
        private int side = 800;

        Factory(Context c, int id) {
            this.c = c;
            this.id = id;
        }

        @Override public void onCreate() {}

        @Override
        public void onDataSetChanged() {
            items = Photos.load(c, Prefs.bucket(c, id), Prefs.shuffle(c, id), MAX_PHOTOS);
            int[] b = Widgets.photoBox(c, id);
            side = Math.min(b[0], b[1]);   // stack cards are square-ish
        }

        @Override public void onDestroy() { items.clear(); }

        @Override public int getCount() { return items.size(); }

        @Override
        public RemoteViews getViewAt(int position) {
            RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_item);
            if (position < 0 || position >= items.size()) return rv;
            Photos.Item it = items.get(position);

            Bitmap b = PhotoCache.get(c, it.uri, side, side);
            if (b != null) rv.setImageViewBitmap(R.id.photo, b);
            int n = items.size();
            if (n > 1) {
                PhotoCache.preload(c, items.get((position + 1) % n).uri, side, side);
                PhotoCache.preload(c, items.get((position - 1 + n) % n).uri, side, side);
            }

            // Tapping a photo opens it (the template is an ACTION_VIEW activity).
            Intent fill = new Intent();
            fill.setDataAndType(it.uri, "image/*");
            fill.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            rv.setOnClickFillInIntent(R.id.item_root, fill);
            return rv;
        }

        @Override
        public RemoteViews getLoadingView() {
            // An empty card while a photo loads, instead of a recycled (wrong) photo.
            return new RemoteViews(c.getPackageName(), R.layout.widget_item_loading);
        }

        @Override public int getViewTypeCount() { return 1; }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return false; }
    }
}
