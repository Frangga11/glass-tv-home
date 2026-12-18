package com.gathin.tvhome;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * The popups Quick Settings opens: wallpaper, restart, power, language and cache. They hang under the
 * Settings capsule in Quick Settings' own look, wide and low, with every choice in the popup itself.
 * The launcher's Settings keeps its own sheets for the same actions.
 */
final class HomeQuickPopups {
    private HomeQuickPopups() { }

    private static final String[] COLLECTIONS = {"Default", "Natural", "Skyscraper", "Space", "Ocean", "Minimalist"};
    private static final int[] INTERVALS = {1, 5, 10, 15, 30, 60, 0};

    // ---- Wallpaper ----------------------------------------------------------------------------------

    /** Collection, own photos, automatic change, order, title and next picture, all in one popup. */
    static AlertDialog wallpaper(MainActivity activity) {
        if (!SettingsSheet.usable(activity)) return null;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, "wallpaper.popup");
        root.setMinimumWidth(px(density, 500));
        HomePopupStyle.title(activity, root, R.drawable.ic_wallpaper,
                activity.getString(R.string.quick_settings_wallpaper_title));
        List<View> controls = new ArrayList<>();
        AlertDialog[] dialog = new AlertDialog[1];

        HomePopupStyle.section(activity, root, activity.getString(R.string.wallpaper_collection_short));
        List<LinearLayout> choices = new ArrayList<>();
        Runnable mark = () -> {
            String current = activity.getActiveWallpaperCategory();
            for (LinearLayout choice : choices) {
                String key = String.valueOf(choice.getTag()).substring("wallpaper.collection.".length());
                TextView end = choice.findViewWithTag(choice.getTag() + ".value");
                if (end != null) end.setText(key.equalsIgnoreCase(current) ? "✓" : "");
                choice.setSelected(key.equalsIgnoreCase(current));
            }
        };
        // Six collections, three to a row.
        LinearLayout[] cells = new LinearLayout[COLLECTIONS.length];
        for (int i = 0; i < COLLECTIONS.length; i++) {
            String key = COLLECTIONS[i];
            LinearLayout choice = HomePopupStyle.capsule(activity, "wallpaper.collection." + key, 0,
                    activity.wallpaperCollectionName(key), "");
            ((TextView) choice.getChildAt(0)).setEllipsize(android.text.TextUtils.TruncateAt.END);
            choice.setOnClickListener(v -> {
                SoundEffects.playSelect();
                if (!key.equalsIgnoreCase(activity.getActiveWallpaperCategory())) activity.switchWallpaperCategory(key);
                mark.run();
            });
            choices.add(choice);
            cells[i] = choice;
            controls.add(choice);
        }
        HomePopupStyle.row(activity, root, cells[0], cells[1], cells[2]);
        HomePopupStyle.row(activity, root, cells[3], cells[4], cells[5]);
        mark.run();

