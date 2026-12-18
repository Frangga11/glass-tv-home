package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Single-owner DPAD state machine for the live standby widget editor. */
final class StandbyWidgetEditor {
    private StandbyWidgetEditor() { }

    static void show(Activity activity, FrameLayout host, View widget, float density,
                     Runnable reapply, Runnable onClose) {
        if (activity == null || host == null || widget == null
                || !(host.getParent() instanceof ViewGroup)) return;

        final ViewGroup originalParent = (ViewGroup) host.getParent();
        final int originalIndex = originalParent.indexOfChild(host);
        final ViewGroup.LayoutParams originalParams = host.getLayoutParams();
        final float startX = widget.getTranslationX();
        final float startY = widget.getTranslationY();
        final float step = Math.max(4f, 12f * density);
        final SharedPreferences prefs = activity.getSharedPreferences(
                "standby_prefs", Activity.MODE_PRIVATE);

        final boolean[] finished = {false};
        final int[] mode = {0}; // 0 = move widget, 1 = choose action
        final int[] selectedAction = {0};
        final TextView[] actionViews = new TextView[3];
        final LinearLayout[] keyHints = new LinearLayout[1];
        final Runnable[] cancel = {null};
        final Runnable[] perform = {null};

        Dialog dialog = new Dialog(activity) {
            @Override
            public boolean dispatchKeyEvent(KeyEvent event) {
                if (finished[0]) return true;
                if (event.getAction() != KeyEvent.ACTION_DOWN) return true;
                int key = event.getKeyCode();
                if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) {
                    if (cancel[0] != null) cancel[0].run();
                    return true;
                }
                if (mode[0] == 0) {
                    float maxX = Math.max(0f, host.getWidth() - widget.getWidth());
                    float maxY = Math.max(0f, host.getHeight() - widget.getHeight());
                    float x = widget.getTranslationX();
                    float y = widget.getTranslationY();
                    if (key == KeyEvent.KEYCODE_DPAD_LEFT) x -= step;
                    else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) x += step;
                    else if (key == KeyEvent.KEYCODE_DPAD_UP) y -= step;
                    else if (key == KeyEvent.KEYCODE_DPAD_DOWN) y += step;
                    else if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
                        mode[0] = 1;
                        renderActionSelection(actionViews, selectedAction[0], density);
                        showKeys(keyHints[0], 1, density);
                    }
                    widget.setTranslationX(Math.max(0f, Math.min(maxX, x)));
                    widget.setTranslationY(Math.max(0f, Math.min(maxY, y)));
                    host.findViewWithTag("standby_widget_editor").invalidate();
                    return true;
                }
                if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    int delta = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                    selectedAction[0] = (selectedAction[0] + delta + actionViews.length)
                            % actionViews.length;
                    renderActionSelection(actionViews, selectedAction[0], density);
                } else if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                    mode[0] = 0;
                    renderActionSelection(actionViews, -1, density);
                    showKeys(keyHints[0], 0, density);
                    host.findViewWithTag("standby_widget_editor").invalidate();
                } else if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
                    if (perform[0] != null) perform[0].run();
                }
                return true;
            }
        };

        FrameLayout windowRoot = new FrameLayout(activity);
        windowRoot.setTag("standby_widget_root");
        windowRoot.setFocusable(true);
        windowRoot.setFocusableInTouchMode(true);
        windowRoot.setBackgroundColor(Color.TRANSPARENT);
        dialog.setContentView(windowRoot);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);

        // The widget being moved is outlined: dashed while it moves, quiet while a button is chosen.
        Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(Math.max(1f, 2f * density));
        DashPathEffect dashes = new DashPathEffect(new float[]{10f * density, 6f * density}, 0f);
        FrameLayout overlay = new FrameLayout(activity) {
            @Override protected void dispatchDraw(Canvas canvas) {
                Rect bounds = new Rect(0, 0, widget.getWidth(), widget.getHeight());
                if (widget.getParent() != null && bounds.width() > 0) {
                    try {
                        host.offsetDescendantRectToMyCoords(widget, bounds);
                    } catch (IllegalArgumentException notInside) {
                        super.dispatchDraw(canvas);
                        return;
                    }
                    RectF box = new RectF(bounds);
                    box.offset(widget.getTranslationX(), widget.getTranslationY());
                    float pad = 8f * density;
                    box.inset(-pad, -pad);
                    boolean moving = mode[0] == 0;
                    outline.setColor(moving ? 0xE6FFFFFF : 0x59FFFFFF);
                    outline.setPathEffect(moving ? dashes : null);
                    canvas.drawRoundRect(box, 24f * density, 24f * density, outline);
                }
                super.dispatchDraw(canvas);
            }
        };
        overlay.setWillNotDraw(false);
        overlay.setTag("standby_widget_editor");
        overlay.setFocusable(false);
        overlay.setClickable(false);
        overlay.setBackgroundColor(0x1F000000);

        // Top: what this is, and what each key does now, as chips like the settings footer.
        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setGravity(Gravity.CENTER_HORIZONTAL);
        top.setPadding(Math.round(20*density), Math.round(12*density), Math.round(20*density), Math.round(12*density));
        top.setBackground(SettingsRows.panel(activity, top, density));
        top.setClipToOutline(true);
        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        ImageView titleIcon = SettingsRows.glyph(activity, R.drawable.ic_move);
        titleRow.addView(titleIcon, new LinearLayout.LayoutParams(Math.round(20*density), Math.round(20*density)));
        TextView title = new TextView(activity);
        title.setText(R.string.widget_editor_title);
        title.setTextColor(TvUiTokens.TEXT_PRIMARY);
        title.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
        title.setTypeface(activity.getResources().getFont(R.font.inter), Typeface.BOLD);
        title.setPadding(Math.round(10*density), 0, 0, 0);
        titleRow.addView(title);
        top.addView(titleRow);
        LinearLayout hints = new LinearLayout(activity);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        hints.setPadding(0, Math.round(8*density), 0, 0);
        keyHints[0] = hints;
        top.addView(hints);
        showKeys(hints, 0, density);
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        topLp.topMargin = Math.round(24*density);
        overlay.addView(top, topLp);

        // Bottom: three capsules with their icons, in the settings popup's glass.
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        actions.setPadding(Math.round(10*density), Math.round(10*density),
                Math.round(10*density), Math.round(10*density));
        actions.setBackground(SettingsRows.panel(activity, actions, density));
        actions.setClipToOutline(true);
        int[] labels = {R.string.widget_editor_save, R.string.widget_editor_cancel, R.string.widget_editor_reset};
        int[] icons = {R.drawable.ic_check, R.drawable.ic_close, R.drawable.ic_restart};
        Typeface font = activity.getResources().getFont(R.font.inter);
        for (int i = 0; i < labels.length; i++) {
            TextView button = new TextView(activity);
            actionViews[i] = button;
            button.setText(labels[i]);
            button.setTextColor(TvUiTokens.TEXT_PRIMARY);
            button.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            button.setTypeface(font, Typeface.BOLD);
            button.setGravity(Gravity.CENTER);
            android.graphics.drawable.Drawable glyph = activity.getDrawable(icons[i]).mutate();
            glyph.setTint(TvUiTokens.TEXT_PRIMARY);
            int size = Math.round(16*density);
            glyph.setBounds(0, 0, size, size);
            button.setCompoundDrawablesRelative(glyph, null, null, null);
            button.setCompoundDrawablePadding(Math.round(8*density));
            button.setMinWidth(Math.round(116*density));
            button.setPadding(Math.round(18*density), 0, Math.round(20*density), 0);
            // Focus only shows the cursor: every key still goes through this dialog's own handler.
            button.setFocusable(true);
            button.setClickable(false);
            button.setDefaultFocusHighlightEnabled(false);
            button.setBackground(SettingsRows.capsule(activity, density, TvUiTokens.NAV_ROW_RADIUS_DP));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, Math.round(TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP*density));
            if (i > 0) lp.leftMargin = Math.round(10*density);
            actions.addView(button, lp);
        }
        FrameLayout.LayoutParams actionsLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        actionsLp.bottomMargin = Math.round(28*density);
        overlay.addView(actions, actionsLp);

        cancel[0] = () -> {
            if (finished[0]) return;
            finished[0] = true;
            widget.setTranslationX(startX);
            widget.setTranslationY(startY);
            dialog.dismiss();
        };
        perform[0] = () -> {
            if (finished[0]) return;
            if (selectedAction[0] == 0) {
                float maxX = Math.max(0f, host.getWidth() - widget.getWidth());
                float maxY = Math.max(0f, host.getHeight() - widget.getHeight());
                float x = maxX <= 0f ? 0f : clamp(widget.getTranslationX() / maxX);
                float y = maxY <= 0f ? 0f : clamp(widget.getTranslationY() / maxY);
                if (!prefs.edit().putFloat("widget_x", x).putFloat("widget_y", y).commit()) return;
                finished[0] = true;
                dialog.dismiss();
                if (reapply != null) reapply.run();
            } else if (selectedAction[0] == 1) {
                cancel[0].run();
            } else {
                float maxX = Math.max(0f, host.getWidth() - widget.getWidth());
                float maxY = Math.max(0f, host.getHeight() - widget.getHeight());
                // Back to where this shape belongs: Linear low in the middle, Column at the right, and so on.
                float[] home = StandbyWidgetLayoutController.defaultPosition(prefs.getString("widget_layout",
                        StandbyWidgetLayoutController.COMPACT), maxX, density);
                widget.setTranslationX(maxX * home[0]);
                widget.setTranslationY(maxY * home[1]);
                mode[0] = 0;
                renderActionSelection(actionViews, -1, density);
                showKeys(keyHints[0], 0, density);
                overlay.invalidate();
            }
        };

        dialog.setOnDismissListener(ignored -> {
            if (overlay.getParent() instanceof ViewGroup) {
                ((ViewGroup) overlay.getParent()).removeView(overlay);
            }
            if (host.getParent() instanceof ViewGroup) {
                ((ViewGroup) host.getParent()).removeView(host);
            }
            int index = Math.max(0, Math.min(originalIndex, originalParent.getChildCount()));
            originalParent.addView(host, index, originalParams);
            if (onClose != null) onClose.run();
        });

        // Reparent the actual standby view, preserving its photo, data bindings and child state.
        originalParent.removeView(host);
        windowRoot.addView(host, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        host.addView(overlay, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
        windowRoot.post(windowRoot::requestFocus);
    }

    private static void renderActionSelection(TextView[] actions, int selected, float density) {
        for (int i = 0; i < actions.length; i++) {
            TextView action = actions[i];
            if (action == null) continue;
            if (i == selected) action.requestFocus();
        }
        // Back to moving: the cursor leaves the buttons.
        if (selected < 0 && actions[0] != null) {
            View root = actions[0].getRootView().findViewWithTag("standby_widget_root");
            if (root != null) root.requestFocus();
        }
    }

    /** {@code mode} 0: moving the widget; 1: choosing a button. */
    private static void showKeys(LinearLayout hints, int mode, float density) {
        if (hints == null) return;
        hints.removeAllViews();
        android.content.Context ctx = hints.getContext();
        Typeface font = ctx.getResources().getFont(R.font.inter);
        int[][] pairs = mode == 0
                ? new int[][]{{R.string.key_arrows, R.string.widget_editor_hint_move},
                        {R.string.key_ok, R.string.widget_editor_hint_buttons},
                        {R.string.key_back, R.string.widget_editor_hint_cancel}}
                : new int[][]{{R.string.key_left_right, R.string.hint_choose},
                        {R.string.key_ok, R.string.widget_editor_hint_run},
                        {R.string.key_up_down, R.string.widget_editor_hint_back_to_move}};
        for (int[] pair : pairs) {
            TextView key = new TextView(ctx);
            key.setText(pair[0]);
            key.setTextColor(TvUiTokens.TEXT_PRIMARY);
            key.setTextSize(TvUiTokens.SETTINGS_HINT_SP);
            key.setTypeface(font, Typeface.NORMAL);
            key.setIncludeFontPadding(false);
            key.setPadding(Math.round(7*density), Math.round(3*density), Math.round(7*density), Math.round(3*density));
            GradientDrawable cap = new GradientDrawable();
            cap.setCornerRadius(6*density);
            cap.setColor(TvUiTokens.SETTINGS_SELECTED);
            key.setBackground(cap);
            LinearLayout.LayoutParams keyLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            keyLp.setMarginStart(Math.round((hints.getChildCount() == 0 ? 0 : 16) * density));
            hints.addView(key, keyLp);
            TextView meaning = new TextView(ctx);
            meaning.setText(pair[1]);
            meaning.setTextColor(TvUiTokens.TEXT_SECONDARY);
            meaning.setTextSize(TvUiTokens.SETTINGS_HINT_SP);
            meaning.setTypeface(font, Typeface.NORMAL);
            meaning.setPadding(Math.round(7*density), 0, 0, 0);
            hints.addView(meaning);
        }
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
