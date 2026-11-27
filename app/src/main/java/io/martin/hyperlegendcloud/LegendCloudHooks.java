package io.martin.hyperlegendcloud;

import android.os.Bundle;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Activates either the Essential Moment (XM_LEGEND, 18 Pro style) or Leica Essential (LEICA)
 * cloud edit interface in com.miui.mediaeditor on Xiaomi 17 Ultra (nezha) across both CN and
 * Global/EEA ROMs, without modifying global region flags or server billing checks.
 *
 * <p>Verified against:
 * <ul>
 *   <li>17 Ultra Media Editor 2.10.43.0.6 (versionCode 210994306)</li>
 *   <li>18 Pro Media Editor 2.10.40.7 (versionCode 210994070)</li>
 * </ul>
 *
 * <p>Switch mode at runtime without rebuilding via:
 * {@code adb shell setprop debug.hyperlegend.mode leica} (Leica Essential) or
 * {@code adb shell setprop debug.hyperlegend.mode xm} (Essential Moment, default),
 * then force-stop {@code com.miui.mediaeditor} and {@code com.miui.gallery}.
 */
final class LegendCloudHooks {
    private static final String PROP_MODE = "debug.hyperlegend.mode";
    private static final String METHOD_IS_LEGEND_AVAILABLE = "method_is_legend_available";
    private static final String METHOD_IS_XM_LEGEND_AVAILABLE = "method_is_xm_legend_available";
    private static final String KEY_COMMON_IS_AVAILABLE = "key_common_is_available";

    enum Mode {
        /** Xiaomi 18 Pro / non-LCC 17U cloud UI (activity_legendary_mi.xml, h.XM_LEGEND). */
        ESSENTIAL_MOMENT,
        /** Leica Edition cloud UI (activity_legendary.xml, h.LEICA). */
        LEICA_ESSENTIAL
    }

    private record RecentTasksProfile(
            String name,
            String initClass,
            String registryClass,
            String enumClass,
            String factoryClass,
            int factoryArg) {}

    private static final RecentTasksProfile[] RECENT_TASKS_PROFILES = {
            // 17 Ultra Media Editor 2.10.43.0.6
            new RecentTasksProfile("17U-2.10.43.0.6", "fw.d", "s50.j", "s50.i", "fw.b", 0),
            // 18 Pro Media Editor 2.10.40.7
            new RecentTasksProfile("18P-2.10.40.7", "hw.d", "u50.k", "u50.j", "c90.d", 1),
    };

    private static final String[] XM_LEGEND_GATE_CANDIDATES = {
            "ft.s", // 17 Ultra 2.10.43.0.6
            "ft.t", // 18 Pro 2.10.40.7
    };

    private final Hooks hooks;
    private final ClassLoader loader;
    private final Mode mode;

    LegendCloudHooks(Hooks hooks, ClassLoader loader) {
        this.hooks = hooks;
        this.loader = loader;
        this.mode = resolveMode();
    }

    void install() {
        boolean wantXm = mode == Mode.ESSENTIAL_MOMENT;
        boolean wantLeica = mode == Mode.LEICA_ESSENTIAL;
        hooks.info("active mode=" + mode + " (wantXm=" + wantXm + ", wantLeica=" + wantLeica + ")");

        hookGalleryProvider(wantXm, wantLeica);
        hookLegendaryUiMode(wantXm);
        hookXmLegendGate(wantXm);
        if (wantLeica) {
            hookLeicaRecentTasksRegistration();
        }
    }

    private Mode resolveMode() {
        String raw = getSystemProperty(PROP_MODE, "").trim().toLowerCase();
        if ("leica".equals(raw) || "leica_essential".equals(raw)) {
            return Mode.LEICA_ESSENTIAL;
        }
        return Mode.ESSENTIAL_MOMENT;
    }

