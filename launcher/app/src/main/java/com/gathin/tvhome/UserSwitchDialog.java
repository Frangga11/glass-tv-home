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
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        Typeface outfit = activity.getResources().getFont(R.font.inter);

        AlertDialog[] dialogHolder = new AlertDialog[1];

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (22 * density), (int) (20 * density), (int) (22 * density), (int) (20 * density));
        root.setClipChildren(false);
        root.setClipToPadding(false);

        root.setBackground(TvDialogStyle.createDialogSurface(activity));

        // Header Title
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        ImageView ivIcon = new ImageView(activity);
        ivIcon.setImageResource(R.drawable.ic_people);
        ivIcon.setColorFilter(TvUiTokens.TEXT_PRIMARY);
        header.addView(ivIcon, new LinearLayout.LayoutParams((int) (24 * density), (int) (24 * density)));

        LinearLayout headerTextCol = new LinearLayout(activity);
        headerTextCol.setOrientation(LinearLayout.VERTICAL);
        headerTextCol.setPadding((int) (10 * density), 0, 0, 0);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(R.string.switch_user_title);
        tvTitle.setTextSize(TvUiTokens.SECTION_TITLE_SP);
        tvTitle.setTextColor(TvUiTokens.TEXT_PRIMARY);
        tvTitle.setTypeface(outfit, Typeface.BOLD);
        headerTextCol.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText(R.string.switch_user_subtitle);
        tvSub.setTextSize(TvUiTokens.CARD_SUBTITLE_SP);
        tvSub.setTextColor(TvUiTokens.TEXT_SECONDARY);
        tvSub.setTypeface(outfit, Typeface.NORMAL);
        headerTextCol.addView(tvSub);

        header.addView(headerTextCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(header);

        // Divider
        View div1 = new View(activity);
        div1.setBackgroundColor(TvUiTokens.BORDER);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (1 * density));
        divLp.topMargin = (int) (14 * density);
        divLp.bottomMargin = (int) (14 * density);
        root.addView(div1, divLp);

        // Section 1: User Profiles
        TextView tvProfSec = new TextView(activity);
        tvProfSec.setText(R.string.switch_user_section);
        tvProfSec.setTextSize(TvUiTokens.SECTION_LABEL_SP);
        tvProfSec.setTextColor(TvUiTokens.TEXT_SECONDARY);
        tvProfSec.setTypeface(outfit, Typeface.BOLD);
        root.addView(tvProfSec);

        HorizontalScrollView profScroll = new HorizontalScrollView(activity);
        profScroll.setHorizontalScrollBarEnabled(false);
        profScroll.setClipChildren(false);
        profScroll.setClipToPadding(false);
        profScroll.setPadding(0, (int) (10 * density), 0, (int) (12 * density));

        LinearLayout profRow = new LinearLayout(activity);
        profRow.setOrientation(LinearLayout.HORIZONTAL);
        profRow.setGravity(Gravity.CENTER_VERTICAL);
        profRow.setClipChildren(false);
        profRow.setClipToPadding(false);

        List<ProfileManager.UserProfile> profiles = ProfileManager.getAllProfiles(activity);
        ProfileManager.UserProfile activeProfile = ProfileManager.getActiveProfile(activity);

        for (ProfileManager.UserProfile prof : profiles) {
            boolean isActive = prof.id.equals(activeProfile.id);

            LinearLayout itemCol = new LinearLayout(activity);
            itemCol.setOrientation(LinearLayout.VERTICAL);
            itemCol.setGravity(Gravity.CENTER_HORIZONTAL);
            itemCol.setFocusable(true);
            itemCol.setClickable(true);
            itemCol.setPadding((int) (8 * density), (int) (6 * density), (int) (8 * density), (int) (6 * density));

            GradientDrawable iBg = new GradientDrawable();
            iBg.setColor(isActive ? TvUiTokens.NAV_PROFILE_SELECTED : Color.TRANSPARENT);
            iBg.setCornerRadius(14 * density);
            if (isActive) iBg.setStroke((int) (1.5f * density), TvUiTokens.NAV_SELECTION_BORDER);
            itemCol.setBackground(iBg);

            // Avatar Frame with Ring
            FrameLayout aFrame = new FrameLayout(activity);
            int frameDim = (int) (60 * density);

            View ring = new View(activity);
            GradientDrawable ringBg = new GradientDrawable();
            ringBg.setShape(GradientDrawable.OVAL);
            ringBg.setColor(Color.TRANSPARENT);
            ringBg.setStroke((int) (3 * density), isActive ? TvUiTokens.NAV_SELECTION_BORDER : Color.TRANSPARENT);
            ring.setBackground(ringBg);
            aFrame.addView(ring, new FrameLayout.LayoutParams(frameDim, frameDim));

            boolean profileChildMode = ChildModeManager.isChildModeEnabled(activity, prof.id);
            ImageView aImg = new ImageView(activity);
            aImg.setImageDrawable(ProfileManager.getAvatarDrawable(activity, prof,
                    Math.round(48 * density), profileChildMode));
            int imgDim = (int) (48 * density);
            aFrame.addView(aImg, new FrameLayout.LayoutParams(imgDim, imgDim, Gravity.CENTER));

            itemCol.addView(aFrame, new LinearLayout.LayoutParams(frameDim, frameDim));

            TextView tvName = new TextView(activity);
            tvName.setText(prof.name + (profileChildMode ? activity.getString(R.string.child_mode_suffix) : ""));
            tvName.setTextSize(TvUiTokens.CARD_SUBTITLE_SP);
            tvName.setTextColor(isActive ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY);
            tvName.setTypeface(outfit, isActive ? Typeface.BOLD : Typeface.NORMAL);
            tvName.setPadding(0, (int) (6 * density), 0, 0);
            tvName.setSingleLine(true);
            tvName.setEllipsize(android.text.TextUtils.TruncateAt.END);
            itemCol.addView(tvName);
            if (isActive) {
                TextView activeLabel = new TextView(activity);
                activeLabel.setText(R.string.active_label);
                activeLabel.setTextSize(TvUiTokens.METADATA_SP);
                activeLabel.setTextColor(TvUiTokens.ACCENT_SECTION);
                activeLabel.setTypeface(outfit, Typeface.BOLD);
                activeLabel.setPadding(0, (int) (3 * density), 0, 0);
                itemCol.addView(activeLabel);
            }

            itemCol.setSelected(isActive);
            itemCol.setBackground(TvFocusIndicator.createSelectableRoundedStateBackground(
                    density, 14f, Color.TRANSPARENT, TvUiTokens.NAV_PROFILE_SELECTED,
                    TvUiTokens.SURFACE_FOCUSED, 0x00000000,
                    TvUiTokens.NAV_SELECTION_BORDER, TvUiTokens.SETTINGS_CURSOR));
            itemCol.setOnClickListener(v -> {
                SoundEffects.playSelect();
                if (isActive) {
                    TvFeedback.show(activity, activity.getString(R.string.profile_already_active, prof.name), Toast.LENGTH_SHORT);
                    return;
                }

                requestProfileSwitch(activity, prof, dialogHolder[0], null);
            });

            LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            iLp.setMarginEnd((int) (12 * density));
            profRow.addView(itemCol, iLp);
        }

        // Add Profile Button in Row
        LinearLayout addCol = new LinearLayout(activity);
        addCol.setOrientation(LinearLayout.VERTICAL);
        addCol.setGravity(Gravity.CENTER_HORIZONTAL);
        addCol.setFocusable(true);
        addCol.setClickable(true);
        addCol.setPadding((int) (12 * density), (int) (8 * density), (int) (12 * density), (int) (8 * density));

        GradientDrawable addBg = new GradientDrawable();
        addBg.setColor(TvUiTokens.SURFACE_IDLE);
        addBg.setCornerRadius(14 * density);
        addCol.setBackground(addBg);

        FrameLayout plusFrame = new FrameLayout(activity);
        int pfDim = (int) (52 * density);
        GradientDrawable pfBg = new GradientDrawable();
        pfBg.setShape(GradientDrawable.OVAL);
        pfBg.setColor(TvUiTokens.SURFACE);
        plusFrame.setBackground(pfBg);

        TextView tvPlus = new TextView(activity);
        tvPlus.setText("＋");
        tvPlus.setTextSize(TvUiTokens.SECTION_TITLE_SP);
        tvPlus.setTextColor(TvUiTokens.SETTINGS_CURSOR);
        tvPlus.setGravity(Gravity.CENTER);
        plusFrame.addView(tvPlus, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        addCol.addView(plusFrame, new LinearLayout.LayoutParams(pfDim, pfDim));

        TextView tvAddLbl = new TextView(activity);
        tvAddLbl.setText(R.string.add_user_label);
        tvAddLbl.setTextSize(TvUiTokens.CARD_SUBTITLE_SP);
        tvAddLbl.setTextColor(TvUiTokens.TEXT_SECONDARY);
        tvAddLbl.setTypeface(outfit, Typeface.NORMAL);
        tvAddLbl.setPadding(0, (int) (6 * density), 0, 0);
        addCol.addView(tvAddLbl);

        addCol.setBackground(TvFocusIndicator.createRoundedStateBackground(
                density, 14f, TvUiTokens.SURFACE_IDLE, TvUiTokens.SURFACE_FOCUSED,
                TvUiTokens.BORDER, TvUiTokens.SETTINGS_CURSOR));

        addCol.setOnClickListener(v -> {
            SoundEffects.playSelect();
            showAddProfileDialog(activity, density, () -> {
                if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                show(activity);
            });
        });

        profRow.addView(addCol);
        profScroll.addView(profRow);
        root.addView(profScroll);

        // Close / Batal Button
        Button btnClose = new Button(activity);
        btnClose.setText(R.string.close_label);
        btnClose.setTextSize(TvUiTokens.NAV_ITEM_TEXT_SP);
        btnClose.setTextColor(TvUiTokens.TEXT_SECONDARY);
        btnClose.setTypeface(outfit, Typeface.BOLD);
        btnClose.setFocusable(true);
        btnClose.setClickable(true);

        TvFocusIndicator.applyRoundedTextFocus(btnClose, density, 10f,
                TvUiTokens.SURFACE, TvUiTokens.SURFACE_FOCUSED, TvUiTokens.BORDER,
                TvUiTokens.SETTINGS_CURSOR, TvUiTokens.TEXT_SECONDARY, TvUiTokens.TEXT_PRIMARY, 1.0f);

        btnClose.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
        });

        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (TvUiTokens.MIN_DPAD_TARGET_DP * density));
        root.addView(btnClose, btnLp);

        AlertDialog.Builder builder = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
        builder.setView(root);
        AlertDialog dialog = builder.create();
        dialogHolder[0] = dialog;
        dialog.setOnDismissListener(d -> {
            if (onDismiss != null && !activity.isFinishing() && !activity.isDestroyed()) {
                onDismiss.run();
            }
        });
        dialog.show();

        TvDialogStyle.applyCustom(dialog, activity, 580, 0, 0.68f);

        int activeIndex = ProfileManager.indexOfProfile(profiles, activeProfile.id);
        if (activeIndex < 0) activeIndex = 0;
        View activeCard = profRow.getChildAt(activeIndex);
        if (activeCard != null) activeCard.requestFocus();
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
