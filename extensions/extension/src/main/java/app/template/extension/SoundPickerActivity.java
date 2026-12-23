package app.template.extension;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class SoundPickerActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(ClickPanel.build(this));
        for (int i = 0; i < KeySounds.NAMES.length; i++) {
            final int slot = i;
            String key = KeySounds.NAMES[i].replace("_up", "");
            String kind = KeySounds.NAMES[i].endsWith("_up") ? " release" : " press";
            add(layout, "Choose " + key + kind + " sounds", () -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("audio/*")
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                startActivityForResult(intent, slot);
            });
        }
        add(layout, "Reset picked sounds", () -> {
            for (String name : KeySounds.NAMES) clear(KeySounds.folder(this, name));
            toast("Reset");
        });
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(layout);
        setContentView(scroll);
    }

    private void add(LinearLayout layout, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(v -> action.run());
        layout.addView(button);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private void clear(File folder) {
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) file.delete();
    }

    @Override
    protected void onActivityResult(int slot, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        List<Uri> uris = new ArrayList<>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }
        if (uris.isEmpty()) return;

        File folder = KeySounds.folder(this, KeySounds.NAMES[slot]);
        folder.mkdirs();
        clear(folder);
        long stamp = System.currentTimeMillis();
        int saved = 0;
        for (Uri uri : uris) {
            File target = new File(folder, stamp + "_" + saved);
            try (InputStream in = getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                saved++;
            } catch (Exception e) {
                target.delete();
            }
        }
        toast("Saved " + saved + " of " + uris.size());
    }
}
