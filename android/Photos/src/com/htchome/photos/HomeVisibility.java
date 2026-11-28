package com.htchome.photos;

import android.app.KeyguardManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.PowerManager;

/**
 * Whether the home screen (where the widget lives) is what the user is looking at, so the
 * slideshow timer only changes photos when someone can see it. Android doesn't tell widgets
 * whether they're visible; this checks the screen is on and unlocked and the home app is in
 * front. With usage access granted it also knows when another app is open; without it, it
 * can only check the screen. (It can't tell which home screen page is showing.)
 */
final class HomeVisibility {
    private HomeVisibility() {}

    static boolean homeShowing(Context c) {
        PowerManager pm = c.getSystemService(PowerManager.class);
        if (pm != null && !pm.isInteractive()) return false;
        KeyguardManager km = c.getSystemService(KeyguardManager.class);
        if (km != null && km.isKeyguardLocked()) return false;

        String top = foregroundPackage(c);
        String home = homePackage(c);
        if (top == null) return true;   // no usage access: can't tell, so don't block the slideshow
        return home == null || home.equals(top);
    }

    /** Package of the app most recently brought to the front, or null without usage access. */
    private static String foregroundPackage(Context c) {
        UsageStatsManager usm = c.getSystemService(UsageStatsManager.class);
        if (usm == null) return null;
        long now = System.currentTimeMillis();
        UsageEvents events;
        try {
            events = usm.queryEvents(now - 6 * 60 * 60 * 1000L, now);
        } catch (RuntimeException e) {
            return null;
        }
        if (events == null) return null;
        String top = null;
        boolean any = false;
        UsageEvents.Event e = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(e);
            any = true;
            if (e.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED) top = e.getPackageName();
        }
        // No events at all usually means usage access isn't granted.
        return any ? top : null;
    }

    private static String homePackage(Context c) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo ri = c.getPackageManager().resolveActivity(home, 0);
        return ri == null || ri.activityInfo == null ? null : ri.activityInfo.packageName;
    }
}
