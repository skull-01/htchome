package com.htchome.photos;

import android.appwidget.AppWidgetManager;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import java.util.ArrayList;
import java.util.List;

/** Supplies the photos shown by the frame and stack widgets. */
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
        private int[] box = {800, 800};
        private boolean stack;

        Factory(Context c, int id) {
            this.c = c;
            this.id = id;
        }

        @Override public void onCreate() {}

        @Override
        public void onDataSetChanged() {
            items = Photos.load(c, Prefs.bucket(c, id), Prefs.shuffle(c, id), MAX_PHOTOS);
            Prefs.saveCount(c, id, items.size());
            stack = Widgets.isStack(AppWidgetManager.getInstance(c), id);
            if (stack) {
                int[] b = Widgets.photoBox(c, id);
                int side = Math.min(b[0], b[1]);
                box = new int[]{side, side};
            } else {
                box = Widgets.photoBox(c, id);
            }
        }

        @Override public void onDestroy() { items.clear(); }

        @Override public int getCount() { return items.size(); }

        @Override
        public RemoteViews getViewAt(int position) {
            RemoteViews rv = new RemoteViews(c.getPackageName(),
                    stack ? R.layout.widget_item : R.layout.widget_item_frame);
            if (position < 0 || position >= items.size()) return rv;
            Photos.Item it = items.get(position);

            Bitmap b = PhotoCache.get(c, it.uri, box[0], box[1]);
            if (b != null) rv.setImageViewBitmap(R.id.photo, b);
            // Get the neighbours ready so back / next / the timer don't wait for decoding.
            int n = items.size();
            if (n > 1) {
                PhotoCache.preload(c, items.get((position + 1) % n).uri, box[0], box[1]);
                PhotoCache.preload(c, items.get((position - 1 + n) % n).uri, box[0], box[1]);
            }

            if (stack) {
                // Photo stack: tapping a photo opens it (template is an ACTION_VIEW activity).
                Intent fill = new Intent();
                fill.setDataAndType(it.uri, "image/*");
                fill.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                rv.setOnClickFillInIntent(R.id.item_root, fill);
            } else {
                // Photos: each tap area says what to do and which photo it was on.
                long photoId = ContentUris.parseId(it.uri);
                rv.setOnClickFillInIntent(R.id.tap_prev, tap(FrameWidget.CMD_PREV, position, photoId));
                rv.setOnClickFillInIntent(R.id.tap_next, tap(FrameWidget.CMD_NEXT, position, photoId));
                rv.setOnClickFillInIntent(R.id.open_left, tap(FrameWidget.CMD_OPEN, position, photoId));
                rv.setOnClickFillInIntent(R.id.open_right, tap(FrameWidget.CMD_OPEN, position, photoId));
            }
            return rv;
        }

        private static Intent tap(String cmd, int position, long photoId) {
            return new Intent()
                    .putExtra(FrameWidget.EXTRA_CMD, cmd)
                    .putExtra(FrameWidget.EXTRA_INDEX, position)
                    .putExtra(FrameWidget.EXTRA_PHOTO, photoId);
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