    private static String getSystemProperty(String key, String fallback) {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getDeclaredMethod("get", String.class, String.class);
            Object val = get.invoke(null, key, fallback);
            return val instanceof String s ? s : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    /**
     * Unobfuscated ContentProvider queried by MIUIGallery to decide whether to show the
     * Leica Essential or Essential Moment cloud edit entry point.
     */
    private void hookGalleryProvider(boolean wantXm, boolean wantLeica) {
        try {
            Class<?> provider = Class.forName(
                    "com.miui.mediaeditor.provider.MediaEditorProviderForGallery", false, loader);
            Method call = provider.getDeclaredMethod("call", String.class, String.class, Bundle.class);
            hooks.install(call, chain -> {
                Object out = chain.proceed();
                if (!(out instanceof Bundle bundle)) {
                    return out;
                }
                String method = (String) chain.getArg(0);
                if (METHOD_IS_LEGEND_AVAILABLE.equals(method)) {
                    bundle.putBoolean(KEY_COMMON_IS_AVAILABLE, wantLeica);
                } else if (METHOD_IS_XM_LEGEND_AVAILABLE.equals(method)) {
                    bundle.putBoolean(KEY_COMMON_IS_AVAILABLE, wantXm);
                } else if (bundle.containsKey(METHOD_IS_LEGEND_AVAILABLE)
                        || bundle.containsKey(METHOD_IS_XM_LEGEND_AVAILABLE)) {
                    bundle.putBoolean(METHOD_IS_LEGEND_AVAILABLE, wantLeica);
                    bundle.putBoolean(METHOD_IS_XM_LEGEND_AVAILABLE, wantXm);
                }
                return bundle;
            });
            hooks.info("hooked MediaEditorProviderForGallery.call");
        } catch (Throwable t) {
            hooks.error("failed to hook MediaEditorProviderForGallery.call", t);
        }
    }

    /**
     * Hooks com.miui.mediaeditor.legendary.h$a.a() which selects between h.LEICA (ordinal 0)
     * and h.XM_LEGEND (ordinal 1) for LegendaryActivity theme, fragment, dialogs, and notifications.
     */
    private void hookLegendaryUiMode(boolean wantXm) {
        try {
            Class<?> enumCls = Class.forName("com.miui.mediaeditor.legendary.h", false, loader);
            Method valuesMethod = enumCls.getDeclaredMethod("values");
            Object[] values = (Object[]) valuesMethod.invoke(null);
            if (values == null || values.length < 2) {
                hooks.warn("unexpected legendary.h enum values");
                return;
            }
            Object targetEnum = wantXm ? values[1] : values[0];

            Class<?> companion = Class.forName("com.miui.mediaeditor.legendary.h$a", false, loader);
            Method resolver = null;
            for (Method m : companion.getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers())
                        && m.getParameterCount() == 0
                        && m.getReturnType() == enumCls) {
                    resolver = m;
                    break;
                }
            }
            if (resolver == null) {
                hooks.warn("could not find static resolver in com.miui.mediaeditor.legendary.h$a");
                return;
            }
            hooks.install(resolver, chain -> targetEnum);
            hooks.info("hooked " + companion.getName() + "." + resolver.getName() + "() -> " + targetEnum);
        } catch (Throwable t) {
            hooks.error("failed to hook com.miui.mediaeditor.legendary.h$a", t);
        }
    }

    /**
     * Hooks ft.s.a() (17U) / ft.t.a() (18P), structurally verified by its device Set containing
     * "madrid", "hongkong", and "nezha". Returning true also triggers LEGENDARY_MI registration
     * inside fw.d.a() / hw.d.a().
     */
    private void hookXmLegendGate(boolean wantXm) {
        for (String name : XM_LEGEND_GATE_CANDIDATES) {
            try {
                Class<?> cls = Class.forName(name, false, loader);
                if (!hasXmLegendDeviceSet(cls)) continue;
                for (Method m : cls.getDeclaredMethods()) {
                    if (Modifier.isStatic(m.getModifiers())
                            && m.getParameterCount() == 0
                            && m.getReturnType() == boolean.class) {
                        hooks.install(m, chain -> wantXm);
                        hooks.info("hooked " + name + "." + m.getName() + "() -> " + wantXm);
                        return;
                    }
                }
            } catch (ClassNotFoundException ignored) {
                // Try next candidate build profile.
            } catch (Throwable t) {
                hooks.error("error inspecting " + name, t);
            }
        }
        hooks.warn("no matching xm_legend gate class found");
    }

    private static boolean hasXmLegendDeviceSet(Class<?> cls) {
        for (Field f : cls.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) continue;
            if (!Set.class.isAssignableFrom(f.getType())) continue;
            try {
                f.setAccessible(true);
                Object val = f.get(null);
                if (val instanceof Set<?> set
                        && set.contains("madrid")
                        && set.contains("hongkong")
                        && set.contains("nezha")) {
                    return true;
                }
            } catch (Throwable ignored) {
                // Ignore inaccessible fields.
            }
        }
        return false;
    }

    /**
     * In LEICA_ESSENTIAL mode on Global/EEA ROMs or non-LCC 17 Ultra, fw.d.a() / hw.d.a() skips
     * registering the LEGENDARY recent-tasks tab because (rt.a.g() && isCnRegion) is false.
     * Register it cleanly after init runs without spoofing global region flags.
     */
    private void hookLeicaRecentTasksRegistration() {
        for (RecentTasksProfile p : RECENT_TASKS_PROFILES) {
            try {
                Class<?> initCls = Class.forName(p.initClass, false, loader);
                Class<?> regCls = Class.forName(p.registryClass, false, loader);
                Class<?> enumCls = Class.forName(p.enumClass, false, loader);
                Class<?> factoryCls = Class.forName(p.factoryClass, false, loader);

                Method initMethod = initCls.getDeclaredMethod("a");
                Object legendaryEnum = enumCls.getDeclaredMethod("valueOf", String.class)
                        .invoke(null, "LEGENDARY");
                Constructor<?> factoryCtor = factoryCls.getDeclaredConstructor(int.class);
                factoryCtor.setAccessible(true);

                Field mapField = findConcurrentMapField(regCls);
                Method registerMethod = findRegisterMethod(regCls, enumCls);
                if (mapField == null || registerMethod == null) continue;

                mapField.setAccessible(true);
                registerMethod.setAccessible(true);

                hooks.install(initMethod, chain -> {
                    Object res = chain.proceed();
                    try {
                        ConcurrentHashMap<?, ?> map = (ConcurrentHashMap<?, ?>) mapField.get(null);
                        if (map != null && !map.containsKey(legendaryEnum)) {
                            Object factory = factoryCtor.newInstance(p.factoryArg);
                            registerMethod.invoke(null, legendaryEnum, factory);
                            hooks.info("registered LEGENDARY recent-tasks tab (" + p.name + ")");
                        }
                    } catch (Throwable t) {
                        hooks.error("failed to register LEGENDARY tab (" + p.name + ")", t);
                    }
                    return res;
                });
                hooks.info("hooked " + p.initClass + ".a() for LEICA recent-tasks (" + p.name + ")");
                return;
            } catch (ClassNotFoundException | NoSuchMethodException | IllegalArgumentException ignored) {
                // Try next build profile.
            } catch (Throwable t) {
                hooks.error("error hooking recent tasks for " + p.name, t);
            }
        }
        hooks.warn("no matching recent-tasks profile found for LEICA mode");
    }

    private static Field findConcurrentMapField(Class<?> cls) {
        for (Field f : cls.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())
                    && ConcurrentHashMap.class.isAssignableFrom(f.getType())) {
                return f;
            }
        }
        return null;
    }

    private static Method findRegisterMethod(Class<?> regCls, Class<?> enumCls) {
        for (Method m : regCls.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers())
                    && m.getParameterCount() == 2
                    && m.getParameterTypes()[0] == enumCls) {
                return m;
            }
        }
        return null;
    }
}
