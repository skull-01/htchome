package com.htchome.photos;

import android.app.AlarmManager;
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
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.util.SparseIntArray;
import android.util.SparseLongArray;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayDeque;
import java.util.List;

/** Builds and pushes the widget views. */
final class Widgets {
    private Widgets() {}

    static boolean isStack(AppWidgetManager m, int id) {
        AppWidgetProviderInfo info = m.getAppWidgetInfo(id);
        return info != null && info.provider != null
                && info.provider.getClassName().endsWith(".StackWidget");
    }

    // ---------------------------------------------------------------- Photos widget
    //
    // The Photos widget is a pile of prints: the photo on top, the next one tilted under it
    // (pos1) and the one after that tilted the other way (pos2). Changing photo moves the pile
    // like real prints: going forward, the top print is slid aside (the chosen style's own
    // motion) while the next one straightens up from pos1 and the pile below moves up one; going
    // back, the previous print slides back on top while the old top print sinks into pos1 and
    // the pos1 print drops to pos2.
    //
    // A widget can only animate by switching a ViewFlipper's card, with in/out animations fixed
    // in the layout, and it draws its layers in a fixed order. So each moving part is its own
    // flipper, bottom to top: "pile" (pos1), "under" (pos0) and one "top" flipper per style
    // (pos0, only the chosen one shown). Every flipper has two cards, A and B, and they all
    // switch card together on every move. A card that shouldn't be seen in this move has its
    // print set INVISIBLE: it still plays its animation (and stays laid out, so its next
    // animation draws at the right size), just unseen. Only one layer shows the top photo
    // between moves, so its shadow is never doubled:
    //   after a forward move: "under" (the photo that straightened up), "pile" (pos1), back2;
    //   after a back move: "top" (the photo that slid back), with the old top print and the old
    //     pos1 print held tilted at pos1/pos2 by their out-animations (fillAfter);
    //   after a plain redraw: the "still" card and the static back1/back2 prints.
    // Each move starts from exactly what the previous state shows, so nothing jumps.

    private static Uri photoUri(long photoId) {
        return ContentUris.withAppendedId(Photos.IMAGES, photoId);
    }

    /** How many unreadable photos in a row to skip before giving up on this step. */
    private static final int MAX_SKIP = 25;

    private static final int[] UNDER = {R.id.under_a, R.id.under_b};
    private static final int[] UNDER_IMG = {R.id.under_a_img, R.id.under_b_img};
    private static final int[] PILE = {R.id.pile_a, R.id.pile_b};
    private static final int[] PILE_IMG = {R.id.pile_a_img, R.id.pile_b_img};

