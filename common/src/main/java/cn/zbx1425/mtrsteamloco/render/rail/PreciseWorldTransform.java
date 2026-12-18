package cn.zbx1425.mtrsteamloco.render.rail;

import cn.zbx1425.mtrsteamloco.ClientConfig;

public final class PreciseWorldTransform {
    private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<Boolean> CONSUMED = ThreadLocal.withInitial(() -> false);

    private PreciseWorldTransform() { }

    public static void begin() {
        ACTIVE.set(true);
        CONSUMED.set(false);
    }

    public static void end() {
        ACTIVE.set(false);
        CONSUMED.set(false);
    }

    public static boolean consume() {
        if (!ClientConfig.precisionFix || !ClientConfig.mixinMtrPrecision) return false;
        if (!ACTIVE.get() || CONSUMED.get()) return false;

        try {
            if (cn.zbx1425.mtrsteamloco.render.ShadersModHandler.isRenderingShadowPass()) return false;
        } catch (Throwable ignored) {
            return false;
        }
        CONSUMED.set(true);
        return true;
    }
}
