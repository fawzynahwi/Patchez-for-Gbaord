package app.template.extension;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

public class SoundPickerActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setFitsSystemWindows(true);
        for (int i = 0; i < KeySounds.NAMES.length; i++) {
            final int slot = i;
            add(layout, "Choose " + KeySounds.NAMES[i] + " sound", () -> {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("audio/*");
                startActivityForResult(intent, slot);
            });
        }
        add(layout, "Reset picked sounds", () -> {
            for (String name : KeySounds.NAMES) KeySounds.picked(this, name).delete();
            toast("Reset");
        });
        setContentView(layout);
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

    @Override
    protected void onActivityResult(int slot, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        File target = KeySounds.picked(this, KeySounds.NAMES[slot]);
        try (InputStream in = getContentResolver().openInputStream(data.getData());
             OutputStream out = new FileOutputStream(target)) {
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            toast("Saved");
        } catch (Exception e) {
            toast("Couldn't read that file");
        }
    }
}