    /**
     * Moves {@code by} photos (+1 = next, -1 = back), wrapping around at either end so the
     * slideshow loops forever. The photo is decoded first, while the current one stays on
     * screen, then the pile moves to it, so there is never a loading screen. Photos that can't
     * be decoded are skipped. Always restarts the timer.
     */
    static void show(Context c, AppWidgetManager m, int id, int index, int dir) {
        long[] order = Prefs.order(c, id);
        if (order.length == 0) return;
        try {
            int[] box = photoBox(c, id);
            int step = dir < 0 ? -1 : 1;
            int pos = wrap(index, order.length);
            Bitmap next = PhotoCache.get(c, photoUri(order[pos]), box[0], box[1]);
            // A file that won't decode (deleted, damaged, unsupported) must not stop the
            // slideshow or leave taps stuck on it: carry on to the next readable one.
            for (int tries = 1; next == null && tries < Math.min(MAX_SKIP, order.length); tries++) {
                android.util.Log.w(TAG, "skipping unreadable photo " + order[pos]);
                pos = wrap(pos + step, order.length);
                next = PhotoCache.get(c, photoUri(order[pos]), box[0], box[1]);
            }
            if (next == null) return;

            int curPos = Math.min(Prefs.index(c, id), order.length - 1);
            int from = Prefs.slot(c, id);
            int to = 1 - from;
            int style = Styles.index(Prefs.style(c, id));
            Bitmap cur = PhotoCache.get(c, photoUri(order[curPos]), box[0], box[1]);

            // A complete update each time (not a partial one): One UI keeps merging partial
            // updates, so the bitmaps piled up until the update was refused for exceeding the
            // widget bitmap limit. Each move sends two full photos and two small prints.
            RemoteViews rv = frame(c, id, order.length);
            if (cur == null) {
                // The photo on screen can no longer be read: just show the new one.
                still(rv, style, from, next, pile(c, order, pos + 1, box), pile(c, order, pos + 2, box));
                to = from;
            } else if (step > 0) {
                forward(rv, style, from, to, cur, next, pile(c, order, pos + 1, box), pile(c, order, pos + 2, box));
            } else {
                back(rv, style, from, to, next, cur, pile(c, order, curPos + 1, box), pile(c, order, curPos + 2, box));
            }
            try {
                m.updateAppWidget(id, rv);
            } catch (IllegalArgumentException tooBig) {
                // Over the widget bitmap limit after all: send the new photo and the pile without
                // motion (one full photo) rather than crashing, which would leave the widget
                // unresponsive.
                android.util.Log.w(TAG, "move refused, showing the photo without motion: " + tooBig.getMessage()
                        + " (" + desc(cur) + ", " + desc(next) + ")");
                RemoteViews small = frame(c, id, order.length);
                still(small, style, from, next, pile(c, order, pos + 1, box), pile(c, order, pos + 2, box));
                m.updateAppWidget(id, small);
                to = from;
            }
            Prefs.saveShown(c, id, pos, to);
            if (to != from) {
                int ms = (step > 0 ? Styles.FORWARD_MS[style] : Styles.BACK_MS[style]) + 60;
                FREE_AT.put(id, SystemClock.uptimeMillis() + ms);
                // Once the pile is still, swap the moving layers for the plain resting ones, so
                // the launcher's stored copy of the widget is a still pile (see Rest).
                int move = MOVES.get(id, 0) + 1;
                MOVES.put(id, move);
                MAIN.postDelayed(new Rest(c.getApplicationContext(), id, move), ms + REST_MARGIN_MS);
            }
            preloadAround(c, id, order, pos, box);
        } finally {
            Timer.schedule(c, id);
        }
    }

    /**
     * Forward: the top photo ({@code top}) is slid aside by the style's top flipper while the
     * next photo straightens up from pos1 in "under" and the pile moves up one.
     */
    private static void forward(RemoteViews rv, int style, int from, int to,
                                Bitmap top, Bitmap next, Bitmap pos1, Bitmap pos2) {
        int[] t = Styles.CARD[style], ti = Styles.IMG[style];
        showTop(rv, style, to, false);
        card(rv, t[from], ti[from], top);            // slides away
        card(rv, t[to], ti[to], null);
        rv.setDisplayedChild(R.id.under, to);
        card(rv, UNDER[from], UNDER_IMG[from], null);
        card(rv, UNDER[to], UNDER_IMG[to], next);    // pos1 -> pos0
        rv.setDisplayedChild(R.id.pile, to);
        card(rv, PILE[from], PILE_IMG[from], null);
        card(rv, PILE[to], PILE_IMG[to], pos1);      // pos2 -> pos1
        card(rv, R.id.still_card, R.id.still, null);
        card(rv, R.id.back1_card, R.id.back1, null);
        if (pos2 != null) rv.setImageViewBitmap(R.id.back2, pos2);   // hidden under the rising print at first
    }

    /**
     * Back: the previous photo ({@code prev}) slides back on top while the photo that was on
     * top ({@code top}) sinks into pos1 and the old pos1 print ({@code oldPos1}) drops to pos2.
     */
    private static void back(RemoteViews rv, int style, int from, int to,
                             Bitmap prev, Bitmap top, Bitmap oldPos1, Bitmap oldPos2) {
        int[] t = Styles.CARD[style], ti = Styles.IMG[style];
        showTop(rv, style, to, false);
        card(rv, t[from], ti[from], null);
        card(rv, t[to], ti[to], prev);               // slides back on top
        rv.setDisplayedChild(R.id.under, to);
        card(rv, UNDER[from], UNDER_IMG[from], top); // pos0 -> pos1, held there
        card(rv, UNDER[to], UNDER_IMG[to], null);
        rv.setDisplayedChild(R.id.pile, to);
        card(rv, PILE[from], PILE_IMG[from], oldPos1);   // pos1 -> pos2, held there
        card(rv, PILE[to], PILE_IMG[to], null);
        card(rv, R.id.still_card, R.id.still, null);
        card(rv, R.id.back1_card, R.id.back1, null);
        // pos2 keeps the print that was there; the dropping print covers it at the end.
        if (oldPos2 != null) rv.setImageViewBitmap(R.id.back2, oldPos2);
    }

