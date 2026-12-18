package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;

/**
 * Interface sounds, adopted from TV Home Universal: seven packs with thirteen events each (move, confirm,
 * back, launch, open, close, side panel open and close, on, off, tab, volume step, edge bump). Only the
 * chosen pack is loaded. The recordings were trimmed of silence, cut short with a fade where they dragged,
 * levelled to the same peak and stored as Ogg; their sources are in docs/SOUND-SOURCES.json.
 */
final class SoundEffects {
    private static final String PREFS_NAME = "sound_prefs";
    private static final String PREF_THEME = "sound_theme";
    private static final String PREF_VOLUME = "sound_volume";

    public static final String THEME_PS5 = "ps5";
    public static final String THEME_PS2 = "ps2";
    public static final String THEME_SWITCH = "switch";
    public static final String THEME_XBOX = "xbox";
    public static final String THEME_PERSONA = "persona";
    public static final String THEME_PIPBOY = "pipboy";
    public static final String THEME_PORTAL = "portal";
    public static final String THEME_OFF = "off";

    static final String[] PACKS = {THEME_PS5, THEME_PS2, THEME_SWITCH, THEME_XBOX, THEME_PERSONA, THEME_PIPBOY,
            THEME_PORTAL};
    private static final String[] NAMES = {"PlayStation 5", "PS2 System", "Nintendo Switch", "Xbox Series",
            "Persona 5", "Pip-Boy", "Portal 2"};

    static final int NAV = 0, CONFIRM = 1, BACK = 2, LAUNCH = 3, OPEN = 4, CLOSE = 5, SIDE_OPEN = 6,
            SIDE_CLOSE = 7, ON = 8, OFF = 9, TAB = 10, VOLUME = 11, BUMP = 12;

    private static final int[][] RESOURCES = {
            {R.raw.ps5_navigation, R.raw.ps5_confirm, R.raw.ps5_back, R.raw.ps5_launch, R.raw.ps5_open, R.raw.ps5_close, R.raw.ps5_side_open, R.raw.ps5_side_close, R.raw.ps5_on, R.raw.ps5_off, R.raw.ps5_tab, R.raw.ps5_volume, R.raw.ps5_bump},
            {R.raw.ps2_navigation, R.raw.ps2_confirm, R.raw.ps2_back, R.raw.ps2_launch, R.raw.ps2_open, R.raw.ps2_close, R.raw.ps2_side_open, R.raw.ps2_side_close, R.raw.ps2_on, R.raw.ps2_off, R.raw.ps2_tab, R.raw.ps2_volume, R.raw.ps2_bump},
            {R.raw.switch_navigation, R.raw.switch_confirm, R.raw.switch_back, R.raw.switch_launch, R.raw.switch_open, R.raw.switch_close, R.raw.switch_side_open, R.raw.switch_side_close, R.raw.switch_on, R.raw.switch_off, R.raw.switch_tab, R.raw.switch_volume, R.raw.switch_bump},
            {R.raw.xbox_navigation, R.raw.xbox_confirm, R.raw.xbox_back, R.raw.xbox_launch, R.raw.xbox_open, R.raw.xbox_close, R.raw.xbox_side_open, R.raw.xbox_side_close, R.raw.xbox_on, R.raw.xbox_off, R.raw.xbox_tab, R.raw.xbox_volume, R.raw.xbox_bump},
            {R.raw.persona_navigation, R.raw.persona_confirm, R.raw.persona_back, R.raw.persona_launch, R.raw.persona_open, R.raw.persona_close, R.raw.persona_side_open, R.raw.persona_side_close, R.raw.persona_on, R.raw.persona_off, R.raw.persona_tab, R.raw.persona_volume, R.raw.persona_bump},
            {R.raw.pipboy_navigation, R.raw.pipboy_confirm, R.raw.pipboy_back, R.raw.pipboy_launch, R.raw.pipboy_open, R.raw.pipboy_close, R.raw.pipboy_side_open, R.raw.pipboy_side_close, R.raw.pipboy_on, R.raw.pipboy_off, R.raw.pipboy_tab, R.raw.pipboy_volume, R.raw.pipboy_bump},
            {R.raw.portal_navigation, R.raw.portal_confirm, R.raw.portal_back, R.raw.portal_launch, R.raw.portal_open, R.raw.portal_close, R.raw.portal_side_open, R.raw.portal_side_close, R.raw.portal_on, R.raw.portal_off, R.raw.portal_tab, R.raw.portal_volume, R.raw.portal_bump}
    };

    private static SoundPool pool;
    private static String activeTheme = THEME_PS5;
    private static String loaded = "";
    private static int volume = 70;
    private static final int[] sounds = new int[13];
    private static final boolean[] ready = new boolean[13];
    private static int stream;
    private static int lastKind = -1;
    private static long lastSound = -1000, lastAction = -1000;

