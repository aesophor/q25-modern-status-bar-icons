package com.q25.signalbars;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.TypedArray;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/**
 * Replaces SystemUI's battery icon (status bar, lock screen, QS header) with PillBattery, hides
 * the separate percentage text, and sizes the icon view. Approach follows Iconify 7.3.0
 * BatteryStyleManager (GPL-3.0), trimmed to what this phone's SystemUI has.
 */
final class Battery {
    private static final String METER = "com.android.systemui.battery.BatteryMeterView";
    private static final String CONTROLLER = "com.android.systemui.statusbar.policy.BatteryControllerImpl";
    private static final int TAG_DRAWABLE = 0x7e51_9a03;
    /** BatteryMeterView.MODE_OFF: never show the percentage text. */
    private static final int MODE_OFF = 2;

    /** Battery icon view in dp: width while charging (narrower otherwise, there's no bolt) x height. */
    static float widthDp = 31, heightDp = 25;

    // Added on the main thread, read from BatteryControllerImpl callbacks (any thread).
    private static final List<WeakReference<View>> VIEWS = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static Object controller;
    private static Typeface font;
    private static boolean fontLoaded;

    static void hook(ClassLoader cl, StringBuilder counts) {
        Class<?> meter = cls(METER, cl), ctrl = cls(CONTROLLER, cl);
        if (meter == null) return;

        if (ctrl != null) {
            count(counts, "battery.controller", XposedBridge.hookAllConstructors(ctrl, after(p -> controller = p.thisObject)));
            XC_MethodHook refresh = after(p -> refreshAll());
            for (String m : new String[] {"fireBatteryLevelChanged", "firePowerSaveChanged", "onReceive"})
                count(counts, "battery." + m, XposedBridge.hookAllMethods(ctrl, m, refresh));
        }

        count(counts, "battery.<init>", XposedBridge.hookAllConstructors(meter, after(p -> install((View) p.thisObject, p.args))));
        count(counts, "battery.updateColors", XposedBridge.hookAllMethods(meter, "updateColors", after(p -> {
            PillBattery d = drawable(p.thisObject);
            if (d != null && p.args.length == 3)
                d.setColor((Integer) p.args[2]); // foreground, background, single tone
        })));
        // SystemUI sizes the icon view from its own dimens here: use ours instead.
        count(counts, "battery.scaleBatteryMeterViews", XposedBridge.hookAllMethods(meter, "scaleBatteryMeterViews", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (drawable(p.thisObject) == null) return; // not ours: let SystemUI do it
                    size((View) p.thisObject);
                    p.setResult(null);
                } catch (Throwable t) {
                    Hook.logOnce("battery scale: " + t);
                }
            }
        }));
        // SystemUI may put its own drawable back (unknown state) and re-show the percentage.
        XC_MethodHook reassert = after(p -> {
            View v = (View) p.thisObject;
            PillBattery d = drawable(v);
            if (d == null) return;
            ImageView icon = (ImageView) get(v, "mBatteryIconView");
            if (icon != null && icon.getDrawable() != d) icon.setImageDrawable(d);
            hidePercent(v);
            refresh(v);
        });
        // Percentage text: force SystemUI's own MODE_OFF (2), so it removes the text view itself
        // (as Iconify does). Hiding the view afterwards was not enough: it came back.
        count(counts, "battery.setPercentShowMode", XposedBridge.hookAllMethods(meter, "setPercentShowMode", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (drawable(p.thisObject) != null && p.args.length == 1) p.args[0] = MODE_OFF;
                } catch (Throwable t) {
                    Hook.logOnce("battery setPercentShowMode: " + t);
                }
            }
        }));
        count(counts, "battery.updateShowPercent", XposedBridge.hookAllMethods(meter, "updateShowPercent", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (drawable(p.thisObject) != null) setInt(p.thisObject, "mShowPercentMode", MODE_OFF);
                } catch (Throwable t) {
                    Hook.logOnce("battery updateShowPercent: " + t);
                }
            }
        }));
        for (String m : new String[] {"onBatteryLevelChanged", "onBatteryUnknownStateChanged", "onConfigurationChanged"})
            count(counts, "battery." + m, XposedBridge.hookAllMethods(meter, m, reassert));
    }

    private static void install(View v, Object[] args) {
        if (v.getTag(TAG_DRAWABLE) != null) return; // 2-arg ctor delegates to the 3-arg one
        ImageView icon = (ImageView) get(v, "mBatteryIconView");
        if (icon == null) { Hook.logOnce("battery: no mBatteryIconView"); return; }
        Context ctx = v.getContext();
        PillBattery d = new PillBattery(widthDp * ctx.getResources().getDisplayMetrics().density,
                frameColor(ctx, args), font(ctx));
        v.setTag(TAG_DRAWABLE, d);
        icon.setImageDrawable(d);
        // Whole-pixel position; the default FIT_CENTER can land on half a pixel and blur the edges
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        size(v);
        setInt(v, "mShowPercentMode", MODE_OFF);
        call(v, "updateShowPercent"); // removes a percentage view the constructor already added
        hidePercent(v);
        VIEWS.add(new WeakReference<>(v));
        refresh(v);
    }

    private static int frameColor(Context ctx, Object[] args) {
        Resources r = ctx.getResources();
        int def = 0xFFFFFFFF;
        try {
            int id = r.getIdentifier("meter_background_color", "color", ctx.getPackageName());
            if (id != 0) def = ctx.getColor(id);
            int attr = r.getIdentifier("frameColor", "attr", ctx.getPackageName());
            if (attr == 0 || args.length < 2 || !(args[1] instanceof AttributeSet)) return def;
            int defStyle = args.length > 2 && args[2] instanceof Integer ? (Integer) args[2] : 0;
            TypedArray a = ctx.obtainStyledAttributes((AttributeSet) args[1], new int[] {attr}, defStyle, 0);
            int c = a.getColor(0, def);
            a.recycle();
            return c;
        } catch (Throwable t) {
            return def;
        }
    }

    /**
     * Font for the battery number: assets/fonts/battery.otf or .ttf if the build bundled one
     * (BATTERY_FONT in build.sh), else the system's condensed bold. Typeface needs a real file,
     * so a bundled font is copied to SystemUI's cache once.
     */
    private static Typeface font(Context ctx) {
        if (fontLoaded) return font;
        Typeface fallback = Typeface.create("sans-serif-condensed", Typeface.BOLD);
        try (ZipFile z = new ZipFile(Res.modulePath)) {
            ZipEntry e = z.getEntry("assets/fonts/battery.otf");
            if (e == null) e = z.getEntry("assets/fonts/battery.ttf");
            if (e == null) { fontLoaded = true; return font = fallback; } // none bundled
            String name = e.getName();
            File f = new File(ctx.getCacheDir(), "q25-battery-" + Long.toHexString(e.getCrc()) + name.substring(name.lastIndexOf('.')));
            if (!f.exists() || f.length() != e.getSize()) {
                File tmp = new File(f.getPath() + ".tmp");
                try (InputStream in = z.getInputStream(e); FileOutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[65536];
                    for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                }
                if (!tmp.renameTo(f)) { Hook.logOnce("battery: font copy failed"); return fallback; }
                File[] old = ctx.getCacheDir().listFiles((dir, n) -> n.startsWith("q25-battery") && !n.equals(f.getName()));
                if (old != null) for (File o : old) o.delete(); // fonts of earlier builds
            }
            // Variable fonts: use a bold weight (static fonts ignore this)
            font = new Typeface.Builder(f).setFontVariationSettings("'wght' 800").build();
            if (font == null) font = Typeface.createFromFile(f);
            fontLoaded = true; // only on success: a transient failure retries with the next view
            return font;
        } catch (Throwable t) {
            Hook.logOnce("battery font: " + t);
            return fallback;
        }
    }

    private static void size(View v) {
        ImageView icon = (ImageView) get(v, "mBatteryIconView");
        PillBattery d = drawable(v);
        if (d == null || icon == null || !(icon.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
        Resources r = icon.getResources();
        float scale = 1f;
        try {
            int id = r.getIdentifier("status_bar_icon_scale_factor", "dimen", "com.android.systemui");
            if (id != 0) { TypedValue tv = new TypedValue(); r.getValue(id, tv, true); scale = tv.getFloat(); }
        } catch (Throwable ignored) { }
        float density = r.getDisplayMetrics().density;
        d.setChargingWidth(widthDp * density); // the density can change while the view lives on
        int w = Math.round(widthDp * density * scale * d.widthUnits() / PillBattery.WIDTH_CHARGING), h = (int) ((int) (heightDp * density) * scale);
        int mb = 0;
        try {
            int id = r.getIdentifier("battery_margin_bottom", "dimen", "com.android.systemui");
            if (id != 0) mb = r.getDimensionPixelOffset(id);
        } catch (Throwable ignored) { }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) icon.getLayoutParams();
        if (lp.width == w && lp.height == h && lp.bottomMargin == mb && lp.topMargin == 0) return;
        lp.width = w;
        lp.height = h;
        lp.setMargins(0, 0, 0, mb);
        icon.setLayoutParams(lp);
    }

    private static void hidePercent(View v) {
        View pct = (View) get(v, "mBatteryPercentView");
        if (pct != null && pct.getVisibility() != View.GONE) pct.setVisibility(View.GONE);
    }

    private static void refreshAll() {
        VIEWS.removeIf(w -> w.get() == null);
        for (WeakReference<View> w : VIEWS) {
            View v = w.get();
            if (v == null || !v.isAttachedToWindow()) continue; // its own hooks refresh it on re-attach
            v.post(() -> {
                try { refresh(v); } catch (Throwable t) { Hook.logOnce("battery refresh: " + t); }
            });
        }
    }

    /** Level / charging / battery saver from BatteryControllerImpl (as Iconify), else the view's own fields. */
    private static void refresh(View v) {
        PillBattery d = drawable(v);
        if (d == null) return;
        Object c = controller;
        int level = intField(c != null ? c : v, "mLevel", intField(v, "mLevel", 0));
        boolean charging = c != null
                ? bool(c, "mPluggedIn") && bool(c, "mCharging") // as SystemUI: plugged in isn't always charging
                : bool(v, "mCharging");
        boolean powerSave = c != null && bool(c, "mPowerSave");
        d.setState(level, charging, powerSave);
        size(v); // the width depends on charging
    }

    private static PillBattery drawable(Object v) {
        Object d = v instanceof View ? ((View) v).getTag(TAG_DRAWABLE) : null;
        return d instanceof PillBattery ? (PillBattery) d : null;
    }

    // --- small helpers ---

    interface Body { void run(XC_MethodHook.MethodHookParam p) throws Throwable; }

    private static XC_MethodHook after(Body body) {
        return new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam p) {
                try { body.run(p); } catch (Throwable t) { Hook.logOnce("battery " + p.method.getName() + ": " + t); }
            }
        };
    }

    private static Class<?> cls(String name, ClassLoader cl) {
        try { return Class.forName(name, false, cl); }
        catch (Throwable t) { XposedBridge.log("Q25SignalBars: " + name + " not found: " + t); return null; }
    }

    private static void count(StringBuilder sb, String name, java.util.Set<?> s) {
        sb.append(' ').append(name).append('=').append(s == null ? 0 : s.size());
    }

    private static Object get(Object o, String name) {
        try {
            for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
                try {
                    Field f = k.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(o);
                } catch (NoSuchFieldException ignored) { }
            }
        } catch (Throwable ignored) { }
        return null;
    }

    private static void setInt(Object o, String name, int value) {
        try {
            for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
                try {
                    Field f = k.getDeclaredField(name);
                    f.setAccessible(true);
                    f.setInt(o, value);
                    return;
                } catch (NoSuchFieldException ignored) { }
            }
        } catch (Throwable t) {
            Hook.logOnce("battery set " + name + ": " + t);
        }
    }

    private static void call(Object o, String name) {
        try {
            for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass()) {
                try {
                    java.lang.reflect.Method m = k.getDeclaredMethod(name);
                    m.setAccessible(true);
                    m.invoke(o);
                    return;
                } catch (NoSuchMethodException ignored) { }
            }
        } catch (Throwable t) {
            Hook.logOnce("battery call " + name + ": " + t);
        }
    }

    private static int intField(Object o, String name, int def) {
        Object v = get(o, name);
        return v instanceof Integer ? (Integer) v : def;
    }

    private static boolean bool(Object o, String name) {
        return Boolean.TRUE.equals(get(o, name));
    }
}
