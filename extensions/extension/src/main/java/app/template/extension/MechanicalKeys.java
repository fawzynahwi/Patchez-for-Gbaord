
package app.template.extension;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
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
        view.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> styleBeforeDraw(v));
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { styleBeforeDraw(v); }
            @Override public void onViewDetachedFromWindow(View v) {}
        });
    }

    private static void styleBeforeDraw(View view) {
        view.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                view.getViewTreeObserver().removeOnPreDrawListener(this);
                style(view);
                return true;
            }
        });
    }

    /** Recolours Gboard's own panels to pure black, keeping their shape. */
    private static void blacken(View key) {
        Object parent = key.getParent();
        while (parent instanceof View) {
            View v = (View) parent;
            if (v.getBackground() != null) {
                v.getBackground().mutate().setColorFilter(0xFF000000, PorterDuff.Mode.SRC_IN);
            }
            parent = v.getParent();
        }
    }

    /** The strip with the gesture handle is coloured by the keyboard's window, not by a view. */
    @SuppressWarnings("deprecation")
    private static void blackenNavigationBar(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof InputMethodService) {
                Dialog dialog = ((InputMethodService) context).getWindow();
                Window window = dialog == null ? null : dialog.getWindow();
                if (window == null) return;
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                if (window.getNavigationBarColor() != 0xFF000000) window.setNavigationBarColor(0xFF000000);
                if (Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
                return;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
    }

    /** Full-width panels beside the keys, including the bar under the keyboard. */
    private static void blackenBars(View v, int width) {
        if (KEYS.containsKey(v)) return;
        boolean navigationBar = v.getId() == android.R.id.navigationBarBackground;
        if (v.getBackground() != null && width > 0 && (navigationBar || v.getWidth() == width)) {
            v.getBackground().mutate().setColorFilter(0xFF000000, PorterDuff.Mode.SRC_IN);
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) blackenBars(group.getChildAt(i), width);
        }
    }

    // Width of an ordinary letter key, used to keep wider touch areas (A, L) the same size
    private static int unit;

    private static void style(View view) {
        blacken(view);
        blackenNavigationBar(view.getContext());
        View root = view.getRootView();
        blackenBars(root, root.getWidth());
        if (inToolbar(view)) return;
        Cap cap = KEYS.get(view);
        if (cap == null) {
            cap = new Cap(view);
            KEYS.put(view, cap);
        }
        cap.label = label(view).toLowerCase(Locale.ROOT);
        String text = (view.getContentDescription() + " " + cap.label).toLowerCase(Locale.ROOT);
        cap.shift = text.contains("shift");
        cap.enter = text.matches("(?s).*\\b(enter|return|done|go|send|next)\\b.*");
        cap.search = text.contains("search");
        if (text.contains("language") || text.contains("keyboard")) {
            cap.enter = false;
            clean(view, 0xFFAFAFAF);
        }
        if (cap.shift) cap.watchShift();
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

    private static final class Preview extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF card;
        private final String text;
        private final float size, d;

        Preview(RectF card, String text, float size, float d) {
            this.card = card;
            this.text = text;
            this.size = size;
            this.d = d;
        }

        @Override
        public void draw(Canvas canvas) {
            paint.setColor(0x50000000);
            RectF shadow = new RectF(card);
            shadow.offset(0, 2 * d);
            canvas.drawRoundRect(shadow, 7 * d, 7 * d, paint);
            paint.setColor(0xFFEDEDEF);
            canvas.drawRoundRect(card, 7 * d, 7 * d, paint);
            paint.setColor(0xFF222326);
            paint.setTextSize(size);
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(text, card.centerX(),
                    card.centerY() - (paint.ascent() + paint.descent()) / 2, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static final class Cap extends Drawable {
        private final View view;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        String label = "";
        boolean shift, enter, search;
        private boolean watching, shiftOn;
        private boolean down;
        private float glow;
        private ValueAnimator fade;

        Cap(View view) {
            this.view = view;
        }

        private float dp() {
            return view.getResources().getDisplayMetrics().density;
        }

        private Drawable preview;
        private View previewRoot;

        private void showPreview(boolean show) {
            if (preview != null) {
                previewRoot.getOverlay().remove(preview);
                preview = null;
            }
            String text = label(view);
            if (!show || text.length() != 1) return;

            float d = dp();
            float width = unit > 0 ? unit : view.getWidth();
            int[] at = new int[2];
            view.getLocationInWindow(at);
            float centre = at[0] + view.getWidth() / 2f;
            float bottom = at[1] + 2 * d;
            RectF card = new RectF(centre - width * 0.45f, bottom - width * 1.4f,
                    centre + width * 0.45f, bottom);

            previewRoot = view.getRootView();
            preview = new Preview(card, text, width * 0.55f, d);
            preview.setBounds(0, 0, previewRoot.getWidth(), previewRoot.getHeight());
            previewRoot.getOverlay().add(preview);
        }

        /** Redraws the shift dot whenever shift or caps lock changes. */
        void watchShift() {
            if (watching) return;
            watching = true;
            view.getViewTreeObserver().addOnPreDrawListener(() -> {
                String state = String.valueOf(view.getContentDescription()).toLowerCase(Locale.ROOT);
                boolean on = view.isSelected() || view.isActivated()
                        || state.matches("(?s).*(\\bon\\b|enabled|caps lock).*");
                if (on != shiftOn) {
                    shiftOn = on;
                    invalidateSelf();
                }
                return true;
            });
        }

        /** Moves the label onto the top face and the symbol hint inside its top right corner. */
        void arrange() {
            Integer icon = null;
            if (search) icon = 0xFFFFC107; // same yellow as the space bar symbol
            else if (shift) icon = 0xFFFFFFFF;
            else if (enter) icon = 0xFF1A0505;
            clean(view, icon);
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
            showPreview(down);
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
            base.inset(0.7f * d, 3f * d);
            if (down) base.top += 3 * d;
            boolean red = shift || enter || down;
            float w = Math.min(base.width(), base.height());

            // Glow confined to the gap around the pressed key, so it never covers neighbours
            if (down) {
                for (int k = 3; k >= 1; k--) {
                    RectF halo = new RectF(base);
                    halo.inset(-k * d, -k * d);
                    paint.setColor(0x45FF2D36);
                    canvas.drawRoundRect(halo, w * 0.19f + k * d, w * 0.19f + k * d, paint);
                }
            }

            float radius = w * 0.19f;
            // Soft shadow under the key
            for (int k = 3; k >= 1; k--) {
                RectF shadow = new RectF(base);
                shadow.offset(0, k * d);
                paint.setColor(0x28000000);
                canvas.drawRoundRect(shadow, radius, radius, paint);
            }

            // Body of the keycap: its front wall gets darker towards the bottom
            fill(canvas, base, radius,
                    red ? 0xFFB9252D : 0xFF18191C, red ? 0xFF85181E : 0xFF131417);
            // Shade the left and right walls so they look rounded
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(base.left, 0, base.right, 0,
                    new int[] {0x28000000, 0x00000000, 0x00000000, 0x28000000},
                    new float[] {0f, 0.18f, 0.82f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(base, radius, radius, paint);
            paint.setShader(null);
            if (!red && glow > 0) {
                paint.setColor(0xFFE0242C);
                paint.setAlpha((int) (35 * glow));
                canvas.drawRoundRect(base, radius, radius, paint);
                stroke(canvas, base, radius, ((int) (150 * glow) << 24) | 0xE0242C);
            }

            // Edge of the base, so it stands out against the black background
            stroke(canvas, base, radius, red ? 0x50FF7A80 : 0x0CFFFFFF);

            // Top face, lit from above
            float side = w * 0.085f;
            RectF top = new RectF(base.left + side, base.top + d,
                    base.right - side, base.bottom - base.height() * (down ? 0.11f : 0.175f));
            float round = w * 0.23f;
            fill(canvas, top, round,
                    red ? 0xFFEE3A42 : 0xFF242528, red ? 0xFFBE262E : 0xFF1E1F22);
            // Slight hollow in the middle, where a finger rests
            paint.setColor(0xFF000000);
            paint.setShader(new RadialGradient(top.centerX(), top.centerY(),
                    Math.max(top.width(), top.height()) * 0.55f,
                    red ? 0x30600008 : 0x14000000, 0x00000000, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(top, round, round, paint);
            // Rim: bright along the top edge, fading towards the bottom
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.2f * d);
            paint.setShader(new LinearGradient(0, top.top, 0, top.bottom,
                    new int[] {red ? 0xC0FF9A9E : 0xFF404144, red ? 0x30FF9A9E : 0xFF29292D,
                            red ? 0x80FF7A80 : 0xFF414245},
                    new float[] {0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(top, round, round, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);

            if (shift) drawLed(canvas, top.right - 7 * d, top.top + 7 * d, down || shiftOn);
        }

        private void drawLed(Canvas canvas, float x, float y, boolean on) {
            float d = dp();
            paint.setStyle(Paint.Style.FILL);
            if (on) {
                paint.setColor(0x4035E065);
                canvas.drawCircle(x, y, 5.5f * d, paint);
            }
            // Socket the light sits in
            paint.setColor(0xB0200507);
            canvas.drawCircle(x, y, 3.8f * d, paint);
            // Dome: bright towards the top left, dark at the edge
            paint.setColor(0xFF000000);
            paint.setShader(new RadialGradient(x - d, y - d, 4.2f * d,
                    on ? new  instanceof TextView && ((TextView) child).getTextSize() < main * 0.8f;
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

            // Glow confined to the gap around the pressed key, so it never covers neighbours
            if (down) {
                for (int k = 3; k >= 1; k--) {
                    RectF halo = new RectF(base);
                    halo.inset(-k * d, -k * d);
                    paint.setColor(0x45FF2D36);
                    canvas.drawRoundRect(halo, w * 0.23f + k * d, w * 0.23f + k * d, paint);
                }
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
                    red ? 0xFFB9252D : 0xFF292929, red ? 0xFF85181E : 0xFF151515);
            // Shade the left and right walls so they look rounded
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(base.left, 0, base.right, 0,
                    new int[] {0x50000000, 0x00000000, 0x00000000, 0x50000000},
                    new float[] {0f, 0.18f, 0.82f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(base, radius, radius, paint);
            paint.setShader(null);
            if (!red && glow > 0) {
                paint.setColor(0xFFE0242C);
                paint.setAlpha((int) (35 * glow));
                canvas.drawRoundRect(base, radius, radius, paint);
                stroke(canvas, base, radius, ((int) (150 * glow) << 24) | 0xE0242C);
            }

            // Edge of the base, so it stands out against the black background
            stroke(canvas, base, radius, red ? 0x50FF7A80 : 0x22FFFFFF);

            // Top face, lit from above
            float side = w * 0.08f;
            RectF top = new RectF(base.left + side, base.top + d,
                    base.right - side, base.bottom - base.height() * (down ? 0.13f : 0.22f));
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

            if (shift) drawLed(canvas, top.right - 7 * d, top.top + 7 * d, down || shiftOn);
        }

        private void drawLed(Canvas canvas, float x, float y, boolean on) {
            float d = dp();
            paint.setStyle(Paint.Style.FILL);
            if (on) {
                paint.setColor(0x4035E065);
                canvas.drawCircle(x, y, 5.5f * d, paint);
            }
            // Socket the light sits in
            paint.setColor(0xB0200507);
            canvas.drawCircle(x, y, 3.8f * d, paint);
            // Dome: bright towards the top left, dark at the edge
            paint.setColor(0xFF000000);
            paint.setShader(new RadialGradient(x - d, y - d, 4.2f * d,
                    on ? new int[] {0xFFB8FFC9, 0xFF2FCB58, 0xFF0B5A22}
                       : new int[] {0xFF4E6B5C, 0xFF14261E, 0xFF050B08},
                    new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(x, y, 3 * d, paint);
            paint.setShader(null);
            // Reflection
            paint.setColor(on ? 0xE0FFFFFF : 0x80FFFFFF);
            canvas.drawCircle(x - d, y - d, 0.7f * d, paint);
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
