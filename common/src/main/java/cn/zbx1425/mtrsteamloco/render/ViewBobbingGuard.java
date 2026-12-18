package cn.zbx1425.mtrsteamloco.render;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import net.minecraft.client.Minecraft;

public final class ViewBobbingGuard {
    private static Boolean autoDisabled = null;

    private static int cooldown = 0;

    private ViewBobbingGuard() { }

    public static void tick() {
        if (--cooldown > 0) return;
        cooldown = 20;
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.options == null) return;

            final boolean shaders = !ShadersModHandler.canUseCustomShader();
            final boolean needGuard = shaders && ClientConfig.precisionFix;

            if (needGuard) {
                if (autoDisabled == null) {
                    if (!mc.options.bobView().get()) return;
                    autoDisabled = Boolean.TRUE;
                    mc.options.bobView().set(false);
                    cn.zbx1425.mtrsteamloco.Main.LOGGER.info(
                            "hANTE: shaders + far-coordinate fix active, temporarily disabled vanilla view bobbing");
                }
            } else if (autoDisabled != null) {
                mc.options.bobView().set(autoDisabled);
                autoDisabled = null;
                cn.zbx1425.mtrsteamloco.Main.LOGGER.info(
                        "hANTE: restored vanilla view bobbing setting");
            }
        } catch (Throwable ignored) {
        }
    }
}
