
package app.template.extension;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.os.SystemClock;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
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
        String text = (describe(view) + " " + cap.label).toLowerCase(Locale.ROOT);
        boolean wasAccent = cap.accent();
        cap.shift = text.contains("shift");
        cap.enter = text.matches("(?s).*\\b(enter|return|done|go|send|next)\\b.*");
        cap.search = text.contains("search");
        cap.emoji = text.contains("emoji");
        // Gboard words its descriptions and labels in the keyboard's language, so besides the
        // English descriptions also use where the key sits and what it shows.
        String description = describe(view).toLowerCase(Locale.ROOT);
        String all = allText(view).trim();
        int[] extent = extent(view);
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        int kw = view.getWidth(), kh = view.getHeight();
        boolean bottomRow = at[1] + kh >= extent[2] - 0.5f * kh;
        boolean secondRow = !bottomRow && at[1] + kh >= extent[2] - 1.7f * kh;
        boolean atLeft = at[0] <= extent[0] + 0.25f * kw;
        boolean atRight = at[0] + kw >= extent[1] - 0.25f * kw;
        boolean spaceBar = unit > 0 && kw > unit * 2.5f;
        cap.delete = text.matches("(?s).*\\b(delete|backspace)\\b.*")
                || (all.isEmpty() && secondRow && atRight && !cap.shift && !cap.enter && !cap.search);
        cap.mode = description.matches("(?s).*\\b(symbols?|letters|alphabet)\\b.*")
                || all.matches("(?s)[?\\u061F\\uFF1F]\\p{Nd}.*")
                || all.toLowerCase(Locale.ROOT).equals("abc")
                || (bottomRow && (atLeft || atRight) && !spaceBar && all.length() >= 2
                        && !all.matches("(?s)\\p{Nd}+\\s*\\p{Nd}+") && !cap.enter && !cap.shift);
        // Icon-only key at the end of the bottom row that is none of the others: the action key
        if (!cap.enter && all.isEmpty() && bottomRow && atRight && !spaceBar && !cap.shift
                && !cap.delete && !cap.emoji && !cap.mode) {
            cap.enter = true;
        }
        if (cap.enter && imeAction(view.getContext()) == EditorInfo.IME_ACTION_SEARCH) cap.search = true;
        if (cap.search) cap.enter = true; // the search key takes the accent of the enter key
        cap.symbols = cap.label.matches("\\?\\d.*|abc|=\\\\<|\\d/\\d");
        cap.language = text.contains("language") || text.contains("keyboard");
        if (cap.language) {
            cap.enter = false;
            clean(view, TEXT);
        }
        boolean hintIcon = !spaceBar && !all.isEmpty() && hasHintIcon(view, true);
        cap.fn = cap.delete || cap.emoji || cap.language || hintIcon;
        if (cap.accent() != wasAccent) redrawAll();
        if (cap.shift) cap.watchShift();
        if (cap.label.matches("[sdfghjk]") && view.getWidth() > 0) unit = view.getWidth();
        else if (unit == 0 && all.matches("\\p{Nd}") && view.getWidth() > 0) unit = view.getWidth();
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

    /** Any key that is currently on screen, used to find the keyboard window. */
    static View anyKey() {
        for (Map.Entry<View, Cap> entry : new ArrayList<>(KEYS.entrySet())) {
            View v = entry.getKey();
            if (entry.getValue() != null && v.isShown() && v.getWidth() > 0) return v;
        }
        return null;
    }

    /** Left, top, right and bottom of all keys, in the window of {@code anchor}. */
    static int[] keyArea(View anchor) {
        int l = Integer.MAX_VALUE, t = Integer.MAX_VALUE, r = Integer.MIN_VALUE, b = Integer.MIN_VALUE;
        int[] anchorAt = new int[2];
        anchor.getLocationInWindow(anchorAt);
        int[] anchorScreen = new int[2];
        anchor.getLocationOnScreen(anchorScreen);
        for (Map.Entry<View, Cap> entry : new ArrayList<>(KEYS.entrySet())) {
            View v = entry.getKey();
            if (entry.getValue() == null || !v.isShown() || v.getWidth() <= 0) continue;
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            // Window coordinates of this key, relative to the anchor's window
            int x = at[0] - anchorScreen[0] + anchorAt[0], y = at[1] - anchorScreen[1] + anchorAt[1];
            l = Math.min(l, x);
            t = Math.min(t, y);
            r = Math.max(r, x + v.getWidth());
            b = Math.max(b, y + v.getHeight());
        }
        return l == Integer.MAX_VALUE ? null : new int[] {l, t, r, b};
    }

    /** The action the current text field asked for on the enter key, or -1 if unknown. */
    private static int imeAction(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof InputMethodService) {
                EditorInfo info = ((InputMethodService) context).getCurrentInputEditorInfo();
                return info == null ? -1 : (info.imeOptions & EditorInfo.IME_MASK_ACTION);
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return -1;
    }

    /** True if the key holds a small picture next to a character, like the emoji on the comma key. */
    private static boolean hasHintIcon(View v, boolean top) {
        if (!(v instanceof ViewGroup)) return !top && v instanceof ImageView
                && !"gboard-patches:spacebar-logo".equals(v.getTag());
        ViewGroup group = (ViewGroup) v;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (hasHintIcon(group.getChildAt(i), false)) return true;
        }
        return false;
    }

    /** Every piece of text inside the key, including small hints. */
    private static String allText(View view) {
        if (view instanceof TextView) return String.valueOf(((TextView) view).getText());
        StringBuilder out = new StringBuilder();
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) out.append(allText(group.getChildAt(i)));
        }
        return out.toString();
    }

    /** Left, right and bottom edge of the keys currently on screen (screen pixels). */
    private static int[] extent(View self) {
        int minLeft = Integer.MAX_VALUE, maxRight = Integer.MIN_VALUE, maxBottom = Integer.MIN_VALUE;
        int[] p = new int[2];
        for (Map.Entry<View, Cap> entry : new ArrayList<>(KEYS.entrySet())) {
            View v = entry.getKey();
            if ((entry.getValue() == null && v != self) || !v.isShown() || v.getWidth() <= 0) continue;
            v.getLocationOnScreen(p);
            minLeft = Math.min(minLeft, p[0]);
            maxRight = Math.max(maxRight, p[0] + v.getWidth());
            maxBottom = Math.max(maxBottom, p[1] + v.getHeight());
        }
        return new int[] {minLeft, maxRight, maxBottom};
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

    private static float clamp01(float v) {
        return v < 0f ? 0f : v > 1f ? 1f : v;
    }

    private static int mix(int a, int b, float t) {
        t = clamp01(t);
        int ar = a >>> 24, rr = (a >> 16) & 255, gr = (a >> 8) & 255, br = a & 255;
        int ab = b >>> 24, rb = (b >> 16) & 255, gb = (b >> 8) & 255, bb = b & 255;
        return ((int) (ar + (ab - ar) * t) << 24) | ((int) (rr + (rb - rr) * t) << 16)
                | ((int) (gr + (gb - gr) * t) << 8) | (int) (br + (bb - br) * t);
    }

    private static int mixAlpha(int a, int b, float t) {
        return mix(a, b, t);
    }

    private static String describe(View view) {
        StringBuilder out = new StringBuilder();
        if (view.getContentDescription() != null) out.append(view.getContentDescription()).append(' ');
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) out.append(describe(group.getChildAt(i)));
        }
        return out.toString();
    }

    /** Keys close to the pressed one pick up a warm tint, strongest for direct neighbours. */
    private static void glowNeighbours(View pressed) {
        int[] a = new int[2], b = new int[2];
        pressed.getLocationOnScreen(a);
        int reach = unit > 0 ? unit : Math.min(pressed.getWidth(), pressed.getHeight());
        for (Map.Entry<View, Cap> entry : new ArrayList<>(KEYS.entrySet())) {
            View other = entry.getKey();
            Cap cap = entry.getValue();
            if (other == pressed || cap == null || !other.isShown()) continue;
            other.getLocationOnScreen(b);
            double distance = Math.hypot(a[0] + pressed.getWidth() / 2f - b[0] - other.getWidth() / 2f,
                    a[1] + pressed.getHeight() / 2f - b[1] - other.getHeight() / 2f);
            // 1.0 for the key next door, about half on the diagonal, nothing two keys away
            float strength = clamp01((float) ((1.9 * reach - distance) / (0.9 * reach)));
            if (strength > 0f) cap.heat(strength);
        }
    }

    private static void releaseNeighbours() {
        for (Cap cap : new ArrayList<>(KEYS.values())) {
            if (cap != null) cap.cool();
        }
    }

    private static void redrawAll() {
        for (Cap cap : new ArrayList<>(KEYS.values())) {
            if (cap != null) cap.invalidateSelf();
        }
    }

    /** Tag GboardWu gives the logo it adds to the space bar. */
    private static final String SPACEBAR_LOGO_TAG = "gboard-patches:spacebar-logo";
    private static final int TEXT = 0xFFCBCCCF;
    /** Brighter tint of the accent, for icons and labels on dark keys (the red itself is too dim there). */
    private static final int ORANGE = 0xFFFF3D4D;
    /** Maximum height of a keycap, as a multiple of a letter key's width. Taller cells are capped. */
    private static final float MAX_HEIGHT = 1.93f;

    private static final class Cap extends Drawable {
        private final View view;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        String label = "";
        boolean shift, enter, search, delete, emoji, symbols, mode, language;
        private boolean watching, shiftOn, iconHidden;
        private boolean down;
        /** 0 = resting, 1 = fully pressed. Animated, so the key sinks and rises smoothly. */
        private float press;
        private ValueAnimator pressAnim;
        boolean fn;
        private float heat;
        private ValueAnimator fade;

        Cap(View view) {
            this.view = view;
        }

        private float dp() {
            return view.getResources().getDisplayMetrics().density;
        }

        /** Height of the drawn keycap: tall cells (the symbols page) are capped to a regular key's height. */
        float capHeight() {
            float cell = view.getHeight();
            float u = unit > 0 ? unit : Math.min(view.getWidth(), cell);
            return Math.min(cell, MAX_HEIGHT * u);
        }

        /** The keycap body inside the view, with tall cells capped and A/L kept narrow. */
        RectF baseRect(RectF cell) {
            float d = dp();
            RectF base = new RectF(cell);
            if (unit > 0 && base.width() > unit * 1.15f) {
                if (label.equals("a")) base.left = base.right - unit;
                if (label.equals("l")) base.right = base.left + unit;
            }
            float spare = Math.max(0f, (base.height() - capHeight()) / 2f);
            base.inset(1.5f * d, 3f * d + spare);
            return base;
        }

        /** The raised top face inside the body. */
        RectF faceRect(RectF base) {
            float side = 0.085f * (unit > 0 ? Math.min(unit, base.width()) : base.width());
            return new RectF(base.left + side, base.top + base.height() * 0.015f,
                    base.right - side, base.bottom - base.height() * 0.118f);
        }

        boolean accent() {
            return shift || enter || mode;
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

        /** Moves the label onto the top face and hides the small symbol hints. */
        void arrange() {
            Integer icon = null;
            if (accent()) icon = 0xFFFFFFFF;
            else if (delete) icon = 0xFFFFFFFF;
            clean(view, icon);
            // The search key gets a magnifier drawn by the keycap, so Gboard's own icon is hidden
            if (search != iconHidden) {
                iconAlpha(view, search ? 0f : 1f);
                iconHidden = search;
            }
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

        private void iconAlpha(View v, float alpha) {
            if (v instanceof ImageView) v.setAlpha(alpha);
            if (v instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) v;
                for (int i = 0; i < group.getChildCount(); i++) iconAlpha(group.getChildAt(i), alpha);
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

        /** The main letter or icon sits in the middle of the top face; symbol hints stay in the corner. */
        private void place(ViewGroup group, float main) {
            boolean space = view.getWidth() > unit * 2.5f && unit > 0;
            float d = dp();
            float sink = SINK_DP * d * press;
            float cap = capHeight();
            float lift = -cap * 0.055f;
            float spare = (view.getHeight() - cap) / 2f;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof ViewGroup) {
                    place((ViewGroup) child, main);
                    continue;
                }
                boolean hint = child instanceof TextView && ((TextView) child).getTextSize() < main * 0.8f;
                if (hint) {
                    // Small symbol in the top right corner of the face
                    child.setAlpha(1f);
                    child.setScaleX(1f);
                    child.setScaleY(1f);
                    child.setTranslationX(-2.5f * d);
                    child.setTranslationY(2f * d + sink + spare);
                    ((TextView) child).setTextColor(mix(0x70FFFFFF, 0xB0FFFFFF, press));
                    continue;
                }
                if (child instanceof ImageView && SPACEBAR_LOGO_TAG.equals(child.getTag())) {
                    centreOnFace((ImageView) child, sink);
                    continue;
                }
                if (child instanceof ImageView && main > 0f && !space) {
                    // A small icon sharing the key with a character (the emoji above the comma):
                    // centre it near the top of the face instead of wherever Gboard left it.
                    hintIcon(child, sink);
                    continue;
                }
                child.setTranslationX(0);
                child.setTranslationY(lift + sink);
                if (child instanceof TextView) {
                    TextView text = (TextView) child;
                    child.setAlpha(1f);
                    if (!space) {
                        float scale = text.getText().length() > 1 ? 0.78f : 0.88f;
                        child.setScaleX(scale);
                        child.setScaleY(scale);
                    }
                    int color = TEXT;
                    if (accent()) color = 0xFFFFFFFF;
                    else if (symbols) color = ORANGE;
                    else if (space) color = 0xFF76767B;
                    // Letters turn white as the key goes down
                    text.setTextColor(mix(color, 0xFFFFFFFF, press));
                    if (ClickPanel.typeface == null && text.getTypeface() != null) {
                        ClickPanel.typeface = text.getTypeface();
                    }
                }
            }
        }

        private void hintIcon(View icon, float sink) {
            if (icon.getWidth() <= 0) return;
            RectF face = faceRect(baseRect(new RectF(0, 0, view.getWidth(), view.getHeight())));
            float cx = (icon.getLeft() + icon.getRight()) / 2f;
            float cy = (icon.getTop() + icon.getBottom()) / 2f;
            icon.setTranslationX(face.centerX() - cx);
            icon.setTranslationY(face.top + 0.24f * face.height() - cy + sink);
        }

        private final java.util.Set<View> watched = java.util.Collections.newSetFromMap(new WeakHashMap<>());
        private Bitmap probe;

        /**
         * GboardWu's space bar logo is an extra ImageView. Where Gboard puts it, and any empty
         * margin inside the image, is not under our control, so measure where the visible
         * pixels really are and move them to the middle of the top face.
         */
        private void centreOnFace(ImageView logo, float sink) {
            if (watched.add(logo)) {
                logo.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                    if (r - l != or - ol || b - t != ob - ot) arrange();
                });
            }
            int w = logo.getWidth(), h = logo.getHeight();
            if (w <= 1 || h <= 1 || logo.getDrawable() == null) return;
            RectF face = faceRect(baseRect(new RectF(0, 0, view.getWidth(), view.getHeight())));
            float offX = 0f, offY = 0f;
            try {
                // Render the logo as shown, small, and find the box around its visible pixels
                float scale = Math.min(1f, 96f / Math.max(w, h));
                int pw = Math.max(1, Math.round(w * scale)), ph = Math.max(1, Math.round(h * scale));
                if (probe == null || probe.getWidth() != pw || probe.getHeight() != ph) {
                    probe = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
                }
                probe.eraseColor(0);
                Canvas c = new Canvas(probe);
                c.scale(scale, scale);
                float alpha = logo.getAlpha();
                logo.setAlpha(1f);
                logo.draw(c);
                logo.setAlpha(alpha);
                int minX = pw, maxX = -1, minY = ph, maxY = -1;
                for (int y = 0; y < ph; y++) {
                    for (int x = 0; x < pw; x++) {
                        if ((probe.getPixel(x, y) >>> 24) > 24) {
                            if (x < minX) minX = x;
                            if (x > maxX) maxX = x;
                            if (y < minY) minY = y;
                            if (y > maxY) maxY = y;
                        }
                    }
                }
                if (maxX >= minX) {
                    offX = ((minX + maxX + 1) / 2f) / scale - w / 2f;
                    offY = ((minY + maxY + 1) / 2f) / scale - h / 2f;
                }
            } catch (Throwable ignored) {
            }
            float cx = (logo.getLeft() + logo.getRight()) / 2f + offX;
            float cy = (logo.getTop() + logo.getBottom()) / 2f + offY;
            logo.setTranslationX(face.centerX() - cx);
            logo.setTranslationY(face.centerY() - cy + sink);
        }

        private static final float SINK_DP = 6.5f;   // how far the keycap face drops
        private static final float DROP_DP = 6.5f;   // how far the top of the body drops
        private static final long MIN_HOLD_MS = 95;  // a quick tap still bottoms out and shows
        private long pressedAt;
        private Runnable pendingRelease;

        private void animatePress(boolean toDown) {
            if (pendingRelease != null) {
                view.removeCallbacks(pendingRelease);
                pendingRelease = null;
            }
            if (toDown) {
                pressedAt = SystemClock.uptimeMillis();
                runPress(1f, 38, new DecelerateInterpolator(1.8f));
                return;
            }
            // Let the key bottom out first, so even a fast tap shows the whole movement,
            // then let it spring back up with a small bounce
            long wait = MIN_HOLD_MS - (SystemClock.uptimeMillis() - pressedAt);
            pendingRelease = () -> {
                pendingRelease = null;
                runPress(0f, 190, new OvershootInterpolator(1.9f));
            };
            if (wait > 0) view.postDelayed(pendingRelease, wait);
            else pendingRelease.run();
        }

        private void runPress(float to, long duration, android.animation.TimeInterpolator interpolator) {
            if (pressAnim != null) pressAnim.cancel();
            pressAnim = ValueAnimator.ofFloat(press, to);
            pressAnim.setDuration(duration);
            pressAnim.setInterpolator(interpolator);
            pressAnim.addUpdateListener(a -> {
                press = (float) a.getAnimatedValue();
                if (view instanceof ViewGroup) place((ViewGroup) view, largestText(view));
                invalidateSelf();
            });
            pressAnim.start();
        }

        void heat(float strength) {
            if (accent() || down) return;
            if (fade != null) fade.cancel();
            heat = Math.max(heat, strength);
            invalidateSelf();
        }

        void cool() {
            if (heat <= 0f) return;
            if (fade != null) fade.cancel();
            final float from = heat;
            fade = ValueAnimator.ofFloat(from, 0f).setDuration(520);
            fade.addUpdateListener(a -> {
                heat = (float) a.getAnimatedValue();
                invalidateSelf();
            });
            fade.start();
        }

        /** Warmth from the accent keys (shift, enter, ?123), falling off smoothly with distance. */
        private float ambient(RectF base) {
            if (accent() || unit <= 0) return 0f;
            int[] a = new int[2], b = new int[2];
            view.getLocationOnScreen(a);
            // Centre of the drawn keycap (A and L are drawn narrower than their view)
            float cx = a[0] + base.centerX(), cy = a[1] + base.centerY();
            float best = 0f;
            for (Cap other : new ArrayList<>(KEYS.values())) {
                if (other == null || !other.accent() || !other.view.isShown()) continue;
                other.view.getLocationOnScreen(b);
                double dx = cx - b[0] - other.view.getWidth() / 2f;
                double dy = cy - b[1] - other.view.getHeight() / 2f;
                double r = Math.hypot(dx, dy) / (1.6 * unit);
                best = Math.max(best, (float) Math.exp(-r * r));
            }
            return best;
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
            animatePress(pressed);
            if (down) {
                if (fade != null) fade.cancel();
                heat = 0f;
                glowNeighbours(view);
            } else {
                releaseNeighbours();
            }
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

        private void stroke(Canvas canvas, RectF rect, float radius, float width, int from, int to) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(width);
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(0, rect.top, 0, rect.bottom, from, to, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);
            paint.setStyle(Paint.Style.FILL);
        }

        @Override
        public void draw(Canvas canvas) {
            float d = dp();
            float p = clamp01(press);
            float travel = press;              // can dip below 0 for the little bounce on release
            float rest = 1f - p;
            RectF base = baseRect(new RectF(getBounds()));
            boolean accent = accent();
            boolean wide = unit > 0 && base.width() > unit * 1.3f;
            float warm = accent ? 0f : Math.max(Math.min(1f, heat * 1.35f), ambient(base)) * rest;

            // Resting palette. Normal keys are near black, the language, emoji and backspace keys are
            // a touch lighter and cooler, shift, enter and ?123 are the red accent (#BD000F).
            int bodyTop, bodyBottom, faceTop, faceBottom, rimTop, rimBottom;
            if (accent) {
                bodyTop = 0xFF8E000C; bodyBottom = 0xFFA9000F;
                faceTop = 0xFFCA0714; faceBottom = 0xFFB0000D;
                rimTop = 0x90FF5A6A; rimBottom = 0xB0FF7280;
            } else {
                int bt = 0xFF151619, bb = 0xFF101112, ft = 0xFF26272B, fb = 0xFF1F2024;
                int rt = 0xFF454649, rb = 0xFF404144;
                if (fn) {
                    bt = 0xFF1C1D20; bb = 0xFF151719; ft = 0xFF34363A; fb = 0xFF282A2E;
                    rt = 0xFF4E5054; rb = 0xFF45474B;
                }
                bodyTop = mix(bt, 0xFF2C1014, warm); bodyBottom = mix(bb, 0xFF38100F, warm);
                faceTop = mix(ft, 0xFF3A191E, warm); faceBottom = mix(fb, 0xFF31151A, warm);
                rimTop = mix(rt, 0xFF73363E, warm); rimBottom = mix(rb, 0xFF5F2E36, warm);
            }
            // Pressed palette: the whole key lights up red
            if (p > 0f) {
                int pbt = 0xFF8E0A12, pbb = 0xFF76060C, pft = 0xFFDC1B28, pfb = 0xFFAE000F;
                int prt = 0xB0FF8A94, prb = 0x80FF6A76;
                if (accent) {
                    // The accent keys go deeper instead of brighter when pressed
                    pbt = 0xFF62060C; pbb = 0xFF4C0409; pft = 0xFFA60A16; pfb = 0xFF86000C;
                    prt = 0x80FF7A86; prb = 0x60FF5A66;
                }
                bodyTop = mix(bodyTop, pbt, p); bodyBottom = mix(bodyBottom, pbb, p);
                faceTop = mix(faceTop, pft, p); faceBottom = mix(faceBottom, pfb, p);
                rimTop = mix(rimTop, prt, p); rimBottom = mix(rimBottom, prb, p);
            }

            // Press: the face drops and the top of the body comes down with it, so the key gets shorter
            RectF restBase = new RectF(base);
            base.top += DROP_DP * d * travel;
            RectF top = faceRect(restBase);
            top.offset(0f, SINK_DP * d * travel);

            float bodyRadius = 8f * d;
            if (accent && rest > 0f) {
                // Soft red light spilling into the gap around the key, fading with distance
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.1f * d);
                for (int k = 6; k >= 1; k--) {
                    float f = 1f - k / 7f;
                    RectF halo = new RectF(base);
                    halo.inset(-k * 0.9f * d, -k * 0.9f * d);
                    paint.setColor(((int) (0x2A * f * f * rest) << 24) | 0xFF2A3A);
                    canvas.drawRoundRect(halo, bodyRadius + k * 0.9f * d, bodyRadius + k * 0.9f * d, paint);
                }
                paint.setStyle(Paint.Style.FILL);
            }
            // Keycap body: the low wall around the top face
            fill(canvas, base, bodyRadius, bodyTop, bodyBottom);
            if (accent && rest > 0f) {
                // Wall lit from the face: brighter towards the bottom and in the middle,
                // darker at the left and right edges
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(0, base.top, 0, base.bottom,
                        new int[] {0x00FF3040, 0x00FF3040, ((int) (0x50 * rest) << 24) | 0xFF3040},
                        new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(base, bodyRadius, bodyRadius, paint);
                paint.setShader(new LinearGradient(base.left, 0, base.right, 0,
                        new int[] {0x50000000, 0x00000000, 0x00000000, 0x50000000},
                        new float[] {0f, 0.12f, 0.88f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(base, bodyRadius, bodyRadius, paint);
                paint.setShader(null);
            }
            if (!accent && rest > 0f) {
                // Walls fall into shadow towards the outer edges
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(base.left, 0, base.right, 0,
                        new int[] {((int) (0x40 * rest) << 24), 0x00000000, 0x00000000, ((int) (0x40 * rest) << 24)},
                        new float[] {0f, 0.14f, 0.86f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(base, bodyRadius, bodyRadius, paint);
                paint.setShader(null);
            }
            if (warm > 0f) {
                // Red light leaking from under the key, only along the bottom edge
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(0, base.top, 0, base.bottom,
                        new int[] {0x00FF2A3A, 0x00FF2A3A, ((int) (0x48 * warm) << 24) | 0xFF2A3A},
                        new float[] {0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(base, bodyRadius, bodyRadius, paint);
                paint.setShader(null);
            }
            // Hairline edge of the body
            int edge = accent ? mixAlpha(0x30FF9AA4, 0x30FF9AA4, p)
                    : mix(((int) (0x14 + 0x44 * warm) << 24) | (mix(0xFFFFFFFF, 0xFFE02A3A, warm * 1.5f) & 0xFFFFFF),
                            0x30FF9AA4, p);
            stroke(canvas, base, bodyRadius, 0.8f * d, edge, edge);

            // Top face: nearly as tall as the body, with a thin wall left at the bottom
            float round = wide ? Math.min(top.width() * 0.17f, 9f * d) : top.width() * 0.32f;
            fill(canvas, top, round, faceTop, faceBottom);
            // Soft dark spot in the middle of the face (stronger on the lit keys)
            paint.setColor(0xFF000000);
            paint.setShader(new RadialGradient(top.centerX(), top.centerY(),
                    Math.max(top.width(), top.height()) * 0.55f,
                    mix(accent ? 0x30500008 : 0x14000000, 0x30500008, p), 0x00000000, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(top, round, round, paint);
            paint.setShader(null);
            if (p > 0f) {
                // Pressed: edges fall into shadow and a soft sheen catches the top left, like a lit keycap
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(top.left, 0, top.right, 0,
                        new int[] {((int) (0x48 * p) << 24), 0x00000000, 0x00000000, ((int) (0x48 * p) << 24)},
                        new float[] {0f, 0.2f, 0.8f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(top, round, round, paint);
                paint.setShader(new LinearGradient(0, top.top, 0, top.bottom,
                        new int[] {((int) (0x30 * p) << 24), 0x00000000, ((int) (0x2A * p) << 24)},
                        new float[] {0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(top, round, round, paint);
                paint.setShader(new RadialGradient(top.left + top.width() * 0.3f, top.top + top.height() * 0.14f,
                        top.width() * 0.75f, ((int) (0x40 * p) << 24) | 0xFFD0D4, 0x00FFD0D4, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(top, round, round, paint);
                paint.setShader(null);
            }
            // Outline of the face
            stroke(canvas, top, round, 0.8f * d, rimTop, rimBottom);

            if (shift) drawLed(canvas, top.right - 9.5f * d, top.top + 9.5f * d, p > 0.5f || shiftOn);
            if (search) drawMagnifier(canvas, top);
        }

        /** White ring with a handle, centred on the top face. */
        private void drawMagnifier(Canvas canvas, RectF top) {
            float h = top.height();
            float stroke = Math.max(1.6f * dp(), 0.03f * h);
            float r = 0.16f * h - stroke / 2f;
            float cx = top.centerX() - 0.025f * h, cy = top.centerY() - 0.025f * h;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(stroke);
            paint.setColor(0xFFFFFFFF);
            canvas.drawCircle(cx, cy, r, paint);
            float k = 0.7071f;
            canvas.drawLine(cx + r * k, cy + r * k,
                    top.centerX() + 0.185f * h - stroke / 2f, top.centerY() + 0.185f * h - stroke / 2f, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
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
