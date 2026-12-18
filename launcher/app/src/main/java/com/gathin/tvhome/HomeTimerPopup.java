package com.gathin.tvhome;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The watch timer from the home screen's Profile popup, in the same small Quick Settings look and in the same
 * place, right under Profile: with no timer, ◀ ▶ choose how long and Start; with one running, how long is
 * left, fifteen more minutes, or stop it. The full settings stay in Settings → Profile → Watch timer.
 */
final class HomeTimerPopup {
    private HomeTimerPopup() { }

    private static final int[] QUICK = {15, 30, 60, 120};

    static AlertDialog show(MainActivity activity, Runnable changed) {
        return WatchTimer.sessionEnd(activity) > System.currentTimeMillis()
                ? showRunning(activity, changed) : showStart(activity, changed);
    }

    /** Wide and low: ◀ length ▶ with its end time, and Start beside it; four quick lengths under them. */
    private static AlertDialog showStart(MainActivity activity, Runnable changed) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, "timer.popup");
        root.setMinimumWidth(px(density, 340));
        HomePopupStyle.title(activity, root, R.drawable.ic_timer, activity.getString(R.string.watch_timer_start_title));
        AlertDialog[] dialog = new AlertDialog[1];
        int[] minutes = {WatchTimer.sessionMinutes(activity)};

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout value = HomePopupStyle.capsule(activity, "timer.value", 0, "", null);
        value.removeAllViews();
        value.setPadding(px(density, 10), 0, px(density, 10), 0);
        value.setNextFocusLeftId(value.getId());
        value.setNextFocusRightId(value.getId());
        TextView big = HomePopupStyle.text(activity, "", 14f, TvUiTokens.TEXT_PRIMARY, Typeface.BOLD);
        big.setSingleLine(true);
        value.addView(big, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView until = HomePopupStyle.text(activity, "", HomePopupStyle.SMALL_SP, TvUiTokens.TEXT_SECONDARY, Typeface.NORMAL);
        until.setSingleLine(true);
        value.addView(until);
        Runnable show = () -> {
            big.setText("‹  " + WatchTimerActivity.minutes(activity, minutes[0]) + "  ›");
            until.setText(activity.getString(R.string.watch_timer_until, WatchTimerActivity.clock(
                    WatchTimerSettings.minuteOfDay(System.currentTimeMillis() + minutes[0] * 60_000L))));
            value.setContentDescription(WatchTimerActivity.minutes(activity, minutes[0]));
        };
        show.run();
        value.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            int direction = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            if (direction == 0) return false;
            int next = Math.max(5, Math.min(360, minutes[0] + direction * 5 * (event.getRepeatCount() > 8 ? 4 : 1)));
            if (next != minutes[0]) {
                minutes[0] = next;
                SoundEffects.playNav();
                show.run();
            }
            return true;
        });
        top.addView(value, new LinearLayout.LayoutParams(0, px(density, HomePopupStyle.CAPSULE_HEIGHT_DP), 1f));
        LinearLayout start = HomePopupStyle.capsule(activity, "timer.start", R.drawable.ic_play,
                activity.getString(R.string.watch_timer_start_action), null);
        start.setOnClickListener(v -> {
            SoundEffects.playSelect();
            WatchTimer.startSession(activity, minutes[0], System.currentTimeMillis());
            TvFeedback.show(activity, activity.getString(R.string.watch_timer_started,
                    WatchTimerActivity.minutes(activity, minutes[0])), Toast.LENGTH_LONG);
            if (dialog[0] != null) dialog[0].dismiss();
            if (changed != null) changed.run();
        });
        LinearLayout.LayoutParams startLp = new LinearLayout.LayoutParams(px(density, 92),
                px(density, HomePopupStyle.CAPSULE_HEIGHT_DP));
        startLp.setMarginStart(px(density, HomePopupStyle.GAP_DP));
        top.addView(start, startLp);
        LinearLayout.LayoutParams topLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        topLp.topMargin = px(density, HomePopupStyle.GAP_DP);
        root.addView(top, topLp);
        // ◀ ▶ change the length; Start is reached from the quick lengths below it.
        start.setNextFocusLeftId(value.getId());

        LinearLayout quick = new LinearLayout(activity);
        View[] controls = new View[QUICK.length + 2];
        controls[0] = value;
        controls[1] = start;
        for (int i = 0; i < QUICK.length; i++) {
            int length = QUICK[i];
            LinearLayout chip = HomePopupStyle.capsule(activity, "timer.quick." + length, 0,
                    length < 60 ? activity.getString(R.string.duration_minutes_short, length)
                            : WatchTimerActivity.minutes(activity, length), null);
            ((TextView) chip.getChildAt(0)).setGravity(Gravity.CENTER);
            chip.setPadding(px(density, 2), 0, px(density, 2), 0);
            chip.setOnClickListener(v -> {
                SoundEffects.playSelect();
                minutes[0] = length;
                show.run();
                value.requestFocus();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(density, 28), 1f);
            if (i > 0) lp.setMarginStart(px(density, HomePopupStyle.GAP_DP));
            quick.addView(chip, lp);
            controls[i + 2] = chip;
        }
        LinearLayout.LayoutParams quickLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        quickLp.topMargin = px(density, HomePopupStyle.GAP_DP);
        root.addView(quick, quickLp);

        dialog[0] = HomePopupStyle.show(activity, root, controls, value, null);
        return dialog[0];
    }

    private static AlertDialog showRunning(MainActivity activity, Runnable changed) {
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, "timer.popup");
        root.setMinimumWidth(px(density, 245));
        HomePopupStyle.title(activity, root, R.drawable.ic_timer, activity.getString(R.string.watch_timer_title));
        AlertDialog[] dialog = new AlertDialog[1];
        TextView status = HomePopupStyle.text(activity, "", 12f, TvUiTokens.TEXT_SECONDARY, Typeface.NORMAL);
        status.setTag("timer.status");
        Runnable update = () -> status.setText(activity.getString(R.string.watch_timer_off_at,
                WatchTimerActivity.clock(WatchTimerSettings.minuteOfDay(WatchTimer.sessionEnd(activity))))
                + " · " + WatchTimerSettings.countdown(WatchTimer.sessionEnd(activity) - System.currentTimeMillis()));
        Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            update.run();
            if (status.isAttachedToWindow()) status.postDelayed(tick[0], 1000);
        };
        update.run();
        status.post(tick[0]);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.topMargin = px(density, 2);
        statusLp.bottomMargin = px(density, 3);
        root.addView(status, statusLp);

        LinearLayout more = HomePopupStyle.capsule(activity, "timer.add", R.drawable.ic_plus,
                activity.getString(R.string.watch_timer_more, WatchTimer.EXTEND_MINUTES), null);
        more.setOnClickListener(v -> {
            SoundEffects.playSelect();
            WatchTimerSettings.guarded(activity, () -> {
                WatchTimer.extendSession(activity, WatchTimer.EXTEND_MINUTES);
                update.run();
                if (changed != null) changed.run();
            });
        });
        root.addView(more, HomePopupStyle.below(density));
        LinearLayout stop = HomePopupStyle.capsule(activity, "timer.stop", R.drawable.ic_close,
                activity.getString(R.string.watch_timer_stop_title), null);
        stop.setOnClickListener(v -> {
            SoundEffects.playSelect();
            WatchTimerSettings.guarded(activity, () -> {
                WatchTimer.stopSession(activity);
                if (dialog[0] != null) dialog[0].dismiss();
                if (changed != null) changed.run();
            });
        });
        root.addView(stop, HomePopupStyle.below(density));
        dialog[0] = HomePopupStyle.show(activity, root, new View[]{more, stop}, more, null);
        return dialog[0];
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }
}
