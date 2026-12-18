package com.gathin.tvhome;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;
import android.util.Log;

/**
 * One step of the watch timer: the warning, the countdown, or the end. Each step looks at the plan again
 * first, because more time may have been given or a limit changed since the alarm was set.
 * After a restart the screen is on: the sitting starts counting, and bedtime applies at once.
 */
public class WatchTimerReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (ctx == null || intent == null) return;
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            WatchTimer.onProcessStart(ctx);
            return;
        }
        if (!WatchTimer.ACTION_ALARM.equals(intent.getAction())) return;
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        if (pm != null && !pm.isInteractive()) return;
        long now = System.currentTimeMillis();
        WatchTimer.Plan plan = WatchTimer.plan(ctx, now);
        if (!plan.active()) return;
        int stage = intent.getIntExtra("stage", 0);
        long left = plan.deadline - now;
        if (stage == WatchTimer.STAGE_OFF && left <= 2_000L) {
            WatchTimer.turnOff(ctx);
            return;
        }
        if (stage == WatchTimer.STAGE_WARN && left > WatchTimer.COUNTDOWN_MS) {
            show(ctx, WatchTimerActivity.MODE_WARN);
        } else if (left <= WatchTimer.COUNTDOWN_MS + 2_000L) {
            show(ctx, WatchTimerActivity.MODE_COUNTDOWN);
        }
        WatchTimer.reschedule(ctx);
    }

    /** The card over whatever is on screen. Without it, the end still comes at its time. */
    private static void show(Context ctx, int mode) {
        try {
            ctx.startActivity(new Intent(ctx, WatchTimerActivity.class)
                    .putExtra(WatchTimerActivity.EXTRA_MODE, mode)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (RuntimeException blocked) {
            Log.w("TvHome.WatchTimer", "card not shown: " + blocked.getMessage());
        }
    }
}
