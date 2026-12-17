package com.gathin.tvhome;

import android.app.AlertDialog;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * The launcher's own settings: categories on the left, the controls of one category on the right.
 *
 * Every control is built by {@link #buildRow}, so all capsules share one height, padding and type
 * scale (the SETTINGS_ tokens). A row carries its search id as its tag, and shows its current value on
 * the right whenever there is one.
 */
public final class ModernSettingsDialog {

    private static final int TAB_PROFILE = NavigationState.TAB_PROFILE;
    private static final int TAB_HOME_SCREEN = NavigationState.TAB_HOME_SCREEN;
    private static final int TAB_APPEARANCE = NavigationState.TAB_APPEARANCE;
    private static final int TAB_PRAYER = NavigationState.TAB_PRAYER;
    private static final int TAB_GENERAL = NavigationState.TAB_GENERAL;
    private static final int TAB_STANDBY = NavigationState.TAB_STANDBY;
    private static final int TAB_DEVICE_SETTINGS = NavigationState.TAB_DEVICE_SETTINGS;

    private static final int STANDBY_GENERAL = 0;
    private static final int STANDBY_PHOTOS = 1;
    private static final int STANDBY_LAYOUT = 2;
    private static final int STANDBY_ANDROID = 3;

    /** The Profile category is a front page with three pages behind it; Back returns to the front. */
    private static final int PROFILE_MAIN = 0;
    private static final int PROFILE_AVATAR = 1;
    private static final int PROFILE_LIST = 2;
    private static final int PROFILE_PARENTAL = 3;
    /** The front-page row that leads to each page. */
    static final String[] PROFILE_PAGE_ROWS = {null, "profile.avatars", "profile.list", "profile.parental"};

    private static Runnable sDpadLeftTarget;
    private static final View.OnKeyListener LEFT_TO_CATEGORIES = (v, keyCode, event) -> {
        if (event.getAction() != KeyEvent.ACTION_DOWN || keyCode != KeyEvent.KEYCODE_DPAD_LEFT
                || sDpadLeftTarget == null) return false;
        sDpadLeftTarget.run();
        return true;
    };
    private static WeakReference<MainActivity> sSettingsHost;
    private static WeakReference<AlertDialog> sSettingsDialog;
    private static WeakReference<TextView> sSettingsNetworkStatus;
    private static WeakReference<LinearLayout> sSettingsRightContent;
    private static WeakReference<ScrollView> sSettingsRightScroll;
    private static WeakReference<Runnable> sSettingsPaneRefresh;
    private static WeakReference<int[]> sSettingsActiveTab;
    private static WeakReference<View[]> sSettingsActiveSidebarView;
    private static final String PREF_SETTINGS_FOCUS_AREA = "settings_focus_area";
    private static final String PREF_SETTINGS_FOCUS_PATH = "settings_focus_path";
    private static final String PREF_SETTINGS_FOCUS_TAB = "settings_focus_tab";
    private static final String PREF_SETTINGS_FOCUS_SIGNATURE = "settings_focus_signature";
    private static final String PREF_SETTINGS_LEFT_SCROLL = "settings_left_scroll";

    private static String rightScrollKey(int tab) {
        return "settings_right_scroll_" + NavigationState.normalizeSettingsTab(tab);
    }

    private static boolean isDescendantOf(ViewGroup ancestor, View view) {
        if (ancestor == null || view == null) return false;
        View current = view;
        while (current != null) {
            if (current == ancestor) return true;
            ViewParent parent = current.getParent();
            current = parent instanceof View ? (View) parent : null;
        }
        return false;
    }

    private static String focusPath(ViewGroup ancestor, View target) {
        if (ancestor == null || target == null || target == ancestor) return null;
        ArrayList<Integer> reversed = new ArrayList<>();
        View current = target;
        while (current != ancestor) {
            ViewParent parent = current.getParent();
            if (!(parent instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) parent;
            int index = group.indexOfChild(current);
            if (index < 0) return null;
            reversed.add(index);
            current = group;
        }
        int[] indexes = new int[reversed.size()];
        for (int i = 0; i < reversed.size(); i++) {
            indexes[i] = reversed.get(reversed.size() - 1 - i);
        }
        return SettingsFocusPath.encode(indexes);
    }

    private static String focusSignature(View target) {
        if (target == null) return "";
        String label = "";
        if (target instanceof EditText) {
            CharSequence hint = ((EditText) target).getHint();
            if (hint != null) label = hint.toString();
        } else if (target instanceof TextView) {
            CharSequence text = ((TextView) target).getText();
            if (text != null) label = text.toString();
        }
        if (label.isEmpty() && target.getContentDescription() != null) {
            label = target.getContentDescription().toString();
        }
        if (label.length() > 160) label = label.substring(0, 160);
        return target.getClass().getName() + "#" + target.getId() + "#" + label;
    }

    /** Accepts the pre-search focus signature so existing saved focus paths survive this UI refresh. */
    private static String legacyFocusSignature(View target) {
        if (target == null) return "";
        String label = "";
        if (target instanceof EditText) {
            CharSequence hint = ((EditText) target).getHint();
            if (hint != null) label = hint.toString();
        } else if (target instanceof TextView) {
            CharSequence text = ((TextView) target).getText();
            if (text != null) label = text.toString();
        }
        if (label.length() > 160) label = label.substring(0, 160);
        return target.getClass().getName() + "#" + target.getId() + "#" + label;
    }

    private static View resolveLegacySidebarFocusPath(ViewGroup leftCol, View searchBox,
                                                          String encodedPath, String signature) {
        int[] indexes = SettingsFocusPath.decode(encodedPath);
        if (indexes == null || indexes.length == 0) return null;
        // The old sidebar began with Search. It now lives in the V06 header.
        if (indexes[0] == 0) {
            return signature != null && signature.equals(legacyFocusSignature(searchBox))
                    ? searchBox : null;
        }
        indexes[0]--;
        return resolveFocusPath(leftCol, SettingsFocusPath.encode(indexes), signature);
    }

    private static View resolveLegacyRightFocusPath(ViewGroup rightContent, int tab,
                                                      String encodedPath, String signature) {
        int[] indexes = SettingsFocusPath.decode(encodedPath);
        if (indexes == null || indexes.length == 0) return null;
        // V06 adds a non-focusable active-profile summary after the existing page title.
        if (NavigationState.normalizeSettingsTab(tab) == TAB_PROFILE && indexes[0] >= 1) {
            indexes[0]++;
        }
        return resolveFocusPath(rightContent, SettingsFocusPath.encode(indexes), signature);
    }

    private static View resolveFocusPath(ViewGroup root, String encodedPath, String signature) {
        int[] indexes = SettingsFocusPath.decode(encodedPath);
        if (root == null || indexes == null || signature == null || signature.isEmpty()) return null;
        View current = root;
        for (int index : indexes) {
            if (!(current instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) current;
            if (index < 0 || index >= group.getChildCount()) return null;
            current = group.getChildAt(index);
        }
        return current.isFocusable() && current.isEnabled() && current.isShown()
                && (signature.equals(focusSignature(current))
                || signature.equals(legacyFocusSignature(current))) ? current : null;
    }

    private static void collectFocusableAfter(ViewGroup parent, View after, List<View> result) {
        if (parent == null || after == null || result == null) return;
        boolean pastAnchor = false;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child == after) { pastAnchor = true; continue; }
            if (pastAnchor) collectFocusable(child, result);
        }
    }

    private static void collectFocusable(View view, List<View> result) {
        if (view == null || view.getVisibility() != View.VISIBLE || !view.isEnabled()) return;
        if (view.isFocusable()) { result.add(view); return; }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectFocusable(group.getChildAt(i), result);
            }
        }
    }

    private static View findFirstFocusableAfter(ViewGroup parent, View after) {
        if (parent == null || after == null) return null;
        boolean pastAnchor = false;
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if (child == after) { pastAnchor = true; continue; }
            if (!pastAnchor) continue;
            View found = findFirstFocusable(child);
            if (found != null) return found;
        }
        return null;
    }

    private static View findFirstFocusable(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE || !view.isEnabled()) return null;
        if (view.isFocusable()) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findFirstFocusable(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean focusRightPane(ViewGroup container) {
        if (container == null) return false;
        for (int i = 0; i < container.getChildCount(); i++) {
            View child = container.getChildAt(i);
            if (child.isFocusable() && child.getVisibility() == View.VISIBLE) {
                child.requestFocus();
                return true;
            }
            if (child instanceof ViewGroup) {
                if (focusRightPane((ViewGroup) child)) return true;
            }
        }
        return false;
    }

    private static void applyPopupTextShadow(View view, float density) {
        if (view instanceof EditText) return;
        if (view instanceof TextView) {
            ((TextView) view).setShadowLayer(0.85f * density, 0f,
                    0.35f * density, 0x60000000);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                applyPopupTextShadow(group.getChildAt(i), density);
            }
        }
    }

    public static void show(MainActivity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        SoundEffects.playSelect();

        float density = activity.getResources().getDisplayMetrics().density;
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        Typeface outfit = activity.getResources().getFont(R.font.inter);

        AlertDialog[] dialogHolder = new AlertDialog[1];
        android.content.SharedPreferences navigationPrefs = activity.getSharedPreferences(NavigationState.PREFS, Context.MODE_PRIVATE);
        int[] activeTab = new int[]{NavigationState.normalizeSettingsTab(navigationPrefs.getInt(NavigationState.SETTINGS_TAB, TAB_PROFILE))};
        int[] standbySubtab = new int[]{activity.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE)
                .getInt("settings_subtab", 0)};

        // Main Horizontal Container (2 Columns)
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        root.setPadding((int) (12 * density), (int) (8 * density), (int) (12 * density), (int) (8 * density));

        // Glass-only shell update. Existing geometry and all original white typography stay intact.
        root.setBackground(UniversalGlassMaterial.panel(activity, root, density, 24f,
                TvUiTokens.SHELL, TvUiTokens.BORDER));
        root.setClipToOutline(true);
        // Short pages must not shorten the popup.
        root.setMinimumHeight(TvDialogStyle.resolveHeightPx(dm.heightPixels, density, 580));

        // --- LEFT COLUMN: Sidebar ---
        LinearLayout leftCol = new LinearLayout(activity);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        int leftWidth = (int) (232 * density);
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(leftWidth, ViewGroup.LayoutParams.MATCH_PARENT);
        leftCol.setLayoutParams(leftLp);
        leftCol.setPadding((int) (10 * density), (int) (6 * density), (int) (10 * density), (int) (6 * density));
        leftCol.setClipChildren(false);
        leftCol.setClipToPadding(false);

        leftCol.setBackground(settingsPanel(density));

        final LinearLayout profileCard = new LinearLayout(activity);
        final LinearLayout rightContent = new LinearLayout(activity);
        LinearLayout header = new LinearLayout(activity);

        // 1. Search Bar (Optimized height & margins to prevent clipping)
        LinearLayout searchBox = new LinearLayout(activity);
        searchBox.setOrientation(LinearLayout.HORIZONTAL);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding((int) (16 * density), 0, (int) (16 * density), 0);
        searchBox.setContentDescription(activity.getString(R.string.settings_search_title));
        searchBox.setFocusable(true);
        searchBox.setClickable(true);

        ImageView searchIcon = new ImageView(activity);
        searchIcon.setImageResource(R.drawable.ic_search);
        searchIcon.setColorFilter(TvUiTokens.TEXT_SECONDARY);
        LinearLayout.LayoutParams sIconLp = new LinearLayout.LayoutParams((int) (18 * density), (int) (18 * density));
        sIconLp.setMarginEnd((int) (10 * density));
        searchBox.addView(searchIcon, sIconLp);

        TextView searchPrompt = new TextView(activity);
        searchPrompt.setText(R.string.settings_search_prompt);
        searchPrompt.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        searchPrompt.setSingleLine(true);
        searchPrompt.setTextColor(TvUiTokens.TEXT_SECONDARY);
        searchPrompt.setTypeface(outfit, Typeface.NORMAL);
        searchBox.addView(searchPrompt);

        searchBox.setBackground(TvFocusIndicator.createRoundedStateBackground(
                density, TvUiTokens.NAV_ROW_RADIUS_DP, TvUiTokens.INPUT_SURFACE, TvUiTokens.SURFACE_FOCUSED,
                TvUiTokens.BORDER, TvUiTokens.SETTINGS_CURSOR));
        searchBox.setOnFocusChangeListener((v, hasFocus) -> {
            searchPrompt.setTextColor(hasFocus ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY);
            searchIcon.setColorFilter(hasFocus ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY);
        });

        // The real search action is attached after the settings tabs are registered.

        searchBox.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    profileCard.requestFocus();
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return focusRightPane(rightContent);
                }
            }
            return false;
        });

        // Search is inserted after the brand block is built, preserving the V06 header order.

        // 2. Profile Card (User Profiles - No mention of backup)
        profileCard.setOrientation(LinearLayout.HORIZONTAL);
        profileCard.setGravity(Gravity.CENTER_VERTICAL);
        profileCard.setPadding((int) (10 * density), (int) (6 * density), (int) (10 * density), (int) (6 * density));
        profileCard.setFocusable(true);
        profileCard.setClickable(true);

        ImageView profileAvatarView = new ImageView(activity);
        ProfileManager.UserProfile sidebarProfile = ProfileManager.getActiveProfile(activity);
        profileAvatarView.setImageDrawable(ProfileManager.getAvatarDrawable(activity, sidebarProfile,
                Math.round(38 * density), ChildModeManager.isChildModeEnabled(activity, sidebarProfile.id)));
        LinearLayout.LayoutParams pavLp = new LinearLayout.LayoutParams((int) (38 * density), (int) (38 * density));
        pavLp.setMarginEnd((int) (10 * density));
        profileCard.addView(profileAvatarView, pavLp);

        LinearLayout profileTextCol = new LinearLayout(activity);
        profileTextCol.setOrientation(LinearLayout.VERTICAL);

        TextView tvProfileName = new TextView(activity);
        tvProfileName.setText(activity.getString(R.string.settings_tab_profile));
        tvProfileName.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
        tvProfileName.setTextColor(TvUiTokens.TEXT_PRIMARY);
        tvProfileName.setTypeface(outfit, Typeface.BOLD);
        tvProfileName.setSingleLine(true);
        profileTextCol.addView(tvProfileName);

        TextView tvProfileSub = new TextView(activity);
        tvProfileSub.setText(ProfileManager.getProfileName(activity));
        tvProfileSub.setTextSize(TvUiTokens.SETTINGS_ROW_SUMMARY_SP);
        tvProfileSub.setSingleLine(true);
        tvProfileSub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tvProfileSub.setTextColor(TvUiTokens.TEXT_SECONDARY);
        tvProfileSub.setTypeface(outfit, Typeface.NORMAL);
        profileTextCol.addView(tvProfileSub);

        profileCard.addView(profileTextCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (TvUiTokens.MIN_DPAD_TARGET_DP * density));
        pcLp.bottomMargin = (int) (6 * density);
        leftCol.addView(profileCard, pcLp);

        // --- RIGHT COLUMN: Content Area ---
        FrameLayout rightCol = new FrameLayout(activity);
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        rightLp.setMarginStart((int) (10 * density));
        rightCol.setLayoutParams(rightLp);
        rightCol.setPadding((int) (8 * density), (int) (6 * density), (int) (8 * density), (int) (6 * density));
        rightCol.setBackground(settingsPanel(density));
        // A scrolled page ends inside its panel.
        rightCol.setClipChildren(true);
        rightCol.setClipToPadding(false);

        ScrollView rightScroll = new ScrollView(activity);
        rightScroll.setFillViewport(true);
        rightScroll.setVerticalScrollBarEnabled(false);
        rightScroll.setClipChildren(false);
        rightScroll.setClipToPadding(false);
        rightScroll.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        rightContent.setOrientation(LinearLayout.VERTICAL);
        rightContent.setClipChildren(false);
        rightContent.setClipToPadding(false);
        rightContent.setPadding((int) (8 * density), (int) (4 * density), (int) (8 * density), (int) (16 * density));
        rightScroll.addView(rightContent, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        rightCol.addView(rightScroll);

        // Sidebar Navigation Items
        ScrollView leftScroll = new ScrollView(activity);
        leftScroll.setVerticalScrollBarEnabled(false);
        leftScroll.setClipChildren(false);
        leftScroll.setClipToPadding(false);
        LinearLayout menuList = new LinearLayout(activity);
        menuList.setOrientation(LinearLayout.VERTICAL);
        menuList.setClipChildren(false);
        menuList.setClipToPadding(false);
        leftScroll.addView(menuList);
        leftCol.addView(leftScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        class NavItem {
            final int tabId;
            final String label;
            final int iconRes;
            final int squircleBg;
            View rowView;

            NavItem(int tabId, String label, int iconRes, int squircleBg) {
                this.tabId = tabId;
                this.label = label;
                this.iconRes = iconRes;
                this.squircleBg = squircleBg;
            }
        }

        List<NavItem> navItems = new ArrayList<>();
        navItems.add(new NavItem(TAB_HOME_SCREEN, activity.getString(R.string.settings_tab_home), R.drawable.ic_header_home, TvUiTokens.SURFACE_IDLE));
        navItems.add(new NavItem(TAB_APPEARANCE, activity.getString(R.string.settings_tab_appearance), R.drawable.ic_appearance, TvUiTokens.SURFACE_IDLE));
        navItems.add(new NavItem(TAB_PRAYER, activity.getString(R.string.settings_tab_prayer), R.drawable.ic_mosque, TvUiTokens.SURFACE_IDLE));
        navItems.add(new NavItem(TAB_STANDBY, activity.getString(R.string.settings_tab_standby), R.drawable.ic_standby_clock, TvUiTokens.SURFACE_IDLE));
        navItems.add(new NavItem(TAB_DEVICE_SETTINGS, activity.getString(R.string.settings_tab_device), R.drawable.ic_tv_display, TvUiTokens.SURFACE_IDLE));
        String generalLabel = activity.getString(R.string.settings_tab_general);
        if (AppUpdateManager.isUpdateAvailable(activity)) generalLabel += "  ●";
        navItems.add(new NavItem(TAB_GENERAL, generalLabel, R.drawable.ic_settings, TvUiTokens.SURFACE_IDLE));

        Runnable[] renderRightPane = new Runnable[1];
        int[] profilePage = new int[]{PROFILE_MAIN};
        int[] lastRenderedPage = new int[]{PROFILE_MAIN};
        int[] lastRenderedTab = new int[]{activeTab[0]};
        boolean[] hasRenderedPane = new boolean[]{false};

        Runnable updateSidebarSelection = () -> {
            navigationPrefs.edit().putInt(NavigationState.SETTINGS_TAB, NavigationState.normalizeSettingsTab(activeTab[0])).apply();
            boolean isProfile = (activeTab[0] == TAB_PROFILE);
            GradientDrawable pcBg = new GradientDrawable();
            pcBg.setColor(isProfile ? TvUiTokens.NAV_PROFILE_SELECTED : TvUiTokens.NAV_PROFILE_IDLE);
            pcBg.setCornerRadius(TvUiTokens.CARD_RADIUS_DP * density);
            profileCard.setBackground(pcBg);

            ProfileManager.UserProfile sidebarActive = ProfileManager.getActiveProfile(activity);
            profileAvatarView.setImageDrawable(ProfileManager.getAvatarDrawable(activity, sidebarActive,
                    Math.round(38 * density), ChildModeManager.isChildModeEnabled(activity, sidebarActive.id)));
            tvProfileName.setText(activity.getString(R.string.settings_tab_profile));
            tvProfileSub.setText(ProfileManager.getProfileName(activity));

            for (NavItem item : navItems) {
                if (item.rowView == null) continue;
                boolean isSelected = (activeTab[0] == item.tabId);
                GradientDrawable rbg = new GradientDrawable();
                rbg.setColor(isSelected ? TvUiTokens.NAV_ITEM_SELECTED : Color.TRANSPARENT);
                rbg.setCornerRadius(TvUiTokens.NAV_ROW_RADIUS_DP * density);
                item.rowView.setBackground(rbg);
            }
        };

        View[] activeSidebarView = new View[]{profileCard};
        sDpadLeftTarget = () -> {
            if (activeSidebarView[0] != null) {
                activeSidebarView[0].requestFocus();
            }
        };

        profileCard.setDefaultFocusHighlightEnabled(false);
        profileCard.setForeground(new SettingsFocusCursorDrawable(density, TvUiTokens.CARD_RADIUS_DP));

        profileCard.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                activeSidebarView[0] = profileCard;
                activeTab[0] = TAB_PROFILE;
                profilePage[0] = PROFILE_MAIN;
                updateSidebarSelection.run();
                if (renderRightPane[0] != null) renderRightPane[0].run();
            }

        });

        profileCard.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    searchBox.requestFocus();
                    return true;
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    if (!navItems.isEmpty() && navItems.get(0).rowView != null) {
                        navItems.get(0).rowView.requestFocus();
                        return true;
                    }
                } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return focusRightPane(rightContent);
                }
            }
            return false;
        });

        profileCard.setOnClickListener(v -> {
            SoundEffects.playSelect();
            activeSidebarView[0] = profileCard;
            activeTab[0] = TAB_PROFILE;
            updateSidebarSelection.run();
            if (renderRightPane[0] != null) renderRightPane[0].run();
        });

        for (int i = 0; i < navItems.size(); i++) {
            NavItem item = navItems.get(i);
            final int itemIndex = i;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (TvUiTokens.NAV_ROW_PADDING_HORIZONTAL_DP * density), (int) (TvUiTokens.NAV_ROW_PADDING_VERTICAL_DP * density), (int) (TvUiTokens.NAV_ROW_PADDING_HORIZONTAL_DP * density), (int) (TvUiTokens.NAV_ROW_PADDING_VERTICAL_DP * density));
            row.setFocusable(true);
            row.setClickable(true);

            // Squircle Icon
            FrameLayout iconSquircle = new FrameLayout(activity);
            GradientDrawable sqBg = new GradientDrawable();
            sqBg.setColor(item.squircleBg);
            sqBg.setCornerRadius(TvUiTokens.NAV_ICON_RADIUS_DP * density);
            iconSquircle.setBackground(sqBg);

            ImageView iv = new ImageView(activity);
            iv.setImageResource(item.iconRes);
            iv.setColorFilter(TvUiTokens.NAV_ICON_TINT);
            FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams((int) (TvUiTokens.NAV_ICON_GLYPH_DP * density), (int) (TvUiTokens.NAV_ICON_GLYPH_DP * density), Gravity.CENTER);
            iconSquircle.addView(iv, ivLp);

            LinearLayout.LayoutParams sqLp = new LinearLayout.LayoutParams((int) (TvUiTokens.NAV_ICON_CONTAINER_DP * density), (int) (TvUiTokens.NAV_ICON_CONTAINER_DP * density));
            sqLp.setMarginEnd((int) (TvUiTokens.NAV_ICON_MARGIN_END_DP * density));
            row.addView(iconSquircle, sqLp);

            // Label
            TextView lbl = new TextView(activity);
            lbl.setText(item.label);
            lbl.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
            lbl.setSingleLine(true);
            lbl.setTextColor(TvUiTokens.NAV_ITEM_TEXT);
            lbl.setTypeface(outfit, Typeface.NORMAL);
            row.addView(lbl);

            row.setDefaultFocusHighlightEnabled(false);
            row.setForeground(new SettingsFocusCursorDrawable(density, TvUiTokens.NAV_ROW_RADIUS_DP));
            row.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    activeSidebarView[0] = row;
                    activeTab[0] = item.tabId;
                    updateSidebarSelection.run();
                    if (renderRightPane[0] != null) renderRightPane[0].run();
                }
    
            });

            row.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP && itemIndex == 0) {
                        profileCard.requestFocus();
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        return focusRightPane(rightContent);
                    }
                }
                return false;
            });

            row.setOnClickListener(v -> {
                SoundEffects.playSelect();
                activeSidebarView[0] = row;
                activeTab[0] = item.tabId;
                updateSidebarSelection.run();
                if (renderRightPane[0] != null) renderRightPane[0].run();
            });

            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (TvUiTokens.NAV_ROW_HEIGHT_DP * density));
            rLp.bottomMargin = (int) (TvUiTokens.NAV_ROW_BOTTOM_MARGIN_DP * density);
            menuList.addView(row, rLp);
            item.rowView = row;
        }

        // Restore the selected Settings destination and its sidebar cursor.
        if (activeTab[0] == TAB_PROFILE) {
            activeSidebarView[0] = profileCard;
        } else {
            for (NavItem item : navItems) {
                if (item.tabId == activeTab[0]) {
                    activeSidebarView[0] = item.rowView;
                    break;
                }
            }
        }

        IntConsumer openProfilePage = page -> {
            int from = profilePage[0];
            profilePage[0] = page;
            renderRightPane[0].run();
            View target = page == PROFILE_MAIN ? rightContent.findViewWithTag(PROFILE_PAGE_ROWS[from])
                    : findFirstFocusableAfter(rightContent, rightContent.getChildAt(0));
            if (target != null) target.requestFocus();
        };

        // --- RENDER RIGHT CONTENT PANE ---
        renderRightPane[0] = () -> {
            int previousScroll = rightScroll.getScrollY();
            if (hasRenderedPane[0] && lastRenderedPage[0] == PROFILE_MAIN) {
                navigationPrefs.edit()
                        .putInt(rightScrollKey(lastRenderedTab[0]), rightScroll.getScrollY())
                        .apply();
            }
            int tab = NavigationState.normalizeSettingsTab(activeTab[0]);
            activeTab[0] = tab;
            if (tab != TAB_PROFILE) profilePage[0] = PROFILE_MAIN;
            int page = profilePage[0];
            boolean samePage = lastRenderedTab[0] == tab && lastRenderedPage[0] == page;
            // Rebuilding the pane drops its views; the cursor goes back to the control it was on.
            View focusedControl = samePage ? rightContent.findFocus() : null;
            String focusedDescription = focusedControl == null || focusedControl.getContentDescription() == null
                    ? null : focusedControl.getContentDescription().toString();
            lastRenderedTab[0] = tab;
            lastRenderedPage[0] = page;
            hasRenderedPane[0] = true;
            rightContent.removeAllViews();
            rightScroll.post(() -> rightScroll.scrollTo(0,
                    page == PROFILE_MAIN ? Math.max(0, navigationPrefs.getInt(rightScrollKey(tab), 0))
                            : samePage ? previousScroll : 0));

            if (tab == TAB_PROFILE) {
                // === TAB 0: PROFILES & MULTI-USER MANAGEMENT ===
                ProfileManager.UserProfile activeP = ProfileManager.getActiveProfile(activity);
                boolean activeChildMode = ChildModeManager.isChildModeEnabled(activity, activeP.id);
                List<ProfileManager.UserProfile> allProfiles = ProfileManager.getAllProfiles(activity);
                Runnable avatarChanged = () -> {
                    activity.updateTopBarUserIcon();
                    updateSidebarSelection.run();
                    if (renderRightPane[0] != null) renderRightPane[0].run();
                };
                Runnable back = () -> {
                    SoundEffects.playSelect();
                    openProfilePage.accept(PROFILE_MAIN);
                };

                if (page == PROFILE_AVATAR) {
                    rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_wallpaper,
                            activity.getString(R.string.profile_avatars_title),
                            activity.getString(R.string.active_profile_avatar_header, activeP.name), back));

                    LinearLayout avatarRow = new LinearLayout(activity);
                    avatarRow.setOrientation(LinearLayout.HORIZONTAL);
                    avatarRow.setGravity(Gravity.CENTER_VERTICAL);
                    avatarRow.setPadding(0, (int) (4 * density), 0, (int) (14 * density));
                    avatarRow.setClipChildren(false);
                    avatarRow.setClipToPadding(false);
                    for (int i = 0; i < 7; i++) {
                        final int idx = i;
                        FrameLayout frame = new FrameLayout(activity);
                        frame.setFocusable(true);
                        frame.setClickable(true);
                        frame.setContentDescription(ProfileManager.AVATAR_NAMES[idx]);
                        frame.setTag("profile.avatar.builtin." + idx);

                        int frameDim = (int) (56 * density);
                        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(frameDim, frameDim);
                        fLp.setMarginEnd((int) (12 * density));
                        frame.setLayoutParams(fLp);

                        // Outer White Ring for Selected Avatar
                        View ring = new View(activity);
                        GradientDrawable ringBg = new GradientDrawable();
                        ringBg.setShape(GradientDrawable.OVAL);
                        ringBg.setColor(Color.TRANSPARENT);
                        ringBg.setStroke((int) (3f * density), TvUiTokens.NAV_SELECTION_BORDER);
                        ring.setBackground(ringBg);
                        ring.setVisibility(ProfileManager.isBuiltInAvatarSelected(activeP, idx) ? View.VISIBLE : View.GONE);
                        frame.addView(ring, new FrameLayout.LayoutParams(frameDim, frameDim));
                        // Inner Avatar Circle ImageView
                        ImageView img = new ImageView(activity);
                        img.setImageResource(ProfileManager.getAvatarResId(idx));
                        int innerDim = (int) (46 * density);
                        FrameLayout.LayoutParams imgLp = new FrameLayout.LayoutParams(innerDim, innerDim, Gravity.CENTER);
                        frame.addView(img, imgLp);
                        // Draw above the avatar image so the focus ring cannot be clipped by it.
                        TvFocusIndicator.attachAvatarFocusRing(frame, frameDim, density);

                        if (idx == 0) {
                            frame.setOnKeyListener((v, keyCode, event) -> {
                                if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                    if (sDpadLeftTarget != null) {
                                        sDpadLeftTarget.run();
                                        return true;
                                    }
                                }
                                return false;
                            });
                        }

                        frame.setOnClickListener(v -> {
                            SoundEffects.playSelect();
                            // Commit the built-in index and custom-photo reset as one profile transaction.
                            if (!ProfileManager.selectBuiltInAvatar(activity, activeP.id, idx)) {
                                TvFeedback.show(activity, R.string.avatar_delete_failed, Toast.LENGTH_LONG);
                                return;
                            }
                            avatarChanged.run();
                            TvFeedback.show(activity, activity.getString(R.string.avatar_selected_toast, ProfileManager.AVATAR_NAMES[idx]), Toast.LENGTH_SHORT);
                        });

                        avatarRow.addView(frame);
                    }
                    rightContent.addView(avatarRow);

                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.avatar.upload",
                            activity.getString(R.string.avatar_upload_qr_action),
                            activity.getString(R.string.avatar_upload_qr_summary), null,
                            () -> activity.showAvatarUploadQrDialog(activeP.id, avatarChanged)));
                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.avatar.default",
                            activity.getString(R.string.avatar_use_default_action),
                            activity.getString(R.string.avatar_use_default_summary), null, () -> {
                        if (!ProfileManager.clearCustomAvatar(activity, activeP.id)) {
                            TvFeedback.show(activity, R.string.avatar_delete_failed, Toast.LENGTH_LONG);
                            return;
                        }
                        avatarChanged.run();
                        TvFeedback.show(activity, R.string.avatar_default_restored, Toast.LENGTH_SHORT);
                    }));
                } else if (page == PROFILE_LIST) {
                    rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_people,
                            activity.getString(R.string.profile_list_title),
                            activity.getString(R.string.profile_list_summary), back));

                    for (ProfileManager.UserProfile p : allProfiles) {
                        boolean isCur = p.id.equals(activeP.id);

                        LinearLayout pRow = new LinearLayout(activity);
                        pRow.setOrientation(LinearLayout.HORIZONTAL);
                        pRow.setGravity(Gravity.CENTER_VERTICAL);
                        pRow.setPadding((int) (TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP * density), (int) (8 * density), (int) (TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP * density), (int) (8 * density));
                        pRow.setMinimumHeight((int) (TvUiTokens.MIN_DPAD_TARGET_DP * density));
                        pRow.setFocusable(true);
                        pRow.setClickable(true);
                        pRow.setContentDescription(p.name);
                        pRow.setTag("profile.profile." + p.id);

                        boolean profileChildMode = ChildModeManager.isChildModeEnabled(activity, p.id);
                        ImageView ivP = new ImageView(activity);
                        ivP.setImageDrawable(ProfileManager.getAvatarDrawable(activity, p,
                                Math.round(32 * density), profileChildMode));
                        LinearLayout.LayoutParams ivpLp2 = new LinearLayout.LayoutParams((int) (32 * density), (int) (32 * density));
                        ivpLp2.setMarginEnd((int) (12 * density));
                        pRow.addView(ivP, ivpLp2);

                        TextView tvPName = new TextView(activity);
                        tvPName.setText(p.name + (profileChildMode ? activity.getString(R.string.child_mode_suffix) : ""));
                        tvPName.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
                        tvPName.setTextColor(TvUiTokens.TEXT_PRIMARY);
                        tvPName.setTypeface(outfit, isCur ? Typeface.BOLD : Typeface.NORMAL);
                        pRow.addView(tvPName, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                        if (isCur) {
                            TextView tvTag = new TextView(activity);
                            tvTag.setText(R.string.active_label);
                            tvTag.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
                            tvTag.setTextColor(TvUiTokens.ACCENT_SECTION);
                            tvTag.setTypeface(outfit, Typeface.BOLD);
                            pRow.addView(tvTag);
                        } else if (allProfiles.size() > 1) {
                            TextView tvDel = new TextView(activity);
                            tvDel.setText(R.string.profile_row_options);
                            tvDel.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
                            tvDel.setTextColor(TvUiTokens.TEXT_SECONDARY);
                            tvDel.setTypeface(outfit, Typeface.NORMAL);
                            pRow.addView(tvDel);
                        }

                        pRow.setSelected(isCur);
                        pRow.setBackground(TvFocusIndicator.createSelectableRoundedStateBackground(
                                density, TvUiTokens.CARD_RADIUS_DP, TvUiTokens.SURFACE_IDLE, TvUiTokens.SURFACE_SELECTED,
                                TvUiTokens.SURFACE_FOCUSED, TvUiTokens.BORDER,
                                TvUiTokens.NAV_SELECTION_BORDER, TvUiTokens.SETTINGS_CURSOR));
                        pRow.setOnKeyListener((v, keyCode, event) -> {
                            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                                if (sDpadLeftTarget != null) {
                                    sDpadLeftTarget.run();
                                    return true;
                                }
                            }
                            return false;
                        });

                        pRow.setOnClickListener(v -> {
                            SoundEffects.playSelect();
                            if (isCur) {
                                TvFeedback.show(activity, activity.getString(R.string.profile_already_active, p.name), Toast.LENGTH_SHORT);
                            } else {
                                // Show options: Switch or Delete
                                AlertDialog.Builder ob = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
                                ob.setTitle(activity.getString(R.string.profile_user_title, p.name));
                                String[] opts = allProfiles.size() > 1 ? new String[]{activity.getString(R.string.switch_profile_action), activity.getString(R.string.delete_user_action)} : new String[]{activity.getString(R.string.switch_profile_action)};
                                ob.setItems(opts, (d, which) -> {
                                    if (which == 0) {
                                        UserSwitchDialog.requestProfileSwitch(activity, p, null, () -> {
                                            d.dismiss();
                                            updateSidebarSelection.run();
                                            if (renderRightPane[0] != null) renderRightPane[0].run();
                                        });
                                    } else if (which == 1) {
                                        UserSwitchDialog.requestDeleteProfile(activity, p.id, p.name, () -> {
                                            d.dismiss();
                                            updateSidebarSelection.run();
                                            if (renderRightPane[0] != null) renderRightPane[0].run();
                                        });
                                    }
                                });
                                AlertDialog optionsDialog = ob.create();
                                optionsDialog.show();
                                TvDialogStyle.apply(optionsDialog, activity, 480, 0);
                            }
                        });

                        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                        prLp.bottomMargin = (int) (TvUiTokens.SETTINGS_ROW_GAP_DP * density);
                        rightContent.addView(pRow, prLp);
                    }

                    // Add User Button
                    LinearLayout addUserBtn = buildCardRow(activity, density, outfit, "profile.add", activity.getString(R.string.add_profile_card_title), activity.getString(R.string.add_profile_card_summary), null, () -> {
                        SoundEffects.playSelect();
                        UserSwitchDialog.showAddProfileDialog(activity, density, outfit, () -> {
                            updateSidebarSelection.run();
                            if (renderRightPane[0] != null) renderRightPane[0].run();
                        });
                    });
                    rightContent.addView(addUserBtn);

                } else if (page == PROFILE_PARENTAL) {
                    rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_shield_child,
                            activity.getString(R.string.parent_controls_section),
                            activity.getString(R.string.profile_user_title, activeP.name), back));

                    boolean isChildOn = ChildModeManager.isChildModeEnabled(activity);
                    Set<String> lockedSet = ChildModeManager.getLockedApps(activity);
                    Set<String> hiddenSet = ChildModeManager.getHiddenApps(activity);

                    rightContent.addView(buildSwitchRow(activity, density, outfit, "profile.child-mode",
                            activity.getString(R.string.child_mode_switch_title),
                            activity.getString(R.string.child_mode_switch_description),
                            isChildOn, isChecked -> {
                                ChildModeManager.promptPin(activity, activity.getString(R.string.child_mode_pin_confirm_title), activity.getString(R.string.child_mode_pin_confirm_message), new ChildModeManager.PinCallback() {
                                    @Override
                                    public void onSuccess() {
                                        // Everyone knows the default; a lock that opens with it protects nothing.
                                        if (isChecked && ChildModeManager.isDefaultPin(activity)) {
                                            showNewPinDialog(activity, density, R.string.new_pin_required_message,
                                                    this::apply, this::onCancelled);
                                        } else {
                                            apply();
                                        }
                                    }

                                    private void apply() {
                                        if (!ChildModeManager.setChildModeEnabled(activity, isChecked)) {
                                            TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
                                            if (renderRightPane[0] != null) renderRightPane[0].run();
                                            return;
                                        }
                                        activity.reloadTiles();
                                        activity.updateTopBarUserIcon();
                                        updateSidebarSelection.run();
                                        TvFeedback.show(activity, isChecked ? R.string.child_mode_enabled : R.string.child_mode_disabled, Toast.LENGTH_SHORT);
                                        if (renderRightPane[0] != null) renderRightPane[0].run();
                                    }

                                    @Override
                                    public void onCancelled() {
                                        if (renderRightPane[0] != null) renderRightPane[0].run();
                                    }
                                });
                            }));

                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.lock-apps",
                            activity.getString(R.string.lock_apps_row_title),
                            activity.getString(R.string.lock_apps_row_summary),
                            () -> activity.getString(R.string.app_count_value, lockedSet.size()),
                            () -> showAppLockPicker(activity, density, outfit, false, () -> {
                                if (renderRightPane[0] != null) renderRightPane[0].run();
                            })));

                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.hide-apps",
                            activity.getString(R.string.hide_apps_row_title),
                            activity.getString(R.string.hide_apps_row_summary),
                            () -> activity.getString(R.string.app_count_value, hiddenSet.size()),
                            () -> showAppLockPicker(activity, density, outfit, true, () -> {
                                if (renderRightPane[0] != null) renderRightPane[0].run();
                            })));

                    rightContent.addView(buildCardRow(activity, density, outfit, "profile.pin",
                            activity.getString(R.string.change_pin_title),
                            activity.getString(R.string.change_pin_summary),
                            () -> ChildModeManager.isDefaultPin(activity) ? activity.getString(R.string.default_pin_label) : "••••",
                            () -> showChangePinDialog(activity, density, outfit)));
                } else {
                    rightContent.addView(pageHeader(activity, density, outfit, R.drawable.ic_person,
                            activity.getString(R.string.settings_tab_profile),
                            activity.getString(R.string.profile_page_summary), null));

                    // Who is active on the left, what can be changed on the right. No scrolling.
                    LinearLayout front = new LinearLayout(activity);
                    front.setOrientation(LinearLayout.HORIZONTAL);
                    front.setClipChildren(false);
                    LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                            (int) (176 * density), ViewGroup.LayoutParams.MATCH_PARENT);
                    heroLp.setMarginEnd((int) (12 * density));
                    heroLp.bottomMargin = (int) (TvUiTokens.SETTINGS_ROW_GAP_DP * density);
                    front.addView(profileHero(activity, density, outfit, activeP, activeChildMode), heroLp);

                    LinearLayout frontRows = new LinearLayout(activity);
                    frontRows.setOrientation(LinearLayout.VERTICAL);
                    frontRows.setClipChildren(false);
                    front.addView(frontRows, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    frontRows.addView(frontRow(activity, density, outfit, PROFILE_PAGE_ROWS[PROFILE_AVATAR],
                            R.drawable.ic_wallpaper, activity.getString(R.string.profile_avatars_title),
                            avatarSamples(activity, density, activeP, activeChildMode),
                            () -> openProfilePage.accept(PROFILE_AVATAR)));
                    frontRows.addView(frontRow(activity, density, outfit, "profile.rename",
                            R.drawable.ic_pencil, activity.getString(R.string.profile_rename_title),
                            valueLabel(activity, outfit, () -> activeP.name), () -> {
                        SoundEffects.playSelect();
                        showEditNameDialog(activity, density, outfit, newName -> {
                            if (!ProfileManager.setProfileName(activity, newName)) {
                                TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
                                return;
                            }
                            activity.updateTopBarUserIcon();
                            updateSidebarSelection.run();
                            if (renderRightPane[0] != null) renderRightPane[0].run();
                        });
                    }));
                    frontRows.addView(frontRow(activity, density, outfit, PROFILE_PAGE_ROWS[PROFILE_LIST],
                            R.drawable.ic_people, activity.getString(R.string.profile_list_title),
                            valueLabel(activity, outfit, () -> activity.getResources().getQuantityString(
                                    R.plurals.profile_count_value, allProfiles.size(), allProfiles.size())),
                            () -> openProfilePage.accept(PROFILE_LIST)));
                    frontRows.addView(frontRow(activity, density, outfit, PROFILE_PAGE_ROWS[PROFILE_PARENTAL],
                            R.drawable.ic_shield_child, activity.getString(R.string.parent_controls_section),
                            valueLabel(activity, outfit, () -> serviceState(activity, activeChildMode)),
                            () -> openProfilePage.accept(PROFILE_PARENTAL)));
                    rightContent.addView(front);
                }

            } else if (tab == TAB_HOME_SCREEN) {
                // === TAB 1: HOME SCREEN ===
                addHeader(rightContent, outfit, activity.getString(R.string.settings_tab_home));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_dock));
                rightContent.addView(buildCardRow(activity, density, outfit, "home.dock-orientation",
                        activity.getString(R.string.dock_orientation_title),
                        activity.getString(R.string.dock_orientation_summary),
                        () -> activity.getString(DockPreferences.load(activity).orientation == DockPreferences.Orientation.VERTICAL
                                ? R.string.dock_orientation_vertical : R.string.dock_orientation_horizontal),
                        activity::showDockOrientationDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "home.dock-capacity",
                        activity.getString(R.string.dock_capacity_title),
                        activity.getString(R.string.dock_capacity_summary),
                        () -> activity.getString(R.string.app_count_value, DockPreferences.load(activity).capacity),
                        activity::showDockCapacityDialog));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_home_info));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "home.weather",
                        activity.getString(R.string.weather_widget_title),
                        activity.getString(R.string.weather_widget_summary),
                        activity.isWeatherWidgetEnabled(), activity::setWeatherWidgetEnabled));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_sound));
                rightContent.addView(buildCardRow(activity, density, outfit, "home.interface-sound",
                        activity.getString(R.string.interface_sound_title),
                        activity.getString(R.string.interface_sound_summary),
                        () -> SoundEffects.getThemeDisplayName(SoundEffects.getActiveTheme(activity), activity),
                        activity::showSoundEffectsDialog));

            } else if (tab == TAB_APPEARANCE) {
                // === TAB 2: APPEARANCE ===
                addHeader(rightContent, outfit, activity.getString(R.string.settings_tab_appearance));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_wallpaper));
                rightContent.addView(buildCardRow(activity, density, outfit, "appearance.wallpaper-collection",
                        activity.getString(R.string.wallpaper_collection_title),
                        activity.getString(R.string.wallpaper_collection_summary), null,
                        activity::showWallpaperCollectionManagementDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "appearance.wallpaper-interval",
                        activity.getString(R.string.wallpaper_interval_title),
                        activity.getString(R.string.wallpaper_interval_summary),
                        activity::getWallpaperIntervalSummary,
                        activity::showWallpaperIntervalManagementDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "appearance.custom-wallpaper",
                        activity.getString(R.string.wallpaper_manage_title_card),
                        activity.getString(R.string.wallpaper_manage_summary_card), null,
                        activity::showCustomWallpaperManagerManagementDialog));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_effects));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "effects.glass",
                        activity.getString(R.string.glass_effect_setting_title),
                        activity.getString(R.string.glass_effect_setting_description),
                        activity.isGlassEffectsEnabled(), isChecked -> {
                            activity.setGlassEffectsEnabled(isChecked);
                            TvFeedback.show(activity, isChecked ? R.string.glass_effect_enabled : R.string.glass_effect_disabled, Toast.LENGTH_SHORT);
                        }));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "effects.icon-animation",
                        activity.getString(R.string.icon_animation_setting_title),
                        activity.getString(R.string.icon_animation_setting_description),
                        activity.isIconAnimationsEnabled(), isChecked -> {
                            activity.setIconAnimationsEnabled(isChecked);
                            TvFeedback.show(activity, isChecked ? R.string.icon_animation_enabled : R.string.icon_animation_disabled, Toast.LENGTH_SHORT);
                        }));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "effects.icon-glow",
                        activity.getString(R.string.icon_glow_setting_title),
                        activity.getString(R.string.icon_glow_setting_description),
                        activity.isIconGlowEffectsEnabled(), isChecked -> {
                            activity.setIconGlowEffectsEnabled(isChecked);
                            TvFeedback.show(activity, isChecked ? R.string.icon_glow_enabled : R.string.icon_glow_disabled, Toast.LENGTH_SHORT);
                        }));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "effects.weather",
                        activity.getString(R.string.weather_animation_setting_title),
                        activity.getString(R.string.weather_animation_setting_description),
                        activity.isDynamicWeatherEffectsEnabled(), isChecked -> {
                            activity.setDynamicWeatherEffectsEnabled(isChecked);
                            TvFeedback.show(activity, isChecked ? R.string.weather_animation_enabled : R.string.weather_animation_disabled, Toast.LENGTH_SHORT);
                        }));

            } else if (tab == TAB_PRAYER) {
                // === TAB 3: PRAYER TIMES & LOCATION ===
                addHeader(rightContent, outfit, activity.getString(R.string.settings_tab_prayer));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_prayer_times));
                rightContent.addView(buildCardRow(activity, density, outfit, "prayer.location",
                        activity.getString(R.string.location_prayer_title),
                        activity.getString(R.string.location_prayer_summary), () -> {
                            Location.Zone place = Location.chosen(activity);
                            return place == null || place.town == null ? "" : place.town;
                        },
                        () -> activity.startActivity(new Intent(activity, LocationActivity.class))));
                rightContent.addView(buildCardRow(activity, density, outfit, "prayer.azan",
                        activity.getString(R.string.azan_settings_row_title),
                        activity.getString(R.string.azan_settings_row_summary), null,
                        activity::showAzanSettingsDialog));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_prayer_home));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "prayer.panel",
                        activity.getString(R.string.prayer_panel_title), activity.getString(R.string.prayer_panel_summary),
                        activity.isIslamicShelfEnabled(), activity::setIslamicShelfEnabled));
                rightContent.addView(buildSwitchRow(activity, density, outfit, "prayer.daily-ayah",
                        activity.getString(R.string.daily_ayah_switch_title), activity.getString(R.string.daily_ayah_switch_summary),
                        WeeklyAyah.shown(activity), isChecked -> {
                            WeeklyAyah.setShown(activity, isChecked);
                            activity.showAyah(WeeklyAyah.last(activity));
                            if (isChecked) activity.updateAyah();
                        }));

            } else if (tab == TAB_STANDBY) {
                addHeader(rightContent, outfit, activity.getString(R.string.settings_tab_standby));

                LinearLayout subtabBar = new LinearLayout(activity);
                subtabBar.setOrientation(LinearLayout.HORIZONTAL);
                subtabBar.setGravity(Gravity.CENTER_VERTICAL);
                subtabBar.setPadding(0, (int) (4 * density), 0, (int) (10 * density));
                subtabBar.setClipChildren(false);
                subtabBar.setClipToPadding(false);
                String[] subtabLabels = {
                        activity.getString(R.string.standby_subtab_general), activity.getString(R.string.standby_subtab_photos),
                        activity.getString(R.string.standby_subtab_layout), activity.getString(R.string.standby_subtab_android)};
                if (standbySubtab[0] < 0 || standbySubtab[0] >= subtabLabels.length) standbySubtab[0] = 0;
                FrameLayout tabStrip = new FrameLayout(activity);
                TextView[] subtabViews = new TextView[subtabLabels.length];
                for (int i = 0; i < subtabLabels.length; i++) {
                    final int target = i;
                    TextView tabView = new TextView(activity);
                    subtabViews[i] = tabView;
                    tabView.setText(subtabLabels[i]);
                    tabView.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
                    tabView.setTypeface(outfit, Typeface.BOLD);
                    tabView.setGravity(Gravity.CENTER);
                    tabView.setSingleLine(true);
                    tabView.setFocusable(true);
                    tabView.setClickable(true);
                    tabView.setPadding((int) (8 * density), 0, (int) (8 * density), 0);
                    tabView.setContentDescription(subtabLabels[i]);
                    tabView.setId(View.generateViewId());
                    tabView.setSelected(standbySubtab[0] == i);
                    tabView.setBackground(TvFocusIndicator.createSelectableRoundedStateBackground(
                            density, TvUiTokens.NAV_ROW_RADIUS_DP, TvUiTokens.SURFACE_IDLE, TvUiTokens.SURFACE_SELECTED,
                            TvUiTokens.SURFACE_FOCUSED, TvUiTokens.BORDER,
                            TvUiTokens.NAV_SELECTION_BORDER, TvUiTokens.SETTINGS_CURSOR));
                    tabView.setTextColor(standbySubtab[0] == i
                            ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY);
                    LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(
                            0, (int) (TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP * density), 1f);
                    if (i > 0) tabLp.setMarginStart((int) (6 * density));
                    subtabBar.addView(tabView, tabLp);
                    tabView.setOnFocusChangeListener((v, hasFocus) -> {
                        tabView.setTextColor(hasFocus || standbySubtab[0] == target
                                ? TvUiTokens.TEXT_PRIMARY : TvUiTokens.TEXT_SECONDARY);
                    });
                    tabView.setOnKeyListener((v, keyCode, event) -> {
                        if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && target > 0) {
                            subtabViews[target - 1].requestFocus();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && sDpadLeftTarget != null) {
                            sDpadLeftTarget.run();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && target < subtabViews.length - 1) {
                            subtabViews[target + 1].requestFocus();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                            View first = findFirstFocusableAfter(rightContent, tabStrip);
                            if (first != null) { first.requestFocus(); return true; }
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                            if (activeSidebarView[0] != null) {
                                activeSidebarView[0].requestFocus();
                                return true;
                            }
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                            tabView.performClick();
                            return true;
                        }
                        return false;
                    });
                    tabView.setOnClickListener(v -> {
                        standbySubtab[0] = target;
                        activity.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE).edit()
                                .putInt("settings_subtab", target).apply();
                        if (renderRightPane[0] != null) renderRightPane[0].run();
                        rightContent.post(() -> {
                            View currentStrip = rightContent.getChildAt(1);
                            if (currentStrip instanceof ViewGroup) {
                                View currentTabs = ((ViewGroup) currentStrip).getChildAt(0);
                                if (currentTabs instanceof ViewGroup) {
                                    View selected = ((ViewGroup) currentTabs).getChildAt(target);
                                    if (selected != null) selected.requestFocus();
                                }
                            }
                        });
                    });
                }
                tabStrip.setClipChildren(false);
                tabStrip.addView(subtabBar, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                rightContent.addView(tabStrip);
                int photoCount = activity.getStandbyPhotoCount();
                boolean photoMode = activity.isStandbyPhotoMode();
                android.content.SharedPreferences standbyPrefs = activity.getSharedPreferences("standby_prefs", Context.MODE_PRIVATE);
                boolean standbyEnabled = standbyPrefs.getBoolean("standby_enabled", true);
                if (standbySubtab[0] == STANDBY_GENERAL) {
                    rightContent.addView(buildSwitchRow(activity, density, outfit, "standby.enabled",
                            activity.getString(R.string.standby_enable_title),
                            activity.getString(R.string.standby_enable_summary),
                            standbyEnabled, checked -> {
                                standbyPrefs.edit().putBoolean("standby_enabled", checked).commit();
                                activity.onStandbyEnabledChanged();
                            }));
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.preview",
                            activity.getString(R.string.standby_preview_title),
                            activity.getString(R.string.standby_preview_summary), null,
                            activity::showStandbyPreviewWindow));
                } else if (standbySubtab[0] == STANDBY_PHOTOS) {
                    rightContent.addView(buildSwitchRow(activity, density, outfit, "standby.use-photos",
                            activity.getString(R.string.standby_use_photos_title),
                            activity.getString(R.string.standby_use_photos_summary),
                            photoMode, checked -> {
                                activity.setStandbyPhotoMode(checked);
                                if (renderRightPane[0] != null) renderRightPane[0].run();
                            }));
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.upload",
                            activity.getString(R.string.standby_upload_title),
                            activity.getString(R.string.standby_upload_summary),
                            () -> activity.getString(R.string.photo_count_value, activity.getStandbyPhotoCount()),
                            activity::showStandbyUploadQrDialog));
                    if (photoCount > 0) {
                        rightContent.addView(buildCardRow(activity, density, outfit, "standby.clear-photos",
                                activity.getString(R.string.standby_clear_title),
                                activity.getString(R.string.standby_clear_summary), null, () -> {
                                    AlertDialog confirm = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog)
                                            .setTitle(R.string.standby_clear_confirm_title)
                                            .setMessage(R.string.standby_clear_summary)
                                            .setNegativeButton(R.string.cancel_action, null)
                                            .setPositiveButton(R.string.standby_clear_confirm_action, (d, w) -> {
                                                activity.clearStandbyPhotos();
                                                if (renderRightPane[0] != null) renderRightPane[0].run();
                                            }).create();
                                    confirm.show();
                                    TvDialogStyle.apply(confirm, activity, 520, 0);
                                }));
                    }
                } else if (standbySubtab[0] == STANDBY_LAYOUT) {
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.position",
                            activity.getString(R.string.standby_position_title),
                            activity.getString(R.string.standby_position_summary), null,
                            activity::showStandbyWidgetEditor));
                    String[] widgetValues = {"linear", "column", "bentang", "compact"};
                    String[] widgetNames = {
                            activity.getString(R.string.standby_shape_linear), activity.getString(R.string.standby_shape_column),
                            activity.getString(R.string.standby_shape_wide), activity.getString(R.string.standby_shape_compact)};
                    int selectedWidget = Math.max(0, java.util.Arrays.asList(widgetValues)
                            .indexOf(standbyPrefs.getString("widget_layout", "compact")));
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.shape",
                            activity.getString(R.string.standby_shape_title),
                            activity.getString(R.string.standby_shape_summary),
                            () -> widgetNames[selectedWidget], () -> {
                                AlertDialog shapes = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog)
                                        .setTitle(R.string.standby_shape_title)
                                        .setSingleChoiceItems(widgetNames, selectedWidget, (d, w) -> {
                                            standbyPrefs.edit().putString("widget_layout", widgetValues[w]).apply();
                                            d.dismiss();
                                            if (renderRightPane[0] != null) renderRightPane[0].run();
                                        }).setNegativeButton(R.string.cancel_action, null).create();
                                shapes.show();
                                TvDialogStyle.apply(shapes, activity, 520, 0);
                            }));
                } else {
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.android-screensaver",
                            activity.getString(R.string.screensaver_settings_title),
                            activity.getString(R.string.screensaver_settings_summary), null,
                            () -> openDeviceSettingsOrFeedback(activity,
                                    new Intent(Settings.ACTION_DREAM_SETTINGS),
                                    new Intent(Settings.ACTION_DISPLAY_SETTINGS),
                                    new Intent(Settings.ACTION_SETTINGS))));
                    rightContent.addView(buildCardRow(activity, density, outfit, "standby.screen-off",
                            activity.getString(R.string.display_timeout_title),
                            activity.getString(R.string.display_timeout_summary), null,
                            () -> openDeviceSettingsOrFeedback(activity,
                                    new Intent(Settings.ACTION_DISPLAY_SETTINGS),
                                    new Intent(Settings.ACTION_SETTINGS))));
                    addSectionHeader(rightContent, outfit, activity.getString(R.string.android_screensaver_status_title));
                    rightContent.addView(buildStandbyDiagnosticsCard(activity, density, outfit));
                }
                int selectedIndex = standbySubtab[0] >= 0 && standbySubtab[0] < subtabViews.length
                        ? standbySubtab[0] : 0;
                ArrayList<View> standbyControls = new ArrayList<>();
                collectFocusableAfter(rightContent, tabStrip, standbyControls);
                if (!standbyControls.isEmpty()) {
                    subtabViews[selectedIndex].setNextFocusDownId(standbyControls.get(0).getId());
                    for (int i = 0; i < standbyControls.size(); i++) {
                        View control = standbyControls.get(i);
                        if (i > 0) control.setNextFocusUpId(standbyControls.get(i - 1).getId());
                        else control.setNextFocusUpId(subtabViews[selectedIndex].getId());
                        if (i + 1 < standbyControls.size()) {
                            control.setNextFocusDownId(standbyControls.get(i + 1).getId());
                        }
                    }
                }

            } else if (tab == TAB_DEVICE_SETTINGS) {
                // === TAB: DEVICE SETTINGS (GENERAL + REMOTE + ACCESSIBILITY + TV) ===
                addHeader(rightContent, outfit, activity.getString(R.string.settings_tab_device));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.device_accessibility_section));
                ResolveInfo resolvedHome = DeviceSettingsStatus.getResolvedHome(activity);
                String resolvedLabel = DeviceSettingsStatus.getDisplayLabel(activity.getPackageManager(), resolvedHome);
                String activeLabel = resolvedLabel == null || resolvedLabel.isEmpty()
                        ? activity.getString(R.string.home_status_unknown) : resolvedLabel;
                rightContent.addView(buildCardRow(activity, density, outfit, "device.default-launcher",
                        activity.getString(R.string.default_launcher_status_title),
                        activity.getString(R.string.default_launcher_status_summary), () -> activeLabel,
                        () -> showDefaultLauncherDialog(activity, density, outfit)));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.home-key",
                        activity.getString(R.string.home_key_status_title),
                        activity.getString(R.string.home_key_status_summary),
                        () -> serviceState(activity, DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, HomeKeyService.class)),
                        () -> openDeviceSettingsOrFeedback(activity, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                                new Intent(Settings.ACTION_SETTINGS))));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.input-key",
                        activity.getString(R.string.input_key_status_title),
                        activity.getString(R.string.input_key_status_summary),
                        () -> serviceState(activity, DeviceSettingsStatus.isAccessibilityServiceEnabled(activity, InputKeyService.class)),
                        () -> openDeviceSettingsOrFeedback(activity, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                                new Intent(Settings.ACTION_SETTINGS))));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.notification-access",
                        activity.getString(R.string.notification_access_title),
                        activity.getString(R.string.notification_access_summary),
                        () -> serviceState(activity, DeviceSettingsStatus.isNotificationListenerEnabled(activity, MediaNotificationListener.class)),
                        () -> openDeviceSettingsOrFeedback(activity, new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                                new Intent(Settings.ACTION_SETTINGS))));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.power_maintenance_section));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.power",
                        activity.getString(R.string.power_tv_title), activity.getString(R.string.power_tv_summary), null,
                        activity::showTurnOffDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.restart",
                        activity.getString(R.string.restart_tv_title), activity.getString(R.string.restart_tv_summary), null,
                        activity::showRestartDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "device.clear-cache",
                        activity.getString(R.string.clear_tv_cache_title), activity.getString(R.string.clear_tv_cache_summary), null,
                        activity::showCleanTvCacheDialog));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.device_information_section));
                Display display = activity.getWindowManager().getDefaultDisplay();
                Display.Mode mode = (display != null) ? display.getMode() : null;
                int physW = (mode != null) ? mode.getPhysicalWidth() : dm.widthPixels;
                int physH = (mode != null) ? mode.getPhysicalHeight() : dm.heightPixels;
                int hertz = Math.round((mode != null) ? mode.getRefreshRate() : 60f);
                String panel = physW >= 3840 || physH >= 2160 ? "4K Ultra HD · "
                        : physW >= 2560 || physH >= 1440 ? "2K QHD · "
                        : physW >= 1920 || physH >= 1080 ? "Full HD · " : "";
                rightContent.addView(buildInfoList(activity, density, outfit, "device.information",
                        activity.getString(R.string.device_information_section), new String[][] {
                        {activity.getString(R.string.device_model_title), Build.MANUFACTURER + " " + Build.MODEL},
                        {activity.getString(R.string.android_version_title),
                                activity.getString(R.string.android_version_value, Build.VERSION.RELEASE, Build.VERSION.SDK_INT)},
                        {activity.getString(R.string.physical_resolution_title), panel + physW + " × " + physH + " · " + hertz + " Hz"},
                        {activity.getString(R.string.ui_resolution_title), dm.widthPixels + " × " + dm.heightPixels + " · " + Math.round(density * 160) + " dpi"},
                        {activity.getString(R.string.storage_capacity_title), activity.getString(R.string.storage_capacity_summary,
                                android.text.format.Formatter.formatFileSize(activity, CacheCleaner.getFreeStorageBytes()),
                                android.text.format.Formatter.formatFileSize(activity, CacheCleaner.getTotalStorageBytes()))},
                }));

            } else if (tab == TAB_GENERAL) {
                // === TAB: LANGUAGE, UPDATES, HELP ===
                addHeader(rightContent, outfit, activity.getString(R.string.settings_tab_general));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_app));
                rightContent.addView(buildCardRow(activity, density, outfit, "general.language",
                        activity.getString(R.string.app_language_title), activity.getString(R.string.app_language_summary),
                        () -> AppLanguage.LANG_EN.equals(AppLanguage.getLanguage(activity)) ? "English" : "Bahasa Indonesia",
                        activity::showLanguageDialog));
                boolean hasUpdate = AppUpdateManager.isUpdateAvailable(activity);
                rightContent.addView(buildCardRow(activity, density, outfit, "general.updates",
                        activity.getString(hasUpdate ? R.string.update_available_title : R.string.check_updates_title),
                        hasUpdate ? activity.getString(R.string.update_available_summary, AppUpdateManager.getNewVersionName(activity))
                                : activity.getString(R.string.check_updates_summary),
                        () -> activity.getString(R.string.version_value, activity.getAppVersionName()),
                        () -> {
                            if (hasUpdate) AppUpdateManager.checkForUpdates(activity, true);
                            else activity.showManualUpdateDialog();
                        }));

                addSectionHeader(rightContent, outfit, activity.getString(R.string.settings_section_help));
                rightContent.addView(buildCardRow(activity, density, outfit, "general.info-actions",
                        activity.getString(R.string.info_actions_title_card), activity.getString(R.string.info_actions_summary_card), null,
                        activity::showInfoActionsDialog));
                rightContent.addView(buildCardRow(activity, density, outfit, "general.android-settings",
                        activity.getString(R.string.android_settings_title), activity.getString(R.string.android_settings_summary), null,
                        () -> {
                            if (!openDeviceSettings(activity, activity.systemIntent(Settings.ACTION_SETTINGS))) {
                                TvFeedback.show(activity, R.string.android_settings_unavailable, Toast.LENGTH_SHORT);
                            }
                        }));
            }

            if (focusedDescription != null) {
                View same = findControlByDescription(rightContent, focusedDescription);
                if (same != null && same.isFocusable()) same.requestFocus();
                else if (page != PROFILE_MAIN) {
                    View first = findFirstFocusableAfter(rightContent, rightContent.getChildAt(0));
                    if (first != null) first.requestFocus();
                } else if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
            }
            applyPopupTextShadow(rightContent, density);
        };

        searchBox.setOnClickListener(v -> {
            SoundEffects.playSelect();
            EditText searchInput = new EditText(activity);
            searchInput.setSingleLine(true);
            searchInput.setTextColor(TvUiTokens.TEXT_PRIMARY);
            searchInput.setHintTextColor(TvUiTokens.TEXT_SECONDARY);
            searchInput.setHint(R.string.settings_search_hint);
            searchInput.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
            searchInput.setPadding((int) (TvUiTokens.CARD_PADDING_HORIZONTAL_DP * density),
                    (int) (TvUiTokens.CARD_PADDING_VERTICAL_DP * density),
                    (int) (TvUiTokens.CARD_PADDING_HORIZONTAL_DP * density),
                    (int) (TvUiTokens.CARD_PADDING_VERTICAL_DP * density));
            GradientDrawable inputBg = new GradientDrawable();
            inputBg.setColor(TvUiTokens.INPUT_SURFACE);
            inputBg.setCornerRadius(TvUiTokens.CARD_RADIUS_DP * density);
            inputBg.setStroke((int) (1 * density), TvUiTokens.BORDER);
            searchInput.setBackground(inputBg);

            AlertDialog searchDialog = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog)
                    .setTitle(R.string.settings_search_title)
                    .setView(searchInput)
                    .setPositiveButton(R.string.search_action, (dialog, which) -> {
                        String query = searchInput.getText().toString().trim();
                        if (query.isEmpty()) {
                            TvFeedback.show(activity, R.string.search_keyword_required, Toast.LENGTH_SHORT);
                            return;
                        }
                        List<SearchEntry> matches = new ArrayList<>();
                        for (SearchEntry entry : buildSearchEntries(activity)) {
                            if (SettingsSearchIndex.matches(query, entry.title, entry.summary)) {
                                matches.add(entry);
                            }
                        }
                        if (matches.isEmpty()) {
                            TvFeedback.show(activity, R.string.settings_search_not_found, Toast.LENGTH_LONG);
                            return;
                        }
                        String[] choices = new String[matches.size()];
                        for (int i = 0; i < matches.size(); i++) {
                            SearchEntry entry = matches.get(i);
                            choices[i] = entry.title + "  ·  " + settingsCategoryLabel(activity, entry.tabId);
                        }
                        AlertDialog resultsDialog = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog)
                                .setTitle(R.string.settings_search_results)
                                .setItems(choices, (resultDialog, index) -> {
                                    SearchEntry selected = matches.get(index);
                                    activeTab[0] = selected.tabId;
                                    if (selected.tabId == TAB_STANDBY) standbySubtab[0] = selected.page;
                                    profilePage[0] = selected.tabId == TAB_PROFILE ? selected.page : PROFILE_MAIN;
                                    if (selected.tabId == TAB_PROFILE) {
                                        activeSidebarView[0] = profileCard;
                                    } else {
                                        for (NavItem item : navItems) {
                                            if (item.tabId == selected.tabId) {
                                                activeSidebarView[0] = item.rowView;
                                                break;
                                            }
                                        }
                                    }
                                    updateSidebarSelection.run();
                                    renderRightPane[0].run();
                                    rightContent.post(() -> {
                                        View target = findControlBySearchEntry(rightContent, selected);
                                        if (target != null && target.isFocusable() && target.requestFocus()) return;
                                        if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
                                    });
                                })
                                .setNegativeButton(R.string.cancel_action, null)
                                .create();
                        resultsDialog.show();
                        TvDialogStyle.apply(resultsDialog, activity, 620, 0);
                    })
                    .setNegativeButton(R.string.cancel_action, null)
                    .create();
            searchDialog.show();
            TvDialogStyle.apply(searchDialog, activity, 620, 0);
            searchInput.requestFocus();
        });

        // Initial render of Tab 0 (Profile)
        updateSidebarSelection.run();
        renderRightPane[0].run();

        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding((int) (10 * density), 0, (int) (8 * density), (int) (6 * density));
        LinearLayout brandBlock = new LinearLayout(activity);
        brandBlock.setOrientation(LinearLayout.VERTICAL);
        TextView brandTitle = new TextView(activity);
        brandTitle.setText(R.string.settings_brand);
        brandTitle.setTextSize(TvUiTokens.SETTINGS_BRAND_SP);
        brandTitle.setSingleLine(true);
        brandTitle.setTextColor(TvUiTokens.TEXT_PRIMARY);
        brandTitle.setTypeface(outfit, Typeface.BOLD);
        brandBlock.addView(brandTitle);
        TextView brandSubtitle = new TextView(activity);
        brandSubtitle.setText(R.string.global_settings_header);
        brandSubtitle.setTextSize(TvUiTokens.SETTINGS_ROW_SUMMARY_SP);
        brandSubtitle.setTypeface(outfit, Typeface.NORMAL);
        brandSubtitle.setTextColor(TvUiTokens.TEXT_SECONDARY);
        brandBlock.addView(brandSubtitle);
        header.addView(brandBlock, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(searchBox, new LinearLayout.LayoutParams(
                (int) (290 * density), (int) (TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP * density)));

        // Reuse the existing E01/MainActivity network-state owner; Settings is read-only here.
        TextView wifiStatus = new TextView(activity);
        wifiStatus.setText(activity.getString(R.string.wifi) + "  ·  "
                + activity.getGlobalSettingsNetworkSummary());
        wifiStatus.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        wifiStatus.setTypeface(outfit, Typeface.NORMAL);
        wifiStatus.setGravity(Gravity.CENTER_VERTICAL);
        wifiStatus.setTextColor(TvUiTokens.TEXT_PRIMARY);
        wifiStatus.setSingleLine(true);
        wifiStatus.setMaxWidth((int) (230 * density));
        wifiStatus.setEllipsize(android.text.TextUtils.TruncateAt.END);
        wifiStatus.setPadding((int) (16 * density), 0, (int) (16 * density), 0);
        GradientDrawable wifiStatusBg = new GradientDrawable();
        wifiStatusBg.setColor(TvUiTokens.SURFACE);
        wifiStatusBg.setCornerRadius(TvUiTokens.NAV_ROW_RADIUS_DP * density);
        wifiStatusBg.setStroke((int) density, TvUiTokens.BORDER);
        wifiStatus.setBackground(wifiStatusBg);
        wifiStatus.setContentDescription(wifiStatus.getText());
        LinearLayout.LayoutParams wifiStatusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, (int) (TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP * density));
        wifiStatusLp.setMarginStart((int) (12 * density));
        header.addView(wifiStatus, wifiStatusLp);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setGravity(Gravity.CENTER);
        // A page that scrolls must end at the header, not slide over the search box.
        body.setClipChildren(true);
        body.setClipToPadding(false);
        body.addView(leftCol, leftLp);
        body.addView(rightCol, rightLp);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (int) (54 * density)));
        root.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        WeakReference<View> originFocus = new WeakReference<>(activity.getCurrentFocus());
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
        builder.setView(root);
        AlertDialog dialog = builder.create();
        dialogHolder[0] = dialog;
        dialog.setOnKeyListener((d, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_BACK || profilePage[0] == PROFILE_MAIN) return false;
            // The page closes on release; the press is ours too, or the popup would close with it.
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                openProfilePage.accept(PROFILE_MAIN);
            }
            return true;
        });
        sSettingsHost = new WeakReference<>(activity);
        sSettingsDialog = new WeakReference<>(dialog);
        sSettingsNetworkStatus = new WeakReference<>(wifiStatus);
        sSettingsRightContent = new WeakReference<>(rightContent);
        sSettingsRightScroll = new WeakReference<>(rightScroll);
        sSettingsPaneRefresh = new WeakReference<>(renderRightPane[0]);
        sSettingsActiveTab = new WeakReference<>(activeTab);
        sSettingsActiveSidebarView = new WeakReference<>(activeSidebarView);
        final ViewTreeObserver.OnGlobalFocusChangeListener[] focusListener =
                new ViewTreeObserver.OnGlobalFocusChangeListener[1];
        dialog.setOnDismissListener(d -> {
            if (focusListener[0] != null && root.getViewTreeObserver().isAlive()) {
                root.getViewTreeObserver().removeOnGlobalFocusChangeListener(focusListener[0]);
            }
            sDpadLeftTarget = null;
            clearHostReferences(activity);
            View origin = originFocus.get();
            if (origin != null && origin.isFocusable() && origin.isShown()) {
                origin.post(origin::requestFocus);
            }
        });
        // A choice dialog, or a trip to another screen, may have changed what the rows say.
        root.getViewTreeObserver().addOnWindowFocusChangeListener(hasFocus -> {
            if (hasFocus) refreshValues(rightContent);
        });
        applyPopupTextShadow(root, density);
        dialog.show();

        // Keep a validated path into the active pane so a recreated Settings dialog can return
        // to the last control. If the content has changed, restoration falls back to the sidebar.
        focusListener[0] = (oldFocus, newFocus) -> {
            if (newFocus == null) return;
            if (isDescendantOf(rightContent, newFocus)) {
                String path = focusPath(rightContent, newFocus);
                if (path != null) {
                    navigationPrefs.edit()
                            .putString(PREF_SETTINGS_FOCUS_AREA, "right")
                            .putString(PREF_SETTINGS_FOCUS_PATH, path)
                            .putString(PREF_SETTINGS_FOCUS_SIGNATURE, focusSignature(newFocus))
                            .putInt(PREF_SETTINGS_FOCUS_TAB, activeTab[0])
                            .putInt(rightScrollKey(activeTab[0]), rightScroll.getScrollY())
                            .apply();
                }
            } else if (isDescendantOf(leftCol, newFocus)) {
                String path = focusPath(leftCol, newFocus);
                if (path != null) {
                    navigationPrefs.edit()
                            .putString(PREF_SETTINGS_FOCUS_AREA, "sidebar")
                            .putString(PREF_SETTINGS_FOCUS_PATH, path)
                            .putString(PREF_SETTINGS_FOCUS_SIGNATURE, focusSignature(newFocus))
                            .putInt(PREF_SETTINGS_FOCUS_TAB, activeTab[0])
                            .putInt(PREF_SETTINGS_LEFT_SCROLL, leftScroll.getScrollY())
                            .apply();
                }
            }
        };
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(focusListener[0]);

        TvDialogStyle.apply(dialog, activity, 1000, 580);

        leftScroll.post(() -> leftScroll.scrollTo(0,
                Math.max(0, navigationPrefs.getInt(PREF_SETTINGS_LEFT_SCROLL, 0))));
        String savedFocusArea = navigationPrefs.getString(PREF_SETTINGS_FOCUS_AREA, "sidebar");
        int savedFocusTab = navigationPrefs.getInt(PREF_SETTINGS_FOCUS_TAB, -1);
        String savedFocusPath = navigationPrefs.getString(PREF_SETTINGS_FOCUS_PATH, null);
        String savedFocusSignature = navigationPrefs.getString(PREF_SETTINGS_FOCUS_SIGNATURE, null);
        if (savedFocusTab == activeTab[0] && "right".equals(savedFocusArea)) {
            root.post(() -> {
                rightScroll.scrollTo(0, Math.max(0, navigationPrefs.getInt(rightScrollKey(activeTab[0]), 0)));
                rightScroll.post(() -> {
                    View restored = resolveFocusPath(rightContent, savedFocusPath, savedFocusSignature);
                    if (restored == null) {
                        restored = resolveLegacyRightFocusPath(rightContent, activeTab[0],
                                savedFocusPath, savedFocusSignature);
                    }
                    if (restored != null && restored.requestFocus()) return;
                    if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
                    else profileCard.requestFocus();
                });
            });
        } else if (savedFocusTab == activeTab[0] && "sidebar".equals(savedFocusArea)) {
            root.post(() -> {
                View restored = resolveFocusPath(leftCol, savedFocusPath, savedFocusSignature);
                if (restored == null) {
                    restored = resolveLegacySidebarFocusPath(leftCol, searchBox,
                            savedFocusPath, savedFocusSignature);
                }
                if (restored != null && restored.requestFocus()) return;
                if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
                else profileCard.requestFocus();
            });
        } else {
            root.post(() -> {
                if (activeSidebarView[0] != null) activeSidebarView[0].requestFocus();
                else profileCard.requestFocus();
            });
        }
    }

    private static void clearHostReferences(MainActivity activity) {
        if (sSettingsHost == null || sSettingsHost.get() != activity) return;
        sDpadLeftTarget = null;
        sSettingsHost = null;
        sSettingsDialog = null;
        sSettingsNetworkStatus = null;
        sSettingsRightContent = null;
        sSettingsRightScroll = null;
        sSettingsPaneRefresh = null;
        sSettingsActiveTab = null;
        sSettingsActiveSidebarView = null;
    }

    /** Called from the existing host network-state path; no second connectivity callback is added. */
    static void refreshNetworkStatus(MainActivity activity) {
        if (activity == null || sSettingsHost == null || sSettingsHost.get() != activity) return;
        TextView status = sSettingsNetworkStatus == null ? null : sSettingsNetworkStatus.get();
        if (status == null) return;
        CharSequence value = activity.getString(R.string.wifi) + "  ·  "
                + activity.getGlobalSettingsNetworkSummary();
        status.setText(value);
        status.setContentDescription(value);
    }

    /** Refresh external Android device state on return without discarding the focused Settings control. */
    static void onHostResumed(MainActivity activity) {
        if (activity == null || sSettingsHost == null || sSettingsHost.get() != activity) return;
        AlertDialog dialog = sSettingsDialog == null ? null : sSettingsDialog.get();
        if (dialog == null || !dialog.isShowing()) return;
        refreshNetworkStatus(activity);

        int[] activeTab = sSettingsActiveTab == null ? null : sSettingsActiveTab.get();
        if (activeTab == null || NavigationState.normalizeSettingsTab(activeTab[0]) != TAB_DEVICE_SETTINGS) return;
        LinearLayout content = sSettingsRightContent == null ? null : sSettingsRightContent.get();
        ScrollView scroll = sSettingsRightScroll == null ? null : sSettingsRightScroll.get();
        Runnable refresh = sSettingsPaneRefresh == null ? null : sSettingsPaneRefresh.get();
        View[] sidebar = sSettingsActiveSidebarView == null ? null : sSettingsActiveSidebarView.get();
        if (content == null || scroll == null || refresh == null) return;

        View focused = content.findFocus();
        boolean restoreRight = focused != null;
        String focusedDescription = focused != null && focused.getContentDescription() != null
                ? focused.getContentDescription().toString() : null;
        int previousScroll = scroll.getScrollY();
        refresh.run();
        scroll.post(() -> {
            scroll.scrollTo(0, previousScroll);
            if (restoreRight && focusedDescription != null) {
                View target = findControlByDescription(content, focusedDescription);
                if (target != null && target.isFocusable() && target.requestFocus()) return;
            }
            if (sidebar != null && sidebar.length > 0 && sidebar[0] != null) {
                sidebar[0].requestFocus();
            }
        });
    }

    /** Builds the open page again, for a change made outside the popup. */
    static void refreshPane() {
        Runnable refresh = sSettingsPaneRefresh == null ? null : sSettingsPaneRefresh.get();
        if (refresh != null) refresh.run();
    }

    static void onHostDestroyed(MainActivity activity) {
        clearHostReferences(activity);
    }

    /** The frosted sheet behind the categories and behind the page: two panels, one material. */
    private static GradientDrawable settingsPanel(float density) {
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(TvUiTokens.GLASS_VEIL_COLOR);
        panel.setCornerRadius(TvUiTokens.CARD_RADIUS_DP * density);
        panel.setStroke(Math.max(1, Math.round(density)), TvUiTokens.SETTINGS_ROW_EDGE);
        return panel;
    }

    private static ImageView glyph(Context ctx, int iconRes) {
        ImageView icon = new ImageView(ctx);
        icon.setImageResource(iconRes);
        icon.setColorFilter(TvUiTokens.TEXT_PRIMARY);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return icon;
    }

    /** Icon, name and purpose of a page. A page behind another one starts with a way back. */
    private static LinearLayout pageHeader(Context ctx, float density, Typeface font, int iconRes,
                                           String title, String summary, Runnable back) {
        LinearLayout header = new LinearLayout(ctx);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, (int) (12 * density));
        ImageView icon = glyph(ctx, back == null ? iconRes : R.drawable.ic_chevron_left);
        int size = (int) (TvUiTokens.SETTINGS_CONTROL_HEIGHT_DP * density);
        int inset = (int) ((back == null ? 4 : 8) * density);
        icon.setPadding(inset, inset, inset, inset);
        if (back != null) {
            icon.setTag("settings.back");
            icon.setFocusable(true);
            icon.setClickable(true);
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            icon.setContentDescription(ctx.getString(R.string.back_action));
            icon.setBackground(TvFocusIndicator.createRoundedStateBackground(density,
                    TvUiTokens.NAV_ROW_RADIUS_DP, TvUiTokens.SETTINGS_ROW_GLASS, TvUiTokens.SURFACE_FOCUSED,
                    TvUiTokens.SETTINGS_ROW_EDGE, TvUiTokens.SETTINGS_CURSOR));
            icon.setOnClickListener(v -> back.run());
            icon.setOnKeyListener(LEFT_TO_CATEGORIES);
        }
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(size, size);
        iconLp.setMarginEnd((int) (12 * density));
        header.addView(icon, iconLp);

        LinearLayout words = new LinearLayout(ctx);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(ctx);
        name.setText(title);
        name.setTextSize(TvUiTokens.SETTINGS_PAGE_TITLE_SP);
        name.setTextColor(TvUiTokens.TEXT_PRIMARY);
        name.setTypeface(font, Typeface.BOLD);
        words.addView(name);
        TextView purpose = new TextView(ctx);
        purpose.setText(summary);
        purpose.setTextSize(TvUiTokens.SETTINGS_ROW_SUMMARY_SP);
        purpose.setTextColor(TvUiTokens.TEXT_SECONDARY);
        purpose.setTypeface(font, Typeface.NORMAL);
        words.addView(purpose);
        header.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return header;
    }

    /** The active profile at a glance. It shows; the rows beside it change. */
    private static LinearLayout profileHero(Context ctx, float density, Typeface font,
                                            ProfileManager.UserProfile profile, boolean childMode) {
        LinearLayout hero = new LinearLayout(ctx);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER);
        hero.setPadding((int) (12 * density), (int) (12 * density), (int) (12 * density), (int) (12 * density));
        GradientDrawable glass = new GradientDrawable();
        glass.setColor(TvUiTokens.SETTINGS_ROW_GLASS);
        glass.setCornerRadius(TvUiTokens.CARD_RADIUS_DP * density);
        glass.setStroke(Math.max(1, Math.round(density)), TvUiTokens.SETTINGS_ROW_EDGE);
        hero.setBackground(glass);

        int avatar = Math.round(112 * density);
        ImageView picture = new ImageView(ctx);
        picture.setImageDrawable(ProfileManager.getAvatarDrawable(ctx, profile, avatar, childMode));
        hero.addView(picture, new LinearLayout.LayoutParams(avatar, avatar));

        TextView name = new TextView(ctx);
        name.setText(profile.name);
        name.setTextSize(TvUiTokens.SETTINGS_BRAND_SP);
        name.setTextColor(TvUiTokens.TEXT_PRIMARY);
        name.setTypeface(font, Typeface.BOLD);
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(0, (int) (12 * density), 0, (int) (4 * density));
        hero.addView(name);

        TextView state = new TextView(ctx);
        state.setText("●  " + ctx.getString(childMode ? R.string.child_mode_switch_title : R.string.active_label));
        state.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        state.setTextColor(childMode ? TvUiTokens.WARNING : TvUiTokens.SUCCESS);
        state.setTypeface(font, Typeface.BOLD);
        state.setGravity(Gravity.CENTER);
        hero.addView(state);
        return hero;
    }

    /** The picture in use and a few others: what the avatar row leads to. */
    private static LinearLayout avatarSamples(Context ctx, float density, ProfileManager.UserProfile profile,
                                              boolean childMode) {
        LinearLayout samples = new LinearLayout(ctx);
        int size = Math.round(32 * density);
        int shown = 0;
        for (int i = -1; i < ProfileManager.AVATAR_NAMES.length && shown < 4; i++) {
            if (i >= 0 && ProfileManager.isBuiltInAvatarSelected(profile, i)) continue;
            ImageView sample = new ImageView(ctx);
            if (i < 0) sample.setImageDrawable(ProfileManager.getAvatarDrawable(ctx, profile, size, childMode));
            else sample.setImageResource(ProfileManager.getAvatarResId(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            if (shown++ > 0) lp.setMarginStart((int) (8 * density));
            samples.addView(sample, lp);
        }
        return samples;
    }

    private static ValueView valueLabel(Context ctx, Typeface font, Supplier<String> value) {
        ValueView label = new ValueView(ctx, value);
        label.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
        label.setTextColor(TvUiTokens.ACCENT_SECTION);
        label.setTypeface(font, Typeface.BOLD);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setMaxWidth((int) (150 * ctx.getResources().getDisplayMetrics().density));
        return label;
    }

    /** A front-page row: what it is, how it stands, and an arrow because it opens something. */
    private static LinearLayout frontRow(Context ctx, float density, Typeface font, String id, int iconRes,
                                         String title, View value, Runnable action) {
        LinearLayout end = new LinearLayout(ctx);
        end.setGravity(Gravity.CENTER_VERTICAL);
        end.addView(value);
        LinearLayout.LayoutParams arrowLp = new LinearLayout.LayoutParams((int) (20 * density), (int) (20 * density));
        arrowLp.setMarginStart((int) (8 * density));
        end.addView(glyph(ctx, R.drawable.ic_chevron_right), arrowLp);

        LinearLayout row = buildRow(ctx, density, font, id, title, null, end);
        row.setMinimumHeight((int) (TvUiTokens.SETTINGS_FRONT_ROW_HEIGHT_DP * density));
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams((int) (24 * density), (int) (24 * density));
        iconLp.setMarginEnd((int) (14 * density));
        row.addView(glyph(ctx, iconRes), 0, iconLp);
        row.setOnClickListener(v -> {
            SoundEffects.playSelect();
            action.run();
        });
        return row;
    }

    private static TextView sectionLabel(Context ctx, Typeface font, String title) {
        float density = ctx.getResources().getDisplayMetrics().density;
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextSize(TvUiTokens.SETTINGS_SECTION_SP);
        tv.setTextColor(TvUiTokens.ACCENT_SECTION);
        tv.setTypeface(font, Typeface.BOLD);
        tv.setPadding((int) (4 * density), (int) (10 * density), 0, (int) (6 * density));
        return tv;
    }

    private static void addSectionHeader(LinearLayout root, Typeface font, String title) {
        root.addView(sectionLabel(root.getContext(), font, title));
    }

    private static void addHeader(LinearLayout root, Typeface font, String title) {
        TextView tv = new TextView(root.getContext());
        tv.setText(title);
        tv.setTextSize(TvUiTokens.SETTINGS_PAGE_TITLE_SP);
        tv.setTextColor(TvUiTokens.TEXT_PRIMARY);
        tv.setTypeface(font, Typeface.BOLD);
        tv.setPadding(0, 0, 0, (int) (4 * root.getContext().getResources().getDisplayMetrics().density));
        root.addView(tv);
    }

    private static String serviceState(Context ctx, boolean enabled) {
        return ctx.getString(enabled ? R.string.device_service_enabled : R.string.device_service_disabled);
    }

    static final class SearchEntry {
        final String id;
        final int tabId;
        /** The StandBy subtab or Profile page that holds the control; 0 elsewhere. */
        final int page;
        final String title;
        final String summary;

        SearchEntry(String id, int tabId, int page, String title, String summary) {
            this.id = id;
            this.tabId = tabId;
            this.page = page;
            this.title = title;
            this.summary = summary == null ? "" : summary;
        }
    }

    private static void addSearchEntry(List<SearchEntry> entries, String id, int tabId,
                                       String title, String summary) {
        addSearchEntry(entries, id, tabId, 0, title, summary);
    }

    private static void addSearchEntry(List<SearchEntry> entries, String id, int tabId, int page,
                                       String title, String summary) {
        entries.add(new SearchEntry(id, tabId, page, title, summary));
    }

    /** Every control the search can open: same id, title and summary as the row itself. */
    static List<SearchEntry> buildSearchEntries(MainActivity activity) {
        ArrayList<SearchEntry> entries = new ArrayList<>();
        addSearchEntry(entries, "profile.avatar.upload", TAB_PROFILE, PROFILE_AVATAR,
                activity.getString(R.string.avatar_upload_qr_action), activity.getString(R.string.avatar_upload_qr_summary));
        addSearchEntry(entries, "profile.avatar.default", TAB_PROFILE, PROFILE_AVATAR,
                activity.getString(R.string.avatar_use_default_action), activity.getString(R.string.avatar_use_default_summary));
        addSearchEntry(entries, PROFILE_PAGE_ROWS[PROFILE_AVATAR], TAB_PROFILE,
                activity.getString(R.string.profile_avatars_title), activity.getString(R.string.avatar_upload_qr_summary));
        addSearchEntry(entries, PROFILE_PAGE_ROWS[PROFILE_LIST], TAB_PROFILE,
                activity.getString(R.string.profile_list_title), activity.getString(R.string.profile_list_summary));
        addSearchEntry(entries, PROFILE_PAGE_ROWS[PROFILE_PARENTAL], TAB_PROFILE,
                activity.getString(R.string.parent_controls_section), activity.getString(R.string.child_mode_switch_description));
        addSearchEntry(entries, "profile.rename", TAB_PROFILE,
                activity.getString(R.string.profile_rename_title), activity.getString(R.string.profile_rename_summary));
        ProfileManager.UserProfile activeProfile = ProfileManager.getActiveProfile(activity);
        for (int i = 0; i < ProfileManager.AVATAR_NAMES.length; i++) {
            addSearchEntry(entries, "profile.avatar.builtin." + i, TAB_PROFILE, PROFILE_AVATAR,
                    ProfileManager.AVATAR_NAMES[i],
                    activity.getString(R.string.active_profile_avatar_header, activeProfile.name));
        }
        for (ProfileManager.UserProfile profile : ProfileManager.getAllProfiles(activity)) {
            addSearchEntry(entries, "profile.profile." + profile.id, TAB_PROFILE, PROFILE_LIST,
                    profile.name, activity.getString(R.string.profile_user_title, profile.name));
        }
        addSearchEntry(entries, "profile.add", TAB_PROFILE, PROFILE_LIST,
                activity.getString(R.string.add_profile_card_title), activity.getString(R.string.add_profile_card_summary));
        addSearchEntry(entries, "profile.child-mode", TAB_PROFILE, PROFILE_PARENTAL,
                activity.getString(R.string.child_mode_switch_title), activity.getString(R.string.child_mode_switch_description));
        addSearchEntry(entries, "profile.lock-apps", TAB_PROFILE, PROFILE_PARENTAL,
                activity.getString(R.string.lock_apps_row_title), activity.getString(R.string.lock_apps_row_summary));
        addSearchEntry(entries, "profile.hide-apps", TAB_PROFILE, PROFILE_PARENTAL,
                activity.getString(R.string.hide_apps_row_title), activity.getString(R.string.hide_apps_row_summary));
        addSearchEntry(entries, "profile.pin", TAB_PROFILE, PROFILE_PARENTAL,
                activity.getString(R.string.change_pin_title), activity.getString(R.string.change_pin_summary));

        addSearchEntry(entries, "home.dock-orientation", TAB_HOME_SCREEN,
                activity.getString(R.string.dock_orientation_title), activity.getString(R.string.dock_orientation_summary));
        addSearchEntry(entries, "home.dock-capacity", TAB_HOME_SCREEN,
                activity.getString(R.string.dock_capacity_title), activity.getString(R.string.dock_capacity_summary));
        addSearchEntry(entries, "home.weather", TAB_HOME_SCREEN,
                activity.getString(R.string.weather_widget_title), activity.getString(R.string.weather_widget_summary));
        addSearchEntry(entries, "home.interface-sound", TAB_HOME_SCREEN,
                activity.getString(R.string.interface_sound_title), activity.getString(R.string.interface_sound_summary));

        addSearchEntry(entries, "appearance.wallpaper-collection", TAB_APPEARANCE,
                activity.getString(R.string.wallpaper_collection_title), activity.getString(R.string.wallpaper_collection_summary));
        addSearchEntry(entries, "appearance.wallpaper-interval", TAB_APPEARANCE,
                activity.getString(R.string.wallpaper_interval_title), activity.getString(R.string.wallpaper_interval_summary));
        addSearchEntry(entries, "appearance.custom-wallpaper", TAB_APPEARANCE,
                activity.getString(R.string.wallpaper_manage_title_card), activity.getString(R.string.wallpaper_manage_summary_card));
        addSearchEntry(entries, "effects.glass", TAB_APPEARANCE,
                activity.getString(R.string.glass_effect_setting_title), activity.getString(R.string.glass_effect_setting_description));
        addSearchEntry(entries, "effects.icon-animation", TAB_APPEARANCE,
                activity.getString(R.string.icon_animation_setting_title), activity.getString(R.string.icon_animation_setting_description));
        addSearchEntry(entries, "effects.icon-glow", TAB_APPEARANCE,
                activity.getString(R.string.icon_glow_setting_title), activity.getString(R.string.icon_glow_setting_description));
        addSearchEntry(entries, "effects.weather", TAB_APPEARANCE,
                activity.getString(R.string.weather_animation_setting_title), activity.getString(R.string.weather_animation_setting_description));

        addSearchEntry(entries, "prayer.location", TAB_PRAYER,
                activity.getString(R.string.location_prayer_title), activity.getString(R.string.location_prayer_summary));
        addSearchEntry(entries, "prayer.azan", TAB_PRAYER,
                activity.getString(R.string.azan_settings_row_title), activity.getString(R.string.azan_settings_row_summary));
        addSearchEntry(entries, "prayer.panel", TAB_PRAYER,
                activity.getString(R.string.prayer_panel_title), activity.getString(R.string.prayer_panel_summary));
        addSearchEntry(entries, "prayer.daily-ayah", TAB_PRAYER,
                activity.getString(R.string.daily_ayah_switch_title), activity.getString(R.string.daily_ayah_switch_summary));

        addSearchEntry(entries, "standby.enabled", TAB_STANDBY, STANDBY_GENERAL,
                activity.getString(R.string.standby_enable_title), activity.getString(R.string.standby_enable_summary));
        addSearchEntry(entries, "standby.preview", TAB_STANDBY, STANDBY_GENERAL,
                activity.getString(R.string.standby_preview_title), activity.getString(R.string.standby_preview_summary));
        addSearchEntry(entries, "standby.use-photos", TAB_STANDBY, STANDBY_PHOTOS,
                activity.getString(R.string.standby_use_photos_title), activity.getString(R.string.standby_use_photos_summary));
        addSearchEntry(entries, "standby.upload", TAB_STANDBY, STANDBY_PHOTOS,
                activity.getString(R.string.standby_upload_title), activity.getString(R.string.standby_upload_summary));
        if (activity.getStandbyPhotoCount() > 0) {
            addSearchEntry(entries, "standby.clear-photos", TAB_STANDBY, STANDBY_PHOTOS,
                    activity.getString(R.string.standby_clear_title), activity.getString(R.string.standby_clear_summary));
        }
        addSearchEntry(entries, "standby.position", TAB_STANDBY, STANDBY_LAYOUT,
                activity.getString(R.string.standby_position_title), activity.getString(R.string.standby_position_summary));
        addSearchEntry(entries, "standby.shape", TAB_STANDBY, STANDBY_LAYOUT,
                activity.getString(R.string.standby_shape_title), activity.getString(R.string.standby_shape_summary));
        addSearchEntry(entries, "standby.android-screensaver", TAB_STANDBY, STANDBY_ANDROID,
                activity.getString(R.string.screensaver_settings_title), activity.getString(R.string.screensaver_settings_summary));
        addSearchEntry(entries, "standby.screen-off", TAB_STANDBY, STANDBY_ANDROID,
                activity.getString(R.string.display_timeout_title), activity.getString(R.string.display_timeout_summary));

        addSearchEntry(entries, "device.default-launcher", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.default_launcher_status_title), activity.getString(R.string.default_launcher_status_summary));
        addSearchEntry(entries, "device.home-key", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.home_key_status_title), activity.getString(R.string.home_key_status_summary));
        addSearchEntry(entries, "device.input-key", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.input_key_status_title), activity.getString(R.string.input_key_status_summary));
        addSearchEntry(entries, "device.notification-access", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.notification_access_title), activity.getString(R.string.notification_access_summary));
        addSearchEntry(entries, "device.power", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.power_tv_title), activity.getString(R.string.power_tv_summary));
        addSearchEntry(entries, "device.restart", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.restart_tv_title), activity.getString(R.string.restart_tv_summary));
        addSearchEntry(entries, "device.clear-cache", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.clear_tv_cache_title), activity.getString(R.string.clear_tv_cache_summary));
        addSearchEntry(entries, "device.information", TAB_DEVICE_SETTINGS,
                activity.getString(R.string.device_information_section), activity.getString(R.string.device_information_keywords));

        addSearchEntry(entries, "general.language", TAB_GENERAL,
                activity.getString(R.string.app_language_title), activity.getString(R.string.app_language_summary));
        addSearchEntry(entries, "general.updates", TAB_GENERAL,
                activity.getString(R.string.check_updates_title), activity.getString(R.string.check_updates_summary));
        addSearchEntry(entries, "general.info-actions", TAB_GENERAL,
                activity.getString(R.string.info_actions_title_card), activity.getString(R.string.info_actions_summary_card));
        addSearchEntry(entries, "general.android-settings", TAB_GENERAL,
                activity.getString(R.string.android_settings_title), activity.getString(R.string.android_settings_summary));
        return entries;
    }

    private static String settingsCategoryLabel(MainActivity activity, int tabId) {
        switch (NavigationState.normalizeSettingsTab(tabId)) {
            case TAB_PROFILE: return activity.getString(R.string.settings_tab_profile);
            case TAB_HOME_SCREEN: return activity.getString(R.string.settings_tab_home);
            case TAB_APPEARANCE: return activity.getString(R.string.settings_tab_appearance);
            case TAB_PRAYER: return activity.getString(R.string.settings_tab_prayer);
            case TAB_STANDBY: return activity.getString(R.string.settings_tab_standby);
            case TAB_DEVICE_SETTINGS: return activity.getString(R.string.settings_tab_device);
            case TAB_GENERAL: return activity.getString(R.string.settings_tab_general);
            default: return activity.getString(R.string.settings_tab_profile);
        }
    }

    private static View findControlBySearchEntry(View root, SearchEntry entry) {
        if (root == null || entry == null) return null;
        Object stableId = root.getTag();
        if (entry.id.equals(stableId)) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findControlBySearchEntry(group.getChildAt(i), entry);
                if (found != null) return found;
            }
        }
        CharSequence description = root.getContentDescription();
        if (description != null && entry.title.contentEquals(description) && root.isFocusable()) {
            root.setTag(entry.id);
            return root;
        }
        return null;
    }

    private static View findControlByDescription(View root, String description) {
        if (root == null || description == null) return null;
        CharSequence current = root.getContentDescription();
        if (current != null && description.contentEquals(current)) return root;
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findControlByDescription(group.getChildAt(i), description);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** The current value of a setting, shown at the end of its row and read again when the window returns. */
    private static final class ValueView extends TextView {
        private final Supplier<String> source;

        ValueView(Context ctx, Supplier<String> source) {
            super(ctx);
            this.source = source;
            refresh();
        }

        void refresh() {
            setText(source.get());
        }
    }

    private static void refreshValues(View view) {
        if (view instanceof ValueView) ((ValueView) view).refresh();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) refreshValues(group.getChildAt(i));
        }
    }

    /** One settings capsule: title and summary, then whatever the row ends with. */
    private static LinearLayout buildRow(Context ctx, float density, Typeface font, String id,
                                         String title, String subtitle, View trailing) {
        int padH = (int) (TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP * density);
        int padV = (int) (TvUiTokens.SETTINGS_ROW_PADDING_VERTICAL_DP * density);
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(padH, padV, padH, padV);
        card.setMinimumHeight((int) (TvUiTokens.SETTINGS_ROW_MIN_HEIGHT_DP * density));
        card.setFocusable(true);
        card.setClickable(true);
        card.setContentDescription(title);
        card.setId(View.generateViewId());
        if (id != null) card.setTag(id);
        card.setBackground(TvFocusIndicator.createRoundedStateBackground(
                density, TvUiTokens.CARD_RADIUS_DP, TvUiTokens.SETTINGS_ROW_GLASS,
                TvUiTokens.SURFACE_FOCUSED, TvUiTokens.SETTINGS_ROW_EDGE, TvUiTokens.SETTINGS_CURSOR));

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextSize(TvUiTokens.SETTINGS_ROW_TITLE_SP);
        tvTitle.setTextColor(TvUiTokens.TEXT_PRIMARY);
        tvTitle.setTypeface(font, Typeface.BOLD);
        textCol.addView(tvTitle);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView tvSub = new TextView(ctx);
            tvSub.setText(subtitle);
            tvSub.setTextSize(TvUiTokens.SETTINGS_ROW_SUMMARY_SP);
            tvSub.setTextColor(TvUiTokens.TEXT_SECONDARY);
            tvSub.setTypeface(font, Typeface.NORMAL);
            tvSub.setPadding(0, (int) (2 * density), 0, 0);
            textCol.addView(tvSub);
        }
        card.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (trailing != null) {
            LinearLayout.LayoutParams trailingLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            trailingLp.setMarginStart((int) (14 * density));
            card.addView(trailing, trailingLp);
        }

        card.setOnKeyListener(LEFT_TO_CATEGORIES);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = (int) (TvUiTokens.SETTINGS_ROW_GAP_DP * density);
        card.setLayoutParams(lp);
        return card;
    }

    /** A row that opens something. {@code value} may be null when there is nothing to report. */
    private static LinearLayout buildCardRow(Context ctx, float density, Typeface font, String id, String title,
                                             String subtitle, Supplier<String> value, Runnable action) {
        ValueView tvValue = null;
        if (value != null) {
            tvValue = new ValueView(ctx, value);
            tvValue.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            tvValue.setTextColor(TvUiTokens.ACCENT_SECTION);
            tvValue.setTypeface(font, Typeface.BOLD);
            tvValue.setSingleLine(true);
            tvValue.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tvValue.setMaxWidth((int) (190 * density));
        }
        LinearLayout card = buildRow(ctx, density, font, id, title, subtitle, tvValue);
        card.setOnClickListener(v -> {
            if (action != null) action.run();
        });
        return card;
    }

    private static LinearLayout buildSwitchRow(Context ctx, float density, Typeface font, String id, String title,
                                               String subtitle, boolean isChecked, SwitchCallback callback) {
        Switch sw = new Switch(ctx);
        sw.setChecked(isChecked);
        sw.setFocusable(false);
        sw.setClickable(false);
        LinearLayout card = buildRow(ctx, density, font, id, title, subtitle, sw);
        card.setOnClickListener(v -> {
            SoundEffects.playSelect();
            boolean newVal = !sw.isChecked();
            sw.setChecked(newVal);
            if (callback != null) callback.onChanged(newVal);
        });
        return card;
    }

    /** Facts in one capsule. It takes the cursor only so that the pane can scroll down to it. */
    private static LinearLayout buildInfoList(Context ctx, float density, Typeface font, String id,
                                              String description, String[][] facts) {
        int padH = (int) (TvUiTokens.SETTINGS_ROW_PADDING_HORIZONTAL_DP * density);
        int padV = (int) (TvUiTokens.SETTINGS_ROW_PADDING_VERTICAL_DP * density);
        LinearLayout card = buildRow(ctx, density, font, id, description, null, null);
        card.removeAllViews();
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.NO_GRAVITY);
        card.setPadding(padH, padV, padH, padV);
        card.setClickable(false);
        for (String[] fact : facts) {
            LinearLayout line = new LinearLayout(ctx);
            line.setPadding(0, (int) (3 * density), 0, (int) (3 * density));
            TextView name = new TextView(ctx);
            name.setText(fact[0]);
            name.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            name.setTextColor(TvUiTokens.TEXT_SECONDARY);
            name.setTypeface(font, Typeface.NORMAL);
            line.addView(name, new LinearLayout.LayoutParams((int) (190 * density), ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView value = new TextView(ctx);
            value.setText(fact[1]);
            value.setTextSize(TvUiTokens.SETTINGS_VALUE_SP);
            value.setTextColor(TvUiTokens.TEXT_PRIMARY);
            value.setTypeface(font, Typeface.BOLD);
            line.addView(value, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(line);
        }
        return card;
    }

    /** What Android itself reports about its screensaver. Some TVs refuse to say. */
    private static LinearLayout buildStandbyDiagnosticsCard(Context ctx, float density, Typeface font) {
        String components = readSetting(ctx, true, "screensaver_components");
        String chosen;
        if (components == null) chosen = ctx.getString(R.string.android_state_unreadable);
        else if (components.contains(ctx.getPackageName())) chosen = ctx.getString(R.string.app_name);
        else if (components.contains("com.google.android.backdrop")) chosen = "Google Backdrop";
        else if (components.trim().isEmpty()) chosen = ctx.getString(R.string.android_state_none);
        else chosen = components;
        return buildInfoList(ctx, density, font, "standby.android-status",
                ctx.getString(R.string.android_screensaver_status_title), new String[][] {
                {ctx.getString(R.string.android_screensaver_state), settingState(ctx, readSetting(ctx, true, "screensaver_enabled"))},
                {ctx.getString(R.string.android_screensaver_chosen), chosen},
                {ctx.getString(R.string.android_screensaver_on_sleep), settingState(ctx, readSetting(ctx, true, "screensaver_activate_on_sleep"))},
                {ctx.getString(R.string.android_screen_off_after), formatTimeout(ctx, readSetting(ctx, false, Settings.System.SCREEN_OFF_TIMEOUT))},
                {ctx.getString(R.string.android_sleep_after), formatTimeout(ctx, readSetting(ctx, true, "sleep_timeout"))},
        });
    }

    private static String readSetting(Context ctx, boolean secure, String key) {
        try {
            return secure
                    ? Settings.Secure.getString(ctx.getContentResolver(), key)
                    : Settings.System.getString(ctx.getContentResolver(), key);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String settingState(Context ctx, String value) {
        if (value == null) return ctx.getString(R.string.android_state_unreadable);
        if ("1".equals(value) || "true".equalsIgnoreCase(value)) return ctx.getString(R.string.device_service_enabled);
        if ("0".equals(value) || "false".equalsIgnoreCase(value)) return ctx.getString(R.string.device_service_disabled);
        return value;
    }

    private static String formatTimeout(Context ctx, String value) {
        if (value == null) return ctx.getString(R.string.android_state_unreadable);
        try {
            long millis = Long.parseLong(value);
            if (millis <= 0 || millis >= Integer.MAX_VALUE) return ctx.getString(R.string.android_state_never);
            return ctx.getString(R.string.minutes_label, (int) (millis / 60000L));
        } catch (NumberFormatException e) {
            return value;
        }
    }

    private static void showEditNameDialog(MainActivity activity, float density, Typeface font, EditNameCallback callback) {
        EditText et = new EditText(activity);
        et.setText(ProfileManager.getProfileName(activity));
        et.setSelection(et.getText().length());
        et.setTextColor(TvUiTokens.TEXT_PRIMARY);
        et.setTextSize(16);
        et.setTypeface(font, Typeface.NORMAL);
        et.setPadding((int) (16 * density), (int) (12 * density), (int) (16 * density), (int) (12 * density));

        GradientDrawable etBg = new GradientDrawable();
        etBg.setColor(TvUiTokens.INPUT_SURFACE);
        etBg.setCornerRadius(10 * density);
        etBg.setStroke((int) (1 * density), TvUiTokens.BORDER);
        et.setBackground(etBg);
        TvFocusIndicator.applyRoundedTextFocus(et, density, 10f,
                TvUiTokens.INPUT_SURFACE, TvUiTokens.SURFACE_FOCUSED, TvUiTokens.BORDER, TvUiTokens.FOCUS_BORDER,
                TvUiTokens.TEXT_PRIMARY, TvUiTokens.TEXT_PRIMARY, 1.0f);

        FrameLayout container = new FrameLayout(activity);
        container.setPadding((int) (24 * density), (int) (12 * density), (int) (24 * density), (int) (8 * density));
        container.addView(et);

        AlertDialog dialog = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog)
                .setTitle(activity.getString(R.string.profile_rename_title))
                .setView(container)
                .setPositiveButton(R.string.save_action, null)
                .setNegativeButton(activity.getString(R.string.cancel_action), (d, which) -> d.dismiss())
                .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String newName = et.getText().toString().trim();
            if (newName.isEmpty()) {
                et.setError(activity.getString(R.string.user_name_required));
                et.requestFocus();
                return;
            }
            dialog.dismiss();
            if (callback != null) callback.onSave(newName);
        }));
        dialog.show();
        TvDialogStyle.apply(dialog, activity, 520, 0);
        et.requestFocus();
    }

    private static void showChangePinDialog(MainActivity activity, float density, Typeface font) {
        ChildModeManager.promptPin(activity, activity.getString(R.string.verify_current_pin_title),
                activity.getString(R.string.verify_current_pin_message), new ChildModeManager.PinCallback() {
            @Override
            public void onSuccess() {
                showNewPinDialog(activity, density, R.string.new_pin_message, null, null);
            }
            @Override
            public void onCancelled() {}
        });
    }

    /** Asks for a new PIN twice. Exactly one of the two actions runs when the dialog has gone. */
    static void showNewPinDialog(MainActivity activity, float density, int message,
                                         Runnable onSaved, Runnable onAbandoned) {
        EditText newPin = new EditText(activity);
        newPin.setHint(R.string.new_pin_hint);
        newPin.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        newPin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        newPin.setSingleLine(true);

        EditText confirmPin = new EditText(activity);
        confirmPin.setHint(R.string.confirm_pin_hint);
        confirmPin.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        confirmPin.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        confirmPin.setSingleLine(true);

        LinearLayout fields = new LinearLayout(activity);
        fields.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (22 * density);
        fields.setPadding(pad, (int) (8 * density), pad, 0);
        fields.addView(newPin);
        fields.addView(confirmPin);

        AlertDialog dialog = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog)
                .setTitle(R.string.new_pin_title)
                .setMessage(message)
                .setView(fields)
                .setNegativeButton(R.string.cancel_action, (d, w) -> d.dismiss())
                .setPositiveButton(R.string.save_action, null)
                .create();
        final boolean[] done = {false};
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String first = newPin.getText().toString();
            String second = confirmPin.getText().toString();
            if (!first.matches("[0-9]{4}")) {
                newPin.setError(activity.getString(R.string.pin_exactly_four_digits));
                newPin.requestFocus();
                return;
            }
            if (first.equals("0000")) {
                newPin.setError(activity.getString(R.string.pin_default_not_allowed));
                newPin.requestFocus();
                return;
            }
            if (!first.equals(second)) {
                confirmPin.setError(activity.getString(R.string.pin_mismatch));
                confirmPin.requestFocus();
                return;
            }
            Button saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            saveButton.setEnabled(false);
            ChildModeManager.setPinAsync(activity, first, saved -> {
                if (!dialog.isShowing()) return;
                saveButton.setEnabled(true);
                if (saved) {
                    done[0] = true;
                    dialog.dismiss();
                    TvFeedback.show(activity, R.string.pin_updated, Toast.LENGTH_SHORT);
                } else {
                    TvFeedback.show(activity, R.string.profile_save_failed, Toast.LENGTH_LONG);
                }
            });
        }));
        dialog.setOnDismissListener(d -> {
            Runnable next = done[0] ? onSaved : onAbandoned;
            if (next != null && !activity.isFinishing() && !activity.isDestroyed()) next.run();
        });
        dialog.show();
        TvDialogStyle.apply(dialog, activity, 520, 0);
        newPin.requestFocus();
    }

    /** Require parent PIN before changing either the locked-app or hidden-app policy. */
    private static void showAppLockPicker(MainActivity activity, float density, Typeface font, boolean isHideMode, Runnable onFinished) {
        ChildModeManager.promptPin(activity, activity.getString(R.string.verify_parent_pin_title),
                activity.getString(R.string.verify_parent_pin_message, activity.getString(isHideMode ? R.string.hidden_apps_label : R.string.locked_apps_label)),
                new ChildModeManager.PinCallback() {
                    @Override public void onSuccess() {
                        showAppLockPickerAuthorized(activity, density, font, isHideMode, onFinished);
                    }
                    @Override public void onCancelled() { }
                });
    }

    private static void showAppLockPickerAuthorized(MainActivity activity, float density, Typeface font, boolean isHideMode, Runnable onFinished) {
        PackageManager pm = activity.getPackageManager();
        // Merge both TV and generic launcher entry points. Some TV apps expose only one
        // category, so falling back only when Leanback is empty silently omits valid apps.
        List<ResolveInfo> apps = new ArrayList<>();
        Intent leanbackIntent = new Intent(Intent.ACTION_MAIN, null);
        leanbackIntent.addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        List<ResolveInfo> leanbackApps = pm.queryIntentActivities(leanbackIntent, 0);
        if (leanbackApps != null) apps.addAll(leanbackApps);

        Intent launcherIntent = new Intent(Intent.ACTION_MAIN, null);
        launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> launcherApps = pm.queryIntentActivities(launcherIntent, 0);
        if (launcherApps != null) apps.addAll(launcherApps);

        String selfPkg = activity.getPackageName();
        class AppEntry {
            final String pkg;
            final String label;
            final android.graphics.drawable.Drawable icon;
            AppEntry(String pkg, String label, android.graphics.drawable.Drawable icon) {
                this.pkg = pkg;
                this.label = label;
                this.icon = icon;
            }
        }

        List<AppEntry> entryList = new ArrayList<>();
        Set<String> seenPackages = new HashSet<>();
        if (apps != null) {
            for (ResolveInfo ri : apps) {
                if (ri == null || ri.activityInfo == null) continue;
                String p = ri.activityInfo.packageName;
                // Policy is package-scoped: merge Leanback + Launcher entries and show each app once.
                if (!ChildModeManager.addAppPolicyPackage(seenPackages, p, selfPkg)) continue;
                CharSequence loadedLabel = ri.loadLabel(pm);
                String label = loadedLabel != null ? loadedLabel.toString() : p;
                android.graphics.drawable.Drawable icon = ri.loadIcon(pm);
                if (icon == null) icon = pm.getDefaultActivityIcon();
                entryList.add(new AppEntry(p, label, icon));
            }
        }
        Collections.sort(entryList, (a, b) -> a.label.compareToIgnoreCase(b.label));

        ProfileManager.UserProfile targetProfile = ProfileManager.getActiveProfile(activity);
        if (targetProfile == null) return;
        final String targetProfileId = targetProfile.id;
        final Set<String> targetSet = isHideMode
                ? ChildModeManager.getHiddenApps(activity, targetProfileId)
                : ChildModeManager.getLockedApps(activity, targetProfileId);
        final Set<String> selectedPackages = new HashSet<>(targetSet);
        // New apps are locked until a parent has been here: show them as they are, ready to be unticked.
        if (!isHideMode) for (AppEntry app : entryList) {
            if (ChildModeManager.isAwaitingApproval(activity, targetProfileId, app.pkg)) selectedPackages.add(app.pkg);
        }

        LinearLayout pickerLayout = new LinearLayout(activity);
        pickerLayout.setOrientation(LinearLayout.VERTICAL);
        pickerLayout.setPadding((int) (22 * density), (int) (18 * density), (int) (22 * density), (int) (16 * density));

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(TvUiTokens.SHELL);
        bg.setCornerRadius(20 * density);
        bg.setStroke((int) (1.5f * density), TvUiTokens.BORDER);
        pickerLayout.setBackground(bg);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(isHideMode ? R.string.hide_apps_title : R.string.lock_apps_title);
        tvTitle.setTextSize(17);
        tvTitle.setTextColor(TvUiTokens.TEXT_PRIMARY);
        tvTitle.setTypeface(font, Typeface.BOLD);
        pickerLayout.addView(tvTitle);

        TextView tvSub = new TextView(activity);
        tvSub.setText(isHideMode ? R.string.hide_apps_description : R.string.lock_apps_description);
        tvSub.setTextSize(12);
        tvSub.setTextColor(TvUiTokens.TEXT_SECONDARY);
        tvSub.setTypeface(font, Typeface.NORMAL);
        tvSub.setPadding(0, (int) (2 * density), 0, (int) (10 * density));
        pickerLayout.addView(tvSub);

        TextView tvCount = new TextView(activity);
        tvCount.setText(activity.getString(R.string.app_policy_selected_count, selectedPackages.size()));
        tvCount.setTextSize(12f);
        tvCount.setTextColor(TvUiTokens.ACCENT_SECTION);
        tvCount.setTypeface(font, Typeface.BOLD);
        tvCount.setPadding(0, 0, 0, (int) (10 * density));
        pickerLayout.addView(tvCount);

        ScrollView sv = new ScrollView(activity);
        sv.setVerticalScrollBarEnabled(true);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        if (entryList.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(R.string.app_picker_empty);
            empty.setTextSize(13f);
            empty.setTextColor(TvUiTokens.TEXT_SECONDARY);
            empty.setTypeface(font, Typeface.NORMAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, (int) (20 * density), 0, (int) (20 * density));
            empty.setFocusable(false);
            list.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        for (AppEntry app : entryList) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding((int) (12 * density), (int) (8 * density), (int) (12 * density), (int) (8 * density));
            row.setFocusable(true);
            row.setClickable(true);

            GradientDrawable rbg = new GradientDrawable();
            rbg.setColor(TvUiTokens.SURFACE_IDLE);
            rbg.setCornerRadius(10 * density);
            row.setBackground(rbg);

            ImageView iv = new ImageView(activity);
            iv.setImageDrawable(app.icon);
            LinearLayout.LayoutParams ivlp = new LinearLayout.LayoutParams((int) (28 * density), (int) (28 * density));
            ivlp.setMarginEnd((int) (10 * density));
            row.addView(iv, ivlp);

            TextView tv = new TextView(activity);
            tv.setText(app.label);
            tv.setTextSize(13.5f);
            tv.setTextColor(TvUiTokens.TEXT_PRIMARY);
            tv.setTypeface(font, Typeface.BOLD);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            CheckBox cb = new CheckBox(activity);
            cb.setChecked(selectedPackages.contains(app.pkg));
            cb.setFocusable(false);
            cb.setClickable(false);
            row.addView(cb);

            row.setBackground(TvFocusIndicator.createRoundedStateBackground(
                    density, 10f, TvUiTokens.SURFACE_IDLE, TvUiTokens.SURFACE_FOCUSED,
                    TvUiTokens.BORDER, TvUiTokens.FOCUS_BORDER));

            row.setOnClickListener(v -> {
                SoundEffects.playSelect();
                boolean nowChecked = !cb.isChecked();
                cb.setChecked(nowChecked);
                if (nowChecked) selectedPackages.add(app.pkg);
                else selectedPackages.remove(app.pkg);
                tvCount.setText(activity.getString(R.string.app_policy_selected_count, selectedPackages.size()));
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = (int) (6 * density);
            list.addView(row, rlp);
        }

        sv.addView(list);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (260 * density));
        svLp.bottomMargin = (int) (12 * density);
        pickerLayout.addView(sv, svLp);

        AlertDialog[] pickerHolder = new AlertDialog[1];
        Button btnDone = new Button(activity);
        btnDone.setText(R.string.done_action);
        btnDone.setTextSize(13.5f);
        btnDone.setTextColor(TvUiTokens.TEXT_PRIMARY);
        btnDone.setTypeface(font, Typeface.BOLD);
        btnDone.setFocusable(true);
        btnDone.setClickable(true);

        TvFocusIndicator.applyRoundedTextFocus(btnDone, density, 10f,
                TvUiTokens.SUCCESS, TvUiTokens.SUCCESS, TvUiTokens.SUCCESS,
                TvUiTokens.FOCUS_BORDER, TvUiTokens.TEXT_PRIMARY,
                TvUiTokens.TEXT_PRIMARY, 1.0f);

        final boolean[] savedSelection = new boolean[]{false};
        btnDone.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (!ChildModeManager.replaceAppPolicyPackages(activity, targetProfileId, isHideMode, selectedPackages)) {
                TvFeedback.show(activity, R.string.app_policy_save_failed, Toast.LENGTH_LONG);
                return;
            }
            if (!isHideMode) ChildModeManager.markAppsReviewed(activity, targetProfileId, seenPackages);
            savedSelection[0] = true;
            if (pickerHolder[0] != null) pickerHolder[0].dismiss();
        });

        pickerLayout.addView(btnDone, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (TvUiTokens.MIN_DPAD_TARGET_DP * density)));

        AlertDialog.Builder pb = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
        pb.setView(pickerLayout);
        AlertDialog d = pb.create();
        pickerHolder[0] = d;
        d.setOnDismissListener(ignored -> {
            if (!savedSelection[0] || activity.isFinishing() || activity.isDestroyed()) return;
            activity.reloadTiles();
            if (onFinished != null) onFinished.run();
        });
        d.show();
        TvDialogStyle.applyCustom(d, activity, 520, 0, 0.68f);
        if (entryList.isEmpty()) btnDone.requestFocus();
        else if (list.getChildCount() > 0) list.getChildAt(0).requestFocus();
    }

    private static void showDefaultLauncherDialog(MainActivity activity, float density, Typeface font) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        SoundEffects.playSelect();

        List<ResolveInfo> candidates = DeviceSettingsStatus.getHomeActivities(activity);
        ResolveInfo resolvedHome = DeviceSettingsStatus.getResolvedHome(activity);
        String activePkg = resolvedHome != null && resolvedHome.activityInfo != null
                ? resolvedHome.activityInfo.packageName : "";
        String activeLabel = DeviceSettingsStatus.getDisplayLabel(activity.getPackageManager(), resolvedHome);
        if (activeLabel == null || activeLabel.isEmpty()) {
            activeLabel = activity.getString(R.string.home_status_unknown);
        }
        boolean isDefault = activity.getPackageName().equals(activePkg);

        // Keep the entire popup surface opaque. Previously the AlertDialog window and ScrollView
        // were explicitly transparent, which could expose the launcher behind the content on
        // some TV themes/OEM builds and recreate the "see-through" appearance.
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setClipChildren(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // The dialog window owns the shared opaque glass surface; keep the scrolling content transparent.
        scroll.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (24 * density), (int) (20 * density), (int) (24 * density), (int) (20 * density));
        root.setBackgroundColor(Color.TRANSPARENT);

        TextView tvTitle = new TextView(activity);
        tvTitle.setText(R.string.set_default_home_title);
        tvTitle.setTextSize(18f);
        tvTitle.setTextColor(TvUiTokens.TEXT_PRIMARY);
        tvTitle.setTypeface(font, Typeface.BOLD);
        tvTitle.setPadding(0, 0, 0, (int) (8 * density));
        root.addView(tvTitle);

        TextView tvDesc = new TextView(activity);
        tvDesc.setText(isDefault
                ? activity.getString(R.string.default_launcher_success)
                : activity.getString(R.string.default_launcher_explanation, activeLabel));
        tvDesc.setTextSize(13f);
        tvDesc.setTextColor(isDefault ? 0xFF34D399 : TvUiTokens.TEXT_SECONDARY);
        tvDesc.setTypeface(font, Typeface.NORMAL);
        tvDesc.setLineSpacing(0, 1.15f);
        tvDesc.setPadding(0, 0, 0, (int) (12 * density));
        root.addView(tvDesc);

        TextView currentHeading = new TextView(activity);
        currentHeading.setText(R.string.home_current_heading);
        currentHeading.setTextSize(12f);
        currentHeading.setTextColor(TvUiTokens.ACCENT_CYAN);
        currentHeading.setTypeface(font, Typeface.BOLD);
        root.addView(currentHeading);

        TextView currentValue = new TextView(activity);
        currentValue.setText(activeLabel + (activePkg.isEmpty() ? "" : "  •  " + activePkg));
        currentValue.setTextSize(12.5f);
        currentValue.setTextColor(TvUiTokens.NAV_ITEM_TEXT);
        currentValue.setTypeface(font, Typeface.NORMAL);
        currentValue.setPadding(0, (int) (3 * density), 0, (int) (10 * density));
        root.addView(currentValue);

        TextView candidatesHeading = new TextView(activity);
        candidatesHeading.setText(R.string.home_candidates_heading);
        candidatesHeading.setTextSize(12f);
        candidatesHeading.setTextColor(TvUiTokens.ACCENT_CYAN);
        candidatesHeading.setTypeface(font, Typeface.BOLD);
        root.addView(candidatesHeading);

        if (candidates.isEmpty()) {
            TextView none = new TextView(activity);
            none.setText(R.string.home_status_unknown);
            none.setTextSize(12.5f);
            none.setTextColor(TvUiTokens.TEXT_SECONDARY);
            none.setPadding(0, (int) (3 * density), 0, (int) (10 * density));
            root.addView(none);
        } else {
            for (ResolveInfo candidate : candidates) {
                String label = DeviceSettingsStatus.getDisplayLabel(activity.getPackageManager(), candidate);
                String pkg = candidate.activityInfo != null ? candidate.activityInfo.packageName : "";
                TextView item = new TextView(activity);
                boolean isSelectedHome = !activePkg.isEmpty() && activePkg.equals(pkg);
                item.setText((isSelectedHome ? "✓ " : "• ") + label + "  (" + pkg + ")");
                item.setTextSize(12.5f);
                item.setTextColor(isSelectedHome ? 0xFF34D399 : TvUiTokens.TEXT_SECONDARY);
                item.setTypeface(font, Typeface.NORMAL);
                item.setPadding((int) (4 * density), (int) (3 * density), 0, (int) (3 * density));
                root.addView(item);
            }
        }

        AlertDialog[] dialogHolder = new AlertDialog[1];

        LinearLayout btnSettings = buildCardRow(activity, density, font, null,
                activity.getString(R.string.open_home_picker_title),
                activity.getString(R.string.open_home_picker_summary), null,
                () -> {
                    boolean opened = openDeviceSettings(activity, new Intent(Settings.ACTION_HOME_SETTINGS),
                            new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS));
                    if (!opened) {
                        TvFeedback.show(activity, R.string.home_picker_unavailable, Toast.LENGTH_LONG);
                    } else if (dialogHolder[0] != null) {
                        dialogHolder[0].dismiss();
                    }
                });
        root.addView(btnSettings);

        LinearLayout btnAdb = buildCardRow(activity, density, font, null,
                activity.getString(R.string.set_home_adb_title),
                activity.getString(R.string.adb_command_guidance), null,
                () -> {
                    String command = "adb shell cmd package set-home-activity id.dempo.home/com.gathin.tvhome.MainActivity";
                    try {
                        ClipboardManager clipboard = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard == null) throw new IllegalStateException("Clipboard unavailable");
                        clipboard.setPrimaryClip(ClipData.newPlainText("Dempo Home HOME command", command));
                        TvFeedback.show(activity, R.string.adb_command_copied, Toast.LENGTH_LONG);
                    } catch (Exception unavailable) {
                        TvFeedback.show(activity, R.string.adb_home_command_hint, Toast.LENGTH_LONG);
                    }
                });
        root.addView(btnAdb);

        LinearLayout btnRefresh = buildCardRow(activity, density, font, null,
                activity.getString(R.string.home_refresh_action),
                activity.getString(R.string.home_refresh_summary), null,
                () -> {
                    if (dialogHolder[0] != null) dialogHolder[0].dismiss();
                    showDefaultLauncherDialog(activity, density, font);
                });
        root.addView(btnRefresh);

        Button btnClose = new Button(activity);
        btnClose.setText(R.string.close_label);
        btnClose.setTextColor(TvUiTokens.TEXT_PRIMARY);
        btnClose.setTypeface(font, Typeface.BOLD);
        btnClose.setTextSize(14f);
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(TvUiTokens.SURFACE_IDLE);
        closeBg.setCornerRadius(10 * density);
        btnClose.setBackground(closeBg);
        btnClose.setFocusable(true);
        btnClose.setPadding((int) (16 * density), (int) (8 * density), (int) (16 * density), (int) (8 * density));
        TvFocusIndicator.applyRoundedTextFocus(btnClose, density, 10f,
                TvUiTokens.SURFACE_IDLE, TvUiTokens.SURFACE_FOCUSED, TvUiTokens.BORDER,
                TvUiTokens.FOCUS_BORDER, TvUiTokens.TEXT_PRIMARY,
                TvUiTokens.TEXT_PRIMARY, 1.0f);
        btnClose.setOnClickListener(v -> {
            SoundEffects.playSelect();
            if (dialogHolder[0] != null) dialogHolder[0].dismiss();
        });

        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (42 * density));
        closeLp.topMargin = (int) (12 * density);
        root.addView(btnClose, closeLp);

        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder pb = new AlertDialog.Builder(activity, R.style.Theme_TvHome_GlassDialog);
        pb.setView(scroll);
        AlertDialog d = pb.create();
        dialogHolder[0] = d;
        d.show();

        activity.styleDeviceSettingsPopup(d, 620, 560);

        btnSettings.requestFocus();
    }

    private static void openDeviceSettingsOrFeedback(Context context, Intent... intents) {
        if (!openDeviceSettings(context, intents)) {
            TvFeedback.show(context, R.string.android_settings_unavailable, Toast.LENGTH_LONG);
        }
    }

    private static boolean openDeviceSettings(Context context, Intent... intents) {
        return SystemSettingsAccess.open(context, intents);
    }

    interface EditNameCallback {
        void onSave(String name);
    }

    interface SwitchCallback {
        void onChanged(boolean isChecked);
    }
}