    /**
     * A redraw with no motion (new widget, resize, settings, hourly refresh): the photo on the
     * "still" card and the static back prints; every flipper card hidden. The flippers keep
     * their card, so re-sending them starts only unseen animations.
     */
    private static void still(RemoteViews rv, int style, int slot, Bitmap top, Bitmap pos1, Bitmap pos2) {
        int[] t = Styles.CARD[style], ti = Styles.IMG[style];
        showTop(rv, style, slot, true);
        rv.setDisplayedChild(R.id.under, slot);
        rv.setDisplayedChild(R.id.pile, slot);
        for (int s = 0; s < 2; s++) {
            card(rv, t[s], ti[s], null);
            card(rv, UNDER[s], UNDER_IMG[s], null);
            card(rv, PILE[s], PILE_IMG[s], null);
        }
        card(rv, R.id.still_card, R.id.still, top);
        card(rv, R.id.back1_card, R.id.back1, pos1);
        if (pos2 != null) rv.setImageViewBitmap(R.id.back2, pos2);
    }

    /** Shows only the chosen style's top flipper, on card {@code slot}. */
    private static void showTop(RemoteViews rv, int style, int slot, boolean clearOthers) {
        for (int s = 0; s < Styles.KEYS.length; s++) {
            if (s == style) {
                rv.setViewVisibility(Styles.FLIPPER[s], View.VISIBLE);
                rv.setDisplayedChild(Styles.FLIPPER[s], slot);
            } else {
                rv.setViewVisibility(Styles.FLIPPER[s], View.GONE);
                if (clearOthers) {
                    // after a style change: let the launcher drop the old style's photos
                    rv.setImageViewBitmap(Styles.IMG[s][0], null);
                    rv.setImageViewBitmap(Styles.IMG[s][1], null);
                }
            }
        }
    }

    /**
     * Shows a photo on one card, or hides the card and drops its photo when {@code b} is null.
     * A hidden card still plays its flipper animation, unseen.
     */
    private static void card(RemoteViews rv, int print, int img, Bitmap b) {
        rv.setViewVisibility(print, b != null ? View.VISIBLE : View.INVISIBLE);
        rv.setImageViewBitmap(img, b);
    }

    /**
     * The small photo for a tilted print in the pile ({@code i} wraps around), cut to the same
     * shape as the full photo ({@code box}), so it shows the same part of the picture.
     */
    private static Bitmap pile(Context c, long[] order, int i, int[] box) {
        if (order.length == 0) return null;
        int h = Math.max(1, Math.round(BACK_PX * box[1] / (float) Math.max(1, box[0])));
        return PhotoCache.get(c, photoUri(order[wrap(i, order.length)]), BACK_PX, h);
    }

    private static String desc(Bitmap b) {
        return b == null ? "null" : b.getWidth() + "x" + b.getHeight() + "/" + b.getAllocationByteCount() + "/" + b.getConfig();
    }

    private static int wrap(int i, int n) {
        return ((i % n) + n) % n;
    }

    static final String TAG = "HTCHomePhotos";

