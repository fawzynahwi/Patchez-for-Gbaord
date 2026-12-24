
package app.template.extension;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.ContextWrapper;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.CornerPathEffect;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Path;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

@SuppressWarnings("unused")
public final class MechanicalKeys {
    // ---------- glow controls: change these numbers, then rebuild ----------
    /** Red tint on the keys next to red keys. 0 = none, 1 = full. */
    private static final float NEIGHBOUR_TINT = 0.5f;
    /** Brightness of the soft light around red keys. 0 = none, 1 = maximum. */
    private static final float GLOW_STRENGTH = 0.32f;
    /** A key held this long is treated as a long press. */
    private static final int HOLD_MS = 200;
    /** How far that light spreads, in dp. */
    private static final float GLOW_REACH_DP = 10f;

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

    /**
     * The bottom bar holds only two keys (ABC and backspace), far apart from each other. Look at
     * the closest container that has at least two keys. On the symbols page "1234" and the space
     * bar share a container too, but those two sit side by side.
     */
    private static boolean inBottomBar(View view) {
        for (Object p = view.getParent(); p instanceof ViewGroup; p = ((View) p).getParent()) {
            List<View> keys = new ArrayList<>();
            collectKeys((ViewGroup) p, keys);
            if (keys.size() < 2) continue;
            if (keys.size() > 2) return false;
            View one = keys.get(0), two = keys.get(1);
            int[] a = new int[2], b = new int[2];
            one.getLocationOnScreen(a);
            two.getLocationOnScreen(b);
            int gap = a[0] < b[0] ? b[0] - a[0] - one.getWidth() : a[0] - b[0] - two.getWidth();
            return gap > 2 * Math.max(one.getWidth(), two.getWidth());
        }
        return true;
    }