    private SoundEffects() { }

    static void init(Context context) {
        if (context == null) return;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        activeTheme = known(sp.getString(PREF_THEME, THEME_PS5));
        volume = Math.max(0, Math.min(100, sp.getInt(PREF_VOLUME, 70)));
        loadSounds(context.getApplicationContext());
    }

    static void loadSounds(Context context) {
        if (pool != null && activeTheme.equals(loaded)) return;
        release();
        if (THEME_OFF.equals(activeTheme) || context == null) return;
        loaded = activeTheme;
        try {
            SoundPool created = new SoundPool.Builder().setMaxStreams(2).setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            pool = created;
            created.setOnLoadCompleteListener((p, id, status) -> {
                if (p != pool) return;
                for (int i = 0; i < sounds.length; i++) if (sounds[i] == id) ready[i] = status == 0;
            });
            int[] resources = RESOURCES[index(activeTheme)];
            for (int i = 0; i < resources.length; i++) sounds[i] = created.load(context, resources[i], 1);
        } catch (RuntimeException ignored) {
            release();
        }
    }

    static void setTheme(Context context, String theme) {
        if (context == null) return;
        activeTheme = known(theme);
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(PREF_THEME, activeTheme).apply();
        loadSounds(context.getApplicationContext());
    }

    static String getActiveTheme(Context context) {
        if (context != null) {
            activeTheme = known(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(PREF_THEME, THEME_PS5));
        }
        return activeTheme;
    }

    /** 0 to 100. */
    static int volume(Context context) {
        if (context != null) {
            volume = Math.max(0, Math.min(100, context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getInt(PREF_VOLUME, 70)));
        }
        return volume;
    }

    static void setVolume(Context context, int value) {
        volume = Math.max(0, Math.min(100, value));
        if (context != null) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putInt(PREF_VOLUME, volume).apply();
        }
    }

    static String getThemeDisplayName(String theme) {
        if (THEME_OFF.equalsIgnoreCase(theme)) return "Off";
        return NAMES[index(known(theme))];
    }

    static String getThemeDisplayName(String theme, Context context) {
        if (THEME_OFF.equalsIgnoreCase(theme) && context != null) {
            return LocaleContext.wrap(context).getString(R.string.sound_theme_off_display);
        }
        return getThemeDisplayName(theme);
    }

    static void playNav() { play(NAV); }

    static void playSelect() { play(CONFIRM); }

    static void playBack() { play(BACK); }

    static void playLaunch() { play(LAUNCH); }

    static void playOpen() { play(OPEN); }

    static void playClose() { play(CLOSE); }

    static void playSideOpen() { play(SIDE_OPEN); }

    static void playSideClose() { play(SIDE_CLOSE); }

    static void playToggle(boolean on) { play(on ? ON : OFF); }

    static void playTab() { play(TAB); }

    static void playVolume() { play(VOLUME); }

    static void playBump() { play(BUMP); }

    static void playPreview(Context context, String theme) {
        if (!THEME_OFF.equalsIgnoreCase(theme)) play(CONFIRM);
    }

    /**
     * One sound at a time, the newest wins. A move right after an action stays quiet, and a repeat of the same
     * sound within 70 ms is skipped, so holding a key or opening and confirming at once never stacks noise.
     */
    static void play(int kind) {
        if (THEME_OFF.equals(activeTheme) || volume == 0 || pool == null || kind < 0 || kind >= sounds.length) return;
        long now = SystemClock.uptimeMillis();
        if (now < lastSound || now < lastAction) lastSound = lastAction = -1000;  // the clock started again
        if (kind == NAV && (now - lastSound < 70 || now - lastAction < 120)) return;
        if (kind == lastKind && now - lastSound < 70) return;
        lastSound = now;
        lastKind = kind;
        if (kind != NAV && kind != VOLUME) lastAction = now;
        float gain = volume / 100f * (kind == NAV ? 0.8f : 1f);
        try {
            if (stream != 0) pool.stop(stream);
            stream = pool.play(sounds[kind], gain, gain, 1, 0, 1f);
        } catch (RuntimeException ignored) { }
    }

    static void release() {
        if (pool != null) pool.release();
        pool = null;
        loaded = "";
        stream = 0;
        java.util.Arrays.fill(sounds, 0);
        java.util.Arrays.fill(ready, false);
    }

    private static int index(String theme) {
        for (int i = 0; i < PACKS.length; i++) if (PACKS[i].equals(theme)) return i;
        return 0;
    }

    private static String known(String theme) {
        if (THEME_OFF.equalsIgnoreCase(theme)) return THEME_OFF;
        for (String pack : PACKS) if (pack.equalsIgnoreCase(theme)) return pack;
        return THEME_PS5;
    }
}
