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

    // The same choice of colours for the light theme
    private static boolean day() { return MechanicalKeys.isLight(); }
    private static int accent() { return day() ? 0xFFC0292F : ACCENT; }
    private static int tile() { return day() ? 0xFFF8F8FA : TILE; }
    private static int tileOn() { return day() ? 0xFFF4DADB : TILE_ON; }
    private static int ink() { return day() ? 0xFF232326 : TEXT; }
    private static int subInk() { return day() ? 0xFF55565C : SUBTEXT; }
    private static int track() { return day() ? 0xFFC6C7CB : TRACK; }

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
        TextView back = text(context, "\u2190  Keyboard", 17, ink());
        back.setGravity(Gravity.CENTER_VERTICAL);
        back.setPadding(dp(context, 20), 0, dp(context, 20), 0);
        content.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 44)));
        // Scrolls if the keyboard is too short for everything
        ScrollView scroll = new ScrollView(context);
        scroll.addView(build(context));
        content.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        PopupWindow popup = new PopupWindow(content, area[2] - area[0], area[3] - area[1], false);
        popup.setBackgroundDrawable(new ColorDrawable(MechanicalKeys.surface()));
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
        root.setBackgroundColor(MechanicalKeys.surface());
        root.setPadding(dp(context, 12), dp(context, 4), dp(context, 12), dp(context, 8));
        root.setClickable(true); // keeps touches from reaching the keys underneath

        // Tiles
        LinearLayout tiles = new LinearLayout(context);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        Tile sound = new Tile(context, Icon.SPEAKER, "Sound");
        Tile vibration = new Tile(context, Icon.VIBRATION, "Vibration");
        LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, dp(context, 88), 1f);
        tileParams.setMargins(dp(context, 6), dp(context, 4), dp(context, 6), dp(context, 4));
        tiles.addView(sound, tileParams);
        tiles.addView(vibration, new LinearLayout.LayoutParams(tileParams));
        root.addView(tiles, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        // Two dials side by side
        LinearLayout dials = new LinearLayout(context);
        dials.setOrientation(LinearLayout.HORIZONTAL);
        Knob volume = new Knob(context, "Volume");
        Knob buzz = new Knob(context, "Vibration");
        dials.addView(volume, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        dials.addView(buzz, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams dialsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dialsParams.setMargins(0, dp(context, 12), 0, 0);
        root.addView(dials, dialsParams);

        Runnable refresh = () -> {
            sound.set(ClickControl.soundOn(context), ClickControl.soundOn(context) ? "On" : "Off");
            vibration.set(ClickControl.vibrationOn(context), ClickControl.vibrationWord(context));
            volume.dial.setValue(ClickControl.volume(context), ClickControl.volume(context) + "%");
            int v = ClickControl.vibration(context);
            buzz.dial.setValue(v < 0 ? 50 : v, v < 0 ? "Default" : v + "%");
            volume.dial.setEnabled(ClickControl.soundOn(context));
            buzz.dial.setEnabled(ClickControl.vibrationOn(context));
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
        volume.dial.listener = new Dial.Listener() {
            @Override public void changed(int value) {
                ClickControl.setVolume(context, value);
                volume.dial.setValue(value, value + "%");
            }
            @Override public void released() { ClickControl.previewSound(context); }
        };
        buzz.dial.listener = new Dial.Listener() {
            @Override public void changed(int value) {
                ClickControl.setVibration(context, value);
                buzz.dial.setValue(value, value + "%");
                vibration.set(ClickControl.vibrationOn(context), ClickControl.vibrationWord(context));
            }
            @Override public void released() { ClickControl.previewBuzz(context); }
        };
        refresh.run();
        return root;
    }

    // ----- pieces -----

    /** A dial with its name underneath. */
    private static final class Knob extends LinearLayout {
        final Dial dial;

        Knob(Context c, String name) {
            super(c);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_HORIZONTAL);
            dial = new Dial(c);
            dial.name = name;
            addView(dial, new LayoutParams(dp(c, 120), dp(c, 120)));
        }
    }

    /** Rounded switch tile with an icon, a name and the current state. */
    private static final class Tile extends LinearLayout {
        private final TextView state;
        private final GradientDrawable background = new GradientDrawable();

        Tile(Context c, Icon icon, String name) {
            super(c);
            setOrientation(VERTICAL);
            setGravity(Gravity.CENTER_VERTICAL);
            background.setCornerRadius(dp(c, 18));
            setBackground(background);
            setPadding(dp(c, 18), dp(c, 12), dp(c, 14), dp(c, 12));
            LinearLayout top = new LinearLayout(c);
            top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(new IconView(c, icon), new LayoutParams(dp(c, 30), dp(c, 30)));
            TextView title = text(c, name, 17, ink());
            title.setPadding(dp(c, 8), 0, 0, 0);
            top.addView(title);
            addView(top);
            state = text(c, "", 15, subInk());
            state.setPadding(0, dp(c, 10), 0, 0);
            addView(state);
            set(false, "");
        }

        void set(boolean on, String word) {
            background.setColor(on ? tileOn() : tile());
            background.setStroke(on ? dp(getContext(), 2) : 0, accent());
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
            paint.setColor(ink());
            drawWith(canvas, paint, icon, s);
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

    /** Round dial: an arc that fills clockwise, with the value in the middle. */
    static final class Dial extends View {
        interface Listener {
            void changed(int value);
            void released();
        }

        private static final float START = 135f, SWEEP = 270f;

        Listener listener;
        private int value;
        private String shownText = "";
        String name = "";
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Dial(Context c) {
            super(c);
        }

        void setValue(int v, String words) {
            value = Math.max(0, Math.min(100, v));
            shownText = words;
            invalidate();
        }

        @Override
        public void setEnabled(boolean enabled) {
            super.setEnabled(enabled);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float width = dp(getContext(), 10);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float radius = Math.min(cx, cy) - width;
            RectF ring = new RectF(cx - radius, cy - radius, cx + radius, cy + radius);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(width);
            paint.setColor(track());
            canvas.drawArc(ring, START, SWEEP, false, paint);
            paint.setColor(accent());
            paint.setAlpha(isEnabled() ? 255 : 90);
            float angle = SWEEP * value / 100f;
            canvas.drawArc(ring, START, angle, false, paint);
            // Handle at the end of the filled part
            double end = Math.toRadians(START + angle);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(day() ? ink() : 0xFFE6E6EA);
            canvas.drawCircle(cx + radius * (float) Math.cos(end), cy + radius * (float) Math.sin(end),
                    width * 0.7f, paint);
            paint.setColor(ink());
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(dp(getContext(), 20));
            if (typeface != null) paint.setTypeface(typeface);
            canvas.drawText(shownText, cx, cy, paint);
            paint.setTextSize(dp(getContext(), 13));
            paint.setColor(subInk());
            canvas.drawText(name, cx, cy + dp(getContext(), 19), paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (!isEnabled()) return true;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // Keeps the panel from scrolling while the dial is turned
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    // fall through
                case MotionEvent.ACTION_MOVE:
                    double degrees = Math.toDegrees(Math.atan2(
                            e.getY() - getHeight() / 2f, e.getX() - getWidth() / 2f));
                    float turned = (float) ((degrees - START + 720) % 360);
                    // In the gap at the bottom, stick to the nearer end
                    if (turned > SWEEP) turned = turned > (SWEEP + 360) / 2f ? 0 : SWEEP;
                    int next = Math.round(100f * turned / SWEEP);
                    // Never jump from one end straight to the other while dragging
                    if (e.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(next - value) > 60) return true;
                    value = next;
                    if (listener != null) listener.changed(value);
                    invalidate();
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
