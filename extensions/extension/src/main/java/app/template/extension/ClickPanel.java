package app.template.extension;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Control panel for click volume and vibration: two switch tiles and two sliders, in the look
 * of the keyboard (dark tiles, #BD000F accent). Shown over the keys from the toolbar tool, and
 * inside the settings screen.
 */
public final class ClickPanel {
    static final int ACCENT = 0xFFBD000F;
    private static final int TILE = 0xFF161616;
    private static final int TILE_ON = 0xFF3A1214;
    private static final int TEXT = 0xFFCFCFD3;
    private static final int SUBTEXT = 0xFFB4B4B9;
    private static final int TRACK = 0xFF2A2B2F;

    /** Taken from the keys, so the panel uses the same font as the keyboard. */
    static Typeface typeface;

    private static PopupWindow shown;

    private ClickPanel() {}

    // ----- showing -----

    /** Opens the panel over the keys, or closes it if it is already open. */
    public static void toggle(View anchor) {
        if (shown != null && shown.isShowing()) {
            shown.dismiss();
            return;
        }
        int[] area = MechanicalKeys.keyArea(anchor);
        if (area == null) return;
        Context context = anchor.getContext();
        // A way back to the keys: the panel covers them, so it needs its own close button
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClickable(true);
        TextView back = text(context, "\u2190  Keyboard", 17, TEXT);
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setPadding(dp(context, 20), 0, dp(context, 20), 0);
        content.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 44)));
        // Scrolls if the keyboard is too short for everything
        ScrollView scroll = new ScrollView(context);
        scroll.addView(build(context));
        content.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        PopupWindow popup = new PopupWindow(content, area[2] - area[0], area[3] - area[1], false);
        popup.setBackgroundDrawable(new ColorDrawable(0xFF000000));
        popup.setClippingEnabled(false);
        back.setOnClickListener(v -> popup.dismiss());
        popup.setWindowLayoutType(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG);
        anchor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) {
                if (popup.isShowing()) popup.dismiss();
                v.removeOnAttachStateChangeListener(this);
            }
        });
        popup.setOnDismissListener(() -> shown = null);
        try {
            popup.showAtLocation(anchor, Gravity.TOP | Gravity.START, area[0], area[1]);
            shown = popup;
        } catch (RuntimeException ignored) {
            // No window to attach to; nothing to show
        }
    }

    // ----- building -----

    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static TextView text(Context c, String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setSingleLine(true);
        if (typeface != null) t.setTypeface(typeface);
        return t;
    }

    public static View build(Context context) {
        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF000000);
        int pad = dp(context, 8);
        root.setPadding(pad, pad, pad, pad);
        root.setClickable(true); // keeps touches from reaching the keys underneath

        // Tiles
        LinearLayout tiles = new LinearLayout(context);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        Tile sound = new Tile(context, Icon.SPEAKER, "Sound");
        Tile vibration = new Tile(context, Icon.VIBRATION, "Vibration");
        LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, dp(context, 96), 1f);
        tileParams.setMargins(dp(context, 4), dp(context, 4), dp(context, 4), dp(context, 4));
        tiles.addView(sound, tileParams);
        tiles.addView(vibration, new LinearLayout.LayoutParams(tileParams));
        root.addView(tiles, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // Sliders
        Row volume = new Row(context, "Volume");
        Row buzz = new Row(context, "Vibration");
        root.addView(volume, rowParams(context));
        root.addView(buzz, rowParams(context));

        Runnable refresh = () -> {
            sound.set(ClickControl.soundOn(context), ClickControl.soundOn(context) ? "On" : "Off");
            vibration.set(ClickControl.vibrationOn(context), ClickControl.vibrationWord(context));
            volume.setValue(ClickControl.volume(context), ClickControl.volume(context) + "%");
            int v = ClickControl.vibration(context);
            buzz.setValue(v < 0 ? 50 : v, v < 0 ? "Default" : v + "%");
            volume.slider.setEnabled(ClickControl.soundOn(context));
            buzz.slider.setEnabled(ClickControl.vibrationOn(context));
        };
        sound.setOnClickListener(v -> {
            ClickControl.setSoundOn(context, !ClickControl.soundOn(context));
            refresh.run();
            ClickControl.previewSound(context);
        });
        vibration.setOnClickListener(v -> {
            ClickControl.setVibrationOn(context, !ClickControl.vibrationOn(context));
            refresh.run();
            ClickControl.previewBuzz(context);
        });
        volume.slider.listener = new Slider.Listener() {
            @Override public void changed(int value) {
                ClickControl.setVolume(context, value);
                volume.label.setText("Volume  " + value + "%");
            }
            @Override public void released() { ClickControl.previewSound(context); }
        };
        buzz.slider.listener = new Slider.Listener() {
            @Override public void changed(int value) {
                ClickControl.setVibration(context, value);
                buzz.label.setText("Vibration  " + value + "%");
                vibration.set(ClickControl.vibrationOn(context), ClickControl.vibrationWord(context));
            }
            @Override public void released() { ClickControl.previewBuzz(context); }
        };
        refresh.run();
        return root;
    }

    private static LinearLayout.LayoutParams rowParams(Context c) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 64));
        p.setMargins(dp(c, 8), dp(c, 4), dp(c, 8), 0);
        return p;
    }

    // ----- pieces -----

    /** Label on the left, slider on the right. */
    private static final class Row extends LinearLayout {
        final TextView label;
        final Slider slider;
        private final String name;

        Row(Context c, String name) {
            super(c);
            this.name = name;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            label = text(c, name, 17, SUBTEXT);
            addView(label, new LayoutParams(dp(c, 128), ViewGroup.LayoutParams.WRAP_CONTENT));
            slider = new Slider(c);
            addView(slider, new LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }

        void setValue(int value, String shown) {
            slider.setValue(value);
            label.setText(name + "  " + shown);
        }
    }

    /** Rounded switch tile with an icon, a name and the current state. */
    private static final class Tile extends LinearLayout {
        private final TextView state;
        private final GradientDrawable background = new GradientDrawable();

        Tile(Context c, Icon icon, String name) {
            super(c);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER);
            background.setCornerRadius(dp(c, 16));
            setBackground(background);
            LinearLayout top = new LinearLayout(c);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(new IconView(c, icon), new LayoutParams(dp(c, 30), dp(c, 30)));
            TextView title = text(c, name, 17, TEXT);
            title.setPadding(dp(c, 8), 0, 0, 0);
            top.addView(title);
            addView(top);
            state = text(c, "", 15, SUBTEXT);
            state.setPadding(0, dp(c, 14), 0, 0);
            addView(state);
            set(false, "");
        }

        void set(boolean on, String word) {
            background.setColor(on ? TILE_ON : TILE);
            background.setStroke(on ? dp(getContext(), 2) : 0, ACCENT);
            state.setText(word);
        }
    }

    enum Icon { SPEAKER, VIBRATION }

    /** Small line icons, drawn here so no resources are needed. */
    static final class IconView extends View {
        private final Icon icon;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconView(Context c, Icon icon) {
            super(c);
            this.icon = icon;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight());
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(s * 0.075f);
            paint.setColor(TEXT);
            draw(canvas, icon, s);
        }

        static void draw(Canvas canvas, Icon icon, float s) {
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(s * 0.075f);
            paint.setColor(TEXT);
            drawWith(canvas, paint, icon, s);
        }

        private static void drawWith(Canvas canvas, Paint paint, Icon icon, float s) {
            if (icon == Icon.SPEAKER) {
                Path p = new Path();
                p.moveTo(s * 0.12f, s * 0.38f);
                p.lineTo(s * 0.30f, s * 0.38f);
                p.lineTo(s * 0.52f, s * 0.20f);
                p.lineTo(s * 0.52f, s * 0.80f);
                p.lineTo(s * 0.30f, s * 0.62f);
                p.lineTo(s * 0.12f, s * 0.62f);
                p.close();
                canvas.drawPath(p, paint);
                RectF near = new RectF(s * 0.34f, s * 0.30f, s * 0.74f, s * 0.70f);
                canvas.drawArc(near, -45f, 90f, false, paint);
                RectF far = new RectF(s * 0.30f, s * 0.14f, s * 0.90f, s * 0.86f);
                canvas.drawArc(far, -45f, 90f, false, paint);
            } else {
                RectF phone = new RectF(s * 0.36f, s * 0.14f, s * 0.64f, s * 0.86f);
                canvas.drawRoundRect(phone, s * 0.07f, s * 0.07f, paint);
                canvas.drawLine(s * 0.22f, s * 0.34f, s * 0.22f, s * 0.66f, paint);
                canvas.drawLine(s * 0.10f, s * 0.42f, s * 0.10f, s * 0.58f, paint);
                canvas.drawLine(s * 0.78f, s * 0.34f, s * 0.78f, s * 0.66f, paint);
                canvas.drawLine(s * 0.90f, s * 0.42f, s * 0.90f, s * 0.58f, paint);
            }
        }
    }

    /** Horizontal slider: dark track, accent fill and a round thumb. */
    static final class Slider extends View {
        interface Listener {
            void changed(int value);
            void released();
        }

        Listener listener;
        private int value;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Slider(Context c) {
            super(c);
        }

        void setValue(int v) {
            value = Math.max(0, Math.min(100, v));
            invalidate();
        }

        private float thumbRadius() { return dp(getContext(), 14); }

        @Override
        protected void onDraw(Canvas canvas) {
            float r = thumbRadius();
            float left = r, right = getWidth() - r, cy = getHeight() / 2f;
            float track = dp(getContext(), 4);
            float x = left + (right - left) * value / 100f;
            boolean on = isEnabled();
            paint.setStyle(Paint.Style.FILL);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(TRACK);
            canvas.drawRoundRect(new RectF(left - r * 0.4f, cy - track, right + r * 0.4f, cy + track), track, track, paint);
            paint.setColor(on ? ACCENT : 0xFF5A1B20);
            canvas.drawRoundRect(new RectF(left - r * 0.4f, cy - track, x, cy + track), track, track, paint);
            paint.setColor(0xFF1F2023);
            canvas.drawCircle(x, cy, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(getContext(), 2));
            paint.setColor(0xFF6B6C70);
            canvas.drawCircle(x, cy, r - paint.getStrokeWidth() / 2f, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    // fall through
                case MotionEvent.ACTION_MOVE:
                    float r = thumbRadius();
                    float fraction = (e.getX() - r) / Math.max(1f, getWidth() - 2 * r);
                    setValue(Math.round(100f * fraction));
                    if (listener != null) listener.changed(value);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (listener != null) listener.released();
                    return true;
                default:
                    return true;
            }
        }
    }
}
