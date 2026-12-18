package com.gathin.tvhome;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.util.Log;

import java.util.Calendar;
import java.util.Locale;

/**
 * Watch time: how long the TV may stay on, and what turns it off. Three limits, of which the earliest wins:
 * <ul>
 * <li>a timer for this sitting ("turn off in 60 minutes"),</li>
 * <li>a daily limit, counted only while the screen is on and starting afresh at midnight,</li>
 * <li>bedtime: between two clock times the TV turns itself off, also when someone turns it on again.</li>
 * </ul>
 * Before the end a card warns, then counts the last 30 seconds down, then the TV goes to standby (or is
 * powered off). Each step is one exact alarm, so nothing runs in between. With a parent PIN set, more time
 * needs that PIN. Turning the TV off needs the Home button service or the TV's debugging service.
 */
final class WatchTimer {
    private static final String TAG = "TvHome.WatchTimer";
    static final String PREFS = "watch_timer";

    static final String ACTION_ALARM = "id.dempo.home.WATCH_TIMER";
    static final int STAGE_WARN = 1, STAGE_COUNTDOWN = 2, STAGE_OFF = 3;
    static final long COUNTDOWN_MS = 30_000L;
    static final int EXTEND_MINUTES = 15;

    static final int REASON_NONE = 0, REASON_SESSION = 1, REASON_DAILY = 2, REASON_BEDTIME = 3;

    static final String END_SLEEP = "sleep", END_POWER_OFF = "off";

    private static final String SESSION_END = "session_end", SESSION_MINUTES = "session_minutes";
    private static final String DAILY_LIMIT = "daily_limit", USED_DAY = "used_day", USED_MS = "used_ms",
            EXTRA_MS = "extra_ms", ON_SINCE = "on_since";
    private static final String BEDTIME = "bedtime", BED_START = "bed_start", BED_END = "bed_end",
            BED_SNOOZE = "bed_snooze";
    private static final String WARN_MINUTES = "warn_minutes", END_ACTION = "end_action", PIN = "pin";

    private WatchTimer() { }

    static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- settings

    static int sessionMinutes(Context ctx) { return prefs(ctx).getInt(SESSION_MINUTES, 60); }
    static long sessionEnd(Context ctx) { return prefs(ctx).getLong(SESSION_END, 0L); }
    static int dailyLimit(Context ctx) { return prefs(ctx).getInt(DAILY_LIMIT, 0); }
    static boolean bedtimeOn(Context ctx) { return prefs(ctx).getBoolean(BEDTIME, false); }
    static int bedStart(Context ctx) { return prefs(ctx).getInt(BED_START, 21 * 60); }
    static int bedEnd(Context ctx) { return prefs(ctx).getInt(BED_END, 5 * 60); }
    static int warnMinutes(Context ctx) { return prefs(ctx).getInt(WARN_MINUTES, 5); }
    static String endAction(Context ctx) { return prefs(ctx).getString(END_ACTION, END_SLEEP); }
    /** More time needs the parent PIN. On by default, so a child cannot simply add time. */
    static boolean pinProtected(Context ctx) { return prefs(ctx).getBoolean(PIN, true); }

    static void startSession(Context ctx, int minutes, long now) {
        prefs(ctx).edit().putInt(SESSION_MINUTES, minutes)
                .putLong(SESSION_END, now + minutes * 60_000L).commit();
        reschedule(ctx);
    }

    static void extendSession(Context ctx, int minutes) {
        long end = sessionEnd(ctx);
        if (end <= 0) return;
        prefs(ctx).edit().putLong(SESSION_END, Math.max(end, System.currentTimeMillis()) + minutes * 60_000L).commit();
        reschedule(ctx);
    }

    static void stopSession(Context ctx) {
        prefs(ctx).edit().putLong(SESSION_END, 0L).commit();
        reschedule(ctx);
    }

    static void setDailyLimit(Context ctx, int minutes) {
        prefs(ctx).edit().putInt(DAILY_LIMIT, Math.max(0, minutes)).commit();
        reschedule(ctx);
    }

    static void setBedtime(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(BEDTIME, on).putLong(BED_SNOOZE, 0L).commit();
        reschedule(ctx);
    }

    static void setBedStart(Context ctx, int minuteOfDay) {
        prefs(ctx).edit().putInt(BED_START, Math.floorMod(minuteOfDay, 1440)).commit();
        reschedule(ctx);
    }

    static void setBedEnd(Context ctx, int minuteOfDay) {
        prefs(ctx).edit().putInt(BED_END, Math.floorMod(minuteOfDay, 1440)).commit();
        reschedule(ctx);
    }

    static void setWarnMinutes(Context ctx, int minutes) {
        prefs(ctx).edit().putInt(WARN_MINUTES, minutes).commit();
        reschedule(ctx);
    }

    static void setEndAction(Context ctx, String action) {
        prefs(ctx).edit().putString(END_ACTION, END_POWER_OFF.equals(action) ? END_POWER_OFF : END_SLEEP).commit();
    }

