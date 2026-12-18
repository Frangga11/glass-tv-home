package com.gathin.tvhome;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/**
 * The watch timer's card over whatever is playing. A warning in the corner some minutes before the end,
 * which leaves by itself; then, in the middle, the last 30 seconds counting down. Either offers fifteen
 * more minutes (with the parent PIN when it is protected). Back only hides the card: the end comes anyway.
 */
public class WatchTimerActivity extends Activity {
    static final String EXTRA_MODE = "mode";
    static final int MODE_WARN = 1, MODE_COUNTDOWN = 2;
    private static final long WARN_SHOWN_MS = 15_000L;

    private final Handler ticks = new Handler(Looper.getMainLooper());
    private TextView time;
    private TextView title;
    private int mode;
    private final Runnable tick = this::tick;
    private final Runnable leave = this::finish;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_WARN);
        build();
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        mode = intent.getIntExtra(EXTRA_MODE, mode);
        build();
    }

    private void build() {
        ticks.removeCallbacksAndMessages(null);
        float density = getResources().getDisplayMetrics().density;
        Typeface font = getResources().getFont(R.font.inter);
        boolean countdown = mode == MODE_COUNTDOWN;

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setTag("watch_timer_card");
        card.setPadding(px(24), px(20), px(24), px(20));
        card.setBackground(SettingsRows.panel(this, card, density));
        card.setClipToOutline(true);

        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = SettingsRows.glyph(this, R.drawable.ic_timer);
        head.addView(icon, new LinearLayout.LayoutParams(px(24), px(24)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(px(12), 0, 0, 0);
        title = text(countdown ? R.string.watch_timer_ending : R.string.watch_timer_soon,
                TvUiTokens.SETTINGS_ROW_TITLE_SP, TvUiTokens.TEXT_PRIMARY, font, Typeface.BOLD);
        words.addView(title);
        TextView why = text(0, TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_SECONDARY, font, Typeface.NORMAL);
        why.setText(reason(this, WatchTimer.plan(this, System.currentTimeMillis()).reason));
        why.setPadding(0, px(3), 0, 0);
        words.addView(why);
        head.addView(words);
        card.addView(head);

        time = text(0, countdown ? 56f : 34f, TvUiTokens.TEXT_PRIMARY, font, Typeface.BOLD);
        time.setTag("watch_timer_time");
        time.setGravity(countdown ? Gravity.CENTER : Gravity.START);
        time.setPadding(0, px(countdown ? 14 : 10), 0, px(countdown ? 4 : 2));
        card.addView(time, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        if (countdown) {
            TextView then = text(WatchTimer.END_POWER_OFF.equals(WatchTimer.endAction(this))
                    ? R.string.watch_timer_then_off : R.string.watch_timer_then_sleep,
                    TvUiTokens.SETTINGS_VALUE_SP, TvUiTokens.TEXT_SECONDARY, font, Typeface.NORMAL);
            then.setGravity(Gravity.CENTER);
            card.addView(then, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.END);
        buttons.setPadding(0, px(16), 0, 0);
        TextView more = button(getString(R.string.watch_timer_more, WatchTimer.EXTEND_MINUTES), R.drawable.ic_plus,
                "watch_timer.more", font, this::askForMore);
        buttons.addView(more, buttonLp(false));
        TextView done = countdown
                ? button(getString(R.string.watch_timer_off_now), R.drawable.ic_power, "watch_timer.off", font, () -> {
                    finish();
                    WatchTimer.turnOff(getApplicationContext());
                })
                : button(getString(R.string.watch_timer_ok), R.drawable.ic_check, "watch_timer.ok", font, this::finish);
        buttons.addView(done, buttonLp(true));
        card.addView(buttons, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(card);
        Window window = getWindow();
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        window.setLayout(px(countdown ? 520 : 440), ViewGroup.LayoutParams.WRAP_CONTENT);
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = countdown ? Gravity.CENTER : Gravity.TOP | Gravity.END;
        params.x = countdown ? 0 : px(40);
        params.y = countdown ? 0 : px(40);
        window.setAttributes(params);
        // OK on Off would surprise; the first press lands on "more time" while counting, on OK otherwise.
        (countdown ? more : done).requestFocus();
        tick();
        if (!countdown) ticks.postDelayed(leave, WARN_SHOWN_MS);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        WatchTimer.Plan plan = WatchTimer.plan(this, now);
        long left = plan.deadline - now;
        if (!plan.active()) {
            finish();  // turned off from settings, or more time was given elsewhere
            return;
        }
        if (mode == MODE_COUNTDOWN) {
            long seconds = Math.max(0L, (left + 999) / 1000);
            time.setText(String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60));
            if (seconds == 0) {
                title.setText(R.string.watch_timer_turning_off);
                ticks.postDelayed(leave, 4000);
                return;
            }
        } else {
            long minutes = Math.max(1L, (left + 59_999) / 60_000);
            time.setText(getResources().getQuantityString(R.plurals.watch_timer_minutes_left, (int) minutes, (int) minutes));
        }
        ticks.postDelayed(tick, mode == MODE_COUNTDOWN ? 250 : 5000);
    }

    private void askForMore() {
        Runnable give = () -> {
            WatchTimer.extend(getApplicationContext(), WatchTimer.EXTEND_MINUTES);
            TvFeedback.show(getApplicationContext(),
                    getString(R.string.watch_timer_more_given, WatchTimer.EXTEND_MINUTES), android.widget.Toast.LENGTH_LONG);
            finish();
        };
        if (!WatchTimer.pinProtected(this)) {
            give.run();
            return;
        }
        ticks.removeCallbacks(leave);
        ChildModeManager.promptPin(this, getString(R.string.watch_timer_pin_title),
                getString(R.string.watch_timer_pin_message, WatchTimer.EXTEND_MINUTES), new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        give.run();
                    }

                    @Override public void onCancelled() {
                        if (mode == MODE_WARN) ticks.postDelayed(leave, WARN_SHOWN_MS);
                    }
                });
    }

    /** Why the TV turns off, in a few words. */
    static String reason(Context ctx, int reason) {
        switch (reason) {
            case WatchTimer.REASON_SESSION:
                return ctx.getString(R.string.watch_timer_reason_session);
            case WatchTimer.REASON_DAILY:
                return ctx.getString(R.string.watch_timer_reason_daily, minutes(ctx, WatchTimer.dailyLimit(ctx)));
            case WatchTimer.REASON_BEDTIME:
                return ctx.getString(R.string.watch_timer_reason_bedtime,
                        clock(WatchTimer.bedStart(ctx)), clock(WatchTimer.bedEnd(ctx)));
            default:
                return "";
        }
    }

    /** "45 menit", "2 jam", "1 jam 30 menit". */
    static String minutes(Context ctx, int minutes) {
        int hours = minutes / 60, rest = minutes % 60;
        if (hours == 0) return ctx.getString(R.string.duration_minutes, rest);
        if (rest == 0) return ctx.getString(R.string.duration_hours, hours);
        return ctx.getString(R.string.duration_hours_minutes, hours, rest);
    }

    static String clock(int minuteOfDay) {
        return String.format(Locale.ROOT, "%02d.%02d", minuteOfDay / 60, minuteOfDay % 60);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // Any key while the warning shows keeps it a moment longer.
        if (mode == MODE_WARN && event.getAction() == KeyEvent.ACTION_DOWN) {
            ticks.removeCallbacks(leave);
            ticks.postDelayed(leave, WARN_SHOWN_MS);
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    protected void onDestroy() {
        ticks.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private TextView text(int res, float sp, int color, Typeface font, int style) {
        TextView view = new TextView(this);
        if (res != 0) view.setText(res);
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(font, style);
        view.setIncludeFontPadding(false);
        return view;
    }

    private TextView button(String label, int icon, String tag, Typeface font, Runnable action) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTag(tag);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        button.setTextColor(TvUiTokens.TEXT_PRIMARY);
        button.setTypeface(font, Typeface.BOLD);
        android.graphics.drawable.Drawable glyph = getDrawable(icon).mutate();
        glyph.setTint(TvUiTokens.TEXT_PRIMARY);
        glyph.setBounds(0, 0, px(16), px(16));
        button.setCompoundDrawablesRelative(glyph, null, null, null);
        button.setCompoundDrawablePadding(px(8));
        button.setPadding(px(18), 0, px(20), 0);
        button.setFocusable(true);
        button.setClickable(true);
        button.setDefaultFocusHighlightEnabled(false);
        button.setBackground(SettingsRows.capsule(this, getResources().getDisplayMetrics().density,
                TvUiTokens.NAV_ROW_RADIUS_DP));
        button.setOnClickListener(v -> {
            SoundEffects.playSelect();
            action.run();
        });
        return button;
    }

    private LinearLayout.LayoutParams buttonLp(boolean last) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                px(TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP));
        if (last) lp.setMarginStart(px(10));
        return lp;
    }

    private int px(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }
}
