package com.q25.signalbars;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.IXposedHookZygoteInit;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

/**
 * Q25 custom status bar, all in one Xposed module (scope: System UI). Replaces the earlier
 * fabricated overlays + KernelSU boot script.
 *
 * 1. Icons (Res): BB10-style signal bars, modern Wi-Fi fans, clock-sized "4G" label; hides the
 *    VoLTE badge, data arrows and corner "4G". Done in ResourcesImpl.loadDrawable.
 * 2. Sizes: signal icon (SignalDrawable.mIntrinsicSize, set after its constructor) and the Wi-Fi icon
 *    view (StatusBarWifiView.mWifiIcon, sized by a layout dimen, so its LayoutParams are set).
 * 3. MTK StatusBarMobileView shows "4G" in one of two views depending on state (e.g. VPN on/off):
 *      mNetworkType: MTK view LEFT of the signal icon, set via setNetworkIcon(id)
 *      mMobileType:  AOSP view drawn INSIDE the signal icon's top-left corner, from state.typeId
 *    After each method touching them: hide mMobileType and mInoutContainer; if MTK isn't showing
 *    a label in mNetworkType but the state has a data type, show it there (typeId is a corner
 *    drawable stat_sys_data_fully_connected_<x>, mapped to MTK's left one, ic_<x>_mobiledata).
 *    Ownership of mNetworkType is by drawable identity: ours only while it still shows the exact
 *    Drawable we set, so a label MTK puts there is never hidden.
 *
 * All SystemUI view/resource calls here run on its main thread; caches need no locking.
 * Every hook body is wrapped so nothing is ever thrown into SystemUI.
 */
public class Hook implements IXposedHookLoadPackage, IXposedHookZygoteInit {
    private static final String TAG = "Q25SignalBars: ";
    private static final String MOBILE = "com.android.systemui.statusbar.StatusBarMobileView";
    private static final String WIFI = "com.android.systemui.statusbar.StatusBarWifiView";
    /** View tag keys (must look like app resource ids: top byte >= 2). */
    private static final int OURS_DRAWABLE = 0x7e51_9a01;
    private static final int OURS_RES = 0x7e51_9a02;

    // Concurrent: hooks can run on background threads (async inflation, Internet dialog).
    private static final Map<String, Object> FIELDS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Object NO_FIELD = new Object();
    private static final Map<Integer, Integer> TYPE_TO_MTK = new java.util.concurrent.ConcurrentHashMap<>();
    private static boolean globalHooked, classesHooked;
    private static final java.util.Set<String> LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

    static void logOnce(String msg) {
        String key = msg.length() > 80 ? msg.substring(0, 80) : msg;
        if (LOGGED.add(key)) XposedBridge.log(TAG + msg);
    }

    @Override
    public void initZygote(StartupParam sp) {
        Res.modulePath = sp.modulePath;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        if (!"com.android.systemui".equals(lp.processName)) return; // main process only
        // Vector calls this twice in SystemUI's process, once with a class loader that lacks
        // SystemUI's classes. Framework hooks: once. SystemUI class hooks: once, with the loader
        // that has them (whichever call comes first).
        StringBuilder counts = new StringBuilder();
        if (!globalHooked) {
            globalHooked = true;
            Res.loadConfig();
            Res.preload();
            hookGlobal(counts);
        }
        if (classesHooked) return;
        try {
            Class.forName("com.android.systemui.battery.BatteryMeterView", false, lp.classLoader);
        } catch (Throwable t) {
            return; // not SystemUI's class loader: wait for the other call
        }
        classesHooked = true;
        hookClasses(lp, counts);
        XposedBridge.log(TAG + "hooked" + counts + " (0 = missing, check after updates); signal=" + Res.signalDp
                + "dp wifi=" + Res.wifiDp + "dp battery=" + Battery.widthDp + "x" + Battery.heightDp + "dp module=" + Res.modulePath);
    }

