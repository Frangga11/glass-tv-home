package com.gathin.tvhome;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Manages Child Mode, PIN security, App Lock, and Hidden Apps for Glass TV Home.
 */
public final class ChildModeManager {
    private static final String PREFS_NAME = "child_mode_prefs";
    private static final String KEY_ENABLED = "child_mode_enabled";
    private static final String KEY_LOCKED_APPS = "locked_apps";
    private static final String KEY_HIDDEN_APPS = "hidden_apps";
    /** Apps that were there when Child Mode came on or that a parent has since gone through. */
    private static final String KEY_KNOWN_APPS = "known_apps";

    public interface PinCallback {
        void onSuccess();
        void onCancelled();
    }

    public interface PinVerificationCallback {
        void onResult(boolean valid);
    }

    public interface PinSaveCallback {
        void onResult(boolean saved);
    }

    private static final ExecutorService PIN_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "glass-tv-pin-crypto");
        thread.setDaemon(true);
        return thread;
    });

    private ChildModeManager() {}

    private static final String KEY_PROFILE_MIGRATION_DONE = "profile_settings_migration_v1";

    static String profileKey(String profileId, String key) {
        return "profile_" + profileId + "_" + key;
    }

    private static String activeProfileId(Context ctx) {
        ProfileManager.UserProfile active = ProfileManager.getActiveProfile(ctx);
        return active != null ? active.id : "profile_default";
    }

    /**
     * One-time migration: move the former device-wide Child Mode and app lists
     * into the profile that was active when this version first runs.
     * The parent PIN intentionally remains device-wide.
     */
    private static synchronized void migrateLegacySettings(Context ctx) {
        if (ctx == null) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (sp.getBoolean(KEY_PROFILE_MIGRATION_DONE, false)) return;

        String profileId = activeProfileId(ctx);
        SharedPreferences.Editor edit = sp.edit();
        if (sp.contains(KEY_ENABLED)) {
            edit.putBoolean(profileKey(profileId, KEY_ENABLED), sp.getBoolean(KEY_ENABLED, false));
        }
        if (sp.contains(KEY_LOCKED_APPS)) {
            Set<String> oldLocked = sp.getStringSet(KEY_LOCKED_APPS, null);
            if (oldLocked != null) edit.putStringSet(profileKey(profileId, KEY_LOCKED_APPS), new HashSet<>(oldLocked));
        }
        if (sp.contains(KEY_HIDDEN_APPS)) {
            Set<String> oldHidden = sp.getStringSet(KEY_HIDDEN_APPS, null);
            if (oldHidden != null) edit.putStringSet(profileKey(profileId, KEY_HIDDEN_APPS), new HashSet<>(oldHidden));
        }
        edit.putBoolean(KEY_PROFILE_MIGRATION_DONE, true).commit();
    }

    private static SharedPreferences profilePrefs(Context ctx) {
        migrateLegacySettings(ctx);
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    /** Resolve legacy device-wide values against the currently active profile before any profile change. */
    static void ensureProfileSettingsMigrated(Context ctx) {
        if (ctx != null) profilePrefs(ctx);
    }

    public static boolean isChildModeEnabled(Context ctx) {
        if (ctx == null) return false;
        return isChildModeEnabled(ctx, activeProfileId(ctx));
    }

    public static boolean isChildModeEnabled(Context ctx, String profileId) {
        if (ctx == null || profileId == null) return false;
        SharedPreferences sp = profilePrefs(ctx);
        String key = profileKey(profileId, KEY_ENABLED);
        if (sp.contains(key)) return sp.getBoolean(key, false);
        for (ProfileManager.UserProfile profile : ProfileManager.getAllProfiles(ctx)) {
            if (profileId.equals(profile.id)) return profile.isChild;
        }
        return false;
    }

    public static boolean setChildModeEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return false;
        synchronized (ChildModeManager.class) {
            return setChildModeEnabled(ctx, activeProfileId(ctx), enabled);
        }
    }

    public static boolean setChildModeEnabled(Context ctx, String profileId, boolean enabled) {
        if (ctx == null || profileId == null) return false;
        synchronized (ChildModeManager.class) {
            SharedPreferences.Editor edit = profilePrefs(ctx).edit()
                    .putBoolean(profileKey(profileId, KEY_ENABLED), enabled);
            // Turned on again later, Child Mode starts from the apps installed at that time.
            if (!enabled) edit.remove(profileKey(profileId, KEY_KNOWN_APPS));
            return edit.commit();
        }
    }

    /** Removes only this profile's restrictions; the shared parent PIN is preserved. */
    public static void clearProfileSettings(Context ctx, String profileId) {
        if (ctx == null || profileId == null) return;
        synchronized (ChildModeManager.class) {
            SharedPreferences sp = profilePrefs(ctx);
            sp.edit()
                    .remove(profileKey(profileId, KEY_ENABLED))
                    .remove(profileKey(profileId, KEY_LOCKED_APPS))
                    .remove(profileKey(profileId, KEY_HIDDEN_APPS))
                    .remove(profileKey(profileId, KEY_KNOWN_APPS))
                    .commit();
        }
    }

    /** Returns true while the active parent PIN is still the unchanged default. */
    public static boolean isDefaultPin(Context ctx) {
        return PinCredentialStore.isDefaultPin(ctx);
    }

    /** Stores a four-character parent PIN using a per-install salt and PBKDF2 hash. */
    public static void setPin(Context ctx, String pin) {
        PinCredentialStore.setPin(ctx, pin);
    }

    private static void postPinResult(Runnable action) {
        // Resolve the main looper lazily. Robolectric and non-UI callers may load this
        // manager from a thread without a prepared looper.
        new Handler(Looper.getMainLooper()).post(action);
    }

    /** Performs PIN derivation away from the UI thread, counting wrong entries in a row. */
    public static void verifyPinAsync(Context ctx, String entered, PinVerificationCallback callback) {
        if (ctx == null) {
            if (callback != null) callback.onResult(false);
            return;
        }
        Context appContext = ctx.getApplicationContext();
        PIN_EXECUTOR.execute(() -> {
            boolean valid = PinAttemptLimiter.remainingMs(appContext, System.currentTimeMillis()) == 0L
                    && PinCredentialStore.verifyPin(appContext, entered);
            if (valid) PinAttemptLimiter.reset(appContext);
            else if (PinAttemptLimiter.remainingMs(appContext, System.currentTimeMillis()) == 0L) {
                PinAttemptLimiter.recordFailure(appContext, System.currentTimeMillis());
            }
            postPinResult(() -> {
                if (callback != null) callback.onResult(valid);
            });
        });
    }

    /** Saves the new credential away from the UI thread and reports durable write success. */
    public static void setPinAsync(Context ctx, String pin, PinSaveCallback callback) {
        if (ctx == null) {
            if (callback != null) callback.onResult(false);
            return;
        }
        Context appContext = ctx.getApplicationContext();
        PIN_EXECUTOR.execute(() -> {
            boolean saved = PinCredentialStore.setPin(appContext, pin);
            postPinResult(() -> {
                if (callback != null) callback.onResult(saved);
            });
        });
    }

    /** Any switch away from an active Child Mode profile requires parent authorization.
     * This also prevents moving to a second child profile with weaker restrictions. */
    static boolean requiresParentPinToSwitch(boolean currentChildMode) {
        return currentChildMode;
    }

    public static boolean verifyPin(Context ctx, String entered) {
        return PinCredentialStore.verifyPin(ctx, entered);
    }

    public static boolean isAppLocked(Context ctx, String pkg) {
        if (ctx == null || pkg == null) return false;
        String profileId = activeProfileId(ctx);
        return isChildModeEnabled(ctx, profileId)
                && (getLockedApps(ctx, profileId).contains(pkg) || isAwaitingApproval(ctx, profileId, pkg));
    }

    /** Installed after Child Mode came on and not yet gone through by a parent: locked until it is. */
    static boolean isAwaitingApproval(Context ctx, String profileId, String pkg) {
        if (ctx == null || profileId == null || pkg == null) return false;
        Set<String> known = profilePrefs(ctx).getStringSet(profileKey(profileId, KEY_KNOWN_APPS), null);
        return known != null && !known.contains(pkg);
    }

    /** Takes the apps now installed as the starting point, once, so nothing in use is locked by surprise. */
    static void rememberInstalledApps(Context ctx, Set<String> installed) {
        if (ctx == null || installed == null || installed.isEmpty()) return;
        synchronized (ChildModeManager.class) {
            String profileId = activeProfileId(ctx);
            SharedPreferences sp = profilePrefs(ctx);
            String key = profileKey(profileId, KEY_KNOWN_APPS);
            if (sp.contains(key) || !isChildModeEnabled(ctx, profileId)) return;
            sp.edit().putStringSet(key, new HashSet<>(installed)).commit();
        }
    }

    /** A parent has gone through these apps and chosen which stay locked. */
    static void markAppsReviewed(Context ctx, String profileId, Set<String> reviewed) {
        if (ctx == null || profileId == null || reviewed == null) return;
        synchronized (ChildModeManager.class) {
            SharedPreferences sp = profilePrefs(ctx);
            String key = profileKey(profileId, KEY_KNOWN_APPS);
            Set<String> known = sp.getStringSet(key, null);
            if (known == null) return;
            Set<String> updated = new HashSet<>(known);
            updated.addAll(reviewed);
            sp.edit().putStringSet(key, updated).commit();
        }
    }

    public static void setAppLocked(Context ctx, String pkg, boolean locked) {
        if (ctx == null || pkg == null) return;
        synchronized (ChildModeManager.class) {
            String profileId = activeProfileId(ctx);
            updatePackageMembership(profilePrefs(ctx), profileId, KEY_LOCKED_APPS, pkg, locked);
        }
    }

    public static Set<String> getLockedApps(Context ctx) {
        return ctx == null ? new HashSet<>() : getLockedApps(ctx, activeProfileId(ctx));
    }

    static Set<String> getLockedApps(Context ctx, String profileId) {
        if (ctx == null || profileId == null) return new HashSet<>();
        synchronized (ChildModeManager.class) {
            return new HashSet<>(profilePrefs(ctx).getStringSet(
                    profileKey(profileId, KEY_LOCKED_APPS), new HashSet<>()));
        }
    }

    public static boolean isAppHidden(Context ctx, String pkg) {
        if (ctx == null || pkg == null) return false;
        String profileId = activeProfileId(ctx);
        return isChildModeEnabled(ctx, profileId) && getHiddenApps(ctx, profileId).contains(pkg);
    }

    public static void setAppHidden(Context ctx, String pkg, boolean hidden) {
        if (ctx == null || pkg == null) return;
        synchronized (ChildModeManager.class) {
            String profileId = activeProfileId(ctx);
            updatePackageMembership(profilePrefs(ctx), profileId, KEY_HIDDEN_APPS, pkg, hidden);
        }
    }

    public static Set<String> getHiddenApps(Context ctx) {
        return ctx == null ? new HashSet<>() : getHiddenApps(ctx, activeProfileId(ctx));
    }

    static Set<String> getHiddenApps(Context ctx, String profileId) {
        if (ctx == null || profileId == null) return new HashSet<>();
        synchronized (ChildModeManager.class) {
            return new HashSet<>(profilePrefs(ctx).getStringSet(
                    profileKey(profileId, KEY_HIDDEN_APPS), new HashSet<>()));
        }
    }

    private static void updatePackageMembership(SharedPreferences preferences, String profileId,
                                                String keyName, String packageName, boolean enabled) {
        String key = profileKey(profileId, keyName);
        Set<String> current = new HashSet<>(preferences.getStringSet(key, new HashSet<>()));
        Set<String> updated = updatedPackageSet(current, packageName, enabled);
        preferences.edit().putStringSet(key, updated).commit();
    }

    /** Saves the complete pending app policy for the profile in one durable write. */
    static boolean replaceAppPolicyPackages(Context ctx, String profileId, boolean hidden, Set<String> selected) {
        if (ctx == null || profileId == null || profileId.trim().isEmpty() || selected == null) return false;
        synchronized (ChildModeManager.class) {
            Set<String> safe = new HashSet<>();
            String ownPackage = ctx.getPackageName();
            for (String packageName : selected) {
                if (packageName != null && !packageName.trim().isEmpty()
                        && !packageName.equals(ownPackage)) safe.add(packageName);
            }
            String key = profileKey(profileId, hidden ? KEY_HIDDEN_APPS : KEY_LOCKED_APPS);
            return profilePrefs(ctx).edit().putStringSet(key, safe).commit();
        }
    }

    static boolean addAppPolicyPackage(Set<String> seenPackages, String packageName, String ownPackage) {
        if (seenPackages == null || packageName == null || packageName.trim().isEmpty()
                || packageName.equals(ownPackage)) return false;
        return seenPackages.add(packageName);
    }

    static Set<String> updatedPackageSet(Set<String> current, String packageName, boolean enabled) {
        Set<String> updated = current == null ? new HashSet<>() : new HashSet<>(current);
        if (packageName != null) {
            if (enabled) updated.add(packageName); else updated.remove(packageName);
        }
        return updated;
    }

    private static void verifyPinAttempt(Context ctx, AlertDialog[] dialogHolder,
            StringBuilder pinBuilder, Runnable updateDots, boolean[] verificationPending,
            PinCallback callback) {
        if (verificationPending[0] || pinBuilder.length() != 4) return;
        if (showPinWait(ctx)) {
            pinBuilder.setLength(0);
            updateDots.run();
            return;
        }
        verificationPending[0] = true;
        String candidate = pinBuilder.toString();
        verifyPinAsync(ctx, candidate, valid -> {
            verificationPending[0] = false;
            if (dialogHolder[0] == null || !dialogHolder[0].isShowing()) return;
            if (valid) {
                dialogHolder[0].dismiss();
                if (callback != null) callback.onSuccess();
            } else {
                if (!showPinWait(ctx)) TvFeedback.show(ctx, R.string.incorrect_pin, Toast.LENGTH_SHORT);
                pinBuilder.setLength(0);
                updateDots.run();
            }
        });
    }

    /** Says how long to wait after too many wrong entries; false when another try is allowed now. */
    private static boolean showPinWait(Context ctx) {
        long left = PinAttemptLimiter.remainingMs(ctx, System.currentTimeMillis());
        if (left <= 0L) return false;
        TvFeedback.show(ctx, ctx.getString(R.string.pin_wait, (int) ((left + 999L) / 1000L)), Toast.LENGTH_LONG);
        return true;
    }

    /**
     * Shows a TV-friendly 4-digit PIN dialog with a numeric keypad operable by remote control.
     */
    public static void promptPin(Context ctx, String title, String subtitle, PinCallback callback) {
        float density = ctx.getResources().getDisplayMetrics().density;
        Typeface outfit = ctx.getResources().getFont(R.font.inter);

        AlertDialog[] dialogHolder = new AlertDialog[1];
        StringBuilder pinBuilder = new StringBuilder();

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding((int) (28 * density), (int) (24 * density), (int) (28 * density), (int) (24 * density));

        // Background
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0181A22);
        bg.setCornerRadius(24 * density);
        bg.setStroke((int) (1.5f * density), 0x44FFFFFF);
        root.setBackground(bg);

        // Icon
        ImageView iconView = new ImageView(ctx);
        iconView.setImageResource(R.drawable.ic_lock);
        iconView.setColorFilter(0xFFF59E0B);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams((int) (38 * density), (int) (38 * density));
        icLp.bottomMargin = (int) (10 * density);
        root.addView(iconView, icLp);

        // Title
        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title != null ? title : ctx.getString(R.string.security_pin_title));
        tvTitle.setTextSize(19);
        tvTitle.setTextColor(0xFFFFFFFF);
        tvTitle.setTypeface(outfit, Typeface.BOLD);
        tvTitle.setGravity(Gravity.CENTER);
        root.addView(tvTitle);

        // Subtitle
        TextView tvSub = new TextView(ctx);
        tvSub.setText(subtitle != null ? subtitle : ctx.getString(R.string.pin_continue_prompt));
        tvSub.setTextSize(13);
        tvSub.setTextColor(0xB3FFFFFF);
        tvSub.setTypeface(outfit, Typeface.NORMAL);
        tvSub.setGravity(Gravity.CENTER);
        tvSub.setPadding(0, (int) (4 * density), 0, (int) (16 * density));
        root.addView(tvSub);

        // PIN Dots Display
        LinearLayout dotsRow = new LinearLayout(ctx);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER);
        dotsRow.setPadding(0, 0, 0, (int) (20 * density));

        TextView[] dots = new TextView[4];
        for (int i = 0; i < 4; i++) {
            TextView dot = new TextView(ctx);
            dot.setText("○");
            dot.setTextSize(26);
            dot.setTextColor(0x88FFFFFF);
            dot.setPadding((int) (10 * density), 0, (int) (10 * density), 0);
            dots[i] = dot;
            dotsRow.addView(dot);
        }
        root.addView(dotsRow);

        Runnable updateDots = () -> {
            for (int i = 0; i < 4; i++) {
                if (i < pinBuilder.length()) {
                    dots[i].setText("●");
                    dots[i].setTextColor(0xFFF59E0B);
                } else {
                    dots[i].setText("○");
                    dots[i].setTextColor(0x88FFFFFF);
                }
            }
        };
        boolean[] verificationPending = {false};

        // Keypad Grid (3 columns: 1-9, then Del, 0, OK)
        GridLayout grid = new GridLayout(ctx);
        grid.setColumnCount(3);
        grid.setAlignmentMode(GridLayout.ALIGN_BOUNDS);

        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK"};
        View firstKey = null;

        for (String k : keys) {
            Button btn = new Button(ctx);
            btn.setText(k);
            btn.setTextSize(18);
            btn.setTypeface(outfit, Typeface.BOLD);
            btn.setTextColor(0xFFFFFFFF);
            btn.setFocusable(true);
            btn.setClickable(true);

            StateListDrawable sld = new StateListDrawable();
            GradientDrawable f = new GradientDrawable();
            f.setColor(k.equals("OK") ? 0xFF10B981 : 0xFF38BDF8);
            f.setCornerRadius(14 * density);
            GradientDrawable u = new GradientDrawable();
            u.setColor(0x22FFFFFF);
            u.setCornerRadius(14 * density);
            u.setStroke((int) (1 * density), 0x33FFFFFF);
            sld.addState(new int[]{android.R.attr.state_focused}, f);
            sld.addState(new int[]{}, u);
            btn.setBackground(sld);

            btn.setOnFocusChangeListener((v, hasFocus) -> {
                btn.setTextColor(hasFocus ? 0xFF000000 : 0xFFFFFFFF);
                v.animate().scaleX(hasFocus ? 1.08f : 1.0f).scaleY(hasFocus ? 1.08f : 1.0f).setDuration(120).start();
            });

            btn.setOnClickListener(v -> {
                SoundEffects.playSelect();
                // Only prevent overlapping crypto work while this PIN is being checked.
                // PinAttemptLimiter decides separately when another try is allowed.
                if (verificationPending[0]) return;
                if (k.equals("⌫")) {
                    if (pinBuilder.length() > 0) {
                        pinBuilder.deleteCharAt(pinBuilder.length() - 1);
                        updateDots.run();
                    }
                } else if (k.equals("OK")) {
                    if (pinBuilder.length() == 4) {
                        verifyPinAttempt(ctx, dialogHolder, pinBuilder, updateDots,
                                verificationPending, callback);
                    } else {
                        TvFeedback.show(ctx, R.string.pin_four_digits, Toast.LENGTH_SHORT);
                    }
                } else {
                    if (pinBuilder.length() < 4) {
                        pinBuilder.append(k);
                        updateDots.run();
                        if (pinBuilder.length() == 4) {
                            // Auto-verify on 4th digit
                            verifyPinAttempt(ctx, dialogHolder, pinBuilder, updateDots,
                                    verificationPending, callback);
                        }
                    }
                }
            });

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = (int) (68 * density);
            glp.height = (int) (52 * density);
            glp.setMargins((int) (6 * density), (int) (6 * density), (int) (6 * density), (int) (6 * density));
            grid.addView(btn, glp);

            if (firstKey == null) firstKey = btn;
        }

        root.addView(grid);

        // Cancel Button
        Button btnCancel = new Button(ctx);
        btnCancel.setText(R.string.cancel_action);
        btnCancel.setTextSize(13);
        btnCancel.setTypeface(outfit, Typeface.NORMAL);
        btnCancel.setTextColor(0xAAFFFFFF);
        btnCancel.setBackgroundColor(Color.TRANSPARENT);
        btnCancel.setFocusable(true);
        btnCancel.setPadding(0, (int) (8 * density), 0, 0);
        btnCancel.setOnFocusChangeListener((v, hasFocus) -> {
            btnCancel.setTextColor(hasFocus ? 0xFFFFFFFF : 0xAAFFFFFF);
        });
        btnCancel.setOnClickListener(v -> {
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
            if (callback != null) callback.onCancelled();
        });
        root.addView(btnCancel);

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, R.style.Theme_TvHome_GlassDialog);
        builder.setView(root);
        AlertDialog dialog = builder.create();
        dialogHolder[0] = dialog;
        dialog.setOnCancelListener(d -> {
            if (callback != null) callback.onCancelled();
        });
        dialog.show();
        TvDialogStyle.applyCustom(dialog, ctx, 380, 0, 0.68f);

        if (firstKey != null) firstKey.requestFocus();
    }
}
