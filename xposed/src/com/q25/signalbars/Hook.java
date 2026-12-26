package com.q25.signalbars;

import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import java.lang.reflect.Field;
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
 * 1. Icons (Res): Android 17 style signal bars and Wi-Fi, clock-sized "4G" label; hides the
 *    VoLTE, VoNR and Wi-Fi calling badges, data arrows and corner "4G". Done in ResourcesImpl.loadDrawable.
 * 2. Sizes: signal icon (SignalDrawable.mIntrinsicSize, set after its constructor) and the Wi-Fi icon
 *    view (StatusBarWifiView.mWifiIcon, sized by a layout dimen, so its LayoutParams are set).
 * 3. MTK StatusBarMobileView shows "4G" in one of two views depending on state (e.g. VPN on/off):
 *      mNetworkType: MTK view, stock position LEFT of the signal icon (see 4), set via setNetworkIcon(id)
 *      mMobileType:  AOSP view drawn INSIDE the signal icon's top-left corner, from state.typeId
 *    After each method touching them: hide mMobileType and mInoutContainer; if MTK isn't showing
 *    a label in mNetworkType but the state has a data type, show it there (typeId is a corner
 *    drawable stat_sys_data_fully_connected_<x>, mapped to MTK's left one, ic_<x>_mobiledata).
 *    Ownership of mNetworkType is by drawable identity: ours only while it still shows the exact
 *    Drawable we set, so a label MTK puts there is only hidden by rule 4.
 * 4. Android 17 arrangement: bars, "4G", Wi-Fi, battery. mNetworkType is moved right of the bars
 *    when the view is inflated, and the "wifi" slot is moved after "mobile" in StatusBarIconList.
 *    While Wi-Fi is connected with internet, "4G" is hidden (Wi-Fi without internet keeps it: data
 *    still goes over mobile). Wi-Fi state comes from StatusBarSignalPolicy.
 * 5. Works around a SystemUI bug: with a VPN over mobile data, the Internet tile stays blank (fixVpnSubId).
 * 6. Works around a SystemUI bug: if SystemUI restarts while a VPN is on, the VPN icon can stay missing.
 *
 * Hooks can run off the main thread (async inflation, Internet dialog), so shared caches are concurrent.
 * Every hook body is wrapped so nothing is ever thrown into SystemUI.
 */
public class Hook implements IXposedHookLoadPackage, IXposedHookZygoteInit {
    private static final String TAG = "Q25SignalBars: ";
    private static final String MOBILE = "com.android.systemui.statusbar.StatusBarMobileView";
    private static final String WIFI = "com.android.systemui.statusbar.StatusBarWifiView";
    /** View tag keys (must look like app resource ids: top byte >= 2). */
    private static final int OURS_DRAWABLE = 0x7e51_9a01;
    private static final int OURS_RES = 0x7e51_9a02;
    private static final int HIDDEN_BY_WIFI = 0x7e51_9a04;
    /** Space between the bars and "4G", on top of the 2 px already there. */
    private static final float LABEL_GAP_DP = 1.5f;

    /** Every live StatusBarMobileView (status bar, lock screen, shade), to refresh when Wi-Fi changes. */
    private static final Set<View> MOBILE_VIEWS = java.util.Collections.synchronizedSet(
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));
    private static volatile boolean wifiHasInternet;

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

    /** Hooks per target, for the log line. Kept between the two calls below. */
    private static final StringBuilder counts = new StringBuilder();

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lp) throws Throwable {
        if (!"com.android.systemui".equals(lp.packageName)) return;
        if (!"com.android.systemui".equals(lp.processName)) return; // main process only
        // Vector calls this twice in SystemUI's process, once with a class loader that lacks
        // SystemUI's classes. Framework hooks: once. SystemUI class hooks: once, with the loader
        // that has them (whichever call comes first).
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
                        if (d != null) exclamationBar(d);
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

        // 2c. Icons in status bar slots (VPN, mute, alarm, ...): StatusBarIconView scales every icon to a fixed
        // height, and loads the stock drawable for icons in Res.BAR. Put our 1:1 drawable there after it sets one.
        Class<?> iconView = cls("com.android.systemui.statusbar.StatusBarIconView", lp.classLoader);
        if (iconView != null) {
            XC_MethodHook unscale = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        unscaleIcon((ImageView) p.thisObject);
                    } catch (Throwable t) {
                        logOnce("icon scale: " + t);
                    }
                }
            };
            count(counts, "StatusBarIconView.set", XposedBridge.hookAllMethods(iconView, "set", unscale));
            count(counts, "StatusBarIconView.onConfigurationChanged", XposedBridge.hookAllMethods(iconView, "onConfigurationChanged", unscale));
            // Runs on the first layout after attaching, and loads the icon again without set()
            count(counts, "StatusBarIconView.onRtlPropertiesChanged", XposedBridge.hookAllMethods(iconView, "onRtlPropertiesChanged", unscale));
            count(counts, "StatusBarIconView.updateDrawable", XposedBridge.hookAllMethods(iconView, "updateDrawable", unscale)); // demo mode calls it directly
        }

        // Battery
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
            count(counts, "mobile.fromContext", XposedBridge.hookAllMethods(mobile, "fromContext", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        if (!(p.getResult() instanceof View)) return;
                        MOBILE_VIEWS.add((View) p.getResult());
                        moveLabelAfterBars(p.getResult());
                    } catch (Throwable t) {
                        logOnce("label position: " + t);
                    }
                }
            }));
            for (String m : new String[] {"applyMobileState", "setNetworkIcon", "setCustomizedOpViews", "showWfcIfAirplaneMode"})
                count(counts, m, XposedBridge.hookAllMethods(mobile, m, after));
        }

        // 4a. Slot order: Wi-Fi right of the signal bars
        Class<?> list = cls("com.android.systemui.statusbar.phone.StatusBarIconList", lp.classLoader);
        if (list != null) {
            count(counts, "StatusBarIconList.<init>", XposedBridge.hookAllConstructors(list, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        if (p.args.length > 0 && p.args[0] instanceof String[])
                            p.args[0] = wifiAfterMobile((String[]) p.args[0]);
                    } catch (Throwable t) {
                        logOnce("slot order: " + t);
                    }
                }
            }));
        }

        // 4b. Wi-Fi connected: hide "4G"
        Class<?> policy = cls("com.android.systemui.statusbar.phone.StatusBarSignalPolicy", lp.classLoader);
        if (policy != null) {
            count(counts, "updateWifiIconWithState", XposedBridge.hookAllMethods(policy, "updateWifiIconWithState", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        onWifiState(p.thisObject, p.args[0]);
                    } catch (Throwable t) {
                        logOnce("wifi state: " + t);
                    }
                }
            }));
        }

        // 5. Blank Internet tile with a VPN over mobile data
        Class<?> net = cls("com.android.systemui.statusbar.connectivity.NetworkControllerImpl", lp.classLoader);
        if (net != null) {
            count(counts, "pushConnectivityToSignals", XposedBridge.hookAllMethods(net, "pushConnectivityToSignals", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam p) {
                    try {
                        fixVpnSubId(p.thisObject);
                    } catch (Throwable t) {
                        logOnce("vpn sub id: " + t);
                    }
                }
            }));
        }

        // 6. Missing VPN icon after a SystemUI restart. SecurityControllerImpl can find the VPN before
        // the status bar has registered, and doesn't tell a new listener the current state. Do that here.
        Class<?> security = cls("com.android.systemui.statusbar.policy.SecurityControllerImpl", lp.classLoader);
        if (security != null && policy != null) {
            count(counts, "SecurityControllerImpl.addCallback", XposedBridge.hookAllMethods(security, "addCallback", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam p) {
                    try {
                        if (p.args.length == 1 && policy.isInstance(p.args[0]))
                            policy.getMethod("onStateChanged").invoke(p.args[0]); // posts to the main thread
                    } catch (Throwable t) {
                        logOnce("vpn icon: " + t);
                    }
                }
            }));
        }
    }

    /**
     * SystemUI reads the SIM of the default network from its network specifier. A VPN has none, so
     * with a VPN over mobile data mCellularSubId stays -1, no SIM counts as the default connection,
     * and the Internet tile never gets a mobile update (blank tile). Fill in the active data SIM.
     */
    private static void fixVpnSubId(Object controller) throws IllegalAccessException {
        Field sub = field(controller.getClass(), "mCellularSubId");
        Object transports = get(controller, "mConnectedTransports");
        if (sub == null || !(transports instanceof java.util.BitSet) || sub.getInt(controller) != -1) return;
        java.util.BitSet t = (java.util.BitSet) transports;
        if (!t.get(0) || t.get(1)) return; // 0 = cellular, 1 = Wi-Fi
        int id = android.telephony.SubscriptionManager.getActiveDataSubscriptionId();
        if (id < 0) id = android.telephony.SubscriptionManager.getDefaultDataSubscriptionId();
        if (id >= 0) sub.setInt(controller, id);
    }

    /** Same slots, with "wifi" moved to just after "mobile". */
    private static String[] wifiAfterMobile(String[] slots) {
        java.util.List<String> l = new java.util.ArrayList<>(java.util.Arrays.asList(slots));
        int wifi = l.indexOf("wifi"), mobile = l.indexOf("mobile");
        if (wifi < 0 || mobile < 0 || wifi > mobile) return slots;
        l.remove(wifi);
        l.add(mobile, "wifi"); // "mobile" is now at mobile - 1
        return l.toArray(new String[0]);
    }

    /** Move mNetworkType to just after the frame that holds the signal bars. */
    private static void moveLabelAfterBars(Object v) {
        View label = (View) get(v, "mNetworkType");
        View bars = (View) get(v, "mMobile");
        if (label == null || bars == null || !(label.getParent() instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) label.getParent();
        View frame = bars;
        while (frame != null && frame.getParent() != group)
            frame = frame.getParent() instanceof View ? (View) frame.getParent() : null;
        if (frame == null || group.indexOfChild(label) > group.indexOfChild(frame)) return;
        ViewGroup.LayoutParams lp = label.getLayoutParams();
        if (lp instanceof ViewGroup.MarginLayoutParams)
            ((ViewGroup.MarginLayoutParams) lp).setMarginStart(Res.px(label.getResources(), LABEL_GAP_DP));
        group.removeView(label);
        group.addView(label, group.indexOfChild(frame) + 1, lp);
    }

    private static void onWifiState(Object policy, Object state) {
        if (state == null) return;
        Object visible = get(state, "visible"), resId = get(state, "resId");
        boolean internet = false;
        if (Boolean.TRUE.equals(visible) && resId instanceof Integer && (Integer) resId > 0) {
            android.content.Context ctx = (android.content.Context) get(policy, "mContext");
            // ic_no_internet_wifi_signal_<n>, ic_qs_no_internet_[un]available
            internet = ctx == null || !ctx.getResources().getResourceEntryName((Integer) resId).contains("no_internet");
        }
        if (internet == wifiHasInternet) return;
        wifiHasInternet = internet;
        View[] views;
        synchronized (MOBILE_VIEWS) {
            views = MOBILE_VIEWS.toArray(new View[0]);
        }
        for (View v : views) if (v != null) fixMobile(v);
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

    /**
     * Mobile data off, no service or no internet: SystemUI cuts a corner out of the bars and draws a "!" there,
     * which leaves pieces of our last bar. Replace the whole last bar with a "!" of the same height.
     * Fractions of the icon, from render.py: 27 px, last bar at x 22-25, y 5.5-21.5.
     */
    private static void exclamationBar(Object d) throws IllegalAccessException {
        Field w = field(d.getClass(), "mCutoutWidthFraction"), h = field(d.getClass(), "mCutoutHeightFraction");
        Object path = get(d, "mAttributionPath"); // scaled to the icon size by SystemUI, in 1/24 of the icon
        if (w == null || h == null || !(path instanceof android.graphics.Path)) return;
        float k = 24f / 27;
        w.setFloat(d, 6.5f * k);
        h.setFloat(d, 24f);
        android.graphics.Path p = (android.graphics.Path) path;
        p.reset();
        p.addRoundRect(22 * k, 5.5f * k, 25 * k, 16.5f * k, 1.5f * k, 1.5f * k, android.graphics.Path.Direction.CW);
        p.addCircle(23.5f * k, 20 * k, 1.5f * k, android.graphics.Path.Direction.CW);
    }

    private static void sizeWifi(Object v) {
        // The arrows are blank, but their padding still widens the gap while data moves (the icons to the
        // left jump). The signal spacer separated Wi-Fi from the mobile icon that used to follow it,
        // the airplane spacer is one more gap on top of the ones in our PNGs.
        for (String name : new String[] {"mInoutContainer", "mSignalSpacer", "mAirplaneSpacer"}) {
            View gap = (View) get(v, name);
            if (gap != null && gap.getVisibility() != View.GONE) gap.setVisibility(View.GONE);
        }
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

    private static void unscaleIcon(ImageView v) throws IllegalAccessException {
        if (get(v, "mNotification") != null) return; // app notification icon
        Object sbi = get(v, "mIcon"); // com.android.internal.statusbar.StatusBarIcon
        Object icon = sbi == null ? null : get(sbi, "icon");
        if (!(icon instanceof android.graphics.drawable.Icon)) return;
        android.graphics.drawable.Icon ic = (android.graphics.drawable.Icon) icon;
        if (ic.getType() != android.graphics.drawable.Icon.TYPE_RESOURCE
                || !"com.android.systemui".equals(ic.getResPackage()) && (ic.getResId() >>> 24) != 0x01) return;
        String asset = Res.lookupBar(v.getResources(), ic.getResId());
        if (asset == null || asset.isEmpty()) return;
        if (!(v.getDrawable() instanceof Res.Icon)) {
            Drawable d = Res.drawable(v.getResources(), asset);
            if (d == null) return;
            v.setImageDrawable(d);
        }
        Field scale = field(v.getClass(), "mIconScale");
        if (scale != null) scale.setFloat(v, 1f);
        v.invalidate();
    }

    private static void fixMobile(Object v) {
        if (v == null) return;
        ImageView mobileType = (ImageView) get(v, "mMobileType");
        ImageView networkType = (ImageView) get(v, "mNetworkType");
        View inout = (View) get(v, "mInoutContainer");

        if (mobileType != null && mobileType.getVisibility() != View.GONE) mobileType.setVisibility(View.GONE);
        if (inout != null && inout.getVisibility() != View.GONE) inout.setVisibility(View.GONE);
        if (networkType == null) return;

        if (wifiHasInternet) {
            if (networkType.getVisibility() != View.GONE) {
                networkType.setVisibility(View.GONE);
                networkType.setTag(HIDDEN_BY_WIFI, Boolean.TRUE);
            }
            return;
        }

        int typeId = 0, networkIcon = 0;
        Object state = get(v, "mState");
        if (state != null) {
            Object t = get(state, "typeId");
            if (t instanceof Integer) typeId = (Integer) t;
            Object n = get(state, "networkIcon");
            if (n instanceof Integer) networkIcon = (Integer) n;
        }

        Drawable current = networkType.getDrawable();
        // MTK only sets its label again when the icon changes, so bring back the one we hid.
        // Not in airplane mode with Wi-Fi calling (mIsWfcCase): MTK hides the label itself then.
        if (networkType.getTag(HIDDEN_BY_WIFI) != null && !Boolean.TRUE.equals(get(v, "mIsWfcCase"))) {
            networkType.setTag(HIDDEN_BY_WIFI, null);
            if (networkIcon > 0 && current != null) networkType.setVisibility(View.VISIBLE);
        }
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
