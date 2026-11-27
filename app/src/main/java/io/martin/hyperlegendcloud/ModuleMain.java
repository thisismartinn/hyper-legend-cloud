package io.martin.hyperlegendcloud;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

public final class ModuleMain extends XposedModule {
    private static final String MEDIA_EDITOR = "com.miui.mediaeditor";
    private final Hooks hooks = new Hooks(this);
    private String process;

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        process = param.getProcessName();
        hooks.info("loaded in " + process);
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!param.isFirstPackage()) return;
        if (!MEDIA_EDITOR.equals(param.getPackageName())) return;

        ClassLoader loader = param.getClassLoader();
        hooks.info("hooking " + MEDIA_EDITOR + " (process=" + process + ")");
        new LegendCloudHooks(hooks, loader).install();
    }
}
