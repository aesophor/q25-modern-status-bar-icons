package com.q25.signalbars;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Replaces SystemUI's status bar drawables with PNGs bundled in this module's assets/icons/
 * (rendered on the Mac by render.py, render_wifi.py, render_4g.py), and two size dimens.
 *
 * Drawables are swapped in ResourcesImpl.loadDrawable, which every path goes through
 * (Context.getDrawable, ImageView.setImageResource, android:src in layouts, level-list children).
 * PNGs are drawn at their own pixel size (bitmap density = screen density), same as the
 * fabricated overlays this module replaces.
 */
final class Res {
    /** "pkg:type/name" -> asset path, or EMPTY to hide the icon. */
    static final Map<String, String> TABLE = new HashMap<>();
    static final String EMPTY = "";

    static {
        for (int t = 4; t <= 5; t++)
            for (int l = 0; l <= t; l++)
                TABLE.put("android:drawable/ic_signal_cellular_" + l + "_" + t + "_bar",
                        "icons/ic_signal_cellular_" + l + "_" + t + "_bar.png");
        for (int n = 0; n <= 4; n++) {
            TABLE.put("android:drawable/ic_wifi_signal_" + n, "icons/wifi_" + n + ".png");
            TABLE.put("com.android.systemui:drawable/ic_no_internet_wifi_signal_" + n, "icons/wifi_noinet_" + n + ".png");
            TABLE.put("com.android.systemui:drawable/stat_sys_wifi6_signal_" + n, "icons/wifi_" + n + ".png");
        }
        // Left "4G" label (MTK network_type) in the clock's font and size.
        TABLE.put("com.android.systemui:drawable/ic_4g_mobiledata", "icons/net_4g.png");
        // Hidden: corner "4G" (AOSP mobile_type), VoLTE badge, data activity arrows.
        TABLE.put("com.android.systemui:drawable/stat_sys_data_fully_connected_4g", EMPTY);
        TABLE.put("com.android.systemui:drawable/stat_sys_volte", EMPTY);
        TABLE.put("com.android.systemui:drawable/ic_activity_down", EMPTY);
        TABLE.put("com.android.systemui:drawable/ic_activity_up", EMPTY);
    }

    static String modulePath;
    /** Signal icon (SignalDrawable intrinsic size) and Wi-Fi icon view size, in dp. */
    static float signalDp = 21, wifiDp = 17;

    /**
     * resource id -> asset path / EMPTY, or NONE if we don't replace it. Only framework (0x01) and
     * SystemUI ids are cached: other apps' 0x7f ids (notification icons, QS tiles) can be equal
     * numbers. loadDrawable runs on background threads too (async inflation), hence concurrent.
     */
    private static final Map<Integer, String> BY_ID = new ConcurrentHashMap<>();
    private static final String NONE = "\0none";
    /** All PNGs, decoded once at startup (no zip I/O inside loadDrawable; survives APK updates). */
    private static final Map<String, Bitmap> BITMAPS = new ConcurrentHashMap<>();

    static void loadConfig() {
        try (ZipFile z = new ZipFile(modulePath)) {
            ZipEntry e = z.getEntry("assets/config.properties");
            if (e == null) return;
            Properties p = new Properties();
            try (InputStream in = z.getInputStream(e)) { p.load(in); }
            signalDp = Float.parseFloat(p.getProperty("signal_dp", "21"));
            wifiDp = Float.parseFloat(p.getProperty("wifi_dp", "17"));
            Battery.widthDp = Float.parseFloat(p.getProperty("battery_width_dp", "30"));
            Battery.heightDp = Float.parseFloat(p.getProperty("battery_height_dp", "25"));
        } catch (Throwable t) {
            Hook.logOnce("config: " + t);
        }
    }

    /** Asset for this id, EMPTY, or null if not ours. */
    static String lookup(Resources r, int id) {
        if (id == 0 || r == null) return null;
        if ((id >>> 24) != 0x01) { // app id: only SystemUI's own resources are ours
            String pkg;
            try { pkg = r.getResourcePackageName(id); } catch (Throwable t) { return null; }
            if (!"com.android.systemui".equals(pkg)) return null;
        }
        String a = BY_ID.get(id);
        if (a == null) {
            String name = null;
            try { name = r.getResourceName(id); } catch (Throwable ignored) { }
            a = name != null && TABLE.containsKey(name) ? TABLE.get(name) : NONE;
            BY_ID.put(id, a);
        }
        return a == NONE ? null : a;
    }

    static Drawable drawable(Resources r, String asset) {
        if (asset.isEmpty()) return new ColorDrawable(0); // no intrinsic size: wrap_content views collapse
        Bitmap b = BITMAPS.get(asset);
        if (b == null) return null; // failed to load at startup: fall back to the stock drawable
        BitmapDrawable d = new BitmapDrawable(r, b);
        d.setTargetDensity(b.getDensity()); // draw 1:1 at the PNG's pixel size
        return d;
    }

    /** Decode every PNG in the table once, at startup. */
    static void preload() {
        int dpi = Resources.getSystem().getDisplayMetrics().densityDpi;
        try (ZipFile z = new ZipFile(modulePath)) {
            for (String asset : new java.util.HashSet<>(TABLE.values())) {
                if (asset.isEmpty()) continue;
                ZipEntry e = z.getEntry("assets/" + asset);
                if (e == null) { Hook.logOnce("missing asset " + asset); continue; }
                try (InputStream in = z.getInputStream(e)) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inScaled = false;
                    Bitmap b = BitmapFactory.decodeStream(in, null, o);
                    if (b == null) { Hook.logOnce("bad asset " + asset); continue; }
                    b.setDensity(dpi);
                    BITMAPS.put(asset, b);
                }
            }
        } catch (Throwable t) {
            Hook.logOnce("preload: " + t);
        }
    }

    static int px(Resources r, float dp) {
        return Math.round(dp * r.getDisplayMetrics().density);
    }
}