    private static void collectKeys(View v, List<View> keys) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (KEYS.containsKey(v)) {
            keys.add(v);
        } else if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) collectKeys(group.getChildAt(i), keys);
        }
    }

    private static boolean popupsDisabled;

    /**
     * Turns Gboard's own "popup on keypress" option off. Long-press menus are a separate thing
     * and keep working.
     */
    private static void disableKeyPopups(Context context) {
        if (popupsDisabled) return;
        popupsDisabled = true;
        String file = context.getPackageName() + "_preferences";
        // Gboard may keep its settings in either storage area, so set both
        for (int area = 0; area < 2; area++) {
            try {
                Context storage = area == 0 ? context : context.createDeviceProtectedStorageContext();
                storage.getSharedPreferences(file, Context.MODE_PRIVATE)
                        .edit().putBoolean("enable_popup_on_keypress", false).apply();
            } catch (Exception ignored) {
            }
        }
    }

    /** Recolours Gboard's own panels to pure black, keeping their shape. */
    private static void blacken(View key) {
        Object parent = key.getParent();
        while (parent instanceof View) {
            View v = (View) parent;
            if (v.getBackground() != null) {
                v.getBackground().mutate().setColorFilter(surface(), PorterDuff.Mode.SRC_IN);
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
                if (window.getNavigationBarColor() != surface()) window.setNavigationBarColor(surface());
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
            v.getBackground().mutate().setColorFilter(surface(), PorterDuff.Mode.SRC_IN);
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) blackenBars(group.getChildAt(i), width);
        }
    }

    // ---------- light and dark ----------

    private static boolean light;

    /** True while the device (not Gboard's theme) is in light mode. */
    static boolean isLight() {
        int night = android.content.res.Resources.getSystem().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return night == android.content.res.Configuration.UI_MODE_NIGHT_NO;
    }

    /** Colour behind the keys. */
    static int surface() {
        return isLight() ? 0xFFF8E6E3 : 0xFF000000;
    }

    /** Recolours everything already on screen when the device changes mode. */
    private static void followTheme(View root) {
        if (light == isLight()) return;
        light = isLight();
        for (View key : new ArrayList<>(KEYS.keySet())) {
            Cap cap = KEYS.get(key);
            if (cap != null) { // keys without a keycap, such as the emoji bar's, stay stock
                blacken(key);
                clearIconColors(key);
                cap.arrange();
                if (cap.language) clean(key, light ? DARK : GLOBE);
                cap.invalidateSelf();
            }
        }
        blackenBars(root, root.getWidth());
    }

    private static void clearIconColors(View v) {
        if (v instanceof ImageView && !SPACEBAR_LOGO_TAG.equals(v.getTag())) ((ImageView) v).clearColorFilter();
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) clearIconColors(group.getChildAt(i));
        }
    }

    // Width of an ordinary letter key, used to keep wider touch areas (A, L) the same size
    private static int unit;

    private static void style(View view) {
        // The bar under the emoji, GIF and sticker pages keeps Gboard's own look
        if (inBottomBar(view)) {
            bottomKey = new java.lang.ref.WeakReference<>(view);
            ensureGlow(view);
            return;
        }
        disableKeyPopups(view.getContext());
        followTheme(view.getRootView());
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
        boolean wasAccent = cap.accent();
        cap.label = label(view).toLowerCase(Locale.ROOT);
        String text = (describe(view) + " " + cap.label).toLowerCase(Locale.ROOT);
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
        cap.language = text.contains("language") || text.contains("keyboard");
        // Other languages word the description differently: the globe is also the plain icon key
        // in the middle of the bottom row
        if (!cap.language && bottomRow && !atLeft && !atRight && all.isEmpty() && unit > 0
                && kw < unit * 2f && !cap.shift && !cap.enter && !cap.search && !cap.delete
                && !cap.mode && !cap.emoji && hasHintIcon(view, true)) {
            cap.language = true;
        }
        // "Next language" must not count as the action key, or search fields give it the magnifier
        if (cap.language) cap.enter = cap.search = false;
        if (cap.enter && imeAction(view.getContext()) == EditorInfo.IME_ACTION_SEARCH) cap.search = true;
        if (cap.search) cap.enter = true; // the search key takes the accent of the enter key
        cap.symbols = cap.label.matches("\\?\\d.*|abc|=\\\\<|\\d/\\d");
        if (cap.language) clean(view, isLight() ? DARK : GLOBE);
        boolean hintIcon = !spaceBar && !all.isEmpty() && hasHintIcon(view, true);
        ensureGlow(view);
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
        if (view instanceof ImageView && iconColor != null && !SPACEBAR_LOGO_TAG.equals(view.getTag())) {
            ((ImageView) view).setColorFilter(iconColor);
        }
        if (!(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getBackground() != null) child.setBackground(null);
            clean(child, iconColor);
        }
    }

    // ---------- soft light around the accent keys ----------

    private static final Map<View, Glow> GLOWS = new WeakHashMap<>();
    private static Bitmap noise;

    /** Fine grain for the keycap faces: faint light and dark speckles that average out to nothing. */
    private static BitmapShader grain() {
        if (noise == null) {
            int size = 96;
            noise = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            java.util.Random random = new java.util.Random(7);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int a = random.nextInt(26);
                    noise.setPixel(x, y, random.nextBoolean() ? (a << 24) | 0xFFFFFF : a << 24);
                }
            }
        }
        return new BitmapShader(noise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
    }

    /** Puts the light layer on top of the whole keyboard, so it also falls on the neighbouring keys. */
    private static void ensureGlow(View view) {
        View root = view.getRootView();
        if (!(root instanceof ViewGroup) || GLOWS.containsKey(root)) return;
        Glow glow = new Glow(root);
        GLOWS.put(root, glow);
        glow.setBounds(0, 0, root.getWidth(), root.getHeight());
        ((ViewGroup) root).getOverlay().add(glow);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> glow.setBounds(0, 0, r - l, b - t));
        // The emoji and other pages add their bottom bars later, often without any key being
        // restyled, so blacken again whenever the layout changes
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> blackenBars(root, root.getWidth()));
        Context context = view.getContext();
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            followTheme(root);
            blackenNavigationBar(context); // Gboard recolours it when the page changes
            glow.findGap();
            return true;
        });
    }

    /** A key of the emoji page's bottom bar, to find where that bar is. */
    private static java.lang.ref.WeakReference<View> bottomKey;

    private static final class Glow extends Drawable {
        // The empty strip between the emoji bar and the area under it is closed up, so the two
        // red parts meet. These put the layout back when the bar goes away.
        private final List<Runnable> undo = new ArrayList<>();
        private int gapKeyY = -1, gapHeight;
        private boolean sampling;

        void findGap() {
            View key = bottomKey == null ? null : bottomKey.get();
            int height = root.getHeight();
            boolean keyboardShowing = false;
            for (Cap cap : KEYS.values()) keyboardShowing |= cap != null && cap.view.isShown();
            if (keyboardShowing || key == null || !key.isShown() || key.getHeight() == 0 || height <= 0) {
                for (Runnable restore : undo) restore.run();
                undo.clear();
                gapKeyY = -1;
                return;
            }
            if (!undo.isEmpty()) return; // already closed
            int[] at = new int[2], rootAt = new int[2];
            key.getLocationOnScreen(at);
            root.getLocationOnScreen(rootAt);
            int y = at[1] - rootAt[1] + key.getHeight() / 2;
            if (y == gapKeyY && height == gapHeight) return;
            if (y < 0 || y >= height) return;
            gapKeyY = y;
            gapHeight = height;
            // Look at one column of pixels near the left edge: bar colour, something else, then
            // (usually) the bar colour again under the gesture handle
            sampling = true;
            try {
                android.graphics.Bitmap column = android.graphics.Bitmap.createBitmap(
                        1, height, android.graphics.Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(column);
                canvas.translate(-2, 0);
                root.draw(canvas);
                int bar = column.getPixel(0, y);
                if ((bar >>> 24) == 255) {
                    int top = y;
                    while (top < height && same(column.getPixel(0, top), bar)) top++;
                    int bottom = top;
                    while (bottom < height && !same(column.getPixel(0, bottom), bar)) bottom++;
                    float d = root.getResources().getDisplayMetrics().density;
                    if (bottom - top > 0 && bottom - top < 80 * d) {
                        closeGap(key, bottom - top);
                    }
                }
                column.recycle();
            } catch (Exception ignored) {
            } finally {
                sampling = false;
            }
        }

        /**
         * The strip is room that something around the bar reserves below it: bottom padding, a
         * bottom margin or an empty view. Take away the first one found, from the bar outwards.
         */
        private void closeGap(View key, int gap) {
            int slack = 3;
            View child = key;
            while (child != root && child.getParent() instanceof ViewGroup) {
                ViewGroup parent = (ViewGroup) child.getParent();
                int padding = parent.getPaddingBottom();
                if (padding >= gap - slack) {
                    int l = parent.getPaddingLeft(), t = parent.getPaddingTop(), r = parent.getPaddingRight();
                    parent.setPadding(l, t, r, Math.max(0, padding - gap));
                    undo.add(() -> parent.setPadding(l, t, r, padding));
                    return;
                }
                if (child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    View owner = child;
                    ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                    int margin = params.bottomMargin;
                    if (margin >= gap - slack) {
                        params.bottomMargin = Math.max(0, margin - gap);
                        owner.setLayoutParams(params);
                        undo.add(() -> {
                            params.bottomMargin = margin;
                            owner.setLayoutParams(params);
                        });
                        return;
                    }
                }
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View spacer = parent.getChildAt(i);
                    boolean empty = !(spacer instanceof ViewGroup) || ((ViewGroup) spacer).getChildCount() == 0;
                    if (spacer != child && spacer.getVisibility() == View.VISIBLE && empty
                            && Math.abs(spacer.getTop() - child.getBottom()) <= slack
                            && Math.abs(spacer.getHeight() - gap) <= slack) {
                        spacer.setVisibility(View.GONE);
                        undo.add(() -> spacer.setVisibility(View.VISIBLE));
                        return;
                    }
                }
                child = parent;
            }
        }

        private static boolean same(int a, int b) {
            return Math.abs((a >> 16 & 255) - (b >> 16 & 255)) + Math.abs((a >> 8 & 255) - (b >> 8 & 255))
                    + Math.abs((a & 255) - (b & 255)) < 16 && (a >>> 24) == 255;
        }

        private final View root;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Glow(View root) {
            this.root = root;
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SCREEN));
        }

        @Override
        public void draw(Canvas canvas) {
            if (sampling) return;
            float d = root.getResources().getDisplayMetrics().density;
            int[] rootAt = new int[2], at = new int[2];
            root.getLocationOnScreen(rootAt);
            // This layer is drawn over everything, including the long-press menu, so while
            // a key is held the light is switched off to keep it from showing through
            long now = android.os.SystemClock.uptimeMillis();
            for (Cap cap : new ArrayList<>(KEYS.values())) {
                if (cap != null && cap.down && cap.view.isShown() && now - cap.downAt >= HOLD_MS) return;
            }
            for (Cap cap : new ArrayList<>(KEYS.values())) {
                if (cap == null || cap.glow <= 0.01f || !cap.view.isShown()) continue;
                cap.view.getLocationOnScreen(at);
                RectF r = new RectF(cap.lastBase);
                r.offset(at[0] - rootAt[0], at[1] - rootAt[1]);
                // Only outside the key itself, so the light never washes over the keycap
                Path body = new Path();
                body.addRoundRect(r, cap.lastRadius, cap.lastRadius, Path.Direction.CW);
                canvas.save();
                canvas.clipOutPath(body);
                light(canvas, r, cap.lastRadius, 0xFF2A3A, cap.glow, GLOW_REACH_DP * d);
                canvas.restore();
            }
        }

        /** A soft falloff of light outside a rounded rectangle: gradients along the edges and round corners. */
        private void light(Canvas canvas, RectF r, float radius, int rgb, float strength, float reach) {
            int a = (int) (255 * strength);
            int[] colors = {(a << 24) | rgb, ((int) (a * 0.38f) << 24) | rgb, rgb};
            float[] stops = {0f, 0.38f, 1f};
            // Edges, fading away from the key
            vertical(canvas, new RectF(r.left + radius, r.top - reach, r.right - radius, r.top), r.top, colors, stops);
            vertical(canvas, new RectF(r.left + radius, r.bottom, r.right - radius, r.bottom + reach), r.bottom, colors, stops);
            horizontal(canvas, new RectF(r.left - reach, r.top + radius, r.left, r.bottom - radius), r.left, colors, stops);
            horizontal(canvas, new RectF(r.right, r.top + radius, r.right + reach, r.bottom - radius), r.right, colors, stops);
            // Corners
            corner(canvas, r.left + radius, r.top + radius, radius, reach, colors, -1, -1);
            corner(canvas, r.right - radius, r.top + radius, radius, reach, colors, 1, -1);
            corner(canvas, r.left + radius, r.bottom - radius, radius, reach, colors, -1, 1);
            corner(canvas, r.right - radius, r.bottom - radius, radius, reach, colors, 1, 1);
        }

        private void vertical(Canvas c, RectF area, float from, int[] colors, float[] stops) {
            float to = area.top < from ? area.top : area.bottom;
            paint.setShader(new LinearGradient(0, from, 0, to, colors, stops, Shader.TileMode.CLAMP));
            c.drawRect(area, paint);
        }

        private void horizontal(Canvas c, RectF area, float from, int[] colors, float[] stops) {
            float to = area.left < from ? area.left : area.right;
            paint.setShader(new LinearGradient(from, 0, to, 0, colors, stops, Shader.TileMode.CLAMP));
            c.drawRect(area, paint);
        }

        private void corner(Canvas c, float cx, float cy, float radius, float reach, int[] colors, int sx, int sy) {
            float outer = radius + reach;
            float inner = radius / outer;
            // The falloff starts at the key's own corner, not at the arc centre
            float[] stops = {inner, inner + (1f - inner) * 0.38f, 1f};
            paint.setShader(new RadialGradient(cx, cy, outer, colors, stops, Shader.TileMode.CLAMP));
            c.save();
            c.clipRect(sx < 0 ? cx - outer : cx, sy < 0 ? cy - outer : cy,
                    sx < 0 ? cx : cx + outer, sy < 0 ? cy : cy + outer);
            c.drawRect(cx - outer, cy - outer, cx + outer, cy + outer, paint);
            c.restore();
        }

        @Override public void setAlpha(int alpha) {}
        @Override public void setColorFilter(ColorFilter filter) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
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

    private static int scaleAlpha(int color, float factor) {
        return ((int) ((color >>> 24) * factor) << 24) | (color & 0xFFFFFF);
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
    private static final int TEXT = 0xFFFFFFFF;
    private static final int GLOBE = 0xFF8D8A87;
    /** Letters and icons on the light keys. */
    private static final int DARK = 0xFF6A2E3A;
    /** The enter arrow is nearly black. */
    private static final int ON_RED = 0xFF1C0504;
    private static final int BRIGHT = 0xFFFFFFFF;
    /** Maximum height of a keycap, as a multiple of a letter key's width. Taller cells are capped. */
    private static final float MAX_HEIGHT = 1.93f;

    private static final class Cap extends Drawable {
        private final View view;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        String label = "";
        boolean shift, enter, search, delete, emoji, symbols, mode, language;
        private boolean watching, shiftOn, iconHidden;
        private boolean down;
        private long downAt;
        /** 0 = resting, 1 = fully pressed. Animated, so the key sinks and rises smoothly. */
        private float press;
        private ValueAnimator pressAnim;
        boolean fn;
        /** Where the keycap body was last drawn and how strongly it lights its surroundings. */
        final RectF lastBase = new RectF();
        float lastRadius;
        float glow;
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
                    base.right - side, base.bottom - base.height() * 0.13f);
        }

        boolean accent() {
            return shift || enter;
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
            if (isLight()) icon = shift || enter ? 0xFFFFFFFF : DARK;
            else if (enter) icon = ON_RED;
            else if (shift || delete) icon = 0xFFFFFFFF;
            clean(view, icon);
            // The search key gets a magnifier drawn by the keycap, so Gboard's own icon is hidden
            boolean ownIcon = search || shift || plainEnter();
            if (ownIcon || iconHidden) {
                iconAlpha(view, ownIcon ? 0f : 1f);
                iconHidden = ownIcon;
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
                    ((TextView) child).setTextColor(isLight() ? mix(0x996A2E3A, 0xFFFFFFFF, press) : 0xFFFFFFFF);
                    continue;
                }
                if (child instanceof ImageView && SPACEBAR_LOGO_TAG.equals(child.getTag())) {
                    if (isLight()) ((ImageView) child).setColorFilter(0xFF7E3B48);
                    else ((ImageView) child).clearColorFilter();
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
                    if (isLight()) color = shift || enter ? 0xFFFFFFFF : space ? 0xFF9A7478 : DARK;
                    else if (enter) color = ON_RED;
                    else if (shift || mode || symbols) color = BRIGHT;
                    else if (space) color = 0xFF6E6E6C;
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
                double r = Math.hypot(dx, dy / 1.5) / (1.25 * unit); // keys are taller than wide
                best = Math.max(best, Math.min(1f, 1.9f * (float) Math.exp(-r * r)));
            }
            return best * NEIGHBOUR_TINT;
        }

        @Override
        public void invalidateSelf() {
            super.invalidateSelf();
            Glow g = GLOWS.get(view.getRootView());
            if (g != null) g.invalidateSelf();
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
                downAt = android.os.SystemClock.uptimeMillis();
                view.postDelayed(this::invalidateSelf, HOLD_MS + 10); // redraw once it counts as held
                if (fade != null) fade.cancel();
                heat = 0f;
                glowNeighbours(view);
            } else {
                releaseNeighbours();
                KeySounds.release();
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

            // Colours sampled from the reference recording: warm near-black keys, red accent keys.
            // Face gradients run from the top edge (first) to the bottom edge (last).
            float[] stops = {0f, 0.14f, 0.32f, 0.55f, 0.78f, 1f};
            int[] face;
            int bodyTop, bodyBottom, rimTop, rimBottom;
            boolean day = isLight();
            if (day && accent) {
                bodyTop = 0xFF642D37; bodyBottom = 0xFF662F39;
                face = new int[] {0xFF9B4F5F, 0xFF934857, 0xFF874150, 0xFF7E3B48, 0xFF82404D, 0xFF8C4653};
                rimTop = 0xC0BF808D; rimBottom = 0xE0B47280;
            } else if (day) {
                bodyTop = mix(0xFFB6A9A7, 0xFFAE9A98, warm); bodyBottom = mix(0xFFAFA29E, 0xFFA69590, warm);
                face = new int[] {0xFFF4E6E4, 0xFFE8D9D8, 0xFFDCCBCA, 0xFFD5C5C4, 0xFFDBCBCA, 0xFFE6D7D6};
                int[] tinted = {0xFFF2DEDD, 0xFFE4CACA, 0xFFDCBBBC, 0xFFD6B8B8, 0xFFD6BAB8, 0xFFDCC1C0};
                for (int i = 0; i < face.length; i++) face[i] = mix(face[i], tinted[i], warm);
                rimTop = 0xFFF9EFED; rimBottom = 0xFFEDE0DE;
            } else if (accent) {
                bodyTop = 0xFF941D21; bodyBottom = 0xFF921C20;
                face = new int[] {0xFFE0393F, 0xFFD72D32, 0xFFBE272D, 0xFFA92327, 0xFFAE2429, 0xFFC0292F};
                rimTop = 0xC0E5484E; rimBottom = 0xE0C83F46;
            } else {
                bodyTop = mix(0xFF131212, 0xFF2C1514, warm); bodyBottom = mix(0xFF101010, 0xFF2B1212, warm);
                face = new int[] {0xFF2C2A28, 0xFF262423, 0xFF211F1E, 0xFF1E1D1C, 0xFF1F1E1C, 0xFF22211F};
                int[] tinted = {0xFF4A2D2D, 0xFF422627, 0xFF3D2222, 0xFF3C1F1E, 0xFF3F1F20, 0xFF422324};
                for (int i = 0; i < face.length; i++) face[i] = mix(face[i], tinted[i], warm);
                rimTop = mix(0xFF3B3937, 0xFF5A393A, warm); rimBottom = mix(0xFF3A3938, 0xFF553738, warm);
            }
            // Pressed: a letter key turns red like the accent keys
            if (p > 0f) {
                int pbt = 0xFF941D21, pbb = 0xFF871A1E, pft = 0xFFD0333A, pfb = 0xFFB3262C;
                int prt = 0xC0E5484E, prb = 0xE0C83F46;
                if (accent) {
                    // The accent keys go deeper instead of brighter when pressed
                    pbt = 0xFF62060C; pbb = 0xFF4C0409; pft = 0xFFA60A16; pfb = 0xFF86000C;
                    prt = 0x80FF7A86; prb = 0x60FF5A66;
                }
                if (day) {
                    pbt = accent ? 0xFF5E2731 : 0xFF773642; pbb = accent ? 0xFF552029 : 0xFF70313C;
                    pft = accent ? 0xFF8A3F4E : 0xFFAC5566; pfb = accent ? 0xFF7C3645 : 0xFF964A59;
                    prt = 0xC0D29AA5; prb = 0xE0C98A97;
                }
                bodyTop = mix(bodyTop, pbt, p); bodyBottom = mix(bodyBottom, pbb, p);
                for (int i = 0; i < face.length; i++) face[i] = mix(face[i], mix(pft, pfb, stops[i]), p);
                rimTop = mix(rimTop, prt, p); rimBottom = mix(rimBottom, prb, p);
            }

            // Press: the face drops and the top of the body comes down with it, so the key gets shorter
            RectF restBase = new RectF(base);
            base.top += DROP_DP * d * travel;
            RectF top = faceRect(restBase);
            top.offset(0f, SINK_DP * d * travel);

            float bodyRadius = 8f * d;
            // Keycap body: the low wall around the top face
            lastBase.set(base);
            lastRadius = bodyRadius;
            glow = accent && !day ? GLOW_STRENGTH * (1f - 0.75f * p) : 0f;
            fill(canvas, base, bodyRadius, bodyTop, bodyBottom);
            if (rest > 0f) {
                // Walls fall into shadow towards the outer edges
                paint.setColor(0xFF000000);
                paint.setShader(new LinearGradient(base.left, 0, base.right, 0,
                        new int[] {((int) (0x30 * rest) << 24), 0x00000000, 0x00000000, ((int) (0x30 * rest) << 24)},
                        new float[] {0f, 0.14f, 0.86f, 1f}, Shader.TileMode.CLAMP));
                canvas.drawRoundRect(base, bodyRadius, bodyRadius, paint);
                paint.setShader(null);
            }
            // Hairline edge of the body
            int edge = accent ? mixAlpha(0x30FF9AA4, 0x30FF9AA4, p)
                    : mix(((int) (0x0A + 0x44 * warm) << 24) | (mix(0xFFFFFFFF, 0xFFE02A3A, warm * 1.5f) & 0xFFFFFF),
                            0x30FF9AA4, p);
            if (day) edge = 0x30604048;
            stroke(canvas, base, bodyRadius, 0.8f * d, edge, edge);

            // Top face: nearly as tall as the body, with a thin wall left at the bottom
            float round = wide ? Math.min(top.width() * 0.17f, 9f * d) : top.width() * 0.32f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(0, top.top, 0, top.bottom, face, stops, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(top, round, round, paint);
            paint.setShader(null);
            // Fine grain, like a textured keycap
            paint.setShader(grain());
            canvas.drawRoundRect(top, round, round, paint);
            paint.setShader(null);
            // Outline of the face: a wide soft edge under a thin bright one
            stroke(canvas, top, round, 2.4f * d, scaleAlpha(rimTop, 0.35f), scaleAlpha(rimBottom, 0.35f));
            stroke(canvas, top, round, 0.9f * d, rimTop, rimBottom);

            if (shift) drawLed(canvas, top.right - 6.5f * d, top.top + 6.5f * d, p > 0.5f || shiftOn);
            if (search) drawMagnifier(canvas, top);
            else if (shift) drawShift(canvas, top);
            else if (plainEnter()) drawReturn(canvas, top);
        }

        /** The return key; send, go and search keep their own symbols. */
        private boolean plainEnter() {
            if (!enter || search) return false;
            int action = imeAction(view.getContext());
            return action == EditorInfo.IME_ACTION_UNSPECIFIED || action == EditorInfo.IME_ACTION_NONE;
        }

        /** A white chevron in a soft circle. */
        private void drawShift(Canvas canvas, RectF top) {
            float d = dp();
            float cx = top.centerX(), cy = top.centerY() + d;
            float r = Math.min(12.5f * d, top.height() * 0.3f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(0x55FFFFFF);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(r * 0.24f);
            paint.setColor(0xFFFFFFFF);
            Path chevron = new Path();
            chevron.moveTo(cx - r * 0.45f, cy + r * 0.2f);
            chevron.lineTo(cx, cy - r * 0.25f);
            chevron.lineTo(cx + r * 0.45f, cy + r * 0.2f);
            canvas.drawPath(chevron, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
        }

        /** The hooked return arrow, mirrored for right-to-left keyboards. */
        private void drawReturn(Canvas canvas, RectF top) {
            float d = dp();
            float s = Math.min(12f * d, top.height() * 0.3f);
            float cx = top.centerX(), cy = top.centerY();
            float side = rightToLeft() ? -1f : 1f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStrokeWidth(2.6f * d);
            paint.setColor(0xFFFFFFFF);
            Path arrow = new Path();
            arrow.moveTo(cx + side * s, cy - s * 0.65f);
            arrow.lineTo(cx + side * s, cy + s * 0.15f);
            arrow.lineTo(cx - side * s, cy + s * 0.15f);
            arrow.moveTo(cx - side * s * 0.45f, cy - s * 0.4f);
            arrow.lineTo(cx - side * s, cy + s * 0.15f);
            arrow.lineTo(cx - side * s * 0.45f, cy + s * 0.7f);
            canvas.drawPath(arrow, paint);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setStyle(Paint.Style.FILL);
        }

        private boolean rightToLeft() {
            for (Cap cap : new ArrayList<>(KEYS.values())) {
                if (cap == null || !cap.view.isShown() || cap.label == null || cap.label.length() != 1) continue;
                byte way = Character.getDirectionality(cap.label.charAt(0));
                if (way == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                        || way == Character.DIRECTIONALITY_RIGHT_TO_LEFT) return true;
            }
            return false;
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
            paint.setColor(isLight() ? 0xFFFFFFFF : ON_RED);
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
