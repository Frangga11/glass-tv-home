package com.gathin.tvhome;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.view.Window;
import android.view.WindowManager;

import java.util.List;

/**
 * Fast floating TV popup for switching user profiles and managing Child Mode.
 * Triggered from top bar Candy/User button.
 */
public final class UserSwitchDialog {

    public static void show(MainActivity activity) {
        show(activity, null);
    }

    public static void show(MainActivity activity, Runnable onDismiss) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        SoundEffects.playSelect();

        float density = activity.getResources().getDisplayMetrics().density;
        Typeface outfit = activity.getResources().getFont(R.font.inter);
        AlertDialog[] dialogHolder = new AlertDialog[1];

        // A caret over the panel points at the Profile capsule it opened from.
        LinearLayout window = new LinearLayout(activity);
        window.setOrientation(LinearLayout.VERTICAL);
        window.setClipChildren(false);
        window.setClipToPadding(false);
        View caret = new View(activity);
        caret.setTag("profile.caret");
        caret.setBackground(new CaretDrawable(density));
        window.addView(caret, new LinearLayout.LayoutParams(px(density, 22), px(density, 10)));

        // One sheet of the settings popup's glass.
        LinearLayout root = new LinearLayout(activity);
        root.setTag("profile.popup");
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(px(density, 18), px(density, 14), px(density, 18), px(density, 16));
        root.setBackground(SettingsRows.panel(activity, root, density));
        root.setClipToOutline(true);
        window.addView(root, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(SettingsRows.glyph(activity, R.drawable.ic_person),
                new LinearLayout.LayoutParams(px(density, 20), px(density, 20)));
        TextView tvTitle = new TextView(activity);
        tvTitle.setText(R.string.switch_user_title);
        tvTitle.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
        tvTitle.setTextColor(TvUiTokens.TEXT_PRIMARY);
        tvTitle.setTypeface(outfit, Typeface.BOLD);
        tvTitle.setPadding(px(density, 10), 0, 0, 0);
        header.addView(tvTitle);
        root.addView(header);

        LinearLayout profRow = new LinearLayout(activity);
        profRow.setOrientation(LinearLayout.HORIZONTAL);
        profRow.setClipChildren(false);
        profRow.setClipToPadding(false);
        profRow.setPadding(0, px(density, 12), 0, 0);

        List<ProfileManager.UserProfile> profiles = ProfileManager.getAllProfiles(activity);
        ProfileManager.UserProfile activeProfile = ProfileManager.getActiveProfile(activity);
        for (ProfileManager.UserProfile prof : profiles) {
            boolean isActive = prof.id.equals(activeProfile.id);
            boolean profileChildMode = ChildModeManager.isChildModeEnabled(activity, prof.id);
            ImageView aImg = new ImageView(activity);
            aImg.setImageDrawable(ProfileManager.getAvatarDrawable(activity, prof,
                    Math.round(48 * density), profileChildMode));
            LinearLayout itemCol = tile(activity, density, outfit, "profile.switch." + prof.id, aImg,
                    prof.name, isActive);
            itemCol.setContentDescription(prof.name + (profileChildMode ? activity.getString(R.string.child_mode_suffix) : "")
                    + (isActive ? ", " + activity.getString(R.string.active_label) : ""));
            if (isActive) {
                // The profile in use is lit, as a chosen row is in Settings; the blue edge is only the cursor.
                TextView activeLabel = new TextView(activity);
                activeLabel.setText(R.string.active_label);
                activeLabel.setTextSize(TvUiTokens.SETTINGS_EYEBROW_SP);
                activeLabel.setTextColor(TvUiTokens.ACCENT_SECTION);
                activeLabel.setTypeface(outfit, Typeface.BOLD);
                activeLabel.setPadding(0, px(density, 2), 0, 0);
                itemCol.addView(activeLabel);
            }
            itemCol.setSelected(isActive);
            itemCol.setOnClickListener(v -> {
                SoundEffects.playSelect();
                if (isActive) {
                    TvFeedback.show(activity, activity.getString(R.string.profile_already_active, prof.name), Toast.LENGTH_SHORT);
                    return;
                }
                requestProfileSwitch(activity, prof, dialogHolder[0], null);
            });
            profRow.addView(itemCol, tileLp(density, profRow));
        }

        ImageView plus = SettingsRows.glyph(activity, R.drawable.ic_plus);
        plus.setPadding(px(density, 10), px(density, 10), px(density, 10), px(density, 10));
        LinearLayout addCol = tile(activity, density, outfit, "profile.switch.add", plus,
                activity.getString(R.string.add_user_label), false);
        addCol.setOnClickListener(v -> {
            SoundEffects.playSelect();
            showAddProfileDialog(activity, density, () -> {
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                show(activity, onDismiss);
            });
        });
        profRow.addView(addCol, tileLp(density, profRow));
        root.addView(profRow);

        // Under the profiles: the watch timer, with what it is set to.
        LinearLayout timer = SettingsRows.buildCardRow(activity, density, outfit, "profile.watch-timer",
                activity.getString(R.string.watch_timer_title), null,
                () -> WatchTimerSettings.summary(activity), () -> openTimer(activity));
        timer.setMinimumHeight(px(density, 48));
        LinearLayout.LayoutParams timerLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        timerLp.topMargin = px(density, 10);
        root.addView(timer, timerLp);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
        builder.setView(window);
        AlertDialog dialog = builder.create();
        dialogHolder[0] = dialog;
        dialog.setOnDismissListener(d -> {
            if (onDismiss != null && !activity.isFinishing() && !activity.isDestroyed()) {
                onDismiss.run();
            }
        });
        // Back from the timer popup: the row says what the timer is now.
        dialog.setOnShowListener(d -> window.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
            if (hasFocus) SettingsRows.refreshValues(timer);
        }));
        dialog.show();
        TvDialogStyle.applyCustom(dialog, activity, 0, 0, 0.5f);
        Window w = dialog.getWindow();
        if (w != null) w.setLayout(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        anchorUnderProfile(activity, dialog, window, caret);

        int activeIndex = ProfileManager.indexOfProfile(profiles, activeProfile.id);
        if (activeIndex < 0) activeIndex = 0;
        View activeCard = profRow.getChildAt(activeIndex);
        if (activeCard != null) activeCard.requestFocus();
    }

    /** Starts a timer, or shows the one running; the popup opens where the Profile popup does, above it. */
    private static void openTimer(MainActivity activity) {
        AlertDialog timer = WatchTimer.sessionEnd(activity) > System.currentTimeMillis()
                ? WatchTimerSettings.showRunning(activity) : WatchTimerSettings.startTimer(activity, null);
        if (timer != null) anchorUnderProfile(activity, timer, null, null);
    }

    /** Under the Profile capsule, centred on it, kept inside the screen; the caret points at the capsule. */
    static void anchorUnderProfile(MainActivity activity, android.app.Dialog dialog, View content, View caret) {
        View anchor = activity.findViewById(R.id.btnCandyBox);
        Window window = dialog.getWindow();
        if (anchor == null || window == null || !anchor.isShown()) return;
        float density = activity.getResources().getDisplayMetrics().density;
        int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        int centre = at[0] + anchor.getWidth() / 2;
        View measured = content != null ? content : window.getDecorView();
        measured.measure(View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int width = window.getAttributes().width > 0 ? window.getAttributes().width : measured.getMeasuredWidth();
        int edge = px(density, 24);
        int left = Math.max(edge, Math.min(screenWidth - edge - width, centre - width / 2));
        WindowManager.LayoutParams params = window.getAttributes();
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = left;
        params.y = at[1] + anchor.getHeight() + px(density, caret != null ? 4 : 14);
        window.setAttributes(params);
        if (caret != null) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) caret.getLayoutParams();
            lp.setMarginStart(Math.max(px(density, 20), centre - left - lp.width / 2));
            caret.setLayoutParams(lp);
        }
    }

    /** A profile or Add profile: picture over name, in the settings capsule with its cursor. */
    private static LinearLayout tile(MainActivity activity, float density, Typeface font, String tag,
                                     ImageView picture, String name, boolean active) {
        LinearLayout tile = new LinearLayout(activity);
        tile.setTag(tag);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setDefaultFocusHighlightEnabled(false);
        tile.setPadding(px(density, 8), px(density, 10), px(density, 8), px(density, 10));
        tile.setMinimumHeight(px(density, 104));
        tile.setBackground(SettingsRows.capsule(activity, density, TvUiTokens.NAV_ROW_RADIUS_DP));
        tile.addView(picture, new LinearLayout.LayoutParams(px(density, 48), px(density, 48)));
        TextView label = new TextView(activity);
        label.setText(name);
        label.setGravity(Gravity.CENTER);
        label.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        label.setTextColor(TvUiTokens.TEXT_PRIMARY);
        label.setTypeface(font, active ? Typeface.BOLD : Typeface.NORMAL);
        label.setMaxLines(2);
        label.setPadding(0, px(density, 8), 0, 0);
        tile.addView(label);
        return tile;
    }

    private static LinearLayout.LayoutParams tileLp(float density, LinearLayout row) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(density, 100), ViewGroup.LayoutParams.MATCH_PARENT);
        if (row.getChildCount() > 0) lp.setMarginStart(px(density, 10));
        return lp;
    }

    private static int px(float density, float dp) {
        return Math.round(dp * density);
    }

    /** The small point over the panel: a hairline caret in the panel's edge colour, lightly filled. */
    private static final class CaretDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint edge = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        CaretDrawable(float density) {
            fill.setColor(0x8C2C333B);
            edge.setColor(0x99DCE5ED);
            edge.setStyle(android.graphics.Paint.Style.STROKE);
            edge.setStrokeWidth(Math.max(1f, 1.2f * density));
            edge.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        }

        @Override public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            android.graphics.Path path = new android.graphics.Path();
            path.moveTo(b.left, b.bottom);
            path.lineTo(b.exactCenterX(), b.top + 1);
            path.lineTo(b.right, b.bottom);
            canvas.drawPath(path, fill);
            canvas.drawPath(path, edge);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** Centralized profile-switch policy shared by every profile entry point. */
    static void requestProfileSwitch(MainActivity activity, ProfileManager.UserProfile target,
                                     AlertDialog dialog, Runnable afterSwitch) {
        if (activity == null || target == null) return;
        ProfileManager.UserProfile current = ProfileManager.getActiveProfile(activity);
        if (current == null || target.id.equals(current.id)) return;

        boolean currentChildMode = ChildModeManager.isChildModeEnabled(activity, current.id);
        Runnable commitSwitch = () -> {
            switchProfile(activity, target, dialog);
            if (afterSwitch != null) afterSwitch.run();
        };
        if (ChildModeManager.requiresParentPinToSwitch(currentChildMode)) {
            ChildModeManager.promptPin(activity, activity.getString(R.string.verify_parent_pin_title),
                    activity.getString(R.string.switch_from_child_pin_prompt, target.name),
                    new ChildModeManager.PinCallback() {
                        @Override public void onSuccess() { commitSwitch.run(); }
                        @Override public void onCancelled() { }
                    });
        } else {
            commitSwitch.run();
        }
    }

    /** Parent PIN is required before any profile can be deleted. */
    static void requestDeleteProfile(MainActivity activity, String profileId, String profileName,
                                     Runnable afterDelete) {
        if (activity == null || profileId == null) return;
        ChildModeManager.promptPin(activity, activity.getString(R.string.parent_pin_delete_title),
                activity.getString(R.string.parent_pin_delete_message, profileName),
                new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        SettingsSheet.question(activity, R.drawable.ic_trash,
                                activity.getString(R.string.delete_profile_title, profileName),
                                activity.getString(R.string.delete_profile_message),
                                activity.getString(R.string.delete_action), () -> {
                                    if (!ProfileManager.deleteProfile(activity, profileId)) {
                                        TvFeedback.show(activity, R.string.profile_delete_failed, Toast.LENGTH_LONG);
                                        return;
                                    }
                                    TvFeedback.show(activity, activity.getString(R.string.profile_deleted, profileName), Toast.LENGTH_SHORT);
                                    if (afterDelete != null) afterDelete.run();
                                    activity.reloadTiles();
                                    activity.updateTopBarUserIcon();
                                }).focusCancel().show(SettingsSheet.QUESTION_WIDTH_DP);
                    }
                    @Override public void onCancelled() { }
                });
    }

    static void switchProfile(MainActivity activity, ProfileManager.UserProfile prof, AlertDialog dialog) {
        if (activity == null || prof == null) return;
        if (!ProfileManager.setActiveProfile(activity, prof.id)) {
            TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
            return;
        }
        activity.reloadTiles();
        activity.updateTopBarUserIcon();
        TvFeedback.show(activity, activity.getString(R.string.profile_active_message, prof.name,
                ChildModeManager.isChildModeEnabled(activity, prof.id) ? activity.getString(R.string.child_mode_suffix) : ""),
                Toast.LENGTH_SHORT);
        if (dialog != null) dialog.dismiss();
    }

    public static void showAddProfileDialog(MainActivity activity, float density, Runnable onAdded) {
        SettingsSheet sheet = new SettingsSheet(activity, R.drawable.ic_plus, activity.getString(R.string.add_user_title),
                activity.getString(R.string.add_user_subtitle));
        EditText name = sheet.input(activity.getString(R.string.add_user_name_hint), null, 0);

        sheet.section(activity.getString(R.string.choose_avatar_label));
        LinearLayout avatars = new LinearLayout(activity);
        avatars.setPadding((int) (4 * density), (int) (2 * density), 0, (int) (12 * density));
        avatars.setClipChildren(false);
        avatars.setClipToPadding(false);
        int[] chosenAvatar = {0};
        View[] rings = new View[ProfileManager.AVATAR_NAMES.length];
        int frameSize = (int) (52 * density);
        int pictureSize = (int) (42 * density);
        for (int i = 0; i < rings.length; i++) {
            final int index = i;
            FrameLayout frame = new FrameLayout(activity);
            frame.setFocusable(true);
            frame.setClickable(true);
            frame.setContentDescription(ProfileManager.AVATAR_NAMES[index]);
            GradientDrawable ring = new GradientDrawable();
            ring.setShape(GradientDrawable.OVAL);
            ring.setStroke((int) (2.5f * density), TvUiTokens.NAV_SELECTION_BORDER);
            rings[index] = new View(activity);
            rings[index].setBackground(ring);
            rings[index].setVisibility(index == 0 ? View.VISIBLE : View.GONE);
            frame.addView(rings[index], new FrameLayout.LayoutParams(frameSize, frameSize));
            ImageView picture = new ImageView(activity);
            picture.setImageResource(ProfileManager.getAvatarResId(index));
            frame.addView(picture, new FrameLayout.LayoutParams(pictureSize, pictureSize, Gravity.CENTER));
            // Draw above the avatar image so the focus ring remains visible at every edge.
            TvFocusIndicator.attachAvatarFocusRing(frame, frameSize, density);
            frame.setOnClickListener(v -> {
                SoundEffects.playSelect();
                chosenAvatar[0] = index;
                for (int k = 0; k < rings.length; k++) rings[k].setVisibility(k == index ? View.VISIBLE : View.GONE);
            });
            LinearLayout.LayoutParams frameLp = new LinearLayout.LayoutParams(frameSize, frameSize);
            frameLp.setMarginEnd((int) (12 * density));
            avatars.addView(frame, frameLp);
        }
        sheet.view(avatars);

        boolean[] child = {false};
        sheet.toggle("profile.new.child", R.drawable.ic_shield_child, activity.getString(R.string.child_profile_checkbox),
                activity.getString(R.string.child_profile_summary), false, on -> child[0] = on);

        sheet.cancel(activity.getString(R.string.cancel_action));
        sheet.primary(activity.getString(R.string.save_action), () -> {
            String newName = name.getText().toString().trim();
            if (newName.isEmpty()) {
                name.setError(activity.getString(R.string.user_name_required));
                name.requestFocus();
                return;
            }
            if (ProfileManager.addProfile(activity, newName, chosenAvatar[0], child[0]) == null) {
                TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
                return;
            }
            TvFeedback.show(activity, activity.getString(R.string.profile_created, newName), Toast.LENGTH_SHORT);
            sheet.dialog.dismiss();
            if (onAdded != null) onAdded.run();
            if (child[0] && ChildModeManager.isDefaultPin(activity)) {
                ModernSettingsDialog.showNewPinDialog(activity, R.string.new_pin_required_message, null, null);
            }
        });
        sheet.show(SettingsSheet.LIST_WIDTH_DP);
    }
}
