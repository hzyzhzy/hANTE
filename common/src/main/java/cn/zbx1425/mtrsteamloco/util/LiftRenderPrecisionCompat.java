package cn.zbx1425.mtrsteamloco.util;

import cn.zbx1425.mtrsteamloco.ClientConfig;
import mtr.data.LiftClient;

/**
 * Scope guard for third-party replacements of MTR's elevator cabin renderer.
 *
 * Stock MTR's lift lambda is redirected at its PoseStack.translate call by
 * RenderTrainsMixin. Fangsu, for example, cancels that lambda at HEAD and draws
 * the lift in its own callback, so the redirect never runs. While the wrapped
 * lift callback draws without a rider view offset, PoseStackMixin converts its
 * first world-space translate to camera-relative double precision.
 */
public final class LiftRenderPrecisionCompat {
    private static final ThreadLocal<LiftClient> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> CONSUMED = ThreadLocal.withInitial(() -> false);

    private LiftRenderPrecisionCompat() { }

    public static LiftClient.RenderLift wrap(LiftClient lift, LiftClient.RenderLift renderLift) {
        if (!ClientConfig.precisionFix) return renderLift;
        return (x, y, z, frontDoorValue, backDoorValue) -> {
            LiftClient previousLift = ACTIVE.get();
            boolean previousConsumed = CONSUMED.get();
            ACTIVE.set(lift);
            CONSUMED.set(false);
            try {
                renderLift.renderLift(x, y, z, frontDoorValue, backDoorValue);
            } finally {
                if (previousLift == null) ACTIVE.remove(); else ACTIVE.set(previousLift);
                CONSUMED.set(previousConsumed);
            }
        };
    }

    public static boolean consumeWorldTranslate() {
        if (!ClientConfig.precisionFix) return false;
        LiftClient lift = ACTIVE.get();
        if (lift == null || CONSUMED.get() || lift.getViewOffset() != null) return false;
        CONSUMED.set(true);
        return true;
    }

    /** The stock lift redirect has already translated the pose itself. */
    public static void markHandled() {
        if (ACTIVE.get() != null && ClientConfig.precisionFix) CONSUMED.set(true);
    }
}