        LinearLayout own = HomePopupStyle.capsule(activity, "wallpaper.collection.Custom", R.drawable.ic_upload,
                activity.getString(R.string.wallpaper_manage_title_card),
                activity.getString(R.string.photo_count_value, activity.uploadedWallpapers().length));
        own.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (dialog[0] != null) dialog[0].dismiss();
            activity.showCustomWallpaperManagerDialog(true);
        });
        LinearLayout title = HomePopupStyle.capsule(activity, "wallpaper.description", R.drawable.ic_info,
                activity.getString(R.string.wallpaper_description_title), onOff(activity, activity.isWallpaperDescEnabled()));
        ((TextView) title.getChildAt(1)).setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setOnClickListener(v -> {
            SoundEffects.playSelect();
            boolean shown = !activity.isWallpaperDescEnabled();
            activity.showWallpaperDescription(shown);
            ((TextView) title.findViewWithTag("wallpaper.description.value")).setText(onOff(activity, shown));
        });
        LinearLayout next = HomePopupStyle.button(activity, "wallpaper.next", R.drawable.ic_play,
                activity.getString(R.string.wallpaper_next_action));
        next.setOnClickListener(v -> {
            SoundEffects.playSelect();
            activity.showNextWallpaperFromSettings();
        });
        HomePopupStyle.row(activity, root, own, title, next);
        controls.add(own);
        controls.add(title);
        controls.add(next);

        HomePopupStyle.section(activity, root, activity.getString(R.string.wallpaper_interval_title));
        int[] at = {indexOfInterval(activity.getWallpaperIntervalMinutes())};
        LinearLayout interval = HomePopupStyle.capsule(activity, "wallpaper.interval",
                R.drawable.ic_standby_clock, "", null);
        TextView intervalText = (TextView) interval.getChildAt(interval.getChildCount() - 1);
        Runnable showInterval = () -> {
            int minutes = INTERVALS[at[0]];
            String value = minutes == 0 ? activity.getString(R.string.wallpaper_interval_manual)
                    : minutes == 60 ? activity.getString(R.string.one_hour_label)
                    : activity.getString(R.string.minutes_label, minutes);
            intervalText.setText("‹  " + value + "  ›");
            interval.setContentDescription(activity.getString(R.string.wallpaper_interval_title) + ", " + value);
        };
        showInterval.run();
        interval.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            int step = keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : keyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            if (step == 0) return false;
            // Right from the last length moves on to Order.
            int next2 = at[0] + step;
            if (next2 < 0 || next2 >= INTERVALS.length) return step < 0;
            at[0] = next2;
            SoundEffects.playNav();
            activity.applyWallpaperInterval(INTERVALS[next2]);
            showInterval.run();
            return true;
        });
        LinearLayout order = HomePopupStyle.capsule(activity, "wallpaper.order", R.drawable.ic_wallpaper,
                activity.getString(R.string.wallpaper_order_label), orderName(activity));
        order.setOnClickListener(v -> {
            SoundEffects.playSelect();
            activity.toggleWallpaperShuffleFromSettings();
            ((TextView) order.findViewWithTag("wallpaper.order.value")).setText(orderName(activity));
        });
        HomePopupStyle.row(activity, root, interval, order);
        controls.add(interval);
        controls.add(order);

        View first = cells[0];
        for (LinearLayout choice : choices) if (choice.isSelected()) first = choice;
        if ("Custom".equalsIgnoreCase(activity.getActiveWallpaperCategory())) first = own;
        dialog[0] = HomePopupStyle.show(activity, root, controls.toArray(new View[0]), first, null, R.id.btnSettings);
        return dialog[0];
    }

    private static int indexOfInterval(int minutes) {
        for (int i = 0; i < INTERVALS.length; i++) if (INTERVALS[i] == minutes) return i;
        return INTERVALS.length - 1;
    }

    private static String orderName(MainActivity activity) {
        boolean random = activity.getSharedPreferences("wallpaper_prefs", MainActivity.MODE_PRIVATE)
                .getBoolean("shuffle_mode", true);
        return activity.getString(random ? R.string.wallpaper_order_random : R.string.wallpaper_order_sequential);
    }

    private static String onOff(MainActivity activity, boolean on) {
        return activity.getString(on ? R.string.device_service_enabled : R.string.device_service_disabled);
    }

    // ---- Restart and power --------------------------------------------------------------------------

    static AlertDialog restart(MainActivity activity) {
        if (!serviceReady(activity, R.drawable.ic_restart, R.string.restart_tv_title)) return null;
        return ask(activity, "restart", R.drawable.ic_restart, activity.getString(R.string.restart_tv_title),
                activity.getString(R.string.restart_tv_question_short), R.drawable.ic_restart,
                activity.getString(R.string.restart_tv_action), () -> activity.handler.postDelayed(() ->
                        TvFeedback.show(activity, HomeKeyService.restartTv(activity)
                                ? R.string.restart_tv_requested : R.string.restart_tv_failed, Toast.LENGTH_LONG), 300));
    }

    /** Sleep and Turn off side by side; Back closes. */
    static AlertDialog power(MainActivity activity) {
        if (!serviceReady(activity, R.drawable.ic_power, R.string.power_tv_title)) return null;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, "power.popup");
        root.setMinimumWidth(px(density, 320));
        HomePopupStyle.title(activity, root, R.drawable.ic_power, activity.getString(R.string.power_tv_title));
        HomePopupStyle.note(activity, root, activity.getString(R.string.power_hint_short));
        AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout sleep = HomePopupStyle.button(activity, "power.sleep", R.drawable.ic_sleep,
                activity.getString(R.string.power_sleep_short));
        sleep.setOnClickListener(v -> {
            SoundEffects.playSelect();
            dialog[0].dismiss();
            if (!HomeKeyService.sleepScreen()) TvFeedback.show(activity, R.string.power_menu_failed, Toast.LENGTH_LONG);
        });
        LinearLayout off = HomePopupStyle.button(activity, "power.off", R.drawable.ic_power,
                activity.getString(R.string.power_tv_action));
        off.setOnClickListener(v -> {
            SoundEffects.playSelect();
            dialog[0].dismiss();
            if (!HomeKeyService.turnOffTv(activity)) TvFeedback.show(activity, R.string.power_menu_failed, Toast.LENGTH_LONG);
        });
        HomePopupStyle.row(activity, root, sleep, off);
        dialog[0] = HomePopupStyle.show(activity, root, new View[]{sleep, off}, sleep, null, R.id.btnSettings);
        return dialog[0];
    }

    /** Without the Home-button service Android refuses power actions: offer to turn the service on instead. */
    private static boolean serviceReady(MainActivity activity, int icon, int title) {
        if (DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, HomeKeyService.class)) return true;
        ask(activity, "service", icon, activity.getString(title), activity.getString(R.string.power_service_needed),
                0, activity.getString(R.string.service_turn_on_action),
                () -> ModernSettingsDialog.showHomeService(activity, null));
        return false;
    }

    // ---- Language -----------------------------------------------------------------------------------

    static AlertDialog language(MainActivity activity) {
        if (!SettingsSheet.usable(activity)) return null;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        String current = AppLanguage.getLanguage(activity);
        LinearLayout root = HomePopupStyle.panel(activity, "language.popup");
        root.setMinimumWidth(px(density, 380));
        HomePopupStyle.title(activity, root, R.drawable.ic_language, activity.getString(R.string.app_language_title));
        AlertDialog[] dialog = new AlertDialog[1];
        String[][] languages = {{AppLanguage.LANG_ID, "Bahasa Indonesia"}, {AppLanguage.LANG_EN, "English"}};
        LinearLayout[] cells = new LinearLayout[languages.length];
        View first = null;
        for (int i = 0; i < languages.length; i++) {
            String code = languages[i][0];
            boolean chosen = code.equalsIgnoreCase(current);
            LinearLayout cell = HomePopupStyle.capsule(activity, "language." + code, 0, languages[i][1],
                    chosen ? "✓" : null);
            cell.setSelected(chosen);
            cell.setOnClickListener(v -> {
                SoundEffects.playSelect();
                dialog[0].dismiss();
                activity.applyLanguage(code, current);
            });
            cells[i] = cell;
            if (chosen || first == null) first = cell;
        }
        HomePopupStyle.row(activity, root, cells);
        dialog[0] = HomePopupStyle.show(activity, root, cells, first, null, R.id.btnSettings);
        return dialog[0];
    }

    // ---- Cache --------------------------------------------------------------------------------------

    static AlertDialog cache(MainActivity activity) {
        if (!SettingsSheet.usable(activity)) return null;
        String free = android.text.format.Formatter.formatFileSize(activity, CacheCleaner.getFreeStorageBytes());
        String total = android.text.format.Formatter.formatFileSize(activity, CacheCleaner.getTotalStorageBytes());
        return ask(activity, "cache", R.drawable.ic_clean, activity.getString(R.string.clear_tv_cache_title),
                activity.getString(R.string.cache_question_short) + "\n"
                        + activity.getString(R.string.cache_free_short, free, total),
                R.drawable.ic_clean, activity.getString(R.string.cache_action), () -> {
                    TvFeedback.show(activity, R.string.cache_cleaning, Toast.LENGTH_SHORT);
                    java.lang.ref.WeakReference<MainActivity> ref = new java.lang.ref.WeakReference<>(activity);
                    CacheCleaner.cleanNow(activity, (freed, before, after, system) -> {
                        MainActivity home = ref.get();
                        if (home != null && SettingsSheet.usable(home)) cacheResult(home, freed, before, after, system);
                    });
                });
    }

    /** Three facts side by side and Close. */
    static AlertDialog cacheResult(MainActivity activity, long freed, int before, int after, boolean system) {
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, "cache.result");
        root.setMinimumWidth(px(density, 340));
        HomePopupStyle.title(activity, root, R.drawable.ic_clean, activity.getString(R.string.cache_result_title));
        LinearLayout facts = new LinearLayout(activity);
        String[][] rows = {
                {activity.getString(R.string.cache_freed_short), freed > 0
                        ? android.text.format.Formatter.formatShortFileSize(activity, freed)
                        : activity.getString(R.string.cache_nothing_short)},
                {activity.getString(R.string.cache_used_short), before + "% → " + after + "%"},
                {activity.getString(R.string.cache_system_short), activity.getString(system
                        ? R.string.cache_system_done_short : R.string.cache_system_skipped_short)}};
        for (String[] fact : rows) {
            LinearLayout cell = new LinearLayout(activity);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setPadding(px(density, 9), px(density, 6), px(density, 9), px(density, 6));
            cell.setBackground(UniversalGlassMaterial.controlIdle(activity, density, HomePopupStyle.CAPSULE_RADIUS_DP,
                    0x332D3741, 0x339EABB8));
            cell.addView(HomePopupStyle.text(activity, fact[0], HomePopupStyle.SMALL_SP, TvUiTokens.TEXT_SECONDARY,
                    Typeface.NORMAL));
            TextView value = HomePopupStyle.text(activity, fact[1], HomePopupStyle.TEXT_SP, TvUiTokens.TEXT_PRIMARY,
                    Typeface.BOLD);
            value.setSingleLine(true);
            value.setPadding(0, px(density, 3), 0, 0);
            cell.addView(value);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (facts.getChildCount() > 0) lp.setMarginStart(px(density, HomePopupStyle.GAP_DP));
            facts.addView(cell, lp);
        }
        LinearLayout.LayoutParams factsLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        factsLp.topMargin = px(density, HomePopupStyle.GAP_DP);
        root.addView(facts, factsLp);
        AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout close = HomePopupStyle.button(activity, "cache.close", 0, activity.getString(R.string.close_label));
        close.setOnClickListener(v -> dialog[0].dismiss());
        HomePopupStyle.row(activity, root, close);
        dialog[0] = HomePopupStyle.show(activity, root, new View[]{close}, close, null, R.id.btnSettings);
        return dialog[0];
    }

    // ---- Shared -------------------------------------------------------------------------------------

    /** Title, a short note, then Cancel and the action side by side; the action has the cursor. */
    static AlertDialog ask(MainActivity activity, String tag, int icon, String title, String note,
                           int actionIcon, String action, Runnable run) {
        if (!SettingsSheet.usable(activity)) return null;
        SoundEffects.playSelect();
        float density = activity.getResources().getDisplayMetrics().density;
        LinearLayout root = HomePopupStyle.panel(activity, tag + ".popup");
        root.setMinimumWidth(px(density, 320));
        HomePopupStyle.title(activity, root, icon, title);
        TextView words = HomePopupStyle.note(activity, root, note);
        words.setMaxWidth(px(density, 340));
        AlertDialog[] dialog = new AlertDialog[1];
        LinearLayout cancel = HomePopupStyle.button(activity, tag + ".cancel", 0,
                activity.getString(R.string.cancel_action));
        cancel.setOnClickListener(v -> dialog[0].dismiss());
        LinearLayout go = HomePopupStyle.button(activity, tag + ".action", actionIcon, action);
        go.setOnClickListener(v -> {
            SoundEffects.playSelect();
            dialog[0].dismiss();
            if (run != null) run.run();
        });
        HomePopupStyle.row(activity, root, cancel, go);
        dialog[0] = HomePopupStyle.show(activity, root, new View[]{cancel, go}, go, null, R.id.btnSettings);
        return dialog[0];
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }
}