    static void setPinProtected(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(PIN, on).commit();
    }

    /** Whether anything at all is set to turn the TV off. */
    static boolean anyActive(Context ctx) {
        return sessionEnd(ctx) > System.currentTimeMillis() || dailyLimit(ctx) > 0 || bedtimeOn(ctx);
    }

    // ---------------------------------------------------------------- the plan

    /** When the TV turns off, and why. */
    static final class Plan {
        final long deadline;
        final int reason;

        Plan(long deadline, int reason) {
            this.deadline = deadline;
            this.reason = reason;
        }

        boolean active() {
            return reason != REASON_NONE;
        }
    }

    /**
     * The earliest of the three limits. Pure, so it can be tested without a clock.
     *
     * @param usedToday screen time counted today so far, including the running sitting
     * @param bedSnooze until when bedtime has been put off, or 0
     */
    static Plan plan(long now, long sessionEnd, int dailyLimitMinutes, long usedToday, long extraToday,
                     boolean bedtime, int bedStart, int bedEnd, long bedSnooze, Calendar clock) {
        long best = Long.MAX_VALUE;
        int reason = REASON_NONE;
        if (sessionEnd > 0) {
            best = sessionEnd;
            reason = REASON_SESSION;
        }
        if (dailyLimitMinutes > 0) {
            long left = dailyLimitMinutes * 60_000L + extraToday - usedToday;
            long at = now + Math.max(0L, left);
            if (at < best) {
                best = at;
                reason = REASON_DAILY;
            }
        }
        if (bedtime && bedStart != bedEnd) {
            long at = inWindow(minuteOfDay(now, clock), bedStart, bedEnd) ? now : nextClock(now, bedStart, clock);
            if (bedSnooze > at) at = bedSnooze;
            if (at < best) {
                best = at;
                reason = REASON_BEDTIME;
            }
        }
        return new Plan(best, reason);
    }

    static boolean inWindow(int minute, int start, int end) {
        return start < end ? minute >= start && minute < end : minute >= start || minute < end;
    }

