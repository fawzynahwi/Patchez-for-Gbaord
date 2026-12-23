package app.template.extension;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Icon;
import android.util.DisplayMetrics;
import android.view.View;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Adds a "Click control" tool to Gboard's toolbar tools, so it can be dragged into the toolbar like
 * the stock tools. Ported from GboardWu's Second Toolbar access point: it uses the same obfuscated
 * Gboard classes, so it matches the Gboard version GboardWu targets.
 */
@SuppressWarnings("unused")
public final class ClickControlTool {
    static final String TOKEN = "app_template_click_control";
    static final String LABEL = "Click control";

    private static volatile WeakReference<Object> controllerRef;
    private static final Set<Object> REGISTERED = Collections.newSetFromMap(new WeakHashMap<>());
    private static Handles handles;

    private ClickControlTool() {}

    /** Called with the tool order list Gboard builds; adds our tool to it. */
    public static Object extendOrderCatalog(Object original) {
        try {
            if (!(original instanceof Collection<?>)) return original;
            Collection<?> stock = (Collection<?>) original;
            ClassLoader loader = original.getClass().getClassLoader();
            prepare(loader);
            List<String> result = new ArrayList<>();
            for (Object value : stock) {
                if (value instanceof String && !result.contains(value)) result.add((String) value);
            }
            if (!result.contains(TOKEN)) result.add(TOKEN);
            Class<?> catalog = Class.forName("xaf", false, loader);
            Method copy = catalog.getDeclaredMethod("n", Collection.class);
            copy.setAccessible(true);
            return copy.invoke(null, result);
        } catch (Throwable ignored) {
            return original;
        }
    }

    /** Called when Gboard creates its tool controller. */
    public static void capture(Object controller) {
        controllerRef = new WeakReference<>(controller);
    }

    /** Called once the controller is fully built. */
    public static void register() {
        try {
            Object controller = controllerRef == null ? null : controllerRef.get();
            Context context = ClickControl.app();
            if (controller == null || context == null) return;
            synchronized (REGISTERED) {
                if (!REGISTERED.add(controller)) return;
            }
            prepare(controller.getClass().getClassLoader());
            Icon icon = icon(context);
            if (icon == null) return;
            handles.register(controller, TOKEN, icon, LABEL, () -> {
                try {
                    View key = MechanicalKeys.anyKey();
                    if (key != null) ClickPanel.toggle(key);
                } catch (Throwable ignored) {
                    // A tool callback must never throw into Gboard
                }
            });
        } catch (Throwable ignored) {
            android.util.Log.w("ClickControl", "Tool registration failed", ignored);
            // Leave the stock tools untouched if anything here does not match
        }
    }

    private static synchronized void prepare(ClassLoader loader) throws ReflectiveOperationException {
        if (handles == null || handles.loader != loader) handles = new Handles(loader);
    }

    /** White speaker with sound waves, tinted by Gboard's toolbar theme. */
    private static Icon icon(Context context) {
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        int size = Math.max(1, Math.round(24f * metrics.density));
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        if (metrics.densityDpi > 0) bitmap.setDensity(metrics.densityDpi);
        Canvas canvas = new Canvas(bitmap);
        ClickPanel.IconView.draw(canvas, ClickPanel.Icon.SPEAKER, size);
        return Icon.createWithBitmap(bitmap);
    }

    static final class Handles {
        final ClassLoader loader;
        final Method factory, token, icon, runnable, build, register;
        final Field iconObject, title;

        Handles(ClassLoader loader) throws ReflectiveOperationException {
            this.loader = loader;
            Class<?> descriptor = Class.forName("mvd", false, loader);
            Class<?> builder = Class.forName("muy", false, loader);
            Class<?> controller = Class.forName("myf", false, loader);
            factory = method(descriptor, "c", builder, true);
            token = method(builder, "l", void.class, false, String.class);
            icon = method(builder, "i", void.class, false, int.class);
            runnable = method(builder, "q", void.class, false, Runnable.class);
            build = method(builder, "a", descriptor, false);
            register = method(controller, "g", void.class, false, descriptor, boolean.class);
            iconObject = field(builder, "c", Icon.class);
            title = field(builder, "d", String.class);
        }

        void register(Object controller, String tokenValue, Icon image, String text, Runnable callback)
                throws ReflectiveOperationException {
            Object builder = factory.invoke(null);
            token.invoke(builder, tokenValue);
            icon.invoke(builder, 0);
            iconObject.set(builder, image);
            title.set(builder, text);
            runnable.invoke(builder, callback);
            register.invoke(controller, build.invoke(builder), false);
        }

        private static Field field(Class<?> owner, String name, Class<?> type) throws ReflectiveOperationException {
            Field field = owner.getDeclaredField(name);
            if (field.getType() != type || Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException(name);
            field.setAccessible(true);
            return field;
        }

        private static Method method(Class<?> owner, String name, Class<?> result, boolean isStatic,
                Class<?>... args) throws ReflectiveOperationException {
            Method method = owner.getDeclaredMethod(name, args);
            if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) != isStatic) {
                throw new NoSuchMethodException(name);
            }
            method.setAccessible(true);
            return method;
        }
    }
}