    /** The parts of a Photos widget update that don't change between photos. */
    private static RemoteViews frame(Context c, int id, int count) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_frame);
        rv.setOnClickPendingIntent(R.id.tap_prev, tap(c, id, FrameWidget.ACTION_PREV, 300000));
        rv.setOnClickPendingIntent(R.id.tap_next, tap(c, id, FrameWidget.ACTION_NEXT, 0));
        PendingIntent open = tap(c, id, FrameWidget.ACTION_OPEN, 200000);
        rv.setOnClickPendingIntent(R.id.open_left, open);
        rv.setOnClickPendingIntent(R.id.open_right, open);
        rv.setOnClickPendingIntent(R.id.empty, configIntent(c, id));
        rv.setViewVisibility(R.id.empty, count == 0 ? View.VISIBLE : View.GONE);
        return rv;
    }

    /** Width of the small photos on the tilted prints behind. */
    private static final int BACK_PX = 320;

    /**
     * How long after a motion's planned end the still redraw is sent: the launcher starts the
     * motion a little after the update is sent, and the redraw must not cut its last frames.
     */
    private static final int REST_MARGIN_MS = 120;

    static void step(Context c, int id, int by) {
        show(c, AppWidgetManager.getInstance(c), id, Prefs.index(c, id) + by, by);
    }

    private static void preloadAround(Context c, int id, long[] order, int pos, int[] box) {
        if (order.length < 2) return;
        PhotoCache.preload(c, photoUri(order[(pos + 1) % order.length]), box[0], box[1]);
        PhotoCache.preload(c, photoUri(order[(pos - 1 + order.length) % order.length]), box[0], box[1]);
        // the small print that joins the pile on the next move forward
        int h = Math.max(1, Math.round(BACK_PX * box[1] / (float) Math.max(1, box[0])));
        PhotoCache.preload(c, photoUri(order[(pos + 3) % order.length]), BACK_PX, h);
    }

    /** Opens the photo the Photos widget is showing in the default gallery app. */
    static void openCurrent(Context c, int id) {
        long[] order = Prefs.order(c, id);
        if (order.length == 0) return;
        int pos = Math.min(Prefs.index(c, id), order.length - 1);
        Intent view = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(photoUri(order[pos]), "image/*")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            c.startActivity(view);
        } catch (RuntimeException ignored) {
            // no gallery app, or the launch was blocked
        }
    }

    private static PendingIntent tap(Context c, int id, String action, int requestBase) {
        Intent i = new Intent(c, FrameWidget.class).setAction(action)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        return PendingIntent.getBroadcast(c, requestBase + id, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * Redraws the photo already showing as a still pile, without reloading or reshuffling the
     * list (after a move, or a new animation style). Nothing to do for a widget that has no
     * photos yet (still being set up).
     */
    static void redraw(Context c, int id) {
        long[] order = Prefs.order(c, id);
        if (order.length == 0) return;
        long wait = FREE_AT.get(id, 0) - SystemClock.uptimeMillis();
        if (wait > 0) {
            // never cut a motion short: redraw once the pile is still
            MAIN.postDelayed(new Rest(c.getApplicationContext(), id, MOVES.get(id, 0)), wait);
            return;
        }
        int index = Math.min(Prefs.index(c, id), order.length - 1);
        int[] box = photoBox(c, id);
        Bitmap b = PhotoCache.get(c, photoUri(order[index]), box[0], box[1]);
        if (b == null) {
            // the photo can't be read any more: reload, which skips to a readable one
            update(c, AppWidgetManager.getInstance(c), id);
            return;
        }
        RemoteViews rv = frame(c, id, order.length);
        still(rv, Styles.index(Prefs.style(c, id)), Prefs.slot(c, id), b,
                pile(c, order, index + 1, box), pile(c, order, index + 2, box));
        AppWidgetManager.getInstance(c).updateAppWidget(id, rv);
    }

    /**
     * Sent when a move's motion has ended (unless another move has started or is waiting): the
     * same picture, drawn by the still layers. Between moves the pile then never depends on the
     * moving cards' held end poses, which the launcher loses when it rebuilds the widget
     * (restart, re-attach), and re-applying the stored update replays no motion.
     */
    private static final class Rest implements Runnable {
        private final Context c;
        private final int id, move;

        Rest(Context c, int id, int move) {
            this.c = c;
            this.id = id;
            this.move = move;
        }

        @Override
        public void run() {
            if (MOVES.get(id, 0) != move) return;   // a later move has its own Rest
            ArrayDeque<Pending> q = QUEUE.get(id);
            if (q != null && !q.isEmpty()) {
                // a tap is about to move the pile; look again in case that move fails
                MAIN.postDelayed(this, 50);
                return;
            }
            try {
                redraw(c, id);
            } catch (RuntimeException e) {
                android.util.Log.w(TAG, "rest redraw failed", e);
            }
        }
    }

    /** Full redraw of a Photos widget: reloads the photo list and shows the current photo. */
    private static void updateFrame(Context c, AppWidgetManager m, int id) {
        long wait = FREE_AT.get(id, 0) - SystemClock.uptimeMillis();
        if (wait > 0) {
            // Hourly refresh, resize or new album while the pile is moving: do it right after.
            MAIN.postDelayed(new Reload(c.getApplicationContext(), id), wait);
            return;
        }
        List<Photos.Item> items = Photos.load(c, Prefs.bucket(c, id), Prefs.shuffle(c, id), 10000);
        android.util.Log.d(TAG, "widget " + id + ": " + items.size() + " photos from "
                + (Prefs.bucketName(c, id).isEmpty() ? "all photos" : Prefs.bucketName(c, id)));
        long[] ids = new long[items.size()];
        for (int i = 0; i < ids.length; i++) ids[i] = ContentUris.parseId(items.get(i).uri);
        // Keep showing the same photo across a reload if it's still in the list.
        long[] old = Prefs.order(c, id);
        int oldIndex = Prefs.index(c, id);
        int index = 0;
        if (oldIndex < old.length) {
            for (int i = 0; i < ids.length; i++) if (ids[i] == old[oldIndex]) { index = i; break; }
        }
        Prefs.saveOrder(c, id, ids);

        RemoteViews rv = frame(c, id, ids.length);
        if (ids.length == 0) {
            m.updateAppWidget(id, rv);
            Timer.cancel(c, id);
            return;
        }

        int[] box = photoBox(c, id);
        Bitmap b = PhotoCache.get(c, photoUri(ids[index]), box[0], box[1]);
        for (int tries = 1; b == null && tries < Math.min(MAX_SKIP, ids.length); tries++) {
            index = wrap(index + 1, ids.length);
            b = PhotoCache.get(c, photoUri(ids[index]), box[0], box[1]);
        }
        // The flippers stay on their current card (switching would start a motion).
        int slot = Prefs.slot(c, id);
        still(rv, Styles.index(Prefs.style(c, id)), slot, b, pile(c, ids, index + 1, box), pile(c, ids, index + 2, box));
        m.updateAppWidget(id, rv);
        Prefs.saveShown(c, id, index, slot);

        preloadAround(c, id, ids, index, box);
        Timer.schedule(c, id);
    }

    // ---------------------------------------------------------------- taps during a motion

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Per widget: uptime (ms) when the pile's current motion ends. */
    private static final SparseLongArray FREE_AT = new SparseLongArray();
    /** Per widget: how many moves have been sent, so a late Rest can tell it is stale. */
    private static final SparseIntArray MOVES = new SparseIntArray();
    /** Per widget: moves waiting for the current motion to end, oldest first. */
    private static final SparseArray<ArrayDeque<Pending>> QUEUE = new SparseArray<>();
    /** Taps beyond this many waiting moves are dropped. */
    private static final int MAX_WAITING = 3;

    /**
     * Moves one photo (+1 = next, -1 = back) now or, while the pile is still moving, right
     * after the current motion, so quick taps play one after another instead of cutting each
     * other off. A waiting move is kept here, in the app, and the broadcast returns at once:
     * holding the broadcast open (goAsync) would stall the system's queue of background
     * broadcasts, and every later tap with it, until the move had run.
     */
    static void request(Context c, int id, int by) {
        ArrayDeque<Pending> q = QUEUE.get(id);
        if (q == null) {
            q = new ArrayDeque<>();
            QUEUE.put(id, q);
        }
        if (q.size() >= MAX_WAITING) return;
        q.addLast(new Pending(c.getApplicationContext(), id, by));
        if (q.size() == 1) pump(id);
    }

    /** Runs the oldest waiting move, now or when the current motion has ended. */
    private static void pump(int id) {
        ArrayDeque<Pending> q = QUEUE.get(id);
        if (q == null || q.isEmpty()) return;
        long wait = FREE_AT.get(id, 0) - SystemClock.uptimeMillis();
        if (wait > 0) MAIN.postDelayed(q.peekFirst(), wait);
        else q.peekFirst().run();
    }

    private static final class Pending implements Runnable {
        private final Context c;
        private final int id, by;

        Pending(Context c, int id, int by) {
            this.c = c;
            this.id = id;
            this.by = by;
        }

        @Override
        public void run() {
            try {
                step(c, id, by);
            } catch (RuntimeException e) {
                android.util.Log.w(TAG, "move failed", e);
            } finally {
                ArrayDeque<Pending> q = QUEUE.get(id);
                if (q != null) q.remove(this);
            }
            pump(id);
        }
    }

    /** A redraw that came in while the pile was moving (see updateFrame). */
    private static final class Reload implements Runnable {
        private final Context c;
        private final int id;

        Reload(Context c, int id) {
            this.c = c;
            this.id = id;
        }

        @Override
        public void run() {
            try {
                update(c, AppWidgetManager.getInstance(c), id);
            } catch (RuntimeException e) {
                android.util.Log.w(TAG, "redraw failed", e);
            }
        }
    }

    // ---------------------------------------------------------------- Photo stack widget

    private static void updateStack(Context c, AppWidgetManager m, int id) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), R.layout.widget_stack);
        Intent svc = new Intent(c, PhotoService.class);
        svc.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        // A distinct data URI per widget + settings version, so each gets its own factory.
        svc.setData(Uri.parse("photowidget://widget/" + id + "/" + Prefs.version(c, id)));
        rv.setRemoteAdapter(R.id.stack, svc);
        rv.setEmptyView(R.id.stack, R.id.empty);
        // Tapping a photo opens it in the gallery; the item fills in the photo URI.
        rv.setPendingIntentTemplate(R.id.stack, PendingIntent.getActivity(c, id, new Intent(Intent.ACTION_VIEW),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE));
        rv.setOnClickPendingIntent(R.id.empty, configIntent(c, id));
        m.updateAppWidget(id, rv);
        m.notifyAppWidgetViewDataChanged(id, R.id.stack);
    }

    // ---------------------------------------------------------------- shared

    private static PendingIntent configIntent(Context c, int id) {
        Intent cfg = new Intent(c, ConfigActivity.class)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .setData(Uri.parse("photowidget://config/" + id));
        return PendingIntent.getActivity(c, 100000 + id, cfg,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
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
        // Two full photos (the one leaving and the one arriving) plus the two small prints must
        // fit the widget bitmap limit (1.5 x screen = 14.7 MB here), so keep each photo under
        // ~1.45 MP (5.8 MB).
        float cap = (float) Math.sqrt(1_450_000f / Math.max(1, (long) w * h));
        if (cap < 1f) { w = Math.round(w * cap); h = Math.round(h * cap); }
        return new int[]{Math.max(200, w), Math.max(200, h)};
    }

    static void update(Context c, AppWidgetManager m, int id) {
        if (isStack(m, id)) updateStack(c, m, id);
        else updateFrame(c, m, id);
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (Class<?> k : new Class<?>[]{FrameWidget.class, StackWidget.class}) {
            for (int id : m.getAppWidgetIds(new ComponentName(c, k))) update(c, m, id);
        }
    }

    // ---------------------------------------------------------------- timer

    /** The Photos widget's slideshow timer: a non-waking exact alarm per widget. */
    static final class Timer {
        private Timer() {}

        private static PendingIntent intent(Context c, int id) {
            Intent i = new Intent(c, FrameWidget.class).setAction(FrameWidget.ACTION_TICK)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
            return PendingIntent.getBroadcast(c, 400000 + id, i,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        }

        static void schedule(Context c, int id) {
            AlarmManager am = c.getSystemService(AlarmManager.class);
            long at = System.currentTimeMillis() + Prefs.interval(c, id) * 1000L;
            // RTC (not RTC_WAKEUP): never wakes the phone; while it sleeps the photo just waits.
            if (am.canScheduleExactAlarms()) am.setExact(AlarmManager.RTC, at, intent(c, id));
            else am.set(AlarmManager.RTC, at, intent(c, id));
        }

        static void cancel(Context c, int id) {
            c.getSystemService(AlarmManager.class).cancel(intent(c, id));
        }
    }
}
