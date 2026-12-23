package app.template.extension;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;

/**
 * Click volume and vibration settings, shared by the keyboard process and the settings screen,
 * plus the hooks that apply them to Gboard's own sound and haptic calls.
 */
@SuppressWarnings("unused")
public final class ClickControl {
    private static final String FILE = "click_control";
    private static final String SOUND_ON = "sound_on";
    private static final String VOLUME = "volume";
    private static final String VIBRATION_ON = "vibration_on";
    private static final String VIBRATION = "vibration";

    private ClickControl() {}

    static Context app() {
        try {
            return (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
        } catch (Exception e) {
            return null;
        }
    }

    private static SharedPreferences prefs(Context context) {
        // Device protected storage can be read before the first unlock, as the keyboard needs
        return context.createDeviceProtectedStorageContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    // ----- settings -----

    public static boolean soundOn(Context c) { return prefs(c).getBoolean(SOUND_ON, true); }
    /** 0 to 100, how loud clicks are compared with Gboard's own setting. */
    public static int volume(Context c) { return prefs(c).getInt(VOLUME, 100); }
    public static boolean vibrationOn(Context c) { return prefs(c).getBoolean(VIBRATION_ON, true); }
    /** 0 to 100, or -1 to leave Gboard's own vibration alone until the slider is touched. */
    public static int vibration(Context c) { return prefs(c).getInt(VIBRATION, -1); }

    public static void setSoundOn(Context c, boolean on) { prefs(c).edit().putBoolean(SOUND_ON, on).apply(); }
    public static void setVolume(Context c, int percent) { prefs(c).edit().putInt(VOLUME, clamp(percent)).apply(); }
    public static void setVibrationOn(Context c, boolean on) { prefs(c).edit().putBoolean(VIBRATION_ON, on).apply(); }
    public static void setVibration(Context c, int percent) { prefs(c).edit().putInt(VIBRATION, clamp(percent)).apply(); }

    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }

    /** Word shown on the vibration tile. */
    static String vibrationWord(Context c) {
        if (!vibrationOn(c)) return "Off";
        int v = vibration(c);
        if (v < 0) return "Default";
        return v < 34 ? "Light" : v < 67 ? "Medium" : "Strong";
    }

    // ----- sound -----

    /** Multiplier for Gboard's click volume; 0 when clicks are switched off. */
    public static float soundGain() {
        Context c = app();
        if (c == null) return 1f;
        try {
            return soundOn(c) ? volume(c) / 100f : 0f;
        } catch (Throwable t) {
            return 1f;
        }
    }

    static void previewSound(Context context) {
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            KeySounds.play(audio, AudioManager.FX_KEYPRESS_STANDARD);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(KeySounds::release, 90);
        } catch (Throwable ignored) {
        }
    }

    // ----- vibration -----

    private static Vibrator vibrator(Context context) {
        return (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
    }

    /** Short tick with a length and strength taken from the slider. */
    private static void buzz(Vibrator v, int percent) {
        if (v == null) return;
        long ms = 5 + 30L * percent / 100;
        if (Build.VERSION.SDK_INT >= 26) {
            int amplitude = v.hasAmplitudeControl() ? 25 + 230 * percent / 100 : VibrationEffect.DEFAULT_AMPLITUDE;
            v.vibrate(VibrationEffect.createOneShot(ms, amplitude));
        } else {
            v.vibrate(ms);
        }
    }

    static void previewBuzz(Context context) {
        try {
            if (!vibrationOn(context)) return;
            int v = vibration(context);
            buzz(vibrator(context), v < 0 ? 50 : v);
        } catch (Throwable ignored) {
        }
    }

    /** Replaces Vibrator.vibrate(long) calls made by Gboard. */
    public static void vibrate(Vibrator v, long ms) {
        Context c = app();
        if (c == null) { v.vibrate(ms); return; }
        if (!vibrationOn(c)) return;
        int level = vibration(c);
        if (level < 0) v.vibrate(ms); else buzz(v, level);
    }

    /** Replaces Vibrator.vibrate(VibrationEffect) calls made by Gboard. */
    public static void vibrate(Vibrator v, VibrationEffect effect) {
        Context c = app();
        if (c == null) { v.vibrate(effect); return; }
        if (!vibrationOn(c)) return;
        int level = vibration(c);
        if (level < 0) v.vibrate(effect); else buzz(v, level);
    }

    /** Replaces View.performHapticFeedback(int) calls made by Gboard. */
    public static boolean haptic(View view, int type) {
        return haptic(view, type, 0);
    }

    /** Replaces View.performHapticFeedback(int, int) calls made by Gboard. */
    public static boolean haptic(View view, int type, int flags) {
        Context c = view.getContext();
        try {
            if (!vibrationOn(c)) return false;
            int level = vibration(c);
            if (level >= 0) {
                buzz(vibrator(c), level);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return flags == 0 ? view.performHapticFeedback(type) : view.performHapticFeedback(type, flags);
    }
}
