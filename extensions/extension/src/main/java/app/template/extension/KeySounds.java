package app.template.extension;

import android.app.Application;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

@SuppressWarnings("unused")
public final class KeySounds {
    static final String[] NAMES = {"click", "space", "delete", "enter"};

    private static final SoundPool POOL = new SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build())
            .build();
    // key: path + modification time, so a newly picked file is reloaded
    private static final Map<String, Integer> IDS = new HashMap<>();

    public static void play(AudioManager audio, int effect) {
        if (!custom(effect, 1f)) audio.playSoundEffect(effect);
    }

    public static void play(AudioManager audio, int effect, float volume) {
        if (!custom(effect, volume < 0 ? 1f : volume)) audio.playSoundEffect(effect, volume);
    }

    static File picked(Context context, String name) {
        return new File(context.createDeviceProtectedStorageContext().getFilesDir(), "keysound_" + name);
    }

    private static File find(Context context, String name) {
        File file = picked(context, name);
        if (file.isFile()) return file;
        // Manual fallback: Android/data/<gboard>/files/<name>.ogg
        File dir = context.getExternalFilesDir(null);
        if (dir == null) return null;
        file = new File(dir, name + ".ogg");
        return file.isFile() ? file : null;
    }

    private static synchronized boolean custom(int effect, float volume) {
        if (effect != AudioManager.FX_KEY_CLICK
                && (effect < AudioManager.FX_KEYPRESS_STANDARD || effect > AudioManager.FX_KEYPRESS_RETURN)) {
            return false;
        }
        try {
            Context context = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            String name = effect == AudioManager.FX_KEYPRESS_SPACEBAR ? "space"
                    : effect == AudioManager.FX_KEYPRESS_DELETE ? "delete"
                    : effect == AudioManager.FX_KEYPRESS_RETURN ? "enter" : "click";
            File file = find(context, name);
            if (file == null) file = find(context, "click");
            if (file == null) return false;

            String key = file.getPath() + file.lastModified();
            Integer id = IDS.get(key);
            if (id == null) {
                id = POOL.load(file.getPath(), 1);
                IDS.put(key, id);
            }
            // Returns 0 while still loading; the stock sound plays for that press.
            return POOL.play(id, volume, volume, 1, 0, 1f) != 0;
        } catch (Exception e) {
            return false;
        }
    }
}
