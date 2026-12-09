package dev.mmrock9.azahar3dtoggle;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;

/**
 * Tells whether Azahar's game screen is still open, from Android's app-usage events. Needs the
 * "Usage access" switch for this app (Android doesn't let apps see each other otherwise).
 */
final class AzaharWatch {

    private AzaharWatch() {}

    /** Hidden in the SDK, but reported to apps with usage access. */
    private static final int ACTIVITY_DESTROYED = 24;

    static boolean hasAccess(Context ctx) {
        try {
            AppOpsManager ops = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            int mode = Build.VERSION.SDK_INT >= 29
                    ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName())
                    : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    /** Android's Usage access screen, on this app's switch where the phone supports that. */
    static Intent settingsIntent(Context ctx) {
        Intent direct = new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + ctx.getPackageName()));
        if (direct.resolveActivity(ctx.getPackageManager()) != null) return direct;
        return new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS);
    }

    /**
     * Is Azahar's game screen still open? null when it can't tell (no usage access, or nothing
     * recorded since the game started).
     */
    static Boolean gameOpen(Context ctx, String pkg, long since) {
        if (pkg == null || !hasAccess(ctx)) return null;
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            long now = System.currentTimeMillis();
            UsageEvents events = usm.queryEvents(Math.max(0, since - 2000), now + 1000);
            UsageEvents.Event e = new UsageEvents.Event();
            int last = -1;
            long lastTime = 0;
            while (events.hasNextEvent()) {
                events.getNextEvent(e);
                if (!pkg.equals(e.getPackageName())) continue;
                String cls = e.getClassName();
                if (cls == null || !cls.endsWith("EmulationActivity")) continue;
                int type = e.getEventType();
                if (type != UsageEvents.Event.ACTIVITY_RESUMED && type != UsageEvents.Event.ACTIVITY_PAUSED
                        && type != UsageEvents.Event.ACTIVITY_STOPPED && type != ACTIVITY_DESTROYED) {
                    continue;
                }
                if (e.getTimeStamp() >= lastTime) {
                    lastTime = e.getTimeStamp();
                    last = type;
                }
            }
            if (last == -1) return null;
            return last == UsageEvents.Event.ACTIVITY_RESUMED || last == UsageEvents.Event.ACTIVITY_PAUSED;
        } catch (Exception ex) {
            return null;
        }
    }
}
