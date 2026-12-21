package app.template.extension;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

@SuppressWarnings("unused")
public final class MechanicalKeys {
    private static final Map<View, Cap> KEYS = new WeakHashMap<>();

    public static void attach(View view) {
        if (KEYS.containsKey(view)) return;
        KEYS.put(view, null);
        // Gboard binds labels and backgrounds after construction, so style on every layout.
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.post(() -> style(v)));
    }

    private static void style(View view) {
        Cap cap = KEYS.get(view);
        if (cap == null) {
            cap = new Cap(view);
            KEYS.put(view, cap);
        }
        cap.accent = isAccent(view);
        if (view.getBackground() != cap) view.setBackground(cap);
        cap.invalidateSelf();
    }

    private static boolean isAccent(View view) {
        String text = (String.valueOf(view.getContentDescription()) + " " + label(view))
                .toLowerCase(Locale.ROOT);
        return text.contains("shift") || text.contains("enter")
                || label(view).matches("(?i)[wasd]");
    }

    private static String label(View view) {
        if (view instanceof TextView) return String.valueOf(((TextView) view).getText());
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                String text = label(group.getChildAt(i));
                // Skip the small number hints on the top row
                if (!text.isEmpty() && !text.matches("\\d")) return text;
            }
        }
        return "";
    }

    private static void glowNeighbours(View pressed) {
        int[] a = new int[2], b = new int[2];
        pressed.getLocationOnScreen(a);
        for (Map.Entry<View, Cap> entry : new ArrayList<>(KEYS.entrySet())) {
            View other = entry.getKey();
            Cap cap = entry.getValue();
            if (other == pressed || cap == null || !other.isShown()) continue;
            other.getLocationOnScreen(b);
            double distance = Math.hypot(a[0] - b[0], a[1] - b[1]);
            if (distance < pressed.getWidth() * 1.8) cap.glow();
        }
    }

    private static final class Cap extends Drawable {
        private final View view;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean accent;
        private boolean down;
        private float glow;
        private ValueAnimator fade;

        Cap(View view) {
            this.view = view;
        }

        void glow() {
            if (fade != null) fade.cancel();
            fade = ValueAnimator.ofFloat(1f, 0f).setDuration(450);
            fade.addUpdateListener(a -> {
                glow = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            fade.start();
        }

        @Override
        public boolean isStateful() {
            return true;
        }

        @Override
        protected boolean onStateChange(int[] states) {
            boolean pressed = false;
            for (int state : states) pressed |= state == android.R.attr.state_pressed;
            if (pressed == down) return false;
            down = pressed;
            float sink = down ? 3 * view.getResources().getDisplayMetrics().density : 0;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) group.getChildAt(i).setTranslationY(sink);
            }
            if (down) glowNeighbours(view);
            invalidateSelf();
            return true;
        }

        @Override
        public void draw(Canvas canvas) {
            float d = view.getResources().getDisplayMetrics().density;
            RectF base = new RectF(getBounds());
            base.inset(2 * d, 3 * d);
            boolean red = accent || down;

            // Halo around lit keys
            if (red || glow > 0) {
                paint.setShader(null);
                paint.setColor(0xFFE0242C);
                paint.setAlpha((int) (red ? 70 : 90 * glow));
                RectF halo = new RectF(base);
                halo.inset(-2 * d, -2 * d);
                canvas.drawRoundRect(halo, 10 * d, 10 * d, paint);
            }

            // Side of the keycap
            paint.setAlpha(255);
            paint.setColor(red ? 0xFF8E181D : 0xFF101010);
            canvas.drawRoundRect(base, 8 * d, 8 * d, paint);

            // Top face, which drops into the side when pressed
            float lift = down ? 1 * d : 5 * d;
            RectF top = new RectF(base.left + 2 * d, base.top + (down ? 4 * d : 0),
                    base.right - 2 * d, base.bottom - lift);
            paint.setShader(new LinearGradient(0, top.top, 0, top.bottom,
                    red ? 0xFFE83A41 : 0xFF2C2C2C, red ? 0xFFB71F26 : 0xFF1C1C1C,
                    Shader.TileMode.CLAMP));
            canvas.drawRoundRect(top, 7 * d, 7 * d, paint);
            paint.setShader(null);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
