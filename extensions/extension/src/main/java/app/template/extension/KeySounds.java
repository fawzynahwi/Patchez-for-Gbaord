package app.template.extension;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

@SuppressWarnings("unused")
public final class KeySounds {
    // The first four play on press, the matching four (index + UP) on release
    static final String[] NAMES = {"click", "space", "delete", "enter",
            "click_up", "space_up", "delete_up", "enter_up"};
    private static final int UP = 4;

    /** A press that still waits for its release sound. */
    private static final class Pending {
        final int slot;
        final float volume;
        long at = System.currentTimeMillis();

        Pending(int slot, float volume) {
            this.slot = slot;
            this.volume = volume;
        }
    }

    // Only presses that made a sound get a release, so sliding across keys stays quiet
    private static final java.util.ArrayDeque<Pending> PENDING = new java.util.ArrayDeque<>();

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
        float gain = ClickControl.soundGain();
        if (gain <= 0f) return;
        remember(effect, gain);
        if (custom(effect, gain)) return;
        if (gain >= 0.999f) audio.playSoundEffect(effect); else audio.playSoundEffect(effect, gain);
    }

    public static void play(AudioManager audio, int effect, float volume) {
        float gain = ClickControl.soundGain();
        if (gain <= 0f) return;
        float level = (volume < 0 ? 1f : volume) * gain;
        remember(effect, level);
        if (custom(effect, level)) return;
        if (volume < 0 && gain >= 0.999f) audio.playSoundEffect(effect, volume);
        else audio.playSoundEffect(effect, level);
    }

    // Accepted file name prefixes for each slot in NAMES
    private static final String[][] PREFIXES = {
            {"click", "letter"}, {"space"}, {"delete", "back"}, {"enter"}};
    private static final Random RANDOM = new Random();
    private static int lastId;

    static File folder(Context context, String name) {
        return new File(context.createDeviceProtectedStorageContext().getFilesDir(), "keysounds/" + name);
    }

    /** Picked files first, otherwise files copied by hand into Android/data/<gboard>/files. */
    private static List<File> find(Context context, int slot) {
        List<File> found = new ArrayList<>();
        File[] files = folder(context, NAMES[slot]).listFiles();
        if (files != null) Collections.addAll(found, files);
        if (!found.isEmpty()) return found;

        File dir = context.getExternalFilesDir(null);
        files = dir == null ? null : dir.listFiles();
        if (files == null) return found;
        for (File file : files) {
            String fileName = file.getName().toLowerCase(Locale.ROOT);
            if (!fileName.endsWith(".wav") && !fileName.endsWith(".ogg")) continue;
            if (fileName.contains("_up") != (slot >= UP)) continue;
            for (String prefix : PREFIXES[slot % UP]) {
                if (fileName.startsWith(prefix)) {
                    found.add(file);
                    break;
                }
            }
        }
        return found;
    }

    private static boolean isKey(int effect) {
        return effect == AudioManager.FX_KEY_CLICK
                || (effect >= AudioManager.FX_KEYPRESS_STANDARD && effect <= AudioManager.FX_KEYPRESS_RETURN);
    }

    private static int slot(int effect) {
        return effect == AudioManager.FX_KEYPRESS_SPACEBAR ? 1
                : effect == AudioManager.FX_KEYPRESS_DELETE ? 2
                : effect == AudioManager.FX_KEYPRESS_RETURN ? 3 : 0;
    }

    private static synchronized void remember(int effect, float volume) {
        if (!isKey(effect)) return;
        int slot = slot(effect);
        Pending last = PENDING.peekLast();
        // A held delete key repeats its press sound but is released only once
        if (slot == 2 && last != null && last.slot == slot) {
            last.at = System.currentTimeMillis();
            return;
        }
        if (PENDING.size() >= 3) PENDING.pollFirst();
        PENDING.add(new Pending(slot, volume));
    }

    /** Called when a key goes up. */
    static synchronized void release() {
        Pending press = PENDING.pollFirst();
        // Forget presses whose release never arrived
        while (press != null && System.currentTimeMillis() - press.at > 10_000) press = PENDING.pollFirst();
        if (press == null) return;
        Context context = ClickControl.app();
        if (context == null) return;
        try {
            List<Integer> ids = load(context, press.slot + UP);
            if (ids.isEmpty()) ids = load(context, UP);
            if (!ids.isEmpty()) {
                POOL.play(ids.get(RANDOM.nextInt(ids.size())), press.volume, press.volume, 1, 0, 1f);
            }
        } catch (Exception ignored) {
        }
    }

    /** Loads every variation of a slot, so later presses are ready. */
    private static List<Integer> load(Context context, int slot) {
        List<Integer> ids = new ArrayList<>();
        for (File file : find(context, slot)) {
            String key = file.getPath() + file.lastModified();
            Integer id = IDS.get(key);
            if (id == null) {
                id = POOL.load(file.getPath(), 1);
                IDS.put(key, id);
            }
            ids.add(id);
        }
        return ids;
    }

    private static synchronized boolean custom(int effect, float volume) {
        if (!isKey(effect)) return false;
        try {
            Context context = ClickControl.app();
            int slot = slot(effect);
            // Get the release sounds ready before the key goes up
            load(context, slot + UP);
            load(context, UP);
            List<Integer> ids = load(context, slot);
            if (ids.isEmpty()) ids = load(context, 0);
            if (ids.isEmpty()) return false;
            // Random, but never the same sound twice in a row
            if (ids.size() > 1) ids.remove(Integer.valueOf(lastId));
            lastId = ids.get(RANDOM.nextInt(ids.size()));
            // Returns 0 while still loading; the stock sound plays for that press.
            return POOL.play(lastId, volume, volume, 1, 0, 1f) != 0;
        } catch (Exception e) {
            return false;
        }
    }
}
