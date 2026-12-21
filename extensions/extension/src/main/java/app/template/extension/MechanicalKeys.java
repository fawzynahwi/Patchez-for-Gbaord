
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
import android.widget.ImageView;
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

    // Width of an ordinary letter key, used to keep wider touch areas (A, L) the same size
    private static int unit;

    private static void style(View view) {
        if (inToolbar(view)) return;
        Cap cap = KEYS.get(view);
        if (cap == null) {
            cap = new Cap(view);
            KEYS.put(view, cap);
        }
        cap.label = label(view).toLowerCase(Locale.ROOT);
        String text = (view.getContentDescription() + " " + cap.label).toLowerCase(Locale.ROOT);
        cap.shift = text.contains("shift");
        cap.enter = text.contains("enter");
        if (cap.label.matches("[sdfghjk]") && view.getWidth() > 0) unit = view.getWidth();
        if (view.getBackground() != cap) view.setBackground(cap);
        cap.arrange();
        cap.invalidateSelf();
    }

    /** The toolbar and suggestion strip also use key views; leave those alone. */
    private static boolean inToolbar(View view) {
        Object current = view;
        while (current instanceof View) {
            View v = (View) current;
            if (v.getId() != View.NO_ID) {
                try {
                    String name = v.getResources().getResourceEntryName(v.getId());
                    if (name.matches(".*(header|access_point|suggest|candidate|toolbar).*")) return true;
                } catch (Exception ignored) {
                }
            }
            current = v.getParent();
        }
        return false;
    }

    /** Removes Gboard's own pills and circles, which would otherwise sit on top of the keycap. */
    private static void clean(View view, Integer iconColor) {
        if (view instanceof ImageView && iconColor != null) ((ImageView) view).setColorFilter(iconColor);
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getBackground() != null) child.setBackground(null);
            clean(child, iconColor);
        }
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
        String label = "";
        boolean shift, enter;
        private boolean down;
        private float glow;
        private ValueAnimator fade;

        Cap(View view) {
            this.view = view;
        }

        private float dp() {
            return view.getResources().getDisplayMetrics().density;
        }

        /** Centres the labels and icons on the top face. */
        void arrange() {
            clean(view, shift ? Integer.valueOf(0xFFFFFFFF) : enter ? Integer.valueOf(0xFF1A0505) : null);
            if (!(view instanceof ViewGroup)) return;
            float y = -view.getHeight() * 0.07f + (down ? 3 * dp() : 0);
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) group.getChildAt(i).setTranslationY(y);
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
            arrange();
            if (down) glowNeighbours(view);
            invalidateSelf();
            return true;
        }

        private void fill(Canvas canvas, RectF rect, float radius, int from, int to) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, from, to, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);
        }

        private void stroke(Canvas canvas, RectF rect, float radius, int color) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp());
            paint.setColor(color);
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            float d = dp();
            RectF base = new RectF(getBounds());
            if (unit > 0 && base.width() > unit * 1.15f) {
                if (label.equals("a")) base.left = base.right - unit;
                if (label.equals("l")) base.right = base.left + unit;
            }
            base.inset(1.5f * d, 2.5f * d);
            if (down) base.top += 3 * d;
            boolean red = shift || enter || down;
            float w = Math.min(base.width(), base.height());

            // Body of the keycap
            fill(canvas, base, w * 0.23f,
                    red ? 0xFFA62027 : 0xFF151515, red ? 0xFF8F1C22 : 0xFF0E0E0E);
            if (!red && glow > 0) {
                paint.setColor(0xFFE0242C);
                paint.setAlpha((int) (35 * glow));
                canvas.drawRoundRect(base, w * 0.23f, w * 0.23f, paint);
                stroke(canvas, base, w * 0.23f, ((int) (150 * glow) << 24) | 0xE0242C);
            }

            // Top face with a light rim
            float side = w * 0.07f;
            RectF top = new RectF(base.left + side, base.top + d,
                    base.right - side, base.bottom - base.height() * (down ? 0.11f : 0.18f));
            fill(canvas, top, w * 0.27f,
                    red ? 0xFFE0333A : 0xFF262626, red ? 0xFFBA252C : 0xFF1A1A1A);
            stroke(canvas, top, w * 0.27f, red ? 0x70FF8A8E : 0x30FFFFFF);

            if (shift) {
                float x = top.right - 7 * d, y = top.top + 7 * d;
                paint.setColor(0x80FFFFFF);
                canvas.drawCircle(x, y, 3 * d, paint);
                paint.setColor(0xFF10201A);
                canvas.drawCircle(x, y, 2.2f * d, paint);
            }
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
