
package app.template.extension;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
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
            double distance = Math.hypot(a[0] + pressed.getWidth() / 2f - b[0] - other.getWidth() / 2f,
                    a[1] + pressed.getHeight() / 2f - b[1] - other.getHeight() / 2f);
            // Centre to centre, in letter-key widths, so a wide space bar doesn't light everything
            int reach = unit > 0 ? unit : Math.min(pressed.getWidth(), pressed.getHeight());
            if (distance < reach * 1.7) cap.glow();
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

        /** Moves the label onto the top face and the symbol hint inside its top right corner. */
        void arrange() {
            clean(view, shift ? Integer.valueOf(0xFFFFFFFF) : enter ? Integer.valueOf(0xFF1A0505) : null);
            // Lets the glow of a pressed key spill past its edges
            Object parent = view.getParent();
            for (int i = 0; i < 3 && parent instanceof ViewGroup; i++) {
                ((ViewGroup) parent).setClipChildren(false);
                ((ViewGroup) parent).setClipToPadding(false);
                parent = ((ViewGroup) parent).getParent();
            }
            if (view instanceof ViewGroup) {
                ((ViewGroup) view).setClipChildren(false);
                place((ViewGroup) view, largestText(view));
            }
        }

        private float largestText(View v) {
            if (v instanceof TextView) return ((TextView) v).getTextSize();
            float max = 0;
            if (v instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) v;
                for (int i = 0; i < group.getChildCount(); i++) {
                    max = Math.max(max, largestText(group.getChildAt(i)));
                }
            }
            return max;
        }

        /**
         * Only the main letter or icon moves onto the top face. Symbol hints and the
         * space bar stay where Gboard puts them.
         */
        private void place(ViewGroup group, float main) {
            boolean space = view.getWidth() > unit * 2.5f && unit > 0;
            float sink = down ? 3 * dp() : 0;
            float lift = space ? 0 : -view.getHeight() * 0.06f;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof ViewGroup) {
                    place((ViewGroup) child, main);
                    continue;
                }
                boolean hint = child instanceof TextView && ((TextView) child).getTextSize() < main * 0.8f;
                child.setTranslationX(0);
                child.setTranslationY(hint ? sink : lift + sink);
                if (child instanceof TextView) {
                    ((TextView) child).setTextColor(
                            hint ? 0x70FFFFFF : down || shift ? 0xFFFFFFFF : 0xFFAFAFAF);
                }
            }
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

            // Light spilling out around the key being pressed
            if (down) {
                float radius = Math.max(base.width(), base.height()) * 0.85f;
                paint.setColor(0xFF000000);
                paint.setShader(new RadialGradient(base.centerX(), base.centerY(), radius,
                        new int[] {0xB0FF2D36, 0x60FF2D36, 0x00FF2D36},
                        new float[] {0.4f, 0.65f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawCircle(base.centerX(), base.centerY(), radius, paint);
                paint.setShader(null);
            }

            float radius = w * 0.23f;
            // Soft shadow under the key
            for (int k = 3; k >= 1; k--) {
                RectF shadow = new RectF(base);
                shadow.offset(0, k * d);
                paint.setColor(0x28000000);
                canvas.drawRoundRect(shadow, radius, radius, paint);
            }

            // Body of the keycap: its front wall gets darker towards the bottom
            fill(canvas, base, radius,
                    red ? 0xFFB9252D : 0xFF1B1B1B, red ? 0xFF85181E : 0xFF0C0C0C);
            // Shade the left and right walls so they look rounded
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(base.left, 0, base.right, 0,
                    new int[] {0x60000000, 0x00000000, 0x00000000, 0x60000000},
                    new float[] {0f, 0.18f, 0.82f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(base, radius, radius, paint);
            paint.setShader(null);
            if (!red && glow > 0) {
                paint.setColor(0xFFE0242C);
                paint.setAlpha((int) (35 * glow));
                canvas.drawRoundRect(base, radius, radius, paint);
                stroke(canvas, base, radius, ((int) (150 * glow) << 24) | 0xE0242C);
            }

            // Top face, lit from above
            float side = w * 0.08f;
            RectF top = new RectF(base.left + side, base.top + d,
                    base.right - side, base.bottom - base.height() * (down ? 0.12f : 0.20f));
            float round = w * 0.27f;
            fill(canvas, top, round,
                    red ? 0xFFEE3A42 : 0xFF323232, red ? 0xFFBE262E : 0xFF1C1C1C);
            // Slight hollow in the middle, where a finger rests
            paint.setColor(0xFF000000);
            paint.setShader(new RadialGradient(top.centerX(), top.centerY(),
                    Math.max(top.width(), top.height()) * 0.55f,
                    red ? 0x30600008 : 0x38000000, 0x00000000, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(top, round, round, paint);
            // Rim: bright along the top edge, fading towards the bottom
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f * d);
            paint.setShader(new LinearGradient(0, top.top, 0, top.bottom,
                    new int[] {red ? 0xC0FF9A9E : 0x60FFFFFF, red ? 0x30FF9A9E : 0x10FFFFFF,
                            red ? 0x80FF7A80 : 0x35FFFFFF},
                    new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(top, round, round, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);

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