    private static void hookGlobal(StringBuilder counts) throws Throwable {
        // 1. Drawables
        Class<?> impl = Class.forName("android.content.res.ResourcesImpl");
        count(counts, "loadDrawable", XposedBridge.hookAllMethods(impl, "loadDrawable", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam p) {
                try {
                    if (p.args.length < 3 || !(p.args[0] instanceof Resources) || !(p.args[2] instanceof Integer)) return;
                    Resources r = (Resources) p.args[0];
                    String asset = Res.lookup(r, (Integer) p.args[2]);
                    if (asset == null) return;
                    Drawable d = Res.drawable(r, asset);
                    if (d != null) p.setResult(d);
                } catch (Throwable t) {
                    logOnce("loadDrawable: " + t);
                }
            }
        }));

    }

    private static void hookClasses(XC_LoadPackage.LoadPackageParam lp, StringBuilder counts) {
        // 2a. Signal icon size: SignalDrawable caches dimen/signal_icon_size in mIntrinsicSize.
        Class<?> sig = cls("com.android.settingslib.graph.SignalDrawable", lp.classLoader);
        if (sig != null) {
            count(counts, "SignalDrawable.<init>", XposedBridge.hookAllConstructors(sig, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        Object d = p.thisObject;
                        Field f = d == null ? null : field(d.getClass(), "mIntrinsicSize");
                        Object ctx = p.args.length > 0 ? p.args[0] : null;
                        if (f != null && ctx instanceof android.content.Context)
                            f.setInt(d, Res.px(((android.content.Context) ctx).getResources(), Res.signalDp));
                    } catch (Throwable t) {
                        logOnce("signal size: " + t);
                    }
                }
            }));
        }

        // 2b. Wi-Fi icon view size
        Class<?> wifi = cls(WIFI, lp.classLoader);
        if (wifi != null) {
            XC_MethodHook sizeWifi = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        Object v = p.getResult() != null && WIFI.equals(p.getResult().getClass().getName())
                                ? p.getResult() : p.thisObject; // fromContext is static and returns the view
                        if (v != null) sizeWifi(v);
                    } catch (Throwable t) {
                        logOnce("wifi size: " + t);
                    }
                }
            };
            count(counts, "wifi.fromContext", XposedBridge.hookAllMethods(wifi, "fromContext", sizeWifi));
            count(counts, "wifi.applyWifiState", XposedBridge.hookAllMethods(wifi, "applyWifiState", sizeWifi));
        }

        // 4. iOS 16 battery (ported from Iconify)
        Battery.hook(lp.classLoader, counts);

        // 3. Network type label / corner icon / arrows
        Class<?> mobile = cls(MOBILE, lp.classLoader);
        if (mobile != null) {
            XC_MethodHook after = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        fixMobile(p.thisObject);
                    } catch (Throwable t) {
                        logOnce("mobile: " + t);
                    }
                }
            };
            for (String m : new String[] {"applyMobileState", "setNetworkIcon", "setCustomizedOpViews", "showWfcIfAirplaneMode"})
                count(counts, m, XposedBridge.hookAllMethods(mobile, m, after));
        }
    }

    private static void count(StringBuilder sb, String name, Set<?> s) {
        sb.append(' ').append(name).append('=').append(s == null ? 0 : s.size());
    }

    private static Class<?> cls(String name, ClassLoader cl) {
        try {
            return Class.forName(name, false, cl);
        } catch (Throwable t) {
            XposedBridge.log(TAG + name + " not found: " + t);
            return null;
        }
    }

    private static Field field(Class<?> c, String name) {
        String key = c.getName() + '#' + name;
        Object cached = FIELDS.get(key);
        if (cached != null) return cached == NO_FIELD ? null : (Field) cached;
        Field f = null;
        {
            for (Class<?> k = c; k != null && f == null; k = k.getSuperclass()) {
                try {
                    f = k.getDeclaredField(name);
                    f.setAccessible(true);
                } catch (NoSuchFieldException ignored) {
                }
            }
            FIELDS.put(key, f == null ? NO_FIELD : f);
        }
        return f;
    }

    private static Object get(Object o, String name) {
        Field f = field(o.getClass(), name);
        try {
            return f == null ? null : f.get(o);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void sizeWifi(Object v) {
        ImageView icon = (ImageView) get(v, "mWifiIcon");
        if (icon == null) return;
        int px = Res.px(icon.getResources(), Res.wifiDp);
        ViewGroup.LayoutParams lp = icon.getLayoutParams();
        if (lp != null && (lp.width != px || lp.height != px)) {
            lp.width = px;
            lp.height = px;
            icon.setLayoutParams(lp);
        }
    }

    private static void fixMobile(Object v) {
        if (v == null) return;
        ImageView mobileType = (ImageView) get(v, "mMobileType");
        ImageView networkType = (ImageView) get(v, "mNetworkType");
        View inout = (View) get(v, "mInoutContainer");

        if (mobileType != null && mobileType.getVisibility() != View.GONE) mobileType.setVisibility(View.GONE);
        if (inout != null && inout.getVisibility() != View.GONE) inout.setVisibility(View.GONE);
        if (networkType == null) return;

        int typeId = 0;
        Object state = get(v, "mState");
        if (state != null) {
            Object t = get(state, "typeId");
            if (t instanceof Integer) typeId = (Integer) t;
        }

        Drawable current = networkType.getDrawable();
        Object oursTag = networkType.getTag(OURS_DRAWABLE);
        boolean ours = oursTag != null && oursTag == current;
        if (oursTag != null && !ours) { // MTK replaced our image: it owns the view now
            networkType.setTag(OURS_DRAWABLE, null);
            networkType.setTag(OURS_RES, null);
        }
        boolean mtkShowing = !ours && networkType.getVisibility() == View.VISIBLE && current != null
                && current.getIntrinsicWidth() > 0; // an EMPTY replacement counts as not showing
        if (mtkShowing) return;

        if (typeId > 0) {
            int res = mapToMtk(networkType.getResources(), typeId);
            Object last = networkType.getTag(OURS_RES);
            if (!ours || !(last instanceof Integer) || (Integer) last != res) {
                networkType.setImageResource(res);
                networkType.setTag(OURS_DRAWABLE, networkType.getDrawable());
                networkType.setTag(OURS_RES, res);
            }
            if (networkType.getVisibility() != View.VISIBLE) networkType.setVisibility(View.VISIBLE);
        } else if (ours) {
            networkType.setTag(OURS_DRAWABLE, null);
            networkType.setTag(OURS_RES, null);
            networkType.setVisibility(View.GONE);
        }
    }

    /** stat_sys_data_fully_connected_<x> -> ic_<x>_mobiledata (or ..._default) if SystemUI has it. */
    private static int mapToMtk(Resources r, int typeId) {
        Integer cached = TYPE_TO_MTK.get(typeId);
        if (cached != null) return cached;
        int out = typeId;
        try {
            String name = r.getResourceEntryName(typeId);
            String pkg = r.getResourcePackageName(typeId);
            String prefix = "stat_sys_data_fully_connected_";
            if (name.startsWith(prefix)) {
                String key = name.substring(prefix.length());
                int id = r.getIdentifier("ic_" + key + "_mobiledata", "drawable", pkg);
                if (id == 0) id = r.getIdentifier("ic_" + key + "_mobiledata_default", "drawable", pkg);
                if (id != 0) out = id;
            }
        } catch (Throwable ignored) {
        }
        TYPE_TO_MTK.put(typeId, out);
        return out;
    }
}