    private static int minuteOfDay(long now, Calendar clock) {
        Calendar c = (Calendar) clock.clone();
        c.setTimeInMillis(now);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** The next time the clock shows {@code minuteOfDay}, today or tomorrow. */
    static long nextClock(long now, int minuteOfDay, Calendar clock) {
        Calendar c = (Calendar) clock.clone();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60);
        c.set(Calendar.MINUTE, minuteOfDay % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (c.getTimeInMillis() <= now) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    static Plan plan(Context ctx, long now) {
        SharedPreferences p = prefs(ctx);
        long sessionEnd = p.getLong(SESSION_END, 0L);
        if (sessionEnd > 0 && sessionEnd < now - 120_000L) sessionEnd = 0;  // a stale one from before a restart
        String today = day(now);
        long extra = today.equals(p.getString(USED_DAY, "")) ? p.getLong(EXTRA_MS, 0L) : 0L;
        return plan(now, sessionEnd, p.getInt(DAILY_LIMIT, 0), usedToday(ctx, now), extra,
                p.getBoolean(BEDTIME, false), p.getInt(BED_START, 21 * 60), p.getInt(BED_END, 5 * 60),
                p.getLong(BED_SNOOZE, 0L), Calendar.getInstance());
    }

    /** Which step is due next, and when: the warning, the countdown, then off. */
    static long[] nextStage(long now, long deadline, long warnMs) {
        if (deadline == Long.MAX_VALUE) return null;
        if (warnMs > COUNTDOWN_MS && deadline - warnMs > now + 1000) {
            return new long[]{STAGE_WARN, deadline - warnMs};
        }
        if (deadline - COUNTDOWN_MS > now + 1000) return new long[]{STAGE_COUNTDOWN, deadline - COUNTDOWN_MS};
        return new long[]{STAGE_OFF, Math.max(deadline, now)};
    }

    // ---------------------------------------------------------------- screen time

    static String day(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        return String.format(Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    static long midnight(long now) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** Screen time today: what was counted, plus the sitting that is on now. */
    static long usedToday(Context ctx, long now) {
        SharedPreferences p = prefs(ctx);
        long used = day(now).equals(p.getString(USED_DAY, "")) ? p.getLong(USED_MS, 0L) : 0L;
        long since = p.getLong(ON_SINCE, 0L);
        if (since > 0 && since < now) used += now - Math.max(since, midnight(now));
        return used;
    }

    static void onScreenOn(Context ctx) {
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(ctx);
        if (p.getLong(ON_SINCE, 0L) == 0L) p.edit().putLong(ON_SINCE, now).commit();
        reschedule(ctx);
    }

    /** The TV went to standby: count the sitting, and a timer for it ends with it. */
    static void onScreenOff(Context ctx) {
        long now = System.currentTimeMillis();
        SharedPreferences p = prefs(ctx);
        long used = usedToday(ctx, now);
        SharedPreferences.Editor e = p.edit().putLong(ON_SINCE, 0L).putLong(USED_MS, used).putLong(SESSION_END, 0L);
        String today = day(now);
        if (!today.equals(p.getString(USED_DAY, ""))) e.putString(USED_DAY, today).putLong(EXTRA_MS, 0L);
        e.commit();
        cancel(ctx);
    }

    /** The launcher's process started: if the screen is on, the sitting is already running. */
    static void onProcessStart(Context ctx) {
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        if (pm == null || pm.isInteractive()) onScreenOn(ctx);
    }

    private static boolean listening;

    /** Screen on and off are only told to running apps; the launcher and its Home service run all day. */
    static synchronized void listen(Context ctx) {
        if (listening) return;
        Context app = ctx.getApplicationContext();
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        BroadcastReceiver screen = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) onScreenOff(c);
                else onScreenOn(c);
            }
        };
        try {
            app.registerReceiver(screen, filter);
            listening = true;
        } catch (RuntimeException unavailable) {
            Log.w(TAG, "screen events unavailable: " + unavailable.getMessage());
        }
        onProcessStart(app);
    }

    // ---------------------------------------------------------------- more time

    /** Fifteen more minutes for whatever ends first. */
    static void extend(Context ctx, int minutes) {
        long now = System.currentTimeMillis();
        Plan plan = plan(ctx, now);
        SharedPreferences p = prefs(ctx);
        long more = minutes * 60_000L;
        SharedPreferences.Editor e = p.edit();
        if (plan.reason == REASON_SESSION) {
            e.putLong(SESSION_END, Math.max(plan.deadline, now) + more);
        } else if (plan.reason == REASON_DAILY) {
            String today = day(now);
            long extra = p.getLong(EXTRA_MS, 0L);
            if (!today.equals(p.getString(USED_DAY, ""))) {
                // A new day: what is counted so far today is the sitting that is on now.
                e.putString(USED_DAY, today).putLong(USED_MS, 0L);
                extra = 0L;
            }
            // A limit already used up gives fifteen minutes from now, not from when it ran out.
            long overdue = Math.max(0L, now - plan.deadline);
            e.putLong(EXTRA_MS, extra + overdue + more);
        } else if (plan.reason == REASON_BEDTIME) {
            e.putLong(BED_SNOOZE, Math.max(plan.deadline, now) + more);
        }
        e.commit();
        reschedule(ctx);
    }

    // ---------------------------------------------------------------- alarms

    static void reschedule(Context ctx) {
        cancel(ctx);
        PowerManager pm = ctx.getSystemService(PowerManager.class);
        if (pm != null && !pm.isInteractive()) return;
        long now = System.currentTimeMillis();
        Plan plan = plan(ctx, now);
        if (!plan.active()) return;
        long[] stage = nextStage(now, plan.deadline, warnMinutes(ctx) * 60_000L);
        if (stage == null) return;
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        if (am == null) return;
        try {
            am.setExact(AlarmManager.RTC_WAKEUP, stage[1], pending(ctx, (int) stage[0], PendingIntent.FLAG_UPDATE_CURRENT));
            Log.i(TAG, "next step " + stage[0] + " in " + (stage[1] - now) / 1000 + " s, reason " + plan.reason);
        } catch (SecurityException notAllowed) {
            Log.w(TAG, "exact alarms not allowed: " + notAllowed.getMessage());
        }
    }

    static void cancel(Context ctx) {
        AlarmManager am = ctx.getSystemService(AlarmManager.class);
        PendingIntent old = pending(ctx, 0, PendingIntent.FLAG_NO_CREATE);
        if (am != null && old != null) am.cancel(old);
    }

    private static PendingIntent pending(Context ctx, int stage, int flags) {
        Intent intent = new Intent(ctx, WatchTimerReceiver.class).setAction(ACTION_ALARM).putExtra("stage", stage);
        return PendingIntent.getBroadcast(ctx, 7301, intent, flags | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------------------------------------------------------------- the end

    /** Standby (or power off), by the Home button service, else by the TV's debugging service. */
    static void turnOff(Context ctx) {
        long now = System.currentTimeMillis();
        Plan plan = plan(ctx, now);
        prefs(ctx).edit().putLong(SESSION_END, 0L).commit();
        Log.i(TAG, "time is up (reason " + plan.reason + "): turning the TV off");
        if (END_POWER_OFF.equals(endAction(ctx)) && HomeKeyService.turnOffTv(ctx)) return;
        if (HomeKeyService.sleepScreen()) return;
        CacheCleaner.run(ctx, CacheCleaner.sleepCommand(), result ->
                Log.i(TAG, "standby through debugging: " + result));
    }

    /** Whether this TV can turn itself off now. */
    static boolean canTurnOff(Context ctx) {
        return DeviceSettingsStatus.isAccessibilityServiceEnabled(ctx, HomeKeyService.class);
    }
}
